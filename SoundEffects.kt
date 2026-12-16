package com.ahmed.reelscutterstudio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

object SoundEffects {

    /**
     * Synthesizes a clean subtle swoosh/whoosh sound effect when the speaker
     * frame collapses/shrinks toward the right edge, with zero external asset dependency.
     */
    suspend fun playRightShrinkSfx() = withContext(Dispatchers.Default) {
        val sampleRate = 22050
        val durationSec = 0.16
        val numSamples = (sampleRate * durationSec).toInt()
        val samples = ShortArray(numSamples)

        for (i in 0 until numSamples) {
            val progress = i.toDouble() / numSamples.toDouble()
            // Smooth envelope: quick rise then smooth decay
            val envelope = sin(PI * progress).let { it * it }
            // Frequency glide from 540 Hz down to 210 Hz for right-collapse feel
            val freq = 540.0 - (330.0 * progress)
            val wave = sin(2.0 * PI * freq * (i.toDouble() / sampleRate.toDouble()))
            samples[i] = (wave * envelope * Short.MAX_VALUE * 0.35).toInt().toShort()
        }

        try {
            val minBufferSize = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufferSize = maxOf(minBufferSize, samples.size * 2)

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
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(samples, 0, samples.size)
            track.play()
            kotlinx.coroutines.delay(190L)
            track.stop()
            track.release()
        } catch (_: Throwable) {
            // Safely ignore audio hardware errors on headless/restricted devices
        }
    }
}
