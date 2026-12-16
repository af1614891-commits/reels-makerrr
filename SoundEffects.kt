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

    const val SAMPLE_RATE = 44100

    fun generateRightShrinkPcm(durationSec: Double = 0.16, amplitudeGain: Double = 0.42): ShortArray {
        val count = maxOf(1, (SAMPLE_RATE * durationSec).toInt())
        val pcm = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / count.toDouble()
            val env = sin(PI * t).let { it * it }
            val freq = 580.0 - (340.0 * t)
            val sample = sin(2.0 * PI * freq * (i.toDouble() / SAMPLE_RATE.toDouble()))
            pcm[i] = (sample * env * Short.MAX_VALUE * amplitudeGain).toInt().toShort()
        }
        return pcm
    }

    suspend fun playRightShrinkSfx() = withContext(Dispatchers.Default) {
        val pcm = generateRightShrinkPcm()
        try {
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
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
                        .setSampleRate(SAMPLE_RATE)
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
        }
    }
}
