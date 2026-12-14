package com.aceflash.app.flash

/**
 * Supported photography flash profiles for AceFlash v1.3+.
 */
enum class FlashType(
    val id: String,
    val title: String,
    val shortDesc: String
) {
    SNAP_BLIP(
        id = "snap_blip",
        title = "Kilat Cepat",
        shortDesc = "1x kilat tajam ala flash kamera asli, pas untuk Ace Pro 2."
    ),
    TTL_DOUBLE(
        id = "ttl_double",
        title = "Double TTL",
        shortDesc = "Pre-flash singkat untuk metering, lalu kilat utama 100%."
    ),
    RED_EYE(
        id = "red_eye",
        title = "Anti Red-Eye",
        shortDesc = "3x pre-blip lembut anti mata merah sebelum kilat utama."
    ),
    STROBE_MULTI(
        id = "strobe_multi",
        title = "Strobe FX",
        shortDesc = "Kilat beruntun cepat untuk foto Long Exposure dan motion trail."
    ),
    SOFT_FADE(
        id = "soft_fade",
        title = "Redup Halus",
        shortDesc = "Kilat penuh lalu meredup lembut agar subjek portrait tidak silau."
    ),
    NIGHT_HDR(
        id = "night_hdr",
        title = "Malam & HDR",
        shortDesc = "Cahaya stabil lebih lama khusus mode Night Shot dan HDR."
    );

    companion object {
        fun fromId(id: String?): FlashType = entries.firstOrNull { it.id == id } ?: SNAP_BLIP
    }
}

enum class SyncOrder(val id: String, val label: String) {
    SHUTTER_FIRST("shutter_first", "Shutter Dulu"),
    FLASH_FIRST("flash_first", "Flash Dulu");

    companion object {
        fun fromId(id: String?): SyncOrder = entries.firstOrNull { it.id == id } ?: SHUTTER_FIRST
    }
}

enum class CameraOperatingMode(val id: String, val label: String, val hint: String) {
    PHOTO_BLIP(
        id = "photo_blip",
        label = "Foto",
        hint = "Siap ikut tombol fisik Ace Pro 2 (kilat tajam lalu mati)"
    ),
    VIDEO_FILL(
        id = "video_fill",
        label = "Video",
        hint = "Menyala stabil saat rekam video, mati saat berhenti"
    ),
    AUTO(
        id = "auto",
        label = "Otomatis",
        hint = "Otomatis bedakan kilat Foto vs lampu Video dari kamera"
    );

    companion object {
        fun fromId(id: String?): CameraOperatingMode = entries.firstOrNull { it.id == id } ?: PHOTO_BLIP
    }
}

enum class ScreenBounceMode(val id: String, val label: String) {
    OFF("off", "Mati"),
    WHITE("white", "Putih"),
    WARM("warm", "Hangat");

    companion object {
        fun fromId(id: String?): ScreenBounceMode = entries.firstOrNull { it.id == id } ?: OFF
    }
}

/**
 * Complete timing & power profile passed into FlashController.
 */
data class FlashFireConfig(
    val type: FlashType = FlashType.SNAP_BLIP,
    val syncOrder: SyncOrder = SyncOrder.SHUTTER_FIRST,
    val syncOffsetMs: Long = 50L,
    val blipDurationMs: Long = 240L,
    val strengthPercent: Int = 100,
    val strobeCount: Int = 5,
    val strobeGapMs: Long = 80L,
    val screenBounce: ScreenBounceMode = ScreenBounceMode.OFF
) {
    fun describeTimeline(): String {
        val off = syncOffsetMs.coerceIn(0L, 600L)
        val dur = blipDurationMs.coerceIn(30L, 1500L)
        return when (type) {
            FlashType.SNAP_BLIP -> if (syncOrder == SyncOrder.SHUTTER_FIRST) {
                "Timeline: [BLE Shutter] -> +${off}ms -> [BLIP ${dur}ms @ ${strengthPercent}%] -> OFF"
            } else {
                "Timeline: [LED ON ${off}ms] -> [BLE Shutter] -> [Tahan ${dur}ms @ ${strengthPercent}%] -> OFF"
            }
            FlashType.TTL_DOUBLE -> if (syncOrder == SyncOrder.SHUTTER_FIRST) {
                "Timeline: [Pre-Blip 45ms] -> 90ms -> [BLE Shutter] -> +${off}ms -> [MAIN ${dur}ms @ ${strengthPercent}%]"
            } else {
                "Timeline: [Pre-Blip 45ms] -> 90ms -> [LED ON ${off}ms] -> [BLE Shutter] -> [MAIN ${dur}ms @ ${strengthPercent}%]"
            }
            FlashType.RED_EYE -> if (syncOrder == SyncOrder.SHUTTER_FIRST) {
                "Timeline: [3x Micro-Blip] -> [BLE Shutter] -> +${off}ms -> [MAIN ${dur}ms @ ${strengthPercent}%]"
            } else {
                "Timeline: [3x Micro-Blip] -> [LED ON ${off}ms] -> [BLE Shutter] -> [MAIN ${dur}ms @ ${strengthPercent}%]"
            }
            FlashType.STROBE_MULTI -> if (syncOrder == SyncOrder.SHUTTER_FIRST) {
                "Timeline: [BLE Shutter] -> +${off}ms -> [${strobeCount}x Strobe ${dur}ms/${strobeGapMs}ms]"
            } else {
                "Timeline: [LED ON ${off}ms] -> [BLE Shutter] -> [${strobeCount}x Strobe ${dur}ms/${strobeGapMs}ms]"
            }
            FlashType.SOFT_FADE -> if (syncOrder == SyncOrder.SHUTTER_FIRST) {
                "Timeline: [BLE Shutter] -> +${off}ms -> [PEAK ${dur}ms] -> [Fade-Out 160ms] -> OFF"
            } else {
                "Timeline: [LED ON ${off}ms] -> [BLE Shutter] -> [PEAK ${dur}ms] -> [Fade-Out 160ms] -> OFF"
            }
            FlashType.NIGHT_HDR -> if (syncOrder == SyncOrder.SHUTTER_FIRST) {
                "Timeline: [BLE Shutter] -> +${off}ms -> [Hold ${dur.coerceAtLeast(450L)}ms @ ${strengthPercent}%]"
            } else {
                "Timeline: [LED ON ${off}ms] -> [BLE Shutter] -> [Hold ${dur.coerceAtLeast(450L)}ms @ ${strengthPercent}%]"
            }
        }
    }
}
