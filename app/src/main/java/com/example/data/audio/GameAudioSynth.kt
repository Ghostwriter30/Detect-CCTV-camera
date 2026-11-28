package com.example.data.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class GameAudioSynth {
    private val executor = Executors.newSingleThreadExecutor()
    private val sampleRate = 22_050

    @Volatile
    var isMuted: Boolean = false

    fun playPulseFire() {
        if (isMuted) return
        playTone(startFreq = 860.0, endFreq = 420.0, durationMs = 95, volume = 0.25f)
    }

    fun playThreatIntercept() {
        if (isMuted) return
        playTone(startFreq = 520.0, endFreq = 1140.0, durationMs = 120, volume = 0.30f)
    }

    fun playBreachHit() {
        if (isMuted) return
        playTone(startFreq = 220.0, endFreq = 95.0, durationMs = 210, volume = 0.36f)
    }

    fun playWaveClear() {
        if (isMuted) return
        playTone(startFreq = 523.25, endFreq = 783.99, durationMs = 240, volume = 0.28f)
    }

    private fun playTone(
        startFreq: Double,
        endFreq: Double,
        durationMs: Int,
        volume: Float
    ) {
        executor.execute {
            try {
                val sampleCount = (sampleRate * durationMs) / 1000
                val buffer = ShortArray(sampleCount)
                var phase = 0.0
                for (i in 0 until sampleCount) {
                    val progress = i.toDouble() / sampleCount.toDouble()
                    val freq = startFreq + (endFreq - startFreq) * progress
                    phase += 2.0 * PI * freq / sampleRate
                    val env = exp(-4.2 * progress)
                    val sample = (sin(phase) * env * volume * Short.MAX_VALUE).toInt()
                    buffer[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(buffer.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(buffer, 0, buffer.size)
                track.play()
                Thread.sleep(durationMs.toLong() + 30L)
                track.stop()
                track.release()
            } catch (_: Exception) {
            }
        }
    }

    fun release() {
        executor.shutdownNow()
    }
}
