package com.aceflash.app.flash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashModelsTest {

    @Test
    fun testAllSixFlashTypesResolveById() {
        for (type in FlashType.entries) {
            assertEquals(type, FlashType.fromId(type.id))
        }
        assertEquals(FlashType.SNAP_BLIP, FlashType.fromId("unknown"))
    }

    @Test
    fun testSnapBlipTimelineDescribesShutterFirstAndFlashFirst() {
        val shutterFirst = FlashFireConfig(
            type = FlashType.SNAP_BLIP,
            syncOrder = SyncOrder.SHUTTER_FIRST,
            syncOffsetMs = 50L,
            blipDurationMs = 120L,
            strengthPercent = 100
        )
        assertTrue(shutterFirst.describeTimeline().contains("[BLE Shutter] -> +50ms -> [BLIP 120ms @ 100%]"))

        val flashFirst = shutterFirst.copy(syncOrder = SyncOrder.FLASH_FIRST, syncOffsetMs = 140L)
        assertTrue(flashFirst.describeTimeline().contains("[LED ON 140ms] -> [BLE Shutter]"))
    }

    @Test
    fun testStrobeAndTtlTimelines() {
        val ttl = FlashFireConfig(type = FlashType.TTL_DOUBLE, blipDurationMs = 130L)
        assertTrue(ttl.describeTimeline().contains("Pre-Blip 45ms"))

        val strobe = FlashFireConfig(type = FlashType.STROBE_MULTI, strobeCount = 6, blipDurationMs = 45L, strobeGapMs = 70L)
        assertTrue(strobe.describeTimeline().contains("6x Strobe 45ms/70ms"))

        val nightShutter = FlashFireConfig(
            type = FlashType.NIGHT_HDR,
            syncOrder = SyncOrder.SHUTTER_FIRST,
            syncOffsetMs = 90L,
            blipDurationMs = 600L
        )
        assertTrue(nightShutter.describeTimeline().contains("[BLE Shutter] -> +90ms"))

        val softFlashFirst = FlashFireConfig(
            type = FlashType.SOFT_FADE,
            syncOrder = SyncOrder.FLASH_FIRST,
            syncOffsetMs = 110L,
            blipDurationMs = 300L
        )
        assertTrue(softFlashFirst.describeTimeline().contains("[LED ON 110ms] -> [BLE Shutter]"))
    }
}
