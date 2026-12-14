package com.aceflash.app.service

import com.aceflash.app.ble.Insta360Protocol
import com.aceflash.app.flash.AppLanguage
import com.aceflash.app.flash.CameraOperatingMode
import com.aceflash.app.flash.FlashType
import com.aceflash.app.flash.ScreenBounceMode
import com.aceflash.app.flash.SyncOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashTemplateTest {

    @Test
    fun testDefaultLanguageIsEnglishAndResolvesTags() {
        assertEquals(AppLanguage.ENGLISH, StudioSettings().appLanguage)
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag(null))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en"))
        assertEquals(AppLanguage.INDONESIAN, AppLanguage.fromTag("id"))
        assertEquals(AppLanguage.INDONESIAN, AppLanguage.fromTag("in"))
    }

    @Test
    fun testBuiltInTemplatesAreCompleteInEnglishAndIndonesian() {
        val enList = FlashTemplateCodec.builtInTemplates(isIndonesian = false)
        assertEquals(4, enList.size)
        assertTrue(enList.all { it.isBuiltIn && it.id.startsWith("builtin_") && it.name.isNotBlank() })
        assertTrue(enList.first().name.contains("Night Street"))
        assertTrue(enList.any { it.cameraMode == CameraOperatingMode.VIDEO_FILL })
        assertTrue(enList.any { it.syncOrder == SyncOrder.FLASH_FIRST })

        val idList = FlashTemplateCodec.builtInTemplates(isIndonesian = true)
        assertEquals(4, idList.size)
        assertTrue(idList.first().name.contains("Street Malam"))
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
        val tpl = FlashTemplate.fromSettings("  Night Cafe  ", "Night", custom)
        assertEquals("Night Cafe", tpl.name)
        assertEquals("Night", tpl.conditionTag)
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
        assertTrue(tpl.summarySpec(isIndonesian = false).contains("Flash First +170ms"))
        assertTrue(tpl.summarySpec(isIndonesian = true).contains("Flash Dulu +170ms"))
    }

    @Test
    fun testSummarySpecReflectsPhotoAndVideoModes() {
        val photo = FlashTemplateCodec.builtInTemplates(false).first()
        assertTrue(photo.summarySpec(false).contains("Shutter First +50ms"))
        assertTrue(photo.summarySpec(false).contains("240ms"))

        val video = FlashTemplateCodec.builtInTemplates(false).last()
        assertTrue(video.summarySpec(false).contains("Video"))
        assertTrue(video.summarySpec(false).contains("60%"))
    }
}
