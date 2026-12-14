package com.aceflash.app.flash

enum class AppLanguage(val tag: String) {
    ENGLISH("en"),
    INDONESIAN("id");

    companion object {
        fun fromTag(tag: String?): AppLanguage =
            entries.firstOrNull { it.tag.equals(tag, ignoreCase = true) || (it == INDONESIAN && tag.equals("in", ignoreCase = true)) }
                ?: ENGLISH
    }
}

/**
 * Supported photography flash profiles for AceFlash v1.3+.
 */
enum class FlashType(
    val id: String,
    val title: String,
    val titleId: String,
    val shortDesc: String
) {
    SNAP_BLIP(
        id = "snap_blip",
        title = "Quick Snap",
        titleId = "Kilat Cepat",
        shortDesc = "Crisp single flash blip tuned for Ace Pro 2."
    ),
    TTL_DOUBLE(
        id = "ttl_double",
        title = "Double TTL",
        titleId = "Double TTL",
        shortDesc = "Short metering pre-flash followed by full main flash."
    ),
    RED_EYE(
        id = "red_eye",
        title = "Anti Red-Eye",
        titleId = "Anti Red-Eye",
        shortDesc = "3x gentle pre-blips before the main exposure flash."
    ),
    STROBE_MULTI(
        id = "strobe_multi",
        title = "Strobe FX",
        titleId = "Strobe FX",
        shortDesc = "Rapid multi-burst pulses for long exposure and motion trails."
    ),
    SOFT_FADE(
        id = "soft_fade",
        title = "Soft Fade",
        titleId = "Redup Halus",
        shortDesc = "Full peak flash with smooth decay for portrait comfort."
    ),
    NIGHT_HDR(
        id = "night_hdr",
        title = "Night & HDR",
        titleId = "Malam & HDR",
        shortDesc = "Longer steady light tailored for Night Shot and HDR."
    );

    fun localizedTitle(isIndonesian: Boolean): String = if (isIndonesian) titleId else title

    companion object {
        fun fromId(id: String?): FlashType = entries.firstOrNull { it.id == id } ?: SNAP_BLIP
    }
}

enum class SyncOrder(val id: String, val label: String, val labelId: String) {
    SHUTTER_FIRST("shutter_first", "Shutter First", "Shutter Dulu"),
    FLASH_FIRST("flash_first", "Flash First", "Flash Dulu");

    fun localizedLabel(isIndonesian: Boolean): String = if (isIndonesian) labelId else label

    companion object {
        fun fromId(id: String?): SyncOrder = entries.firstOrNull { it.id == id } ?: SHUTTER_FIRST
    }
}

enum class CameraOperatingMode(
    val id: String,
    val label: String,
    val labelId: String,
    val hint: String,
    val hintId: String
) {
    PHOTO_BLIP(
        id = "photo_blip",
        label = "Photo",
        labelId = "Foto",
        hint = "Ready for Ace Pro 2 physical shutter (crisp flash blip)",
        hintId = "Siap ikut tombol fisik Ace Pro 2 (kilat tajam lalu mati)"
    ),
    VIDEO_FILL(
        id = "video_fill",
        label = "Video",
        labelId = "Video",
        hint = "Steady fill-light while recording, auto-off on stop",
        hintId = "Menyala stabil saat rekam video, mati saat berhenti"
    ),
    AUTO(
        id = "auto",
        label = "Auto",
        labelId = "Otomatis",
        hint = "Automatically switches between Photo flash and Video fill",
        hintId = "Otomatis bedakan kilat Foto vs lampu Video dari kamera"
    );

    fun localizedLabel(isIndonesian: Boolean): String = if (isIndonesian) labelId else label
    fun localizedHint(isIndonesian: Boolean): String = if (isIndonesian) hintId else hint

    companion object {
        fun fromId(id: String?): CameraOperatingMode = entries.firstOrNull { it.id == id } ?: PHOTO_BLIP
    }
}

enum class ScreenBounceMode(val id: String, val label: String, val labelId: String) {
    OFF("off", "Off", "Mati"),
    WHITE("white", "White", "Putih"),
    WARM("warm", "Warm", "Hangat");

    fun localizedLabel(isIndonesian: Boolean): String = if (isIndonesian) labelId else label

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
