package com.example.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.sin

/**
 * AppSoundEffectManager: Provides instant synthesized audio & haptic feedback for UI clicks and actions.
 */
object AppSoundEffectManager {
    private const val TAG = "AppSoundEffectManager"
    private const val SAMPLE_RATE = 44100

    enum class SoundType {
        CLICK,             // Crisp modern UI tap (1100Hz micro-tone)
        ACTION_SUCCESS,    // 2-tone rising confirmation chime (880Hz -> 1320Hz)
        ORDER_CONFIRM,     // 3-tone harmonic arpeggio (C6, E6, G6)
        CASH_DRAWER,       // Cash collection chime with metallic bell timbre (1500Hz harmonic)
        NAVIGATION_TAP,    // Soft bubble pop tap (520Hz)
        MAP_PIN,           // Radar location blip
        ALERT              // Security alert tone
    }

    private val _isSoundEnabled = MutableStateFlow(true)
    val isSoundEnabled: StateFlow<Boolean> = _isSoundEnabled.asStateFlow()

    private val _isHapticEnabled = MutableStateFlow(true)
    val isHapticEnabled: StateFlow<Boolean> = _isHapticEnabled.asStateFlow()

    private val scope = CoroutineScope(Dispatchers.Default)
    private var vibrator: Vibrator? = null

    fun initialize(context: Context) {
        try {
            vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vibratorManager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (e: Exception) {
            Log.w(TAG, "Vibrator initialization error: ${e.message}")
        }
    }

    fun toggleSound(enabled: Boolean? = null) {
        _isSoundEnabled.value = enabled ?: !_isSoundEnabled.value
    }

    fun toggleHaptics(enabled: Boolean? = null) {
        _isHapticEnabled.value = enabled ?: !_isHapticEnabled.value
    }

    fun play(soundType: SoundType) {
        if (!_isSoundEnabled.value) return

        // Trigger lightweight haptic feedback
        performHaptic(soundType)

        // Synthesize and play low-latency PCM audio
        scope.launch {
            try {
                playSynthesizedSound(soundType)
            } catch (e: Exception) {
                Log.e(TAG, "Error playing sound effect: ${e.message}")
            }
        }
    }

    fun playClick() = play(SoundType.CLICK)
    fun playActionSuccess() = play(SoundType.ACTION_SUCCESS)
    fun playSuccess() = play(SoundType.ACTION_SUCCESS)
    fun playError() = play(SoundType.ALERT)
    fun playPrint() = play(SoundType.CASH_DRAWER)
    fun playOrderConfirm() = play(SoundType.ORDER_CONFIRM)
    fun playNewOrderAlert() = play(SoundType.ORDER_CONFIRM)
    fun playCashDrawer() = play(SoundType.CASH_DRAWER)
    fun playNavTap() = play(SoundType.NAVIGATION_TAP)
    fun playMapPin() = play(SoundType.MAP_PIN)

    private fun playSynthesizedSound(soundType: SoundType) {
        val audioData = when (soundType) {
            SoundType.CLICK -> generateClickTone()
            SoundType.ACTION_SUCCESS -> generateSuccessChime()
            SoundType.ORDER_CONFIRM -> generateOrderArpeggio()
            SoundType.CASH_DRAWER -> generateCashDrawerChime()
            SoundType.NAVIGATION_TAP -> generateNavBubble()
            SoundType.MAP_PIN -> generateRadarBlip()
            SoundType.ALERT -> generateAlertTone()
        }

        val minBufferSize = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(audioData.size * 2.coerceAtLeast(minBufferSize))
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        track.write(audioData, 0, audioData.size)
        track.play()

        // Release track after play duration
        val durationMs = (audioData.size * 1000L) / SAMPLE_RATE + 50L
        Thread.sleep(durationMs)
        track.stop()
        track.release()
    }

    private fun performHaptic(soundType: SoundType) {
        if (!_isHapticEnabled.value) return
        val vib = vibrator ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = when (soundType) {
                    SoundType.CLICK, SoundType.NAVIGATION_TAP ->
                        VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE)
                    SoundType.ACTION_SUCCESS, SoundType.CASH_DRAWER ->
                        VibrationEffect.createOneShot(35, VibrationEffect.DEFAULT_AMPLITUDE)
                    SoundType.ORDER_CONFIRM ->
                        VibrationEffect.createWaveform(longArrayOf(0, 20, 40, 30), -1)
                    else ->
                        VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE)
                }
                vib.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(15)
            }
        } catch (_: Exception) {}
    }

    // --- Synthetic Audio Tone Generators ---

    private fun generateClickTone(): ShortArray {
        // High-tech crisp micro-click: 1150Hz sine wave decaying over 28ms
        val durationSamples = (SAMPLE_RATE * 0.028).toInt()
        val buffer = ShortArray(durationSamples)
        val freq = 1150.0
        for (i in 0 until durationSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val decay = (1.0 - (i.toDouble() / durationSamples)).coerceIn(0.0, 1.0)
            val sample = sin(2.0 * Math.PI * freq * t) * decay * decay * Short.MAX_VALUE * 0.45
            buffer[i] = sample.toInt().toShort()
        }
        return buffer
    }

    private fun generateSuccessChime(): ShortArray {
        // Two-tone cheerful rising chime: 880Hz (A5) for 60ms, then 1318Hz (E6) for 90ms
        val totalDuration = 0.15
        val samples = (SAMPLE_RATE * totalDuration).toInt()
        val buffer = ShortArray(samples)
        val split = (SAMPLE_RATE * 0.06).toInt()

        for (i in 0 until samples) {
            val t = i.toDouble() / SAMPLE_RATE
            val (freq, decay) = if (i < split) {
                val d = 1.0 - (i.toDouble() / split) * 0.3
                Pair(880.0, d)
            } else {
                val d = 1.0 - ((i - split).toDouble() / (samples - split))
                Pair(1318.5, d)
            }
            val sample = (sin(2.0 * Math.PI * freq * t) + 0.25 * sin(4.0 * Math.PI * freq * t)) * decay * Short.MAX_VALUE * 0.40
            buffer[i] = sample.toInt().toShort()
        }
        return buffer
    }

    private fun generateOrderArpeggio(): ShortArray {
        // Resonant triple chime: C6 (1046.5Hz) -> E6 (1318.5Hz) -> G6 (1567.98Hz)
        val totalDuration = 0.28
        val samples = (SAMPLE_RATE * totalDuration).toInt()
        val buffer = ShortArray(samples)
        val p1 = (SAMPLE_RATE * 0.08).toInt()
        val p2 = (SAMPLE_RATE * 0.16).toInt()

        for (i in 0 until samples) {
            val t = i.toDouble() / SAMPLE_RATE
            val freq = when {
                i < p1 -> 1046.5
                i < p2 -> 1318.5
                else -> 1567.98
            }
            val progressInSegment = when {
                i < p1 -> i.toDouble() / p1
                i < p2 -> (i - p1).toDouble() / (p2 - p1)
                else -> (i - p2).toDouble() / (samples - p2)
            }
            val decay = (1.0 - progressInSegment).coerceIn(0.1, 1.0)
            val sample = sin(2.0 * Math.PI * freq * t) * decay * Short.MAX_VALUE * 0.42
            buffer[i] = sample.toInt().toShort()
        }
        return buffer
    }

    private fun generateCashDrawerChime(): ShortArray {
        // Metallic register bell chime: 1760Hz with rich bell harmonic at 3520Hz decaying over 220ms
        val totalDuration = 0.22
        val samples = (SAMPLE_RATE * totalDuration).toInt()
        val buffer = ShortArray(samples)

        for (i in 0 until samples) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / samples
            val decay = Math.exp(-progress * 5.0)
            val fundamental = sin(2.0 * Math.PI * 1760.0 * t)
            val harmonic1 = 0.4 * sin(2.0 * Math.PI * 3520.0 * t)
            val harmonic2 = 0.2 * sin(2.0 * Math.PI * 2637.0 * t)
            val sample = (fundamental + harmonic1 + harmonic2) * decay * Short.MAX_VALUE * 0.38
            buffer[i] = sample.toInt().toShort()
        }
        return buffer
    }

    private fun generateNavBubble(): ShortArray {
        // Soft bubble pop: frequency slides from 400Hz to 750Hz in 35ms
        val totalDuration = 0.035
        val samples = (SAMPLE_RATE * totalDuration).toInt()
        val buffer = ShortArray(samples)

        for (i in 0 until samples) {
            val progress = i.toDouble() / samples
            val freq = 400.0 + (350.0 * progress)
            val t = i.toDouble() / SAMPLE_RATE
            val decay = sin(Math.PI * progress) // rounded envelope
            val sample = sin(2.0 * Math.PI * freq * t) * decay * Short.MAX_VALUE * 0.35
            buffer[i] = sample.toInt().toShort()
        }
        return buffer
    }

    private fun generateRadarBlip(): ShortArray {
        // High-pitched location ping: 1400Hz blip
        val totalDuration = 0.06
        val samples = (SAMPLE_RATE * totalDuration).toInt()
        val buffer = ShortArray(samples)

        for (i in 0 until samples) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / samples
            val decay = (1.0 - progress) * (1.0 - progress)
            val sample = sin(2.0 * Math.PI * 1400.0 * t) * decay * Short.MAX_VALUE * 0.40
            buffer[i] = sample.toInt().toShort()
        }
        return buffer
    }

    private fun generateAlertTone(): ShortArray {
        // Two low pulses for security alert
        val totalDuration = 0.18
        val samples = (SAMPLE_RATE * totalDuration).toInt()
        val buffer = ShortArray(samples)

        for (i in 0 until samples) {
            val t = i.toDouble() / SAMPLE_RATE
            val freq = if ((i / (SAMPLE_RATE * 0.09).toInt()) % 2 == 0) 440.0 else 370.0
            val decay = 0.8
            val sample = sin(2.0 * Math.PI * freq * t) * decay * Short.MAX_VALUE * 0.35
            buffer[i] = sample.toInt().toShort()
        }
        return buffer
    }
}
