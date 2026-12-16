package com.ahmed.reelscutterstudio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

object SoundEffects {

    /**
     * Synthesizes a clean right-edge shrink swoosh SFX without requiring external audio files.
     */
    suspend fun playRightShrinkSfx() = withContext(Dispatchers.Default) {
        val sampleRate = 22050
        val durationSec = 0.15
        val count = (sampleRate * durationSec).toInt()
        val pcm = ShortArray(count)

        for (i in 0 until count) {
            val t = i.toDouble() / count.toDouble()
            val env = sin(PI * t).let { it * it }
            val freq = 520.0 - (300.0 * t)
            val sample = sin(2.0 * PI * freq * (i.toDouble() / sampleRate.toDouble()))
            pcm[i] = (sample * env * Short.MAX_VALUE * 0.35).toInt().toShort()
        }

        try {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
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
                .setBufferSizeInBytes(maxOf(minBuf, pcm.size * 2))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(pcm, 0, pcm.size)
            track.play()
            delay(180L)
            track.stop()
            track.release()
        } catch (_: Throwable) {
            // Safe fallback if audio device is unavailable
        }
    }
}
