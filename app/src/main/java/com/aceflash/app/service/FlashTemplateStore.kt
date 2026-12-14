package com.aceflash.app.service

import android.content.Context
import com.aceflash.app.ble.Insta360Protocol
import com.aceflash.app.flash.CameraOperatingMode
import com.aceflash.app.flash.FlashType
import com.aceflash.app.flash.ScreenBounceMode
import com.aceflash.app.flash.SyncOrder
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class FlashTemplate(
    val id: String,
    val name: String,
    val conditionTag: String,
    val isBuiltIn: Boolean,
    val cameraMode: CameraOperatingMode,
    val flashType: FlashType,
    val syncOrder: SyncOrder,
    val syncOffsetMs: Long,
    val blipDurationMs: Long,
    val strobeCount: Int,
    val strobeGapMs: Long,
    val photoStrengthPercent: Int,
    val videoStrengthPercent: Int,
    val screenBounceMode: ScreenBounceMode,
    val reactiveKeyFlashEnabled: Boolean,
    val volumeTriggerEnabled: Boolean,
    val wireFormat: Insta360Protocol.WireFormat
) {
    fun summarySpec(isIndonesian: Boolean = false): String {
        val power = if (cameraMode == CameraOperatingMode.VIDEO_FILL) {
            videoStrengthPercent
        } else {
            photoStrengthPercent
        }
        return if (cameraMode == CameraOperatingMode.VIDEO_FILL) {
            if (isIndonesian) {
                "Video · Lampu $power% · Layar ${screenBounceMode.localizedLabel(true)}"
            } else {
                "Video · Light $power% · Screen ${screenBounceMode.localizedLabel(false)}"
            }
        } else {
            val orderShort = syncOrder.localizedLabel(isIndonesian)
            val title = flashType.localizedTitle(isIndonesian)
            "$title · ${blipDurationMs}ms · $power% · $orderShort +${syncOffsetMs}ms"
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("tag", conditionTag)
        put("cam_mode", cameraMode.id)
        put("flash_type", flashType.id)
        put("sync_order", syncOrder.id)
        put("sync_offset", syncOffsetMs)
        put("blip_ms", blipDurationMs)
        put("strobe_cnt", strobeCount)
        put("strobe_gap", strobeGapMs)
        put("photo_str", photoStrengthPercent)
        put("video_str", videoStrengthPercent)
        put("bounce", screenBounceMode.id)
        put("reactive", reactiveKeyFlashEnabled)
        put("vol_trig", volumeTriggerEnabled)
        put("wire_fmt", wireFormat.name)
    }

    companion object {
        fun fromJson(obj: JSONObject): FlashTemplate? {
            val id = obj.optString("id", "").ifBlank { return null }
            val name = obj.optString("name", "").ifBlank { return null }
            val wireName = obj.optString("wire_fmt", Insta360Protocol.WireFormat.HEADER16.name)
            val wireFmt = Insta360Protocol.WireFormat.entries.firstOrNull { it.name == wireName }
                ?: Insta360Protocol.WireFormat.HEADER16
            return FlashTemplate(
                id = id,
                name = name,
                conditionTag = obj.optString("tag", "Kustom").ifBlank { "Kustom" },
                isBuiltIn = false,
                cameraMode = CameraOperatingMode.fromId(obj.optString("cam_mode")),
                flashType = FlashType.fromId(obj.optString("flash_type")),
                syncOrder = SyncOrder.fromId(obj.optString("sync_order")),
                syncOffsetMs = obj.optLong("sync_offset", 50L).coerceIn(0L, 500L),
                blipDurationMs = obj.optLong("blip_ms", 240L).coerceIn(30L, 1200L),
                strobeCount = obj.optInt("strobe_cnt", 5).coerceIn(2, 12),
                strobeGapMs = obj.optLong("strobe_gap", 80L).coerceIn(40L, 400L),
                photoStrengthPercent = obj.optInt("photo_str", 100).coerceIn(10, 100),
                videoStrengthPercent = obj.optInt("video_str", 60).coerceIn(10, 100),
                screenBounceMode = ScreenBounceMode.fromId(obj.optString("bounce")),
                reactiveKeyFlashEnabled = obj.optBoolean("reactive", true),
                volumeTriggerEnabled = obj.optBoolean("vol_trig", true),
                wireFormat = wireFmt
            )
        }

        fun fromSettings(name: String, tag: String, s: StudioSettings): FlashTemplate = FlashTemplate(
            id = "usr_" + UUID.randomUUID().toString().take(8),
            name = name.trim(),
            conditionTag = tag.trim().ifBlank { "Kustom" },
            isBuiltIn = false,
            cameraMode = s.cameraMode,
            flashType = s.flashType,
            syncOrder = s.syncOrder,
            syncOffsetMs = s.syncOffsetMs,
            blipDurationMs = s.blipDurationMs,
            strobeCount = s.strobeCount,
            strobeGapMs = s.strobeGapMs,
            photoStrengthPercent = s.photoStrengthPercent,
            videoStrengthPercent = s.videoStrengthPercent,
            screenBounceMode = s.screenBounceMode,
            reactiveKeyFlashEnabled = s.reactiveKeyFlashEnabled,
            volumeTriggerEnabled = s.volumeTriggerEnabled,
            wireFormat = s.wireFormat
        )
    }
}

/**
 * Persists user-created condition templates as JSON in SharedPreferences,
 * alongside curated built-in photography templates for Insta360 Ace Pro 2.
 */
object FlashTemplateCodec {
    fun encodeList(list: List<FlashTemplate>): String {
        val arr = JSONArray()
        for (t in list) {
            if (!t.isBuiltIn) arr.put(t.toJson())
        }
        return arr.toString()
    }

    fun decodeList(json: String?): List<FlashTemplate> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            val out = mutableListOf<FlashTemplate>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val parsed = FlashTemplate.fromJson(obj)
                if (parsed != null) out.add(parsed)
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun builtInTemplates(isIndonesian: Boolean = false): List<FlashTemplate> = listOf(
        FlashTemplate(
            id = "builtin_street_night",
            name = if (isIndonesian) "Street Malam · Ace Pro 2" else "Night Street · Ace Pro 2",
            conditionTag = if (isIndonesian) "Malam" else "Night",
            isBuiltIn = true,
            cameraMode = CameraOperatingMode.PHOTO_BLIP,
            flashType = FlashType.SNAP_BLIP,
            syncOrder = SyncOrder.SHUTTER_FIRST,
            syncOffsetMs = 50L,
            blipDurationMs = 240L,
            strobeCount = 5,
            strobeGapMs = 80L,
            photoStrengthPercent = 100,
            videoStrengthPercent = 60,
            screenBounceMode = ScreenBounceMode.OFF,
            reactiveKeyFlashEnabled = true,
            volumeTriggerEnabled = true,
            wireFormat = Insta360Protocol.WireFormat.HEADER16
        ),
        FlashTemplate(
            id = "builtin_portrait_indoor",
            name = if (isIndonesian) "Portrait Indoor Lembut" else "Soft Indoor Portrait",
            conditionTag = "Indoor",
            isBuiltIn = true,
            cameraMode = CameraOperatingMode.PHOTO_BLIP,
            flashType = FlashType.SOFT_FADE,
            syncOrder = SyncOrder.SHUTTER_FIRST,
            syncOffsetMs = 50L,
            blipDurationMs = 320L,
            strobeCount = 5,
            strobeGapMs = 80L,
            photoStrengthPercent = 70,
            videoStrengthPercent = 50,
            screenBounceMode = ScreenBounceMode.WARM,
            reactiveKeyFlashEnabled = true,
            volumeTriggerEnabled = true,
            wireFormat = Insta360Protocol.WireFormat.HEADER16
        ),
        FlashTemplate(
            id = "builtin_lowlight_hdr",
            name = if (isIndonesian) "Gelap Total & HDR" else "Low-Light & HDR",
            conditionTag = if (isIndonesian) "Malam" else "Night",
            isBuiltIn = true,
            cameraMode = CameraOperatingMode.PHOTO_BLIP,
            flashType = FlashType.NIGHT_HDR,
            syncOrder = SyncOrder.FLASH_FIRST,
            syncOffsetMs = 160L,
            blipDurationMs = 650L,
            strobeCount = 5,
            strobeGapMs = 80L,
            photoStrengthPercent = 100,
            videoStrengthPercent = 70,
            screenBounceMode = ScreenBounceMode.OFF,
            reactiveKeyFlashEnabled = true,
            volumeTriggerEnabled = true,
            wireFormat = Insta360Protocol.WireFormat.HEADER16
        ),
        FlashTemplate(
            id = "builtin_vlog_video",
            name = "Vlog Video Fill-Light",
            conditionTag = "Video",
            isBuiltIn = true,
            cameraMode = CameraOperatingMode.VIDEO_FILL,
            flashType = FlashType.SNAP_BLIP,
            syncOrder = SyncOrder.SHUTTER_FIRST,
            syncOffsetMs = 50L,
            blipDurationMs = 240L,
            strobeCount = 5,
            strobeGapMs = 80L,
            photoStrengthPercent = 100,
            videoStrengthPercent = 60,
            screenBounceMode = ScreenBounceMode.OFF,
            reactiveKeyFlashEnabled = true,
            volumeTriggerEnabled = true,
            wireFormat = Insta360Protocol.WireFormat.HEADER16
        )
    )
}

class FlashTemplateStore(context: Context) {
    private val prefs = context.getSharedPreferences("aceflash_templates_v1", Context.MODE_PRIVATE)

    fun loadUserTemplates(): List<FlashTemplate> =
        FlashTemplateCodec.decodeList(prefs.getString("user_templates_json", null))

    fun saveUserTemplates(list: List<FlashTemplate>) {
        prefs.edit()
            .putString("user_templates_json", FlashTemplateCodec.encodeList(list))
            .commit()
    }
}
