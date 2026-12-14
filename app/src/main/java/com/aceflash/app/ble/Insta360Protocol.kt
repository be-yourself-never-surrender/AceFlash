package com.aceflash.app.ble

import java.io.ByteArrayOutputStream
import java.util.UUID

/**
 * Multi-format Insta360 BLE protocol encoder & decoder.
 * Supports:
 *  - Architecture B (Direct Control via BE80/BE81/BE82):
 *      1. Header16 (Ace Pro / Ace Pro 2 / X3 / ONE RS)
 *      2. Network/X5 Framing (4-byte length prefix + syNceNdinS handshake + 0x05 keepalive)
 *      3. Go2BlePacket (FF 07 40 + 16-byte Go2 inner header + CRC16/Modbus)
 *  - Architecture A (GPS Remote Emulation via CE80/CE81/CE82/CE83 + D0FF)
 */
object Insta360Protocol {

    // Architecture B: Direct Control (Camera = GATT Server)
    val UUID_DIRECT_SERVICE: UUID = shortUuid(0xBE80)
    val UUID_DIRECT_WRITE: UUID = shortUuid(0xBE81)
    val UUID_DIRECT_NOTIFY: UUID = shortUuid(0xBE82)

    // Secondary Direct Services (fallback discovery)
    val UUID_B000_SERVICE: UUID = shortUuid(0xB000)
    val UUID_B001_WRITE: UUID = shortUuid(0xB001)
    val UUID_B002_NOTIFY: UUID = shortUuid(0xB002)

    val UUID_AE00_SERVICE: UUID = shortUuid(0xAE00)
    val UUID_AE01_WRITE: UUID = shortUuid(0xAE01)
    val UUID_AE02_NOTIFY: UUID = shortUuid(0xAE02)

    // Architecture A: GPS Remote Emulation (Phone = GATT Server)
    val UUID_REMOTE_SERVICE: UUID = shortUuid(0xCE80)
    val UUID_REMOTE_WRITE: UUID = shortUuid(0xCE81)   // Camera -> Remote
    val UUID_REMOTE_NOTIFY: UUID = shortUuid(0xCE82)  // Remote -> Camera
    val UUID_REMOTE_READ: UUID = shortUuid(0xCE83)    // Static: 0x02 0x01

    val UUID_REMOTE_SECONDARY_SERVICE: UUID =
        UUID.fromString("0000d0ff-3c17-d293-8e48-14fe2e4da212")
    val UUID_REMOTE_FFD1: UUID = UUID.fromString("0000ffd1-3c17-d293-8e48-14fe2e4da212")
    val UUID_REMOTE_FFD2: UUID = UUID.fromString("0000ffd2-3c17-d293-8e48-14fe2e4da212")
    val UUID_REMOTE_FFD3: UUID = UUID.fromString("0000ffd3-3c17-d293-8e48-14fe2e4da212")
    val UUID_REMOTE_FFD4: UUID = UUID.fromString("0000ffd4-3c17-d293-8e48-14fe2e4da212")
    val UUID_REMOTE_FFD5: UUID = UUID.fromString("0000ffd5-3c17-d293-8e48-14fe2e4da212")
    val UUID_REMOTE_FFD8: UUID = UUID.fromString("0000ffd8-3c17-d293-8e48-14fe2e4da212")
    val UUID_REMOTE_FFF1: UUID = UUID.fromString("0000fff1-3c17-d293-8e48-14fe2e4da212")
    val UUID_REMOTE_FFF2: UUID = UUID.fromString("0000fff2-3c17-d293-8e48-14fe2e4da212")
    val UUID_REMOTE_FFE0: UUID = UUID.fromString("0000ffe0-3c17-d293-8e48-14fe2e4da212")

    val UUID_CCCD: UUID = shortUuid(0x2902)

    fun shortUuid(shortId: Int): UUID {
        val hex = shortId.toString(16).padStart(4, '0')
        return UUID.fromString("0000$hex-0000-1000-8000-00805f9b34fb")
    }

    // Message Codes (from Insta360 protocol specification)
    const val CMD_TAKE_PICTURE = 0x03
    const val CMD_START_CAPTURE = 0x04
    const val CMD_STOP_CAPTURE = 0x05
    const val CMD_GET_OPTIONS = 0x08
    const val CMD_GET_CAPTURE_STATUS = 0x0F
    const val CMD_CHECK_AUTHORIZATION = 0x27
    const val CMD_REQUEST_AUTHORIZATION = 0x56

    // Response codes
    const val RESP_AUTH_RESULT = 0x008A
    const val RESP_CHECK_AUTH = 0x008B
    const val RESP_OK = 0x00C8
    const val RESP_BAD_REQUEST = 0x0190
    const val RESP_ERROR = 0x01F4
    const val RESP_NOT_IMPL = 0x01F5

    // Unsolicited camera notifications (0x2000+ range)
    const val NOTIF_BATTERY_UPDATE = 0x2003
    const val NOTIF_BATTERY_LOW = 0x2004
    const val NOTIF_SHUTDOWN = 0x2005
    const val NOTIF_STORAGE_UPDATE = 0x2006
    const val NOTIF_KEY_PRESSED = 0x2008
    const val NOTIF_CAPTURE_STOPPED = 0x2009
    const val NOTIF_CAPTURE_STATUS = 0x2010
    const val NOTIF_AUTH_RESULT = 0x2011

    // Architecture A: 9-byte GPS Remote Commands (sent via CE82 Notify)
    val REMOTE_CMD_SHUTTER = byteArrayOf(
        0xFC.toByte(), 0xEF.toByte(), 0xFE.toByte(), 0x86.toByte(),
        0x00, 0x03, 0x01, 0x02, 0x00
    )
    val REMOTE_CMD_MODE = byteArrayOf(
        0xFC.toByte(), 0xEF.toByte(), 0xFE.toByte(), 0x86.toByte(),
        0x00, 0x03, 0x01, 0x01, 0x00
    )
    val REMOTE_CMD_SCREEN = byteArrayOf(
        0xFC.toByte(), 0xEF.toByte(), 0xFE.toByte(), 0x86.toByte(),
        0x00, 0x03, 0x01, 0x00, 0x00
    )
    val REMOTE_CMD_POWER_OFF = byteArrayOf(
        0xFC.toByte(), 0xEF.toByte(), 0xFE.toByte(), 0x86.toByte(),
        0x00, 0x03, 0x01, 0x00, 0x03
    )

    private val SYNC_MAGIC = "syNceNdinS".toByteArray(Charsets.US_ASCII)

    enum class WireFormat(val label: String) {
        HEADER16("Header16"),
        NETWORK_X5("Net/X5"),
        GO2_FF("Go2/FF")
    }

    enum class CaptureKind {
        IDLE,
        VIDEO_RECORDING,
        SELF_TIMER,
        PHOTO_ACTIVE
    }

    data class DecodedMessage(
        val format: WireFormat,
        val code: Int,
        val seq: Int,
        val payload: ByteArray,
        val isSyncPacket: Boolean = false,
        val isKeepAlive: Boolean = false
    ) {
        fun codeName(): String = when (code) {
            CMD_TAKE_PICTURE -> "TAKE_PICTURE"
            CMD_START_CAPTURE -> "START_CAPTURE"
            CMD_STOP_CAPTURE -> "STOP_CAPTURE"
            CMD_GET_CAPTURE_STATUS -> "GET_CAPTURE_STATUS"
            CMD_CHECK_AUTHORIZATION -> "CHECK_AUTH"
            CMD_REQUEST_AUTHORIZATION -> "REQUEST_AUTH"
            RESP_AUTH_RESULT -> "AUTH_RESULT_0x8A"
            RESP_CHECK_AUTH -> "CHECK_AUTH_RESP"
            RESP_OK -> "200_OK"
            RESP_BAD_REQUEST -> "400_BAD_REQ"
            RESP_ERROR -> "500_ERR"
            RESP_NOT_IMPL -> "501_NOT_IMPL"
            NOTIF_BATTERY_UPDATE -> "NOTIF_BATTERY"
            NOTIF_BATTERY_LOW -> "NOTIF_BATTERY_LOW"
            NOTIF_SHUTDOWN -> "NOTIF_SHUTDOWN"
            NOTIF_STORAGE_UPDATE -> "NOTIF_STORAGE"
            NOTIF_KEY_PRESSED -> "NOTIF_KEY_PRESSED"
            NOTIF_CAPTURE_STOPPED -> "NOTIF_CAPTURE_STOPPED"
            NOTIF_CAPTURE_STATUS -> "NOTIF_CAPTURE_STATUS"
            NOTIF_AUTH_RESULT -> "NOTIF_AUTH_RESULT"
            else -> "0x${code.toString(16).uppercase().padStart(4, '0')}"
        }
    }

    data class CaptureStatusInfo(
        val rawState: Int,
        val elapsedSec: Int,
        val kind: CaptureKind
    )

    fun encodeCommand(
        format: WireFormat,
        cmdCode: Int,
        seq: Int,
        payload: ByteArray = ByteArray(0)
    ): ByteArray = when (format) {
        WireFormat.HEADER16 -> encodeHeader16(cmdCode, seq, payload)
        WireFormat.NETWORK_X5 -> encodeNetworkMessage(cmdCode, seq, payload)
        WireFormat.GO2_FF -> encodeGo2Message(cmdCode, seq, payload)
    }

    /**
     * Header16 (16-byte header + optional payload)
     * [len_lo][len_hi][00][00][04][00][00][cmd_lo][cmd_hi][02][seq][00][00][80][00][00]
     */
    fun encodeHeader16(cmdCode: Int, seq: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        val out = ByteArray(16 + payload.size)
        val payloadLen = payload.size
        out[0] = (payloadLen and 0xFF).toByte()
        out[1] = ((payloadLen shr 8) and 0xFF).toByte()
        out[4] = 0x04
        out[7] = (cmdCode and 0xFF).toByte()
        out[8] = ((cmdCode shr 8) and 0xFF).toByte()
        out[9] = 0x02
        out[10] = (seq and 0xFF).toByte()
        out[13] = 0x80.toByte()
        if (payload.isNotEmpty()) {
            System.arraycopy(payload, 0, out, 16, payload.size)
        }
        return out
    }

    /**
     * Network/X5 length-prefixed framing:
     * [totalLen:u32 LE] [04 00 00] [cmd:u16 LE] [02] [seq:u24 LE] [80] [00 00] [payload]
     */
    fun encodeNetworkMessage(cmdCode: Int, seq: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        val bodyLen = 12 + payload.size
        val totalLen = 4 + bodyLen
        val out = ByteArray(totalLen)
        putUint32Le(out, 0, totalLen)
        out[4] = 0x04
        out[5] = 0x00
        out[6] = 0x00
        out[7] = (cmdCode and 0xFF).toByte()
        out[8] = ((cmdCode shr 8) and 0xFF).toByte()
        out[9] = 0x02
        out[10] = (seq and 0xFF).toByte()
        out[11] = ((seq shr 8) and 0xFF).toByte()
        out[12] = ((seq shr 16) and 0xFF).toByte()
        out[13] = 0x80.toByte()
        out[14] = 0x00
        out[15] = 0x00
        if (payload.isNotEmpty()) {
            System.arraycopy(payload, 0, out, 16, payload.size)
        }
        return out
    }

    fun encodeNetworkSync(): ByteArray {
        val totalLen = 4 + 3 + SYNC_MAGIC.size // 17 bytes
        val out = ByteArray(totalLen)
        putUint32Le(out, 0, totalLen)
        out[4] = 0x06
        out[5] = 0x00
        out[6] = 0x00
        System.arraycopy(SYNC_MAGIC, 0, out, 7, SYNC_MAGIC.size)
        return out
    }

    fun encodeNetworkKeepAlive(): ByteArray {
        val out = ByteArray(7)
        putUint32Le(out, 0, 7)
        out[4] = 0x05
        out[5] = 0x00
        out[6] = 0x00
        return out
    }

    /**
     * Go2BlePacket envelope:
     * [FF][07][40][innerSize_lo][innerSize_hi] [16-byte Go2 inner header + payload] [crc16_lo][crc16_hi]
     */
    fun encodeGo2Message(cmdCode: Int, seq: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        val innerSize = 16 + payload.size
        val totalSize = 5 + innerSize + 2
        val out = ByteArray(totalSize)
        out[0] = 0xFF.toByte()
        out[1] = 0x07
        out[2] = 0x40
        out[3] = (innerSize and 0xFF).toByte()
        out[4] = ((innerSize shr 8) and 0xFF).toByte()

        // Inner 16-byte Go2 header (offset 5..20)
        putUint32Le(out, 5, innerSize)
        out[9] = 0x04
        out[12] = (cmdCode and 0xFF).toByte()
        out[13] = ((cmdCode shr 8) and 0xFF).toByte()
        out[14] = 0x02
        out[15] = (seq and 0xFF).toByte()
        out[18] = 0x80.toByte()

        if (payload.isNotEmpty()) {
            System.arraycopy(payload, 0, out, 21, payload.size)
        }

        val crc = crc16Modbus(out, totalSize - 2)
        out[totalSize - 2] = (crc and 0xFF).toByte()
        out[totalSize - 1] = ((crc shr 8) and 0xFF).toByte()
        return out
    }

    fun encodeGo2SyncReply(): ByteArray {
        val out = ByteArray(5 + 7 + 2)
        out[0] = 0xFF.toByte()
        out[1] = 0x07
        out[2] = 0x41
        out[3] = 0x07
        out[4] = 0x00
        // 7 zero bytes at indices 5..11
        val crc = crc16Modbus(out, out.size - 2)
        out[out.size - 2] = (crc and 0xFF).toByte()
        out[out.size - 1] = ((crc shr 8) and 0xFF).toByte()
        return out
    }

    fun crc16Modbus(data: ByteArray, length: Int = data.size): Int {
        var crc = 0xFFFF
        for (i in 0 until length) {
            crc = crc xor (data[i].toInt() and 0xFF)
            repeat(8) {
                crc = if ((crc and 1) != 0) {
                    (crc ushr 1) xor 0xA001
                } else {
                    crc ushr 1
                }
            }
        }
        return crc and 0xFFFF
    }

    /**
     * Minimal Protobuf for CheckAuthorization (0x27):
     * field 1 (string): authorization_id
     * field 3 (varint): initiator_type = 2 (APP)
     */
    fun buildCheckAuthorizationPayload(authId: String): ByteArray {
        val idBytes = authId.toByteArray(Charsets.UTF_8)
        val baos = ByteArrayOutputStream()
        baos.write(0x0A) // field 1, wire type 2 (length-delimited)
        writeVarint(baos, idBytes.size.toLong())
        baos.write(idBytes)
        baos.write(0x18) // field 3, wire type 0 (varint)
        writeVarint(baos, 2L) // INITIATOR_TYPE_APP
        return baos.toByteArray()
    }

    /**
     * Minimal Protobuf for RequestAuthorization (0x56):
     * field 1 (varint): operation_type = 1 (PAIR)
     */
    fun buildRequestAuthorizationPayload(operationType: Int = 1): ByteArray {
        val baos = ByteArrayOutputStream()
        baos.write(0x08) // field 1, wire type 0
        writeVarint(baos, operationType.toLong())
        return baos.toByteArray()
    }

    private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        while (true) {
            if ((v and 0x7FL.inv()) == 0L) {
                out.write(v.toInt())
                return
            }
            out.write(((v and 0x7FL) or 0x80L).toInt())
            v = v ushr 7
        }
    }

    /**
     * Parses flat protobuf varint fields (ignores strings/bytes/fixed safely).
     */
    fun parseProtoVarints(pb: ByteArray): Map<Int, Long> {
        val result = linkedMapOf<Int, Long>()
        var i = 0
        while (i < pb.size) {
            val tagPair = readVarint(pb, i) ?: break
            val tag = tagPair.first
            i = tagPair.second
            val fieldNum = (tag ushr 3).toInt()
            val wireType = (tag and 0x07L).toInt()
            if (fieldNum <= 0) break

            when (wireType) {
                0 -> {
                    val vPair = readVarint(pb, i) ?: break
                    result[fieldNum] = vPair.first
                    i = vPair.second
                }
                1 -> {
                    if (i + 8 > pb.size) break
                    i += 8
                }
                2 -> {
                    val lenPair = readVarint(pb, i) ?: break
                    val len = lenPair.first.toInt()
                    i = lenPair.second
                    if (len < 0 || i + len > pb.size) break
                    i += len
                }
                5 -> {
                    if (i + 4 > pb.size) break
                    i += 4
                }
                else -> break
            }
        }
        return result
    }

    private fun readVarint(data: ByteArray, start: Int): Pair<Long, Int>? {
        var value = 0L
        var shift = 0
        var i = start
        while (i < data.size && shift < 64) {
            val b = data[i].toInt() and 0xFF
            i++
            value = value or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) {
                return Pair(value, i)
            }
            shift += 7
        }
        return null
    }

    /**
     * Decodes CaptureStatus protobuf (used in 0x2010 notifications and 0x0F responses).
     * In proto3, default zero fields (state = 0 IDLE, elapsed = 0) serialize to an EMPTY byte array!
     * Field 1 (varint) = state:
     *   0 = NOT_CAPTURE (Idle)
     *   1 = NORMAL_CAPTURE (Video)
     *   2 = TIMELAPSE_CAPTURE (Video)
     *   3 = INTERVAL_SHOOTING (Photo)
     *   4 = SINGLE_SHOOTING (Photo)
     *   5 = HDR_SHOOTING (Photo)
     *   6 = SELF_TIMER_SHOOTING (Photo)
     *   7 = BULLET_TIME (Video)
     *   9 = HDR_CAPTURE (Video)
     *   10 = BURST_SHOOTING (Photo)
     *   11..13, 16 = Timelapse / Interval Video / Timeshift / Starlapse
     *   14, 15, 17, 18, 19 = Night / Low-Light Burst / PureShot / High-MP Photo
     * Field 2 (varint) = elapsed capture_time (seconds)
     */
    fun parseCaptureStatus(payload: ByteArray): CaptureStatusInfo {
        if (payload.isEmpty()) {
            return CaptureStatusInfo(rawState = 0, elapsedSec = 0, kind = CaptureKind.IDLE)
        }
        val fields = parseProtoVarints(payload)
        val rawState = (fields[1] ?: 0L).toInt()
        val elapsedSec = (fields[2] ?: 0L).toInt()
        val kind = when (rawState) {
            0 -> CaptureKind.IDLE
            6 -> CaptureKind.SELF_TIMER
            3, 4, 5, 10, 14, 15, 17, 18, 19 -> CaptureKind.PHOTO_ACTIVE
            else -> CaptureKind.VIDEO_RECORDING
        }
        return CaptureStatusInfo(rawState = rawState, elapsedSec = elapsedSec, kind = kind)
    }

    fun isInsta360DeviceName(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        val upper = name.uppercase()
        return upper.contains("ACE PRO") ||
            upper.contains("ACE ") ||
            upper.contains("INSTA360") ||
            upper.startsWith("X3 ") ||
            upper.startsWith("X4 ") ||
            upper.startsWith("X5 ") ||
            upper.startsWith("ONE ") ||
            upper.startsWith("GO 3") ||
            upper.startsWith("GO3")
    }

    fun toHex(bytes: ByteArray, maxBytes: Int = 64): String {
        if (bytes.isEmpty()) return "(empty)"
        val limit = minOf(bytes.size, maxBytes)
        val sb = StringBuilder(limit * 3 + 8)
        for (i in 0 until limit) {
            if (i > 0) sb.append(' ')
            sb.append(String.format("%02X", bytes[i].toInt() and 0xFF))
        }
        if (bytes.size > maxBytes) {
            sb.append(" ...(+${bytes.size - maxBytes}B)")
        }
        return sb.toString()
    }

    private fun putUint32Le(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value shr 8) and 0xFF).toByte()
        buf[offset + 2] = ((value shr 16) and 0xFF).toByte()
        buf[offset + 3] = ((value shr 24) and 0xFF).toByte()
    }

    fun getUint16Le(buf: ByteArray, offset: Int): Int {
        return (buf[offset].toInt() and 0xFF) or ((buf[offset + 1].toInt() and 0xFF) shl 8)
    }

    fun getUint32Le(buf: ByteArray, offset: Int): Int {
        return (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8) or
            ((buf[offset + 2].toInt() and 0xFF) shl 16) or
            ((buf[offset + 3].toInt() and 0xFF) shl 24)
    }

    /**
     * Stateful streaming frame reassembler for BE82 incoming BLE chunks.
     * Automatically detects Go2BlePacket (0xFF 0x07 ...), Network/X5 (length-prefixed),
     * and Header16 (byte[4] == 0x04) messages even across 20-byte ATT notification splits.
     */
    class FrameAssembler {
        private var buffer = ByteArray(0)

        fun reset() {
            buffer = ByteArray(0)
        }

        fun feed(chunk: ByteArray, preferredFormat: WireFormat): List<DecodedMessage> {
            if (chunk.isEmpty()) return emptyList()
            val merged = ByteArray(buffer.size + chunk.size)
            System.arraycopy(buffer, 0, merged, 0, buffer.size)
            System.arraycopy(chunk, 0, merged, buffer.size, chunk.size)
            buffer = merged

            val out = mutableListOf<DecodedMessage>()
            var guard = 0
            while (buffer.isNotEmpty() && guard < 16) {
                guard++
                val parsed = tryExtractOne(preferredFormat) ?: break
                out.add(parsed)
            }
            // Prevent unbounded memory growth on unknown garbage streams
            if (buffer.size > 4096) {
                buffer = ByteArray(0)
            }
            return out
        }

        private fun tryExtractOne(preferredFormat: WireFormat): DecodedMessage? {
            // 1. Detect Go2BlePacket envelope (starts with FF 07 40 or FF 07 41)
            if (buffer.size >= 5 &&
                (buffer[0].toInt() and 0xFF) == 0xFF &&
                buffer[1] == 0x07.toByte() &&
                (buffer[2] == 0x40.toByte() || buffer[2] == 0x41.toByte())
            ) {
                val innerSize = getUint16Le(buffer, 3)
                val fullLen = 5 + innerSize + 2
                if (innerSize > 2048) {
                    buffer = ByteArray(0)
                    return null
                }
                if (buffer.size < fullLen) return null
                val frame = consume(fullLen)
                if (frame[2] == 0x41.toByte()) {
                    val syncPayload = frame.copyOfRange(5, 5 + innerSize)
                    return DecodedMessage(
                        format = WireFormat.GO2_FF,
                        code = 0,
                        seq = 0,
                        payload = syncPayload,
                        isSyncPacket = true
                    )
                }
                if (innerSize >= 16) {
                    val cmdCode = getUint16Le(frame, 5 + 7)
                    val seq = frame[5 + 10].toInt() and 0xFF
                    val payload = frame.copyOfRange(5 + 16, 5 + innerSize)
                    return DecodedMessage(
                        format = WireFormat.GO2_FF,
                        code = cmdCode,
                        seq = seq,
                        payload = payload
                    )
                }
                return null
            }

            // 2. Detect Network/X5 framing (4-byte total length + 04/05/06 00 00)
            if (preferredFormat == WireFormat.NETWORK_X5 ||
                (buffer.size >= 7 &&
                    (buffer[4] == 0x06.toByte() || buffer[4] == 0x05.toByte()) &&
                    buffer[5] == 0x00.toByte() &&
                    buffer[6] == 0x00.toByte())
            ) {
                if (buffer.size < 7) return null
                val totalLen = getUint32Le(buffer, 0)
                if (totalLen in 7..4096 &&
                    buffer[5] == 0x00.toByte() &&
                    buffer[6] == 0x00.toByte() &&
                    (buffer[4] == 0x04.toByte() || buffer[4] == 0x05.toByte() || buffer[4] == 0x06.toByte())
                ) {
                    if (buffer.size < totalLen) return null
                    val frame = consume(totalLen)
                    return when (frame[4].toInt() and 0xFF) {
                        0x06 -> DecodedMessage(
                            format = WireFormat.NETWORK_X5,
                            code = 0,
                            seq = 0,
                            payload = frame.copyOfRange(7, totalLen),
                            isSyncPacket = true
                        )
                        0x05 -> DecodedMessage(
                            format = WireFormat.NETWORK_X5,
                            code = 0,
                            seq = 0,
                            payload = ByteArray(0),
                            isKeepAlive = true
                        )
                        0x04 -> {
                            if (totalLen < 16) return null
                            val cmdCode = getUint16Le(frame, 7)
                            val seq = frame[10].toInt() and 0xFF
                            val payload = frame.copyOfRange(16, totalLen)
                            DecodedMessage(
                                format = WireFormat.NETWORK_X5,
                                code = cmdCode,
                                seq = seq,
                                payload = payload
                            )
                        }
                        else -> null
                    }
                }
            }

            // 3. Detect Header16 format (byte[4] == 0x04)
            if (buffer.size >= 16 && buffer[4] == 0x04.toByte()) {
                val payloadLen = getUint16Le(buffer, 0)
                // Some firmwares put totalSize (= 16 + payloadLen) in bytes 0..3 instead of payloadLen
                val expectedLen = if (payloadLen in 0..2048) {
                    val candidateTotal = 16 + payloadLen
                    if (buffer.size >= candidateTotal) {
                        candidateTotal
                    } else if (payloadLen >= 16 && buffer.size == payloadLen) {
                        payloadLen
                    } else {
                        return null
                    }
                } else {
                    buffer = ByteArray(0)
                    return null
                }

                val frame = consume(expectedLen)
                val cmdCode = getUint16Le(frame, 7)
                val seq = frame[10].toInt() and 0xFF
                val payload = if (expectedLen > 16) frame.copyOfRange(16, expectedLen) else ByteArray(0)
                return DecodedMessage(
                    format = WireFormat.HEADER16,
                    code = cmdCode,
                    seq = seq,
                    payload = payload
                )
            }

            return null
        }

        private fun consume(count: Int): ByteArray {
            val frame = buffer.copyOfRange(0, count)
            buffer = if (count < buffer.size) {
                buffer.copyOfRange(count, buffer.size)
            } else {
                ByteArray(0)
            }
            return frame
        }
    }
}
