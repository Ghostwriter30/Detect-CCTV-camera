package com.example.data.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

class AudioWavRecorder {
    private val sampleRate = 16_000
    private val maxPcmBytes = 12 * 1024 * 1024 // Keep well below 20MB Firebase AI inline limit

    private val isRecordingFlag = AtomicBoolean(false)
    private var audioRecord: AudioRecord? = null
    private var recordThread: Thread? = null
    private val pcmStream = ByteArrayOutputStream()

    @Volatile
    var latestAmplitude: Float = 0f
        private set

    @SuppressLint("MissingPermission")
    fun startRecording(): Boolean {
        if (isRecordingFlag.get()) return false
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        } catch (_: SecurityException) {
            return false
        } catch (_: Exception) {
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return false
        }

        pcmStream.reset()
        audioRecord = recorder
        isRecordingFlag.set(true)
        recorder.startRecording()

        recordThread = Thread {
            val buffer = ByteArray(minBuf)
            while (isRecordingFlag.get()) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read > 0) {
                    synchronized(pcmStream) {
                        if (pcmStream.size() + read <= maxPcmBytes) {
                            pcmStream.write(buffer, 0, read)
                        }
                    }
                    latestAmplitude = computeRms(buffer, read)
                }
            }
        }.apply {
            name = "CamGuardWavRecorder"
            start()
        }
        return true
    }

    fun stopAndBuildWav(): ByteArray? {
        if (!isRecordingFlag.getAndSet(false)) return null
        try {
            recordThread?.join(600L)
        } catch (_: InterruptedException) {
        }
        recordThread = null
        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null
        latestAmplitude = 0f

        val pcmBytes = synchronized(pcmStream) { pcmStream.toByteArray() }
        if (pcmBytes.isEmpty()) return null
        return wrapPcmAsWav(pcmBytes, sampleRate, 1, 16)
    }

    fun release() {
        isRecordingFlag.set(false)
        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null
    }

    private fun computeRms(bytes: ByteArray, length: Int): Float {
        var sumSq = 0.0
        var samples = 0
        var i = 0
        while (i + 1 < length) {
            val sample = ((bytes[i + 1].toInt() shl 8) or (bytes[i].toInt() and 0xFF)).toShort()
            val norm = sample / 32768.0
            sumSq += norm * norm
            samples++
            i += 2
        }
        return if (samples > 0) sqrt(sumSq / samples).toFloat().coerceIn(0f, 1f) else 0f
    }

    private fun wrapPcmAsWav(
        pcm: ByteArray,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val totalDataLen = pcm.size + 36
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(totalDataLen)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM subchunk size
            putShort(1.toShort()) // AudioFormat = PCM
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort((channels * bitsPerSample / 8).toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcm.size)
        }.array()

        return ByteArray(header.size + pcm.size).apply {
            System.arraycopy(header, 0, this, 0, header.size)
            System.arraycopy(pcm, 0, this, header.size, pcm.size)
        }
    }
}
