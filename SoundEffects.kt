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

    /**
     * Non-musical Foley sweep/click effect inspired by kit Foley cues (whoosh/click/swipe)
     * when speaker frame shrinks toward the right edge.
     */
    fun generateRightShrinkPcm(durationSec: Double = 0.17, amplitudeGain: Double = 0.46): ShortArray {
        val count = maxOf(1, (SAMPLE_RATE * durationSec).toInt())
        val pcm = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / count.toDouble()
            val env = sin(PI * t).let { it * it }
            val sweepFreq = 640.0 - (410.0 * t)
            val softTap = if (t < 0.25) sin(2.0 * PI * 920.0 * (i.toDouble() / SAMPLE_RATE.toDouble())) * (1.0 - t * 4.0) * 0.35 else 0.0
            val tone = sin(2.0 * PI * sweepFreq * (i.toDouble() / SAMPLE_RATE.toDouble()))
            val combined = (tone * 0.78 + softTap) * env * amplitudeGain
            pcm[i] = (combined * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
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
            delay(190L)
            track.stop()
            track.release()
        } catch (_: Throwable) {
        }
    }
}
