package com.aceflash.app.flash

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlin.math.roundToInt

/**
 * Hardware LED flash / torch controller with Android 13+ multi-level brightness support,
 * precision millisecond blip engine, and optional AMOLED screen softbox bounce events.
 */
class FlashController(context: Context) {

    data class FlashState(
        val available: Boolean = false,
        val isOn: Boolean = false,
        val isSequenceBusy: Boolean = false,
        val currentPercent: Int = 0,
        val maxStrengthLevel: Int = 1,
        val supportsVariableStrength: Boolean = false,
        val cameraId: String? = null,
        val screenBounceActive: ScreenBounceMode = ScreenBounceMode.OFF
    )

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val sequenceMutex = Mutex()

    private val _state = MutableStateFlow(FlashState())
    val state: StateFlow<FlashState> = _state.asStateFlow()

    private var flashCameraId: String? = null
    private var maxStrengthLevel: Int = 1

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == flashCameraId) {
                _state.value = _state.value.copy(
                    isOn = enabled,
                    currentPercent = if (enabled) _state.value.currentPercent.coerceAtLeast(10) else 0
                )
            }
        }

        override fun onTorchStrengthLevelChanged(cameraId: String, newStrengthLevel: Int) {
            if (cameraId == flashCameraId && maxStrengthLevel > 1) {
                val pct = ((newStrengthLevel.toFloat() / maxStrengthLevel) * 100f).roundToInt()
                _state.value = _state.value.copy(isOn = true, currentPercent = pct.coerceIn(1, 100))
            }
        }
    }

    init {
        discoverFlashHardware()
        try {
            cameraManager.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
        } catch (_: Exception) {
        }
    }

    private fun discoverFlashHardware() {
        try {
            val ids = cameraManager.cameraIdList
            var chosenId: String? = null
            for (id in ids) {
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    chosenId = id
                    break
                }
                if (hasFlash && chosenId == null) {
                    chosenId = id
                }
            }

            flashCameraId = chosenId
            if (chosenId != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val chars = cameraManager.getCameraCharacteristics(chosenId)
                maxStrengthLevel = chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
            } else {
                maxStrengthLevel = 1
            }

            _state.value = FlashState(
                available = chosenId != null,
                isOn = false,
                maxStrengthLevel = maxStrengthLevel,
                supportsVariableStrength = maxStrengthLevel > 1,
                cameraId = chosenId
            )
        } catch (_: Exception) {
            _state.value = FlashState(available = false)
        }
    }

    fun setTorch(
        on: Boolean,
        strengthPercent: Int = 100,
        screenBounce: ScreenBounceMode = ScreenBounceMode.OFF
    ): Boolean {
        val camId = flashCameraId ?: return false
        return try {
            val bounceOut = if (on) screenBounce else ScreenBounceMode.OFF
            if (!on) {
                cameraManager.setTorchMode(camId, false)
                _state.value = _state.value.copy(
                    isOn = false,
                    currentPercent = 0,
                    screenBounceActive = ScreenBounceMode.OFF
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && maxStrengthLevel > 1) {
                val clampedPct = strengthPercent.coerceIn(1, 100)
                val level = ((clampedPct / 100f) * maxStrengthLevel).roundToInt()
                    .coerceIn(1, maxStrengthLevel)
                cameraManager.turnOnTorchWithStrengthLevel(camId, level)
                _state.value = _state.value.copy(
                    isOn = true,
                    currentPercent = clampedPct,
                    screenBounceActive = bounceOut
                )
            } else {
                cameraManager.setTorchMode(camId, true)
                _state.value = _state.value.copy(
                    isOn = true,
                    currentPercent = 100,
                    screenBounceActive = bounceOut
                )
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Executes any of the 6 specialized camera flash profiles synced with the Ace Pro 2 BLE shutter.
     */
    suspend fun executeFlashProfile(
        config: FlashFireConfig,
        onShutterTrigger: suspend () -> Unit
    ) {
        if (!sequenceMutex.tryLock()) return
        try {
            _state.value = _state.value.copy(isSequenceBusy = true)
            val offset = config.syncOffsetMs.coerceIn(0L, 600L)
            val blip = config.blipDurationMs.coerceIn(30L, 1500L)
            val power = config.strengthPercent.coerceIn(10, 100)
            val bounce = config.screenBounce

            when (config.type) {
                FlashType.SNAP_BLIP -> {
                    if (config.syncOrder == SyncOrder.SHUTTER_FIRST) {
                        onShutterTrigger()
                        if (offset > 0L) delay(offset)
                        setTorch(true, power, bounce)
                        delay(blip)
                        setTorch(false)
                    } else {
                        setTorch(true, power, bounce)
                        if (offset > 0L) delay(offset)
                        onShutterTrigger()
                        delay(blip)
                        setTorch(false)
                    }
                }

                FlashType.TTL_DOUBLE -> {
                    // Metering pre-flash blip
                    val prePower = (power * 0.5f).roundToInt().coerceIn(20, 100)
                    setTorch(true, prePower, bounce)
                    delay(45L)
                    setTorch(false)
                    delay(90L)

                    // Main flash synced to shutter
                    if (config.syncOrder == SyncOrder.SHUTTER_FIRST) {
                        onShutterTrigger()
                        if (offset > 0L) delay(offset)
                        setTorch(true, power, bounce)
                        delay(blip)
                        setTorch(false)
                    } else {
                        setTorch(true, power, bounce)
                        if (offset > 0L) delay(offset)
                        onShutterTrigger()
                        delay(blip)
                        setTorch(false)
                    }
                }

                FlashType.RED_EYE -> {
                    val prePower = (power * 0.45f).roundToInt().coerceIn(15, 100)
                    repeat(3) {
                        setTorch(true, prePower, bounce)
                        delay(35L)
                        setTorch(false)
                        delay(55L)
                    }
                    delay(40L)
                    if (config.syncOrder == SyncOrder.SHUTTER_FIRST) {
                        onShutterTrigger()
                        if (offset > 0L) delay(offset)
                        setTorch(true, power, bounce)
                        delay(blip)
                        setTorch(false)
                    } else {
                        setTorch(true, power, bounce)
                        if (offset > 0L) delay(offset)
                        onShutterTrigger()
                        delay(blip)
                        setTorch(false)
                    }
                }

                FlashType.STROBE_MULTI -> {
                    val count = config.strobeCount.coerceIn(2, 12)
                    val gap = config.strobeGapMs.coerceIn(40L, 400L)
                    val pulseDur = blip.coerceIn(30L, 250L)

                    if (config.syncOrder == SyncOrder.SHUTTER_FIRST) {
                        onShutterTrigger()
                        if (offset > 0L) delay(offset)
                    } else {
                        if (offset > 0L) {
                            setTorch(true, power, bounce)
                            delay(offset)
                            setTorch(false)
                        }
                        onShutterTrigger()
                    }
                    for (i in 0 until count) {
                        setTorch(true, power, bounce)
                        delay(pulseDur)
                        setTorch(false)
                        if (i < count - 1) delay(gap)
                    }
                }

                FlashType.SOFT_FADE -> {
                    if (config.syncOrder == SyncOrder.SHUTTER_FIRST) {
                        onShutterTrigger()
                        if (offset > 0L) delay(offset)
                        setTorch(true, power, bounce)
                        delay(blip)
                    } else {
                        setTorch(true, power, bounce)
                        if (offset > 0L) delay(offset)
                        onShutterTrigger()
                        delay(blip)
                    }
                    // Smooth step-down fade (visible on Android 13+ multi-level LEDs)
                    if (maxStrengthLevel > 1) {
                        val steps = intArrayOf(75, 50, 30, 15)
                        for (factor in steps) {
                            val p = (power * factor / 100).coerceAtLeast(10)
                            setTorch(true, p, ScreenBounceMode.OFF)
                            delay(40L)
                        }
                    } else {
                        delay(40L)
                    }
                    setTorch(false)
                }

                FlashType.NIGHT_HDR -> {
                    val hold = blip.coerceAtLeast(450L)
                    if (config.syncOrder == SyncOrder.SHUTTER_FIRST) {
                        onShutterTrigger()
                        if (offset > 0L) delay(offset)
                        setTorch(true, power, bounce)
                        delay(hold)
                        setTorch(false)
                    } else {
                        setTorch(true, power, bounce)
                        if (offset > 0L) delay(offset)
                        onShutterTrigger()
                        delay(hold)
                        setTorch(false)
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            setTorch(false)
            _state.value = _state.value.copy(isSequenceBusy = false, screenBounceActive = ScreenBounceMode.OFF)
            sequenceMutex.unlock()
        }
    }

    /**
     * Ultra-low-latency flash execution triggered directly by the PHYSICAL Ace Pro 2 shutter button.
     * Fires immediately (0 ms artificial delay) using the exact selected Flash Type & Blip Duration
     * so it snaps cleanly like a real flash and turns OFF right away without waiting for 37MP save.
     */
    suspend fun executeCameraTriggeredFlash(config: FlashFireConfig) {
        if (!sequenceMutex.tryLock()) return
        try {
            _state.value = _state.value.copy(isSequenceBusy = true)
            val blip = config.blipDurationMs.coerceIn(30L, 1500L)
            val power = config.strengthPercent.coerceIn(10, 100)
            val bounce = config.screenBounce
            // Honor Shutter-First delay if user calibrated a custom offset; Flash-First fires immediately (0ms).
            if (config.syncOrder == SyncOrder.SHUTTER_FIRST && config.syncOffsetMs > 0L) {
                delay(config.syncOffsetMs.coerceIn(0L, 500L))
            }

            when (config.type) {
                FlashType.SNAP_BLIP -> {
                    setTorch(true, power, bounce)
                    delay(blip)
                    setTorch(false)
                }

                FlashType.TTL_DOUBLE -> {
                    val prePower = (power * 0.55f).roundToInt().coerceIn(20, 100)
                    setTorch(true, prePower, bounce)
                    delay(45L)
                    setTorch(false)
                    delay(55L)
                    setTorch(true, power, bounce)
                    delay(blip)
                    setTorch(false)
                }

                FlashType.RED_EYE -> {
                    val prePower = (power * 0.45f).roundToInt().coerceIn(15, 100)
                    repeat(3) {
                        setTorch(true, prePower, bounce)
                        delay(30L)
                        setTorch(false)
                        delay(45L)
                    }
                    setTorch(true, power, bounce)
                    delay(blip)
                    setTorch(false)
                }

                FlashType.STROBE_MULTI -> {
                    val count = config.strobeCount.coerceIn(2, 12)
                    val gap = config.strobeGapMs.coerceIn(40L, 400L)
                    val pulseDur = blip.coerceIn(30L, 250L)
                    for (i in 0 until count) {
                        setTorch(true, power, bounce)
                        delay(pulseDur)
                        setTorch(false)
                        if (i < count - 1) delay(gap)
                    }
                }

                FlashType.SOFT_FADE -> {
                    setTorch(true, power, bounce)
                    delay(blip)
                    if (maxStrengthLevel > 1) {
                        val steps = intArrayOf(75, 50, 30, 15)
                        for (factor in steps) {
                            val p = (power * factor / 100).coerceAtLeast(10)
                            setTorch(true, p, ScreenBounceMode.OFF)
                            delay(35L)
                        }
                    } else {
                        delay(35L)
                    }
                    setTorch(false)
                }

                FlashType.NIGHT_HDR -> {
                    val hold = blip.coerceAtLeast(450L)
                    setTorch(true, power, bounce)
                    delay(hold)
                    setTorch(false)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            setTorch(false)
            _state.value = _state.value.copy(isSequenceBusy = false, screenBounceActive = ScreenBounceMode.OFF)
            sequenceMutex.unlock()
        }
    }

    /**
     * Single timed flash burst (used for manual quick test or legacy reactive calls).
     */
    suspend fun pulseFlash(
        durationMs: Long,
        strengthPercent: Int,
        screenBounce: ScreenBounceMode = ScreenBounceMode.OFF
    ) {
        if (!sequenceMutex.tryLock()) return
        try {
            _state.value = _state.value.copy(isSequenceBusy = true)
            setTorch(true, strengthPercent, screenBounce)
            delay(durationMs.coerceIn(30L, 6000L))
        } finally {
            setTorch(false)
            _state.value = _state.value.copy(isSequenceBusy = false, screenBounceActive = ScreenBounceMode.OFF)
            sequenceMutex.unlock()
        }
    }

    fun release() {
        try {
            setTorch(false)
            cameraManager.unregisterTorchCallback(torchCallback)
        } catch (_: Exception) {
        }
    }
}
