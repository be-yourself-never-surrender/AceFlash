package com.aceflash.app.service

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.aceflash.app.ble.BlePacketLog
import com.aceflash.app.ble.CameraBleEvent
import com.aceflash.app.ble.Insta360BleClient
import com.aceflash.app.ble.Insta360Protocol
import com.aceflash.app.ble.Insta360RemoteServer
import com.aceflash.app.flash.AppLanguage
import com.aceflash.app.flash.CameraOperatingMode
import com.aceflash.app.flash.FlashController
import com.aceflash.app.flash.FlashFireConfig
import com.aceflash.app.flash.FlashType
import com.aceflash.app.flash.ScreenBounceMode
import com.aceflash.app.flash.SyncOrder
import com.aceflash.app.trigger.ClapVoiceTrigger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class StudioSettings(
    val cameraMode: CameraOperatingMode = CameraOperatingMode.PHOTO_BLIP,
    val flashType: FlashType = FlashType.SNAP_BLIP,
    val syncOrder: SyncOrder = SyncOrder.SHUTTER_FIRST,
    val syncOffsetMs: Long = 50L,
    val blipDurationMs: Long = 240L,
    val strobeCount: Int = 5,
    val strobeGapMs: Long = 80L,
    val screenBounceMode: ScreenBounceMode = ScreenBounceMode.OFF,
    val volumeTriggerEnabled: Boolean = true,
    val clapTriggerEnabled: Boolean = false,
    val clapSensitivity: Int = 65,
    val intervalEnabled: Boolean = false,
    val intervalSec: Int = 5,
    val photoStrengthPercent: Int = 100,
    val autoVideoFillEnabled: Boolean = true,
    val videoStrengthPercent: Int = 60,
    val reactiveKeyFlashEnabled: Boolean = true,
    val reactiveFlashMs: Long = 2200L,
    val statusPollingEnabled: Boolean = true,
    val showAllBleDevices: Boolean = false,
    val wireFormat: Insta360Protocol.WireFormat = Insta360Protocol.WireFormat.HEADER16,
    val appLanguage: AppLanguage = AppLanguage.ENGLISH
) {
    fun toFireConfig(): FlashFireConfig = FlashFireConfig(
        type = flashType,
        syncOrder = syncOrder,
        syncOffsetMs = syncOffsetMs,
        blipDurationMs = blipDurationMs,
        strengthPercent = photoStrengthPercent,
        strobeCount = strobeCount,
        strobeGapMs = strobeGapMs,
        screenBounce = screenBounceMode
    )
}

/**
 * Central orchestrator connecting Insta360 BLE (BE80 Direct + CE80 GPS Remote),
 * Hardware LED FlashController, Clap/Voice trigger, Intervalometer, and Condition Templates.
 */
class AceFlashCoordinator(private val context: Context) {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val packetLog = BlePacketLog()
    val flashController = FlashController(context)
    val bleClient = Insta360BleClient(context, scope, packetLog)
    val remoteServer = Insta360RemoteServer(context, packetLog)
    private val templateStore = FlashTemplateStore(context)

    val clapTrigger = ClapVoiceTrigger(scope) {
        scope.launch {
            packetLog.add("TRG", "Suara/Tepuk terdeteksi! Menjalankan Auto Flash-Sync...")
            triggerAutoPhotoFlashSync("Clap/Voice")
        }
    }

    private val prefs = context.getSharedPreferences("aceflash_prefs_v4", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<StudioSettings> = _settings.asStateFlow()

    private val _userTemplates = MutableStateFlow(templateStore.loadUserTemplates())
    val userTemplates: StateFlow<List<FlashTemplate>> = _userTemplates.asStateFlow()

    fun isIndonesian(): Boolean = _settings.value.appLanguage == AppLanguage.INDONESIAN

    fun builtInTemplates(): List<FlashTemplate> = FlashTemplateCodec.builtInTemplates(isIndonesian())

    private val _activeTemplateId = MutableStateFlow<String?>(prefs.getString("active_tpl_id", null))
    val activeTemplateId: StateFlow<String?> = _activeTemplateId.asStateFlow()

    private val _toastMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val toastMessages: SharedFlow<String> = _toastMessages.asSharedFlow()

    private val _manualTorchOn = MutableStateFlow(false)
    val manualTorchOn: StateFlow<Boolean> = _manualTorchOn.asStateFlow()

    private var videoFillActiveByAutomation = false
    private var manualTorchActive = false
    private var lastPhysicalFlashAtMs = 0L
    private var lastAppTriggeredShotAtMs = 0L
    private var intervalJob: Job? = null

    init {
        applySettingsToSubsystems(_settings.value)
        observeCameraEvents()
    }

    private fun loadSettings(): StudioSettings {
        val wireName = prefs.getString("wire_fmt", Insta360Protocol.WireFormat.HEADER16.name)
        val wireFmt = Insta360Protocol.WireFormat.entries.firstOrNull { it.name == wireName }
            ?: Insta360Protocol.WireFormat.HEADER16
        return StudioSettings(
            cameraMode = CameraOperatingMode.fromId(
                prefs.getString("cam_mode", CameraOperatingMode.PHOTO_BLIP.id)
            ),
            flashType = FlashType.fromId(prefs.getString("flash_type", FlashType.SNAP_BLIP.id)),
            syncOrder = SyncOrder.fromId(prefs.getString("sync_order", SyncOrder.SHUTTER_FIRST.id)),
            syncOffsetMs = prefs.getLong("sync_offset_ms", 50L),
            blipDurationMs = prefs.getLong("blip_dur_ms", 240L),
            strobeCount = prefs.getInt("strobe_cnt", 5),
            strobeGapMs = prefs.getLong("strobe_gap_ms", 80L),
            screenBounceMode = ScreenBounceMode.fromId(prefs.getString("screen_bounce", ScreenBounceMode.OFF.id)),
            volumeTriggerEnabled = prefs.getBoolean("vol_trig", true),
            clapTriggerEnabled = false,
            clapSensitivity = prefs.getInt("clap_sens", 65),
            intervalEnabled = false,
            intervalSec = prefs.getInt("interval_sec", 5),
            photoStrengthPercent = prefs.getInt("photo_str", 100),
            autoVideoFillEnabled = prefs.getBoolean("auto_video", true),
            videoStrengthPercent = prefs.getInt("video_str", 60),
            reactiveKeyFlashEnabled = prefs.getBoolean("reactive_key", true),
            reactiveFlashMs = prefs.getLong("reactive_ms", 2200L),
            statusPollingEnabled = prefs.getBoolean("poll_status", true),
            showAllBleDevices = prefs.getBoolean("show_all_ble", false),
            wireFormat = wireFmt,
            appLanguage = AppLanguage.fromTag(prefs.getString("app_lang", AppLanguage.ENGLISH.tag))
        )
    }

    fun selectCameraMode(mode: CameraOperatingMode) {
        if (videoFillActiveByAutomation && mode == CameraOperatingMode.PHOTO_BLIP) {
            videoFillActiveByAutomation = false
            if (!manualTorchActive) {
                flashController.setTorch(false)
            }
        }
        updateSettings { it.copy(cameraMode = mode) }
        packetLog.add("SYS", "Mode Kamera diubah ke: ${mode.label}")
    }

    /**
     * Switches ONLY the active Flash Type while strictly preserving the user's
     * calibrated syncOrder, syncOffsetMs, blipDurationMs, brightness, and wireFormat!
     */
    fun selectFlashType(type: FlashType) {
        updateSettings { cur -> cur.copy(flashType = type) }
        packetLog.add("SYS", "Gaya Kilat: ${type.title} (${_settings.value.toFireConfig().describeTimeline()})")
    }

    fun setWireFormat(fmt: Insta360Protocol.WireFormat) {
        updateSettings { it.copy(wireFormat = fmt) }
        bleClient.setWireFormat(fmt)
    }

    fun setAppLanguage(lang: AppLanguage) {
        if (_settings.value.appLanguage == lang) return
        updateSettings(clearActiveTemplate = false, commitSync = true) { it.copy(appLanguage = lang) }
        packetLog.add("SYS", "App language switched to: ${lang.tag}")
    }

    fun updateSettings(
        clearActiveTemplate: Boolean = true,
        commitSync: Boolean = false,
        transform: (StudioSettings) -> StudioSettings
    ) {
        val next = transform(_settings.value)
        _settings.value = next
        if (clearActiveTemplate && _activeTemplateId.value != null) {
            _activeTemplateId.value = null
        }
        persistSettings(next, _activeTemplateId.value, commitSync)
        applySettingsToSubsystems(next)
    }

    /**
     * Explicit Save action (synchronous commit to SharedPreferences + feedback toast).
     */
    fun saveCurrentSettingsExplicitly() {
        persistSettings(_settings.value, _activeTemplateId.value, commitSync = true)
        packetLog.add("SYS", "Settings saved: ${_settings.value.toFireConfig().describeTimeline()}")
        _toastMessages.tryEmit(
            if (isIndonesian()) "Pengaturan berhasil disimpan" else "Settings saved"
        )
    }

    /**
     * Restores all active settings to factory defaults without deleting user Templates.
     */
    fun resetToDefaults() {
        val keepLang = _settings.value.appLanguage
        val defaults = StudioSettings(appLanguage = keepLang)
        _settings.value = defaults
        _activeTemplateId.value = null
        persistSettings(defaults, null, commitSync = true)
        bleClient.setWireFormat(defaults.wireFormat)
        applySettingsToSubsystems(defaults)
        packetLog.add("SYS", "Settings restored to factory defaults.")
        _toastMessages.tryEmit(
            if (isIndonesian()) "Pengaturan dikembalikan ke default" else "Settings restored to defaults"
        )
    }

    /**
     * Saves the current active StudioSettings as a named user condition Template.
     */
    fun saveAsNewTemplate(name: String, conditionTag: String): FlashTemplate? {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return null
        val tpl = FlashTemplate.fromSettings(cleanName, conditionTag, _settings.value)
        val updated = listOf(tpl) + _userTemplates.value
        _userTemplates.value = updated
        templateStore.saveUserTemplates(updated)
        _activeTemplateId.value = tpl.id
        persistSettings(_settings.value, tpl.id, commitSync = true)
        packetLog.add("TPL", "Template saved: '${tpl.name}' [${tpl.conditionTag}]")
        _toastMessages.tryEmit(
            if (isIndonesian()) "Template '${tpl.name}' tersimpan" else "Template '${tpl.name}' saved"
        )
        return tpl
    }

    /**
     * Applies a user or built-in Template to active StudioSettings atomically.
     */
    fun applyTemplate(tpl: FlashTemplate) {
        if (videoFillActiveByAutomation && tpl.cameraMode == CameraOperatingMode.PHOTO_BLIP) {
            videoFillActiveByAutomation = false
            if (!manualTorchActive) {
                flashController.setTorch(false)
            }
        }
        _activeTemplateId.value = tpl.id
        updateSettings(clearActiveTemplate = false, commitSync = true) { cur ->
            cur.copy(
                cameraMode = tpl.cameraMode,
                flashType = tpl.flashType,
                syncOrder = tpl.syncOrder,
                syncOffsetMs = tpl.syncOffsetMs,
                blipDurationMs = tpl.blipDurationMs,
                strobeCount = tpl.strobeCount,
                strobeGapMs = tpl.strobeGapMs,
                photoStrengthPercent = tpl.photoStrengthPercent,
                videoStrengthPercent = tpl.videoStrengthPercent,
                screenBounceMode = tpl.screenBounceMode,
                reactiveKeyFlashEnabled = tpl.reactiveKeyFlashEnabled,
                autoVideoFillEnabled = tpl.reactiveKeyFlashEnabled,
                volumeTriggerEnabled = tpl.volumeTriggerEnabled,
                wireFormat = tpl.wireFormat
            )
        }
        bleClient.setWireFormat(tpl.wireFormat)
        packetLog.add("TPL", "Template active: '${tpl.name}' (${tpl.summarySpec(isIndonesian())})")
        _toastMessages.tryEmit(
            if (isIndonesian()) "Template '${tpl.name}' diterapkan" else "Template '${tpl.name}' applied"
        )
    }

    fun deleteUserTemplate(templateId: String) {
        val target = _userTemplates.value.firstOrNull { it.id == templateId } ?: return
        val updated = _userTemplates.value.filterNot { it.id == templateId }
        _userTemplates.value = updated
        templateStore.saveUserTemplates(updated)
        if (_activeTemplateId.value == templateId) {
            _activeTemplateId.value = null
            persistSettings(_settings.value, null, commitSync = true)
        }
        packetLog.add("TPL", "Template deleted: '${target.name}'")
        _toastMessages.tryEmit(
            if (isIndonesian()) "Template '${target.name}' dihapus" else "Template '${target.name}' deleted"
        )
    }

    private fun persistSettings(next: StudioSettings, activeTplId: String?, commitSync: Boolean) {
        val editor = prefs.edit()
            .putString("cam_mode", next.cameraMode.id)
            .putString("flash_type", next.flashType.id)
            .putString("sync_order", next.syncOrder.id)
            .putLong("sync_offset_ms", next.syncOffsetMs)
            .putLong("blip_dur_ms", next.blipDurationMs)
            .putInt("strobe_cnt", next.strobeCount)
            .putLong("strobe_gap_ms", next.strobeGapMs)
            .putString("screen_bounce", next.screenBounceMode.id)
            .putBoolean("vol_trig", next.volumeTriggerEnabled)
            .putInt("clap_sens", next.clapSensitivity)
            .putInt("interval_sec", next.intervalSec)
            .putInt("photo_str", next.photoStrengthPercent)
            .putBoolean("auto_video", next.autoVideoFillEnabled)
            .putInt("video_str", next.videoStrengthPercent)
            .putBoolean("reactive_key", next.reactiveKeyFlashEnabled)
            .putLong("reactive_ms", next.reactiveFlashMs)
            .putBoolean("poll_status", next.statusPollingEnabled)
            .putBoolean("show_all_ble", next.showAllBleDevices)
            .putString("wire_fmt", next.wireFormat.name)
            .putString("app_lang", next.appLanguage.tag)
            .putString("active_tpl_id", activeTplId)

        if (commitSync) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    private fun applySettingsToSubsystems(s: StudioSettings) {
        bleClient.statusPollingEnabled = s.statusPollingEnabled
        bleClient.showAllDevices = s.showAllBleDevices
        if (bleClient.state.value.wireFormat != s.wireFormat) {
            bleClient.setWireFormat(s.wireFormat)
        }
        clapTrigger.sensitivityPercent = s.clapSensitivity

        if (s.clapTriggerEnabled && !clapTrigger.running.value) {
            val ok = clapTrigger.start()
            if (!ok) {
                _toastMessages.tryEmit("Izin Mikrofon diperlukan untuk Trigger Tepuk/Suara.")
                _settings.value = _settings.value.copy(clapTriggerEnabled = false)
            } else {
                packetLog.add("TRG", "Trigger Tepuk/Suara AKTIF (sensitivitas=${s.clapSensitivity}%).")
            }
        } else if (!s.clapTriggerEnabled && clapTrigger.running.value) {
            clapTrigger.stop()
            packetLog.add("TRG", "Trigger Tepuk/Suara nonaktif.")
        }

        if (s.intervalEnabled) {
            startIntervalLoop(s.intervalSec)
        } else {
            stopIntervalLoop()
        }

        if (videoFillActiveByAutomation && flashController.state.value.isOn) {
            flashController.setTorch(true, s.videoStrengthPercent, s.screenBounceMode)
        }
    }

    private fun observeCameraEvents() {
        scope.launch {
            bleClient.events.collect { evt ->
                val s = _settings.value
                when (evt) {
                    is CameraBleEvent.CaptureStatusChanged -> {
                        val kind = evt.info.kind
                        if (kind == Insta360Protocol.CaptureKind.IDLE) {
                            if (videoFillActiveByAutomation) {
                                videoFillActiveByAutomation = false
                                if (!manualTorchActive) {
                                    flashController.setTorch(false)
                                }
                                packetLog.add("LED", "Auto Fill-Light MATI (Ace Pro 2 IDLE).")
                            }
                            return@collect
                        }

                        val now = System.currentTimeMillis()
                        if ((now - lastAppTriggeredShotAtMs) < 1200L) {
                            return@collect
                        }

                        val shouldFirePhotoBlip = when (s.cameraMode) {
                            CameraOperatingMode.PHOTO_BLIP -> true
                            CameraOperatingMode.VIDEO_FILL -> false
                            CameraOperatingMode.AUTO -> kind != Insta360Protocol.CaptureKind.VIDEO_RECORDING
                        }

                        if (shouldFirePhotoBlip) {
                            if (s.reactiveKeyFlashEnabled) {
                                firePhysicalCameraBlip("CaptureState(raw=${evt.info.rawState})")
                            }
                        } else if (s.autoVideoFillEnabled && !videoFillActiveByAutomation) {
                            videoFillActiveByAutomation = true
                            manualTorchActive = false
                            _manualTorchOn.value = false
                            flashController.setTorch(true, s.videoStrengthPercent, s.screenBounceMode)
                            packetLog.add(
                                "LED",
                                "Auto Video Fill-Light NYALA (${s.videoStrengthPercent}%, raw=${evt.info.rawState})"
                            )
                        }
                    }

                    is CameraBleEvent.CaptureStopped -> {
                        if (videoFillActiveByAutomation) {
                            videoFillActiveByAutomation = false
                            if (!manualTorchActive) {
                                flashController.setTorch(false)
                            }
                            packetLog.add("LED", "Auto Fill-Light MATI (Capture Stopped 0x2009).")
                        }
                    }

                    is CameraBleEvent.KeyPressed -> {
                        if (s.reactiveKeyFlashEnabled && s.cameraMode != CameraOperatingMode.VIDEO_FILL) {
                            firePhysicalCameraBlip("KeyPressed(0x2008)")
                        }
                    }

                    is CameraBleEvent.AuthorizationRequired -> {
                        _toastMessages.tryEmit(evt.message)
                    }

                    else -> Unit
                }
            }
        }
    }

    private fun firePhysicalCameraBlip(reason: String) {
        val now = System.currentTimeMillis()
        if ((now - lastPhysicalFlashAtMs) < 450L) return
        lastPhysicalFlashAtMs = now

        val cfg = _settings.value.toFireConfig()
        scope.launch {
            flashController.executeCameraTriggeredFlash(cfg)
            packetLog.add(
                "BLIP",
                "Tombol Ace Pro 2 [$reason] -> ${cfg.type.title} (${cfg.blipDurationMs}ms @ ${cfg.strengthPercent}%)"
            )
        }
    }

    fun triggerAutoPhotoFlashSync(source: String = "Button") {
        val cfg = _settings.value.toFireConfig()
        val directConnected = bleClient.state.value.status == Insta360BleClient.ConnectionState.CONNECTED
        val remoteConnected = remoteServer.state.value.connectedCameraAddress != null

        lastAppTriggeredShotAtMs = System.currentTimeMillis()
        vibrateTick()
        scope.launch {
            packetLog.add(
                "SYNC",
                "Fire [${cfg.type.title}] via $source (${cfg.syncOrder.id}, off=${cfg.syncOffsetMs}ms, blip=${cfg.blipDurationMs}ms)"
            )
            flashController.executeFlashProfile(cfg) {
                when {
                    directConnected -> bleClient.sendTakePhoto()
                    remoteConnected -> remoteServer.sendShutter()
                    else -> packetLog.add("SYNC", "Mode demo offline (belum ada Ace Pro 2 terhubung).")
                }
            }
        }
    }

    fun fireTestFlash() {
        val cfg = _settings.value.toFireConfig()
        vibrateTick()
        scope.launch {
            packetLog.add("LED", "Test Pola [${cfg.type.title}] (blip=${cfg.blipDurationMs}ms, power=${cfg.strengthPercent}%)")
            flashController.executeCameraTriggeredFlash(cfg)
        }
    }

    fun toggleManualTorch(): Boolean {
        val next = !flashController.state.value.isOn
        manualTorchActive = next
        _manualTorchOn.value = next
        videoFillActiveByAutomation = false
        val s = _settings.value
        flashController.setTorch(next, s.videoStrengthPercent, s.screenBounceMode)
        packetLog.add("LED", if (next) "Lampu Manual NYALA (${s.videoStrengthPercent}%)" else "Lampu Manual MATI")
        return next
    }

    private fun startIntervalLoop(intervalSec: Int) {
        intervalJob?.cancel()
        intervalJob = scope.launch {
            packetLog.add("TRG", "Auto Interval aktif setiap ${intervalSec}s.")
            while (isActive && _settings.value.intervalEnabled) {
                delay(intervalSec.coerceAtLeast(3) * 1000L)
                if (_settings.value.intervalEnabled) {
                    triggerAutoPhotoFlashSync("Interval-${intervalSec}s")
                }
            }
        }
    }

    private fun stopIntervalLoop() {
        if (intervalJob != null) {
            intervalJob?.cancel()
            intervalJob = null
            packetLog.add("TRG", "Auto Interval berhenti.")
        }
    }

    private fun vibrateTick() {
        try {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vib.vibrate(VibrationEffect.createOneShot(30L, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {
        }
    }

    fun shutdownAll() {
        stopIntervalLoop()
        clapTrigger.stop()
        bleClient.stopScan()
        bleClient.disconnect()
        remoteServer.stop()
        flashController.setTorch(false)
    }
}
