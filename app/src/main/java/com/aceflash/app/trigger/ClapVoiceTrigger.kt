package com.aceflash.app.trigger

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Ultra-lightweight clap / finger-snap / voice-shout trigger using 16 kHz PCM AudioRecord.
 * Uses transient spike detection against a rolling ambient noise floor so steady background
 * music or wind won't accidentally fire the flash.
 */
class ClapVoiceTrigger(
    private val scope: CoroutineScope,
    private val onTriggered: () -> Unit
) {
    private var recordJob: Job? = null
    private var audioRecord: AudioRecord? = null

    @Volatile
    var sensitivityPercent: Int = 65 // Higher = easier to trigger (20..95)

    @Volatile
    var cooldownMs: Long = 2200L

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _liveLevelPercent = MutableStateFlow(0)
    val liveLevelPercent: StateFlow<Int> = _liveLevelPercent.asStateFlow()

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (_running.value) return true

        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return false

        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf, 2048)
            )
        } catch (_: Exception) {
            return false
        }

        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return false
        }

        audioRecord = rec
        rec.startRecording()
        _running.value = true

        recordJob = scope.launch(Dispatchers.IO) {
            val frame = ShortArray(512) // ~32ms window at 16 kHz
            var noiseFloor = 450.0
            var lastTriggerAt = 0L

            try {
                while (isActive) {
                    val read = rec.read(frame, 0, frame.size)
                    if (read <= 0) continue

                    var sumSq = 0.0
                    var peak = 0
                    for (i in 0 until read) {
                        val s = frame[i].toInt()
                        val a = abs(s)
                        if (a > peak) peak = a
                        sumSq += s.toDouble() * s.toDouble()
                    }
                    val rms = sqrt(sumSq / read)
                    val levelPct = ((peak / 32767.0) * 100.0).toInt().coerceIn(0, 100)
                    _liveLevelPercent.value = levelPct

                    // Convert sensitivity (20..95) into threshold (90% down to 15%)
                    val thresholdPct = (110 - sensitivityPercent).coerceIn(15, 90)
                    val peakThreshold = (thresholdPct / 100.0) * 32767.0
                    val spikeOverAmbient = rms > (noiseFloor * 2.2)

                    val now = System.currentTimeMillis()
                    if (peak >= peakThreshold && spikeOverAmbient && (now - lastTriggerAt) >= cooldownMs) {
                        lastTriggerAt = now
                        onTriggered()
                    } else {
                        // Slowly track ambient noise floor
                        noiseFloor = (noiseFloor * 0.94) + (rms * 0.06)
                        if (noiseFloor < 250.0) noiseFloor = 250.0
                    }
                }
            } finally {
                _liveLevelPercent.value = 0
                _running.value = false
                try {
                    rec.stop()
                } catch (_: Exception) {
                }
                rec.release()
                if (audioRecord === rec) {
                    audioRecord = null
                }
            }
        }
        return true
    }

    fun stop() {
        recordJob?.cancel()
        recordJob = null
        _running.value = false
        _liveLevelPercent.value = 0
    }
}
