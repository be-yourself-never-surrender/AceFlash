package com.aceflash.app.service

import com.aceflash.app.ble.Insta360Protocol
import com.aceflash.app.flash.CameraOperatingMode
import com.aceflash.app.flash.FlashType
import com.aceflash.app.flash.ScreenBounceMode
import com.aceflash.app.flash.SyncOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashTemplateTest {

    @Test
    fun testBuiltInTemplatesAreCompleteAndValid() {
        val builtIns = FlashTemplateCodec.builtInTemplates()
        assertEquals(4, builtIns.size)
        assertTrue(builtIns.all { it.isBuiltIn && it.id.startsWith("builtin_") && it.name.isNotBlank() })
        assertTrue(builtIns.any { it.cameraMode == CameraOperatingMode.VIDEO_FILL })
        assertTrue(builtIns.any { it.syncOrder == SyncOrder.FLASH_FIRST })
    }

    @Test
    fun testFromSettingsPreservesAllCalibratedFields() {
        val custom = StudioSettings(
            cameraMode = CameraOperatingMode.AUTO,
            flashType = FlashType.TTL_DOUBLE,
            syncOrder = SyncOrder.FLASH_FIRST,
            syncOffsetMs = 170L,
            blipDurationMs = 310L,
            strobeCount = 7,
            strobeGapMs = 90L,
            photoStrengthPercent = 80,
            videoStrengthPercent = 40,
            screenBounceMode = ScreenBounceMode.WARM,
            reactiveKeyFlashEnabled = false,
            volumeTriggerEnabled = false,
            wireFormat = Insta360Protocol.WireFormat.NETWORK_X5
        )
        val tpl = FlashTemplate.fromSettings("  Kafe Malam  ", "Malam", custom)
        assertEquals("Kafe Malam", tpl.name)
        assertEquals("Malam", tpl.conditionTag)
        assertEquals(CameraOperatingMode.AUTO, tpl.cameraMode)
        assertEquals(FlashType.TTL_DOUBLE, tpl.flashType)
        assertEquals(SyncOrder.FLASH_FIRST, tpl.syncOrder)
        assertEquals(170L, tpl.syncOffsetMs)
        assertEquals(310L, tpl.blipDurationMs)
        assertEquals(7, tpl.strobeCount)
        assertEquals(90L, tpl.strobeGapMs)
        assertEquals(80, tpl.photoStrengthPercent)
        assertEquals(40, tpl.videoStrengthPercent)
        assertEquals(ScreenBounceMode.WARM, tpl.screenBounceMode)
        assertEquals(false, tpl.reactiveKeyFlashEnabled)
        assertEquals(false, tpl.volumeTriggerEnabled)
        assertEquals(Insta360Protocol.WireFormat.NETWORK_X5, tpl.wireFormat)
        assertTrue(tpl.summarySpec().contains("Flash Dulu +170ms"))
    }

    @Test
    fun testSummarySpecReflectsPhotoAndVideoModes() {
        val photo = FlashTemplateCodec.builtInTemplates().first()
        assertTrue(photo.summarySpec().contains("Shutter Dulu +50ms"))
        assertTrue(photo.summarySpec().contains("240ms"))

        val video = FlashTemplateCodec.builtInTemplates().last()
        assertTrue(video.summarySpec().contains("Video"))
        assertTrue(video.summarySpec().contains("60%"))
    }
}
