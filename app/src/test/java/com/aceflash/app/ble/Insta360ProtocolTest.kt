package com.aceflash.app.ble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Insta360ProtocolTest {

    @Test
    fun testHeader16TakePhotoEncoding() {
        val pkt = Insta360Protocol.encodeHeader16(Insta360Protocol.CMD_TAKE_PICTURE, seq = 12)
        assertEquals(16, pkt.size)
        assertEquals(0x00, pkt[0].toInt() and 0xFF)
        assertEquals(0x04, pkt[4].toInt() and 0xFF)
        assertEquals(0x03, pkt[7].toInt() and 0xFF)
        assertEquals(0x02, pkt[9].toInt() and 0xFF)
        assertEquals(12, pkt[10].toInt() and 0xFF)
        assertEquals(0x80, pkt[13].toInt() and 0xFF)
    }

    @Test
    fun testNetworkSyncPacketMatchesSpec() {
        val sync = Insta360Protocol.encodeNetworkSync()
        assertEquals(17, sync.size)
        assertEquals(17, Insta360Protocol.getUint32Le(sync, 0))
        assertEquals(0x06, sync[4].toInt() and 0xFF)
        val magic = String(sync.copyOfRange(7, 17), Charsets.US_ASCII)
        assertEquals("syNceNdinS", magic)
    }

    @Test
    fun testGo2PacketAndCrc16Modbus() {
        val pkt = Insta360Protocol.encodeGo2Message(Insta360Protocol.CMD_TAKE_PICTURE, seq = 5)
        assertEquals(5 + 16 + 2, pkt.size)
        assertEquals(0xFF, pkt[0].toInt() and 0xFF)
        assertEquals(0x07, pkt[1].toInt() and 0xFF)
        assertEquals(0x40, pkt[2].toInt() and 0xFF)
        assertEquals(16, Insta360Protocol.getUint16Le(pkt, 3))

        val expectedCrc = Insta360Protocol.crc16Modbus(pkt, pkt.size - 2)
        val actualCrc = Insta360Protocol.getUint16Le(pkt, pkt.size - 2)
        assertEquals(expectedCrc, actualCrc)
    }

    @Test
    fun testFrameAssemblerReassemblesFragmentedNotification() {
        // Build a 0x2010 CURRENT_CAPTURE_STATUS Header16 notification with protobuf field 1 = 1 (recording), field 2 = 14s
        val pb = byteArrayOf(0x08, 0x01, 0x10, 0x0E)
        val fullFrame = Insta360Protocol.encodeHeader16(Insta360Protocol.NOTIF_CAPTURE_STATUS, seq = 0, payload = pb)
        assertEquals(20, fullFrame.size)

        val assembler = Insta360Protocol.FrameAssembler()
        val firstHalf = assembler.feed(fullFrame.copyOfRange(0, 9), Insta360Protocol.WireFormat.HEADER16)
        assertTrue(firstHalf.isEmpty())

        val secondHalf = assembler.feed(fullFrame.copyOfRange(9, 20), Insta360Protocol.WireFormat.HEADER16)
        assertEquals(1, secondHalf.size)
        val decoded = secondHalf[0]
        assertEquals(Insta360Protocol.NOTIF_CAPTURE_STATUS, decoded.code)

        val cap = Insta360Protocol.parseCaptureStatus(decoded.payload)
        assertEquals(1, cap.rawState)
        assertEquals(14, cap.elapsedSec)
        assertEquals(Insta360Protocol.CaptureKind.VIDEO_RECORDING, cap.kind)
    }

    @Test
    fun testCe80RemoteShutterBytes() {
        assertArrayEquals(
            byteArrayOf(0xFC.toByte(), 0xEF.toByte(), 0xFE.toByte(), 0x86.toByte(), 0x00, 0x03, 0x01, 0x02, 0x00),
            Insta360Protocol.REMOTE_CMD_SHUTTER
        )
    }

    @Test
    fun testCheckAuthProtobufPayload() {
        val pb = Insta360Protocol.buildCheckAuthorizationPayload("ACE123")
        // 0A 06 'A''C''E''1''2''3' 18 02
        assertEquals(10, pb.size)
        assertEquals(0x0A, pb[0].toInt() and 0xFF)
        assertEquals(6, pb[1].toInt() and 0xFF)
        val varints = Insta360Protocol.parseProtoVarints(pb)
        assertEquals(2L, varints[3])
    }

    @Test
    fun testNetworkX5MessageRoundTrip() {
        val pb = byteArrayOf(0x08, 0x06, 0x10, 0x02) // SELF_TIMER, 2s
        val pkt = Insta360Protocol.encodeNetworkMessage(Insta360Protocol.NOTIF_CAPTURE_STATUS, seq = 0, payload = pb)
        val assembler = Insta360Protocol.FrameAssembler()
        val decoded = assembler.feed(pkt, Insta360Protocol.WireFormat.NETWORK_X5)
        assertEquals(1, decoded.size)
        assertEquals(Insta360Protocol.WireFormat.NETWORK_X5, decoded[0].format)
        assertEquals(Insta360Protocol.NOTIF_CAPTURE_STATUS, decoded[0].code)
        val cap = Insta360Protocol.parseCaptureStatus(decoded[0].payload)
        assertEquals(Insta360Protocol.CaptureKind.SELF_TIMER, cap.kind)
    }

    @Test
    fun testGo2PacketFragmentedRoundTrip() {
        val pb = byteArrayOf(0x08, 0x04, 0x10, 0x05)
        val pkt = Insta360Protocol.encodeGo2Message(Insta360Protocol.NOTIF_CAPTURE_STATUS, seq = 7, payload = pb)
        val assembler = Insta360Protocol.FrameAssembler()
        assertTrue(assembler.feed(pkt.copyOfRange(0, 11), Insta360Protocol.WireFormat.GO2_FF).isEmpty())
        val decoded = assembler.feed(pkt.copyOfRange(11, pkt.size), Insta360Protocol.WireFormat.GO2_FF)
        assertEquals(1, decoded.size)
        assertEquals(Insta360Protocol.WireFormat.GO2_FF, decoded[0].format)
        assertEquals(Insta360Protocol.NOTIF_CAPTURE_STATUS, decoded[0].code)
        assertEquals(7, decoded[0].seq)
        val cap = Insta360Protocol.parseCaptureStatus(decoded[0].payload)
        assertEquals(Insta360Protocol.CaptureKind.PHOTO_ACTIVE, cap.kind)
    }

    @Test
    fun testEmptyProto3PayloadParsesAsIdle() {
        val cap = Insta360Protocol.parseCaptureStatus(ByteArray(0))
        assertEquals(0, cap.rawState)
        assertEquals(0, cap.elapsedSec)
        assertEquals(Insta360Protocol.CaptureKind.IDLE, cap.kind)
    }
}
