package com.ahmed.reelscutterstudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

object VideoRenderEngine {

    private const val OUT_WIDTH = 720
    private const val OUT_HEIGHT = 1280
    private const val FPS = 24

    fun getSourceDurationMs(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val raw = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            raw?.toLongOrNull() ?: 60_000L
        } catch (_: Throwable) {
            60_000L
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Renders a real 9:16 MP4 reel file combining extracted video frames (with static speaker box,
     * right-edge shrink indicator, non-emoji speech motion graphic, and 2-4 word captions/verse highlight)
     * plus muxed audio from the selected segment.
     */
    suspend fun renderCandidateToMp4(
        context: Context,
        sourceUri: Uri,
        candidate: CandidateReel,
        onProgress: (Float) -> Unit
    ): RenderedClipResult = withContext(Dispatchers.IO) {
        val exportDir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir,
            "ReelsCutterStudio"
        ).apply { mkdirs() }

        val outFile = File(exportDir, "${candidate.id}_9x16.mp4")
        val rawVideoFile = File(exportDir, "${candidate.id}_raw_9x16.mp4")

        val retriever = MediaMetadataRetriever()
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null

        try {
            retriever.setDataSource(context, sourceUri)

            val durationUs = candidate.durationMs * 1000L
            val totalFrames = maxOf(1, ((candidate.durationMs / 1000.0) * FPS).toInt())
            val frameIntervalUs = 1_000_000L / FPS

            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, OUT_WIDTH, OUT_HEIGHT).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, 4_500_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            muxer = MediaMuxer(rawVideoFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var videoTrackIndex = -1
            var muxerStarted = false

            val bufferInfo = MediaCodec.BufferInfo()
            val canvasBitmap = Bitmap.createBitmap(OUT_WIDTH, OUT_HEIGHT, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(canvasBitmap)

            for (frameIdx in 0 until totalFrames) {
                val relMs = (frameIdx * 1000L) / FPS
                val absMs = candidate.startMs + relMs
                val frameTimeUs = frameIdx * frameIntervalUs

                val sourceFrame = try {
                    retriever.getFrameAtTime(absMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
                } catch (_: Throwable) {
                    null
                }

                val activeChunk = candidate.chunks.firstOrNull { absMs in it.startMs..it.endMs }
                    ?: candidate.chunks.lastOrNull { it.endMs <= absMs }

                val shrinkRight = activeChunk?.shrinkRightOnEnd == true && absMs >= (activeChunk.endMs - 260L)

                drawReelFrame(
                    canvas = canvas,
                    sourceFrame = sourceFrame,
                    chunk = activeChunk,
                    shrinkRight = shrinkRight,
                    relMs = relMs
                )
                sourceFrame?.recycle()

                val nv12 = argbToNv12(canvasBitmap, OUT_WIDTH, OUT_HEIGHT)
                val inIndex = codec.dequeueInputBuffer(10_000L)
                if (inIndex >= 0) {
                    val inputBuf = codec.getInputBuffer(inIndex)
                    inputBuf?.clear()
                    val copyLen = min(nv12.size, inputBuf?.remaining() ?: 0)
                    inputBuf?.put(nv12, 0, copyLen)
                    val flags = if (frameIdx == totalFrames - 1) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0
                    codec.queueInputBuffer(inIndex, 0, copyLen, frameTimeUs, flags)
                }

                drainEncoder(codec, muxer, bufferInfo, isVideo = true, currentTrack = videoTrackIndex) { trackIdx, started ->
                    videoTrackIndex = trackIdx
                    muxerStarted = started
                }

                onProgress(((frameIdx + 1).toFloat() / totalFrames.toFloat()) * 0.85f)
            }

            // Signal end of stream if not already sent
            val eosInIndex = codec.dequeueInputBuffer(10_000L)
            if (eosInIndex >= 0) {
                codec.queueInputBuffer(eosInIndex, 0, 0, durationUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }

            var eosReached = false
            while (!eosReached) {
                val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (!muxerStarted) {
                        videoTrackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                } else if (outIndex >= 0) {
                    val outBuf = codec.getOutputBuffer(outIndex)
                    if (outBuf != null && muxerStarted && videoTrackIndex >= 0 && bufferInfo.size > 0) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(videoTrackIndex, outBuf, bufferInfo)
                    }
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        eosReached = true
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                } else if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    break
                }
            }

            canvasBitmap.recycle()
            if (muxerStarted) {
                muxer.stop()
            }
            muxer.release()
            muxer = null
            codec.stop()
            codec.release()
            codec = null

            // Attempt to mux audio track from original video segment into final output file
            muxAudioIfPresent(context, sourceUri, rawVideoFile, outFile, candidate.startMs * 1000L, candidate.endMs * 1000L)
            if (outFile.exists() && outFile.length() > 0L) {
                if (rawVideoFile.exists()) rawVideoFile.delete()
            } else if (rawVideoFile.exists()) {
                rawVideoFile.renameTo(outFile)
            }

            onProgress(1f)
            RenderedClipResult(
                clipId = candidate.id,
                label = "${candidate.id} • ${ReelExtractorEngine.formatTime(candidate.startMs)} - ${ReelExtractorEngine.formatTime(candidate.endMs)}",
                outputPath = outFile.absolutePath,
                durationSec = max(1L, candidate.durationMs / 1000L)
            )
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
            try {
                codec?.stop()
                codec?.release()
            } catch (_: Throwable) {
            }
            try {
                muxer?.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun drainEncoder(
        codec: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        isVideo: Boolean,
        currentTrack: Int,
        onTrackState: (Int, Boolean) -> Unit
    ) {
        var track = currentTrack
        var started = track >= 0
        while (true) {
            val outIndex = codec.dequeueOutputBuffer(bufferInfo, 0L)
            if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (!started && isVideo) {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    started = true
                    onTrackState(track, true)
                }
            } else if (outIndex >= 0) {
                val outBuf = codec.getOutputBuffer(outIndex)
                if (outBuf != null && started && track >= 0 && bufferInfo.size > 0) {
                    outBuf.position(bufferInfo.offset)
                    outBuf.limit(bufferInfo.offset + bufferInfo.size)
                    muxer.writeSampleData(track, outBuf, bufferInfo)
                }
                val eos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                codec.releaseOutputBuffer(outIndex, false)
                if (eos) break
            } else {
                break
            }
        }
    }

    private fun muxAudioIfPresent(
        context: Context,
        sourceUri: Uri,
        videoOnlyFile: File,
        finalOutFile: File,
        startUs: Long,
        endUs: Long
    ) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null

        try {
            videoExtractor.setDataSource(videoOnlyFile.absolutePath)
            var vTrack = -1
            for (i in 0 until videoExtractor.trackCount) {
                val mime = videoExtractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) {
                    vTrack = i
                    videoExtractor.selectTrack(i)
                    break
                }
            }
            if (vTrack < 0) return

            audioExtractor.setDataSource(context, sourceUri, null)
            var aTrack = -1
            for (i in 0 until audioExtractor.trackCount) {
                val mime = audioExtractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    aTrack = i
                    audioExtractor.selectTrack(i)
                    break
                }
            }

            muxer = MediaMuxer(finalOutFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val dstVideoTrack = muxer.addTrack(videoExtractor.getTrackFormat(vTrack))
            val dstAudioTrack = if (aTrack >= 0) muxer.addTrack(audioExtractor.getTrackFormat(aTrack)) else -1
            muxer.start()

            val buf = ByteBuffer.allocate(512 * 1024)
            val info = MediaCodec.BufferInfo()

            while (true) {
                val size = videoExtractor.readSampleData(buf, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = videoExtractor.sampleTime
                info.flags = videoExtractor.sampleFlags
                muxer.writeSampleData(dstVideoTrack, buf, info)
                videoExtractor.advance()
            }

            if (aTrack >= 0 && dstAudioTrack >= 0) {
                audioExtractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                while (true) {
                    val sampleTime = audioExtractor.sampleTime
                    if (sampleTime < 0L || sampleTime > endUs) break
                    val size = audioExtractor.readSampleData(buf, 0)
                    if (size < 0) break
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = maxOf(0L, sampleTime - startUs)
                    info.flags = audioExtractor.sampleFlags
                    muxer.writeSampleData(dstAudioTrack, buf, info)
                    audioExtractor.advance()
                }
            }

            muxer.stop()
        } catch (_: Throwable) {
            // If audio track cannot be muxed directly, caller keeps videoOnlyFile
        } finally {
            try {
                videoExtractor.release()
            } catch (_: Throwable) {
            }
            try {
                audioExtractor.release()
            } catch (_: Throwable) {
            }
            try {
                muxer?.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun drawReelFrame(
        canvas: Canvas,
        sourceFrame: Bitmap?,
        chunk: CaptionChunk?,
        shrinkRight: Boolean,
        relMs: Long
    ) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, OUT_HEIGHT.toFloat(),
                intArrayOf(Color.parseColor("#090E1A"), Color.parseColor("#101A2E"), Color.parseColor("#070B14")),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, OUT_WIDTH.toFloat(), OUT_HEIGHT.toFloat(), bgPaint)

        // Non-emoji geometric motion accent aligned with speech cadence
        val phase = ((relMs % 2000L) / 2000.0) * 2.0 * PI
        val graphicPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (chunk?.isQuranVerse == true) Color.parseColor("#FBBF24") else Color.parseColor("#38BDF8")
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        val cx = 96f
        val cy = 110f
        val r = 34f
        canvas.drawCircle(cx, cy, r, graphicPaint)
        canvas.drawLine(
            cx,
            cy,
            (cx + cos(phase) * r).toFloat(),
            (cy + sin(phase) * r).toFloat(),
            graphicPaint
        )

        // Large static speaker box (no zoom oscillation; shrinks right when triggered)
        val boxWidth = if (shrinkRight) OUT_WIDTH * 0.56f else OUT_WIDTH * 0.88f
        val boxHeight = OUT_HEIGHT * 0.34f
        val left = if (shrinkRight) (OUT_WIDTH - boxWidth - 32f) else ((OUT_WIDTH - boxWidth) / 2f)
        val top = OUT_HEIGHT * 0.24f
        val speakerRect = RectF(left, top, left + boxWidth, top + boxHeight)

        if (sourceFrame != null) {
            val srcW = sourceFrame.width.toFloat()
            val srcH = sourceFrame.height.toFloat()
            val scale = maxOf(speakerRect.width() / srcW, speakerRect.height() / srcH)
            val drawW = srcW * scale
            val drawH = srcH * scale
            val srcRect = Rect(0, 0, sourceFrame.width, sourceFrame.height)
            val dstRect = RectF(
                speakerRect.centerX() - drawW / 2f,
                speakerRect.centerY() - drawH / 2f,
                speakerRect.centerX() + drawW / 2f,
                speakerRect.centerY() + drawH / 2f
            )
            canvas.save()
            canvas.clipRect(speakerRect)
            canvas.drawBitmap(sourceFrame, srcRect, dstRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            canvas.restore()
        }

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (chunk?.isQuranVerse == true) Color.parseColor("#F59E0B") else Color.parseColor("#38BDF8")
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        canvas.drawRoundRect(speakerRect, 24f, 24f, borderPaint)

        // 2-4 word caption box with Quran verse highlight styling
        val captionRect = RectF(44f, OUT_HEIGHT * 0.66f, OUT_WIDTH - 44f, OUT_HEIGHT * 0.82f)
        val capBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (chunk?.isQuranVerse == true) Color.parseColor("#2B1C05") else Color.parseColor("#111827")
        }
        canvas.drawRoundRect(captionRect, 22f, 22f, capBg)

        val words = chunk?.words.orEmpty()
        if (words.isNotEmpty()) {
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (chunk?.isQuranVerse == true) Color.parseColor("#FDE68A") else Color.WHITE
                textSize = 44f
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
            }
            val lineText = words.joinToString(" ")
            val yPos = captionRect.centerY() - ((textPaint.descent() + textPaint.ascent()) / 2f)
            canvas.drawText(lineText, captionRect.centerX(), yPos, textPaint)
        }
    }

    private fun argbToNv12(bitmap: Bitmap, width: Int, height: Int): ByteArray {
        val argb = IntArray(width * height)
        bitmap.getPixels(argb, 0, width, 0, 0, width, height)

        val yuv = ByteArray(width * height * 3 / 2)
        var yIndex = 0
        var uvIndex = width * height

        for (j in 0 until height) {
            for (i in 0 until width) {
                val pixel = argb[j * width + i]
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF

                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                yuv[yIndex++] = y.coerceIn(0, 255).toByte()

                if (j % 2 == 0 && i % 2 == 0) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    yuv[uvIndex++] = u.coerceIn(0, 255).toByte()
                    yuv[uvIndex++] = v.coerceIn(0, 255).toByte()
                }
            }
        }
        return yuv
    }
}
