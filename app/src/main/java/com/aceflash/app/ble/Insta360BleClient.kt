package com.aceflash.app.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class ScannedCamera(
    val name: String,
    val address: String,
    val rssi: Int,
    val isInsta360Hint: Boolean,
    val device: BluetoothDevice
)

sealed class CameraBleEvent {
    data class CaptureStatusChanged(val info: Insta360Protocol.CaptureStatusInfo) : CameraBleEvent()
    data class KeyPressed(val rawPayload: ByteArray) : CameraBleEvent()
    data object CaptureStopped : CameraBleEvent()
    data class BatteryUpdated(val levelPercent: Int) : CameraBleEvent()
    data class AuthorizationRequired(val message: String) : CameraBleEvent()
    data class RemoteWriteObserved(val bytes: ByteArray) : CameraBleEvent()
}

/**
 * Architecture B (Direct Control via BE80/BE81/BE82) BLE Central client for Insta360 Ace Pro 2.
 */
class Insta360BleClient(
    private val context: Context,
    private val scope: CoroutineScope,
    private val packetLog: BlePacketLog
) {
    enum class ConnectionState {
        DISCONNECTED,
        SCANNING,
        CONNECTING,
        CONNECTED
    }

    data class ClientState(
        val status: ConnectionState = ConnectionState.DISCONNECTED,
        val deviceName: String? = null,
        val deviceAddress: String? = null,
        val wireFormat: Insta360Protocol.WireFormat = Insta360Protocol.WireFormat.HEADER16,
        val activeServiceTag: String? = null,
        val batteryPercent: Int? = null,
        val captureKind: Insta360Protocol.CaptureKind = Insta360Protocol.CaptureKind.IDLE,
        val elapsedSec: Int = 0
    )

    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager.adapter

    private val _state = MutableStateFlow(ClientState())
    val state: StateFlow<ClientState> = _state.asStateFlow()

    private val _scannedDevices = MutableStateFlow<List<ScannedCamera>>(emptyList())
    val scannedDevices: StateFlow<List<ScannedCamera>> = _scannedDevices.asStateFlow()

    private val _events = MutableSharedFlow<CameraBleEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<CameraBleEvent> = _events.asSharedFlow()

    private val discoveredMap = linkedMapOf<String, ScannedCamera>()
    private val frameAssembler = Insta360Protocol.FrameAssembler()
    private val seqCounter = AtomicInteger(1)
    private val pendingCmdBySeq = ConcurrentHashMap<Int, Int>()
    private val writeMutex = Mutex()

    @Volatile
    var showAllDevices: Boolean = false

    @Volatile
    var statusPollingEnabled: Boolean = true

    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var notifyChar: BluetoothGattCharacteristic? = null
    private var negotiatedChunkSize: Int = 20
    private var isScanning: Boolean = false

    private var scanTimeoutJob: Job? = null
    private var pollingJob: Job? = null
    private var keepAliveJob: Job? = null

    private val deviceAuthId: String by lazy {
        val raw = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            ?: "ACEFLASH01"
        raw.uppercase().take(12)
    }

    fun setWireFormat(format: Insta360Protocol.WireFormat) {
        _state.value = _state.value.copy(wireFormat = format)
        packetLog.add("SYS", "Wire format diubah ke ${format.label}")
        if (_state.value.status == ConnectionState.CONNECTED) {
            if (format == Insta360Protocol.WireFormat.NETWORK_X5) {
                scope.launch { performNetworkHandshake() }
            } else {
                keepAliveJob?.cancel()
            }
        }
    }

    private fun nextSeq(): Int {
        while (true) {
            val cur = seqCounter.get()
            val next = if (cur >= 254) 1 else cur + 1
            if (seqCounter.compareAndSet(cur, next)) return cur
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            packetLog.add("ERR", "Bluetooth mati atau tidak tersedia di HP ini.")
            return
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            packetLog.add("ERR", "BLE Scanner tidak tersedia.")
            return
        }

        stopScan()
        discoveredMap.clear()
        _scannedDevices.value = emptyList()

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        isScanning = true
        if (_state.value.status != ConnectionState.CONNECTED) {
            _state.value = _state.value.copy(status = ConnectionState.SCANNING)
        }
        packetLog.add("BLE", "Mulai scan BLE (filter Insta360 = ${!showAllDevices})...")
        try {
            scanner.startScan(null, settings, scanCallback)
        } catch (e: Exception) {
            isScanning = false
            packetLog.add("ERR", "Gagal startScan: ${e.message}")
            return
        }

        scanTimeoutJob?.cancel()
        scanTimeoutJob = scope.launch {
            delay(15_000L)
            stopScan()
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        scanTimeoutJob?.cancel()
        if (!isScanning) return
        isScanning = false
        try {
            bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        if (_state.value.status == ConnectionState.SCANNING) {
            _state.value = _state.value.copy(status = ConnectionState.DISCONNECTED)
        }
        packetLog.add("BLE", "Scan BLE berhenti (${discoveredMap.size} device ditemukan).")
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val dev = result.device ?: return
            val name = result.scanRecord?.deviceName ?: dev.name ?: ""
            val hasBe80 = result.scanRecord?.serviceUuids?.any {
                it.uuid == Insta360Protocol.UUID_DIRECT_SERVICE ||
                    it.uuid == Insta360Protocol.UUID_B000_SERVICE
            } == true
            val isHint = hasBe80 || Insta360Protocol.isInsta360DeviceName(name)

            if (!showAllDevices && !isHint) return

            val displayName = name.ifBlank { "BLE Device (${dev.address.takeLast(5)})" }
            val item = ScannedCamera(
                name = displayName,
                address = dev.address,
                rssi = result.rssi,
                isInsta360Hint = isHint,
                device = dev
            )
            discoveredMap[dev.address] = item
            _scannedDevices.value = discoveredMap.values
                .sortedWith(compareByDescending<ScannedCamera> { it.isInsta360Hint }.thenByDescending { it.rssi })
        }

        override fun onScanFailed(errorCode: Int) {
            isScanning = false
            packetLog.add("ERR", "BLE Scan gagal (errorCode=$errorCode)")
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(camera: ScannedCamera) {
        stopScan()
        disconnect()

        frameAssembler.reset()
        negotiatedChunkSize = 20
        _state.value = _state.value.copy(
            status = ConnectionState.CONNECTING,
            deviceName = camera.name,
            deviceAddress = camera.address,
            activeServiceTag = null,
            captureKind = Insta360Protocol.CaptureKind.IDLE,
            elapsedSec = 0
        )
        packetLog.add("BLE", "Menghubungkan ke ${camera.name} [${camera.address}]...")
        gatt = camera.device.connectGatt(
            context,
            false,
            gattCallback,
            BluetoothDevice.TRANSPORT_LE
        )
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        pollingJob?.cancel()
        keepAliveJob?.cancel()
        pollingJob = null
        keepAliveJob = null
        writeChar = null
        notifyChar = null
        pendingCmdBySeq.clear()
        frameAssembler.reset()

        val old = gatt
        gatt = null
        if (old != null) {
            try {
                old.disconnect()
                old.close()
            } catch (_: Exception) {
            }
            packetLog.add("BLE", "Koneksi Direct Control ditutup.")
        }
        _state.value = _state.value.copy(
            status = ConnectionState.DISCONNECTED,
            activeServiceTag = null,
            captureKind = Insta360Protocol.CaptureKind.IDLE,
            elapsedSec = 0
        )
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                packetLog.add("BLE", "GATT tersambung! Meminta prioritas LOW LATENCY & MTU 247...")
                try {
                    gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                    gatt.requestMtu(247)
                } catch (_: Exception) {
                    gatt.discoverServices()
                }
            } else {
                packetLog.add("BLE", "GATT terputus (status=$status, newState=$newState)")
                pollingJob?.cancel()
                keepAliveJob?.cancel()
                writeChar = null
                notifyChar = null
                _state.value = _state.value.copy(
                    status = ConnectionState.DISCONNECTED,
                    activeServiceTag = null,
                    captureKind = Insta360Protocol.CaptureKind.IDLE,
                    elapsedSec = 0
                )
                try {
                    gatt.close()
                } catch (_: Exception) {
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            negotiatedChunkSize = if (status == BluetoothGatt.GATT_SUCCESS && mtu > 23) {
                minOf(mtu - 3, 180)
            } else {
                20
            }
            packetLog.add("BLE", "MTU disepakati: $mtu (chunk=$negotiatedChunkSize B). Discover services...")
            gatt.discoverServices()
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                packetLog.add("ERR", "discoverServices gagal (status=$status)")
                return
            }

            // Log discovered services for debugging Ace Pro 2 firmware variations
            val svcList = gatt.services.joinToString(", ") {
                it.uuid.toString().substring(4, 8).uppercase()
            }
            packetLog.add("BLE", "Services ditemukan: [$svcList]")

            // Try BE80 first, then B000, then AE00
            val pair = findServicePair(gatt, Insta360Protocol.UUID_DIRECT_SERVICE, Insta360Protocol.UUID_DIRECT_WRITE, Insta360Protocol.UUID_DIRECT_NOTIFY, "BE80")
                ?: findServicePair(gatt, Insta360Protocol.UUID_B000_SERVICE, Insta360Protocol.UUID_B001_WRITE, Insta360Protocol.UUID_B002_NOTIFY, "B000")
                ?: findServicePair(gatt, Insta360Protocol.UUID_AE00_SERVICE, Insta360Protocol.UUID_AE01_WRITE, Insta360Protocol.UUID_AE02_NOTIFY, "AE00")

            if (pair == null) {
                packetLog.add("ERR", "Service Insta360 (BE80/B000/AE00) tidak ada. Coba Mode GPS Remote (CE80)!")
                return
            }

            writeChar = pair.first
            notifyChar = pair.second
            _state.value = _state.value.copy(
                status = ConnectionState.CONNECTED,
                activeServiceTag = pair.third
            )
            packetLog.add("BLE", "Siap pakai service ${pair.third}! Mengaktifkan Notify...")
            enableNotifications(gatt, pair.second)
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (descriptor.uuid == Insta360Protocol.UUID_CCCD) {
                packetLog.add("BLE", "CCCD Notify aktif (status=$status). Memulai session...")
                scope.launch {
                    delay(200)
                    if (_state.value.wireFormat == Insta360Protocol.WireFormat.NETWORK_X5) {
                        performNetworkHandshake()
                    } else {
                        sendCheckAuthorization()
                        delay(250)
                        sendGetCaptureStatus()
                    }
                    startPollingLoop()
                }
            }
        }

        // Android 13+ callback
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleIncomingBytes(characteristic.uuid, value)
        }

        // Android 8-12 legacy callback
        @Suppress("DEPRECATION")
        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                val value = characteristic.value ?: return
                handleIncomingBytes(characteristic.uuid, value)
            }
        }
    }

    private fun findServicePair(
        gatt: BluetoothGatt,
        svcUuid: UUID,
        writeUuid: UUID,
        notifyUuid: UUID,
        tag: String
    ): Triple<BluetoothGattCharacteristic, BluetoothGattCharacteristic, String>? {
        val svc = gatt.getService(svcUuid) ?: return null
        val w = svc.getCharacteristic(writeUuid) ?: return null
        val n = svc.getCharacteristic(notifyUuid) ?: return null
        return Triple(w, n, tag)
    }

    @SuppressLint("MissingPermission")
    private fun enableNotifications(gatt: BluetoothGatt, ch: BluetoothGattCharacteristic) {
        gatt.setCharacteristicNotification(ch, true)
        val cccd = ch.getDescriptor(Insta360Protocol.UUID_CCCD)
        if (cccd != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                @Suppress("DEPRECATION")
                cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                gatt.writeDescriptor(cccd)
            }
        } else {
            packetLog.add("BLE", "Tidak ada CCCD pada notify char, langsung mulai polling.")
            startPollingLoop()
        }
    }

    private fun handleIncomingBytes(charUuid: UUID, raw: ByteArray) {
        val shortTag = charUuid.toString().substring(4, 8).uppercase()
        val messages = frameAssembler.feed(raw, _state.value.wireFormat)
        if (messages.isEmpty()) {
            packetLog.add("RX<-", "[$shortTag] Raw chunk (${raw.size}B)", raw)
            return
        }

        for (msg in messages) {
            if (msg.isSyncPacket) {
                packetLog.add("RX<-", "[${msg.format.label}] SYNC packet (${msg.payload.size}B)", msg.payload)
                if (msg.format == Insta360Protocol.WireFormat.GO2_FF) {
                    scope.launch { writeRawPacket(Insta360Protocol.encodeGo2SyncReply(), "GO2_SYNC_REPLY") }
                }
                continue
            }
            if (msg.isKeepAlive) {
                continue
            }

            // Process state transitions IMMEDIATELY before string-formatting logs (zero flash latency!)
            val isSilentStatusPoll = processDecodedMessage(msg)
            if (!isSilentStatusPoll) {
                packetLog.add(
                    "RX<-",
                    "[${msg.format.label}] ${msg.codeName()} seq=${msg.seq} (${msg.payload.size}B)",
                    msg.payload
                )
            }
        }
    }

    /**
     * Returns true if this was a routine unchanged status-poll reply (to avoid spamming BLE Log at 5 Hz).
     */
    private fun processDecodedMessage(msg: Insta360Protocol.DecodedMessage): Boolean {
        val correlatedCmd = if (msg.seq > 0) pendingCmdBySeq.remove(msg.seq) else null

        when (msg.code) {
            Insta360Protocol.NOTIF_CAPTURE_STATUS,
            Insta360Protocol.RESP_OK -> {
                val isStatusPollResp = msg.code == Insta360Protocol.RESP_OK &&
                    correlatedCmd == Insta360Protocol.CMD_GET_CAPTURE_STATUS
                val isLikelyCaptureResp = msg.code == Insta360Protocol.NOTIF_CAPTURE_STATUS ||
                    isStatusPollResp ||
                    (msg.payload.isNotEmpty() && msg.payload[0] == 0x08.toByte())

                if (isLikelyCaptureResp) {
                    val cap = Insta360Protocol.parseCaptureStatus(msg.payload)
                    val prev = _state.value.captureKind
                    val prevElapsed = _state.value.elapsedSec
                    _state.value = _state.value.copy(
                        captureKind = cap.kind,
                        elapsedSec = cap.elapsedSec
                    )
                    if (prev != cap.kind) {
                        _events.tryEmit(CameraBleEvent.CaptureStatusChanged(cap))
                        packetLog.add(
                            "EVT",
                            "Status Kamera: $prev -> ${cap.kind} (raw=${cap.rawState}, ${cap.elapsedSec}s)",
                            msg.payload
                        )
                        return true
                    }
                    // Suppress repetitive unchanged IDLE poll replies so BLE Log stays clean
                    if (isStatusPollResp && cap.elapsedSec == prevElapsed) {
                        return true
                    }
                }
            }

            Insta360Protocol.NOTIF_KEY_PRESSED -> {
                _events.tryEmit(CameraBleEvent.KeyPressed(msg.payload))
                packetLog.add("EVT", "Tombol fisik Ace Pro 2 ditekan (0x2008)!", msg.payload)
                return true
            }

            Insta360Protocol.NOTIF_CAPTURE_STOPPED -> {
                _state.value = _state.value.copy(
                    captureKind = Insta360Protocol.CaptureKind.IDLE,
                    elapsedSec = 0
                )
                _events.tryEmit(CameraBleEvent.CaptureStopped)
                packetLog.add("EVT", "Capture berhenti (0x2009).")
                return true
            }

            Insta360Protocol.NOTIF_BATTERY_UPDATE -> {
                val fields = Insta360Protocol.parseProtoVarints(msg.payload)
                val level = (fields[1] ?: fields[2] ?: -1L).toInt()
                if (level in 0..100) {
                    _state.value = _state.value.copy(batteryPercent = level)
                    _events.tryEmit(CameraBleEvent.BatteryUpdated(level))
                }
            }

            Insta360Protocol.RESP_CHECK_AUTH -> {
                val fields = Insta360Protocol.parseProtoVarints(msg.payload)
                val authStatus = (fields[1] ?: 0L).toInt()
                if (authStatus == 2) {
                    packetLog.add("EVT", "Kamera minta pairing auth! Mengirim REQUEST_AUTH...")
                    _events.tryEmit(CameraBleEvent.AuthorizationRequired("Tap Accept/Confirm di layar Ace Pro 2!"))
                    scope.launch { sendRequestAuthorization() }
                } else if (authStatus == 1) {
                    packetLog.add("EVT", "Kamera sudah terotorisasi (AUTHORIZED).")
                }
            }

            Insta360Protocol.RESP_AUTH_RESULT,
            Insta360Protocol.NOTIF_AUTH_RESULT -> {
                val fields = Insta360Protocol.parseProtoVarints(msg.payload)
                val ok = (fields[1] ?: 0L) == 1L
                packetLog.add("EVT", "Hasil otorisasi kamera: ${if (ok) "DISETUJUI" else "DITOLAK"}")
            }
        }
        return false
    }

    private suspend fun performNetworkHandshake() {
        writeRawPacket(Insta360Protocol.encodeNetworkSync(), "NET_SYNC(syNceNdinS)")
        delay(250)
        sendGetCaptureStatus()
        keepAliveJob?.cancel()
        keepAliveJob = scope.launch(Dispatchers.IO) {
            while (isActive && _state.value.status == ConnectionState.CONNECTED &&
                _state.value.wireFormat == Insta360Protocol.WireFormat.NETWORK_X5
            ) {
                delay(2000L)
                writeRawPacket(Insta360Protocol.encodeNetworkKeepAlive(), "KEEPALIVE", silentLog = true)
            }
        }
    }

    private fun startPollingLoop() {
        pollingJob?.cancel()
        pollingJob = scope.launch(Dispatchers.IO) {
            while (isActive && _state.value.status == ConnectionState.CONNECTED) {
                delay(200L)
                if (statusPollingEnabled) {
                    sendGetCaptureStatus(silentLog = true)
                }
            }
        }
    }

    suspend fun sendCheckAuthorization(): Boolean {
        val payload = Insta360Protocol.buildCheckAuthorizationPayload(deviceAuthId)
        return sendCommand(Insta360Protocol.CMD_CHECK_AUTHORIZATION, payload, "CHECK_AUTH")
    }

    suspend fun sendRequestAuthorization(): Boolean {
        val payload = Insta360Protocol.buildRequestAuthorizationPayload(1)
        return sendCommand(Insta360Protocol.CMD_REQUEST_AUTHORIZATION, payload, "REQUEST_AUTH")
    }

    suspend fun sendTakePhoto(): Boolean =
        sendCommand(Insta360Protocol.CMD_TAKE_PICTURE, ByteArray(0), "TAKE_PICTURE")

    suspend fun sendStartCapture(): Boolean =
        sendCommand(Insta360Protocol.CMD_START_CAPTURE, ByteArray(0), "START_CAPTURE")

    suspend fun sendStopCapture(): Boolean =
        sendCommand(Insta360Protocol.CMD_STOP_CAPTURE, ByteArray(0), "STOP_CAPTURE")

    suspend fun sendGetCaptureStatus(silentLog: Boolean = false): Boolean =
        sendCommand(Insta360Protocol.CMD_GET_CAPTURE_STATUS, ByteArray(0), "GET_STATUS", silentLog)

    private suspend fun sendCommand(
        cmdCode: Int,
        payload: ByteArray,
        label: String,
        silentLog: Boolean = false
    ): Boolean {
        val seq = nextSeq()
        pendingCmdBySeq[seq] = cmdCode
        if (pendingCmdBySeq.size > 64) {
            pendingCmdBySeq.clear()
            pendingCmdBySeq[seq] = cmdCode
        }
        val packet = Insta360Protocol.encodeCommand(
            format = _state.value.wireFormat,
            cmdCode = cmdCode,
            seq = seq,
            payload = payload
        )
        return writeRawPacket(packet, "$label (0x${cmdCode.toString(16).uppercase()}, seq=$seq)", silentLog)
    }

    @SuppressLint("MissingPermission")
    private suspend fun writeRawPacket(
        packet: ByteArray,
        label: String,
        silentLog: Boolean = false
    ): Boolean {
        val g = gatt ?: return false
        val ch = writeChar ?: return false

        return writeMutex.withLock {
            if (!silentLog) {
                packetLog.add("TX->", "[${_state.value.wireFormat.label}] $label (${packet.size}B)", packet)
            }
            val chunkSize = negotiatedChunkSize.coerceAtLeast(20)
            var offset = 0
            var allOk = true
            val writeType = if ((ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            }

            while (offset < packet.size) {
                val end = minOf(offset + chunkSize, packet.size)
                val slice = packet.copyOfRange(offset, end)
                val ok = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        g.writeCharacteristic(ch, slice, writeType) == BluetoothGatt.GATT_SUCCESS
                    } else {
                        @Suppress("DEPRECATION")
                        ch.writeType = writeType
                        @Suppress("DEPRECATION")
                        ch.value = slice
                        @Suppress("DEPRECATION")
                        g.writeCharacteristic(ch)
                    }
                } catch (_: Exception) {
                    false
                }
                if (!ok) allOk = false
                offset = end
                if (offset < packet.size) {
                    delay(18L)
                }
            }
            allOk
        }
    }
}
