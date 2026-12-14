package com.aceflash.app.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Architecture A (GPS Remote Emulation via CE80 + D0FF) BLE Peripheral GATT Server.
 * Allows Insta360 Ace Pro 2 to pair with this phone via Settings -> Bluetooth Remote
 * as "Insta360 GPS Remote" for universal shutter control across all firmwares.
 */
class Insta360RemoteServer(
    private val context: Context,
    private val packetLog: BlePacketLog
) {
    data class RemoteServerState(
        val isRunning: Boolean = false,
        val isAdvertising: Boolean = false,
        val connectedCameraAddress: String? = null,
        val notificationsEnabled: Boolean = false,
        val lastError: String? = null
    )

    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager

    private val _state = MutableStateFlow(RemoteServerState())
    val state: StateFlow<RemoteServerState> = _state.asStateFlow()

    private val _inboundWrites = MutableSharedFlow<ByteArray>(extraBufferCapacity = 32)
    val inboundWrites: SharedFlow<ByteArray> = _inboundWrites.asSharedFlow()

    private var gattServer: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var notifyCharacteristic: BluetoothGattCharacteristic? = null
    private var connectedCamera: BluetoothDevice? = null

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (_state.value.isRunning) return true
        val adapter = bluetoothManager.adapter
        if (adapter == null || !adapter.isEnabled) {
            _state.value = RemoteServerState(lastError = "Bluetooth tidak aktif")
            packetLog.add("ERR", "GPS Remote: Bluetooth tidak aktif.")
            return false
        }

        val adv = adapter.bluetoothLeAdvertiser
        if (adv == null) {
            _state.value = RemoteServerState(lastError = "HP tidak mendukung BLE Peripheral / Advertising")
            packetLog.add("ERR", "HP ini tidak mendukung BLE Peripheral Advertising.")
            return false
        }

        // Best-effort set local BT name so Ace Pro 2 displays it clearly in Bluetooth Remote menu
        try {
            if (adapter.name != "Insta360 GPS Remote") {
                adapter.name = "Insta360 GPS Remote"
            }
        } catch (_: Exception) {
        }

        val server = bluetoothManager.openGattServer(context, gattServerCallback)
        if (server == null) {
            _state.value = RemoteServerState(lastError = "Gagal membuka GATT Server")
            packetLog.add("ERR", "Gagal membuka BluetoothGattServer.")
            return false
        }
        gattServer = server
        advertiser = adv

        // Primary Service: CE80
        val primaryService = BluetoothGattService(
            Insta360Protocol.UUID_REMOTE_SERVICE,
            BluetoothGattService.SERVICE_TYPE_PRIMARY
        )
        val ce81Write = BluetoothGattCharacteristic(
            Insta360Protocol.UUID_REMOTE_WRITE,
            BluetoothGattCharacteristic.PROPERTY_WRITE or
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            BluetoothGattCharacteristic.PERMISSION_WRITE
        )
        val ce82Notify = BluetoothGattCharacteristic(
            Insta360Protocol.UUID_REMOTE_NOTIFY,
            BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ
        )
        val cccd = BluetoothGattDescriptor(
            Insta360Protocol.UUID_CCCD,
            BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE
        )
        ce82Notify.addDescriptor(cccd)
        notifyCharacteristic = ce82Notify

        val ce83Read = BluetoothGattCharacteristic(
            Insta360Protocol.UUID_REMOTE_READ,
            BluetoothGattCharacteristic.PROPERTY_READ,
            BluetoothGattCharacteristic.PERMISSION_READ
        )
        primaryService.addCharacteristic(ce81Write)
        primaryService.addCharacteristic(ce82Notify)
        primaryService.addCharacteristic(ce83Read)

        // Secondary Service: D0FF (Remote peripheral metadata expected by Insta360 cameras)
        val secondaryService = BluetoothGattService(
            Insta360Protocol.UUID_REMOTE_SECONDARY_SERVICE,
            BluetoothGattService.SERVICE_TYPE_PRIMARY
        )
        secondaryService.addCharacteristic(
            BluetoothGattCharacteristic(
                Insta360Protocol.UUID_REMOTE_FFD1,
                BluetoothGattCharacteristic.PROPERTY_READ or BluetoothGattCharacteristic.PROPERTY_WRITE,
                BluetoothGattCharacteristic.PERMISSION_READ or BluetoothGattCharacteristic.PERMISSION_WRITE
            )
        )
        secondaryService.addCharacteristic(
            BluetoothGattCharacteristic(
                Insta360Protocol.UUID_REMOTE_FFD2,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ
            )
        )
        secondaryService.addCharacteristic(
            BluetoothGattCharacteristic(
                Insta360Protocol.UUID_REMOTE_FFD3,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ
            )
        )
        secondaryService.addCharacteristic(
            BluetoothGattCharacteristic(
                Insta360Protocol.UUID_REMOTE_FFD4,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ
            )
        )
        secondaryService.addCharacteristic(
            BluetoothGattCharacteristic(
                Insta360Protocol.UUID_REMOTE_FFD5,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ
            )
        )
        secondaryService.addCharacteristic(
            BluetoothGattCharacteristic(
                Insta360Protocol.UUID_REMOTE_FFD8,
                BluetoothGattCharacteristic.PROPERTY_WRITE,
                BluetoothGattCharacteristic.PERMISSION_WRITE
            )
        )
        secondaryService.addCharacteristic(
            BluetoothGattCharacteristic(
                Insta360Protocol.UUID_REMOTE_FFF1,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ
            )
        )
        secondaryService.addCharacteristic(
            BluetoothGattCharacteristic(
                Insta360Protocol.UUID_REMOTE_FFF2,
                BluetoothGattCharacteristic.PROPERTY_WRITE,
                BluetoothGattCharacteristic.PERMISSION_WRITE
            )
        )
        secondaryService.addCharacteristic(
            BluetoothGattCharacteristic(
                Insta360Protocol.UUID_REMOTE_FFE0,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ
            )
        )

        server.addService(primaryService)
        server.addService(secondaryService)

        val advSettings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setConnectable(true)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setTimeout(0)
            .build()

        val advData = AdvertiseData.Builder()
            .setIncludeDeviceName(true)
            .addServiceUuid(ParcelUuid(Insta360Protocol.UUID_REMOTE_SERVICE))
            .build()

        val scanResp = AdvertiseData.Builder()
            .addServiceUuid(ParcelUuid(Insta360Protocol.UUID_REMOTE_SECONDARY_SERVICE))
            .build()

        _state.value = RemoteServerState(isRunning = true, isAdvertising = false)
        adv.startAdvertising(advSettings, advData, scanResp, advertiseCallback)
        packetLog.add("CE80", "GATT Server GPS Remote dimulai. Menunggu Ace Pro 2 pair...")
        return true
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        try {
            advertiser?.stopAdvertising(advertiseCallback)
        } catch (_: Exception) {
        }
        try {
            gattServer?.clearServices()
            gattServer?.close()
        } catch (_: Exception) {
        }
        gattServer = null
        advertiser = null
        connectedCamera = null
        notifyCharacteristic = null
        _state.value = RemoteServerState()
        packetLog.add("CE80", "GPS Remote GATT Server dimatikan.")
    }

    @SuppressLint("MissingPermission")
    fun sendShutter(): Boolean = sendRemoteBytes(Insta360Protocol.REMOTE_CMD_SHUTTER, "SHUTTER")

    @SuppressLint("MissingPermission")
    fun sendMode(): Boolean = sendRemoteBytes(Insta360Protocol.REMOTE_CMD_MODE, "MODE")

    @SuppressLint("MissingPermission")
    fun sendScreenWake(): Boolean = sendRemoteBytes(Insta360Protocol.REMOTE_CMD_SCREEN, "SCREEN_WAKE")

    @SuppressLint("MissingPermission")
    private fun sendRemoteBytes(payload: ByteArray, label: String): Boolean {
        val server = gattServer ?: return false
        val cam = connectedCamera ?: return false
        val ch = notifyCharacteristic ?: return false

        packetLog.add("TX->", "[CE80] $label", payload)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                server.notifyCharacteristicChanged(cam, ch, false, payload) == BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                ch.value = payload
                @Suppress("DEPRECATION")
                server.notifyCharacteristicChanged(cam, ch, false)
            }
        } catch (e: Exception) {
            packetLog.add("ERR", "CE80 notify gagal: ${e.message}")
            false
        }
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
            _state.value = _state.value.copy(isAdvertising = true, lastError = null)
            packetLog.add("CE80", "Advertising aktif! Pair dari Ace Pro 2 -> Bluetooth Remote.")
        }

        override fun onStartFailure(errorCode: Int) {
            _state.value = _state.value.copy(
                isAdvertising = false,
                lastError = "Advertising gagal (code=$errorCode)"
            )
            packetLog.add("ERR", "CE80 Advertising gagal (errorCode=$errorCode)")
        }
    }

    private val gattServerCallback = object : BluetoothGattServerCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                connectedCamera = device
                _state.value = _state.value.copy(connectedCameraAddress = device.address)
                packetLog.add("CE80", "Ace Pro 2 terhubung ke GPS Remote! [${device.address}]")
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                if (connectedCamera?.address == device.address) {
                    connectedCamera = null
                    _state.value = _state.value.copy(
                        connectedCameraAddress = null,
                        notificationsEnabled = false
                    )
                }
                packetLog.add("CE80", "Ace Pro 2 terputus dari GPS Remote [${device.address}]")
            }
        }

        @SuppressLint("MissingPermission")
        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic
        ) {
            val value = when (characteristic.uuid) {
                Insta360Protocol.UUID_REMOTE_READ -> byteArrayOf(0x02, 0x01)
                Insta360Protocol.UUID_REMOTE_FFD1 -> "Insta360 GPS Remote".toByteArray(Charsets.UTF_8)
                Insta360Protocol.UUID_REMOTE_FFD2 -> "1.0.0".toByteArray(Charsets.UTF_8)
                Insta360Protocol.UUID_REMOTE_FFD3 -> byteArrayOf(0x01, 0x90.toByte(), 0x1E, 0x30)
                Insta360Protocol.UUID_REMOTE_FFD4 -> byteArrayOf(0x01, 0x20, 0x00, 0x18)
                else -> byteArrayOf(0x00)
            }
            val slice = if (offset < value.size) value.copyOfRange(offset, value.size) else ByteArray(0)
            gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, slice)
        }

        @SuppressLint("MissingPermission")
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?
        ) {
            val bytes = value ?: ByteArray(0)
            val shortTag = characteristic.uuid.toString().substring(4, 8).uppercase()
            packetLog.add("RX<-", "[CE80:$shortTag] Kamera kirim data (${bytes.size}B)", bytes)
            if (bytes.isNotEmpty()) {
                _inboundWrites.tryEmit(bytes)
            }
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
            }
        }

        @SuppressLint("MissingPermission")
        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?
        ) {
            if (descriptor.uuid == Insta360Protocol.UUID_CCCD) {
                val enabled = value != null && value.isNotEmpty() && value[0] != 0.toByte()
                connectedCamera = device
                _state.value = _state.value.copy(
                    connectedCameraAddress = device.address,
                    notificationsEnabled = enabled
                )
                packetLog.add("CE80", "Kamera subscribe CE82 Notify = $enabled")
            }
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
            }
        }
    }
}
