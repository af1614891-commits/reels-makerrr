package com.ahmed.reelscutterstudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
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

    private const val OUT_WIDTH = 1080
    private const val OUT_HEIGHT = 1920
    private const val FPS = 30
    private const val AUDIO_SAMPLE_RATE = 44100
    private const val AUDIO_CHANNEL_COUNT = 1

    // Warm Editorial ("النور الهادي") palette tokens
    private val COLOR_BG_PARCHMENT = Color.parseColor("#FAF7F2")
    private val COLOR_BG_SAND = Color.parseColor("#EFE8DC")
    private val COLOR_DARK_EMERALD_BG = Color.parseColor("#0E2A22")
    private val COLOR_INK_SLATE = Color.parseColor("#1E293B")
    private val COLOR_PRIMARY_EMERALD = Color.parseColor("#1B5E4B")
    private val COLOR_ACCENT_GOLD = Color.parseColor("#C59B38")
    private val COLOR_VERSE_GOLD_BRIGHT = Color.parseColor("#F0C964")
    private val COLOR_TERRACOTTA = Color.parseColor("#B45309")
    private val COLOR_CARD_WHITE = Color.parseColor("#FFFFFF")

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

        val outFile = File(exportDir, "${candidate.id}_1080x1920_30fps.mp4")
        val rawVideoFile = File(exportDir, "${candidate.id}_raw_1080x1920.mp4")
        val sfxAudioFile = File(exportDir, "${candidate.id}_sfx.m4a")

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
                setInteger(MediaFormat.KEY_BIT_RATE, 8_000_000)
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

            // Pre-cached Warm Editorial ("النور الهادي") background + GPU-safe paper stipple grain
            val lightBgBitmap = createWarmEditorialBackground(darkMode = false)
            val darkVerseBgBitmap = createWarmEditorialBackground(darkMode = true)
            val argbBuffer = IntArray(OUT_WIDTH * OUT_HEIGHT)
            val nv12Buffer = ByteArray(OUT_WIDTH * OUT_HEIGHT * 3 / 2)

            val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val graphicStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 6f
            }
            val speakerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 5f
            }
            val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val pillBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
            }
            val activeWordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
            }
            val wordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
            }

            var cachedSourceBitmap: Bitmap? = null
            var cachedSampleBucket = Long.MIN_VALUE

            for (frameIdx in 0 until totalFrames) {
                val relMs = (frameIdx * 1000L) / FPS
                val absMs = candidate.startMs + relMs
                val frameTimeUs = frameIdx * frameIntervalUs
                val sampleBucket = absMs / 120L

                if (sampleBucket != cachedSampleBucket) {
                    val fetched = try {
                        retriever.getFrameAtTime(absMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
                    } catch (_: Throwable) {
                        null
                    }
                    if (fetched != null) {
                        cachedSourceBitmap?.recycle()
                        cachedSourceBitmap = fetched
                        cachedSampleBucket = sampleBucket
                    }
                }

                val activeChunk = candidate.chunks.firstOrNull { absMs in it.startMs..it.endMs }
                    ?: candidate.chunks.lastOrNull { it.endMs <= absMs }

                val shrinkRight = activeChunk?.shrinkRightOnEnd == true && absMs >= (activeChunk.endMs - 300L)

                drawWarmEditorialFrame(
                    canvas = canvas,
                    lightBgBitmap = lightBgBitmap,
                    darkVerseBgBitmap = darkVerseBgBitmap,
                    sourceFrame = cachedSourceBitmap,
                    chunk = activeChunk,
                    shrinkRight = shrinkRight,
                    relMs = relMs,
                    absMs = absMs,
                    bitmapPaint = bitmapPaint,
                    graphicStrokePaint = graphicStrokePaint,
                    speakerBorderPaint = speakerBorderPaint,
                    pillPaint = pillPaint,
                    pillBorderPaint = pillBorderPaint,
                    activeWordPaint = activeWordPaint,
                    wordPaint = wordPaint
                )

                fastArgbToNv12Into(canvasBitmap, argbBuffer, nv12Buffer, OUT_WIDTH, OUT_HEIGHT)

                val inIndex = codec.dequeueInputBuffer(10_000L)
                if (inIndex >= 0) {
                    val inputBuf = codec.getInputBuffer(inIndex)
                    inputBuf?.clear()
                    val copyLen = min(nv12Buffer.size, inputBuf?.remaining() ?: 0)
                    inputBuf?.put(nv12Buffer, 0, copyLen)
                    val flags = if (frameIdx == totalFrames - 1) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0
                    codec.queueInputBuffer(inIndex, 0, copyLen, frameTimeUs, flags)
                }

                drainEncoder(codec, muxer, bufferInfo, isVideo = true, currentTrack = videoTrackIndex) { trackIdx, started ->
                    videoTrackIndex = trackIdx
                    muxerStarted = started
                }

                onProgress(((frameIdx + 1).toFloat() / totalFrames.toFloat()) * 0.85f)
            }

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

            cachedSourceBitmap?.recycle()
            lightBgBitmap.recycle()
            darkVerseBgBitmap.recycle()
            canvasBitmap.recycle()

            if (muxerStarted) {
                muxer.stop()
            }
            muxer.release()
            muxer = null
            codec.stop()
            codec.release()
            codec = null

            val sfxCreated = encodeShrinkSfxTrack(
                outputFile = sfxAudioFile,
                candidate = candidate
            )

            muxTracksFinal(
                context = context,
                sourceUri = sourceUri,
                videoOnlyFile = rawVideoFile,
                sfxAudioFile = if (sfxCreated) sfxAudioFile else null,
                finalOutFile = outFile,
                startUs = candidate.startMs * 1000L,
                endUs = candidate.endMs * 1000L
            )

            if (rawVideoFile.exists()) rawVideoFile.delete()
            if (sfxAudioFile.exists()) sfxAudioFile.delete()

            onProgress(1f)
            RenderedClipResult(
                clipId = candidate.id,
                label = "${candidate.id} • ${ReelExtractorEngine.formatTime(candidate.startMs)} - ${ReelExtractorEngine.formatTime(candidate.endMs)} (1080p 30fps • النور الهادي)",
                outputPath = outFile.absolutePath,
                durationSec = maxOf(1L, candidate.durationMs / 1000L)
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

    private fun createWarmEditorialBackground(darkMode: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(OUT_WIDTH, OUT_HEIGHT, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        if (!darkMode) {
            c.drawColor(COLOR_BG_PARCHMENT)

            val emeraldWash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    OUT_WIDTH * 0.85f,
                    OUT_HEIGHT * 0.14f,
                    760f,
                    intArrayOf(Color.parseColor("#241B5E4B"), Color.TRANSPARENT),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            c.drawCircle(OUT_WIDTH * 0.85f, OUT_HEIGHT * 0.14f, 760f, emeraldWash)

            val goldWash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    OUT_WIDTH * 0.16f,
                    OUT_HEIGHT * 0.84f,
                    680f,
                    intArrayOf(Color.parseColor("#2EC59B38"), Color.TRANSPARENT),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            c.drawCircle(OUT_WIDTH * 0.16f, OUT_HEIGHT * 0.84f, 680f, goldWash)
        } else {
            c.drawColor(COLOR_DARK_EMERALD_BG)
            val nightGoldWash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    OUT_WIDTH * 0.5f,
                    OUT_HEIGHT * 0.45f,
                    820f,
                    intArrayOf(Color.parseColor("#33F0C964"), Color.TRANSPARENT),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            c.drawCircle(OUT_WIDTH * 0.5f, OUT_HEIGHT * 0.45f, 820f, nightGoldWash)
        }

        // Subtle architectural grid & stipple paper texture (GPU-safe, no blur)
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (darkMode) Color.parseColor("#14FAF7F2") else Color.parseColor("#121E293B")
            strokeWidth = 2f
        }
        val step = 120f
        var x = step
        while (x < OUT_WIDTH) {
            c.drawLine(x, 0f, x, OUT_HEIGHT.toFloat(), gridPaint)
            x += step
        }
        var y = step
        while (y < OUT_HEIGHT) {
            c.drawLine(0f, y, OUT_WIDTH.toFloat(), y, gridPaint)
            y += step
        }

        val stipplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (darkMode) Color.parseColor("#18FAF7F2") else Color.parseColor("#121E293B")
        }
        var sy = 24f
        while (sy < OUT_HEIGHT) {
            var sx = 24f
            while (sx < OUT_WIDTH) {
                c.drawCircle(sx, sy, 2.2f, stipplePaint)
                sx += 48f
            }
            sy += 48f
        }

        return bmp
    }

    private fun drawWarmEditorialFrame(
        canvas: Canvas,
        lightBgBitmap: Bitmap,
        darkVerseBgBitmap: Bitmap,
        sourceFrame: Bitmap?,
        chunk: CaptionChunk?,
        shrinkRight: Boolean,
        relMs: Long,
        absMs: Long,
        bitmapPaint: Paint,
        graphicStrokePaint: Paint,
        speakerBorderPaint: Paint,
        pillPaint: Paint,
        pillBorderPaint: Paint,
        activeWordPaint: Paint,
        wordPaint: Paint
    ) {
        val isVerse = chunk?.isQuranVerse == true
        canvas.drawBitmap(if (isVerse) darkVerseBgBitmap else lightBgBitmap, 0f, 0f, bitmapPaint)

        val accentColor = if (isVerse) COLOR_VERSE_GOLD_BRIGHT else COLOR_PRIMARY_EMERALD
        val secondaryGold = COLOR_ACCENT_GOLD

        // Aniconic geometric motion indicator (Noor orb & orbit ring, zero emojis)
        val phase = ((relMs % 1800L) / 1800.0) * 2.0 * PI
        graphicStrokePaint.color = accentColor
        val cx = 148f
        val cy = 165f
        val r = 46f
        canvas.drawCircle(cx, cy, r, graphicStrokePaint)
        canvas.drawLine(
            cx,
            cy,
            (cx + cos(phase) * r).toFloat(),
            (cy + sin(phase) * r).toFloat(),
            graphicStrokePaint
        )

        // Static speaker frame (zero zoom jitter), smoothly shrinks right when triggered
        val boxWidth = if (shrinkRight) OUT_WIDTH * 0.56f else OUT_WIDTH * 0.88f
        val boxHeight = OUT_HEIGHT * 0.32f
        val left = if (shrinkRight) (OUT_WIDTH - boxWidth - 48f) else ((OUT_WIDTH - boxWidth) / 2f)
        val top = OUT_HEIGHT * 0.22f
        val speakerRect = RectF(left, top, left + boxWidth, top + boxHeight)

        if (sourceFrame != null && !sourceFrame.isRecycled) {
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
            canvas.drawBitmap(sourceFrame, srcRect, dstRect, bitmapPaint)
            canvas.restore()
        }

        speakerBorderPaint.color = if (isVerse) COLOR_VERSE_GOLD_BRIGHT else secondaryGold
        canvas.drawRoundRect(speakerRect, 36f, 36f, speakerBorderPaint)

        // Kinetic & KaraokeQuote style caption stage (2-4 words, active word spotlight/pill)
        val captionZone = RectF(56f, OUT_HEIGHT * 0.62f, OUT_WIDTH - 56f, OUT_HEIGHT * 0.84f)
        val words = chunk?.words.orEmpty()
        if (words.isNotEmpty() && chunk != null) {
            val span = maxOf(1L, chunk.endMs - chunk.startMs)
            val progressInChunk = ((absMs - chunk.startMs).toFloat() / span.toFloat()).coerceIn(0f, 0.999f)
            val activeIdx = minOf(words.lastIndex, (progressInChunk * words.size).toInt())

            val baseFontSize = if (isVerse) 74f else 72f
            wordPaint.textSize = baseFontSize
            wordPaint.typeface = if (isVerse) Typeface.SERIF else Typeface.SANS_SERIF
            wordPaint.color = if (isVerse) Color.parseColor("#FAF7F2") else COLOR_INK_SLATE

            activeWordPaint.textSize = baseFontSize * 1.12f
            activeWordPaint.typeface = if (isVerse) Typeface.SERIF else Typeface.SANS_SERIF
            activeWordPaint.color = if (isVerse) COLOR_VERSE_GOLD_BRIGHT else COLOR_PRIMARY_EMERALD

            val fullLine = words.joinToString(" ")
            val lineWidth = wordPaint.measureText(fullLine).coerceAtLeast(180f)
            val pillWidth = minOf(OUT_WIDTH - 96f, lineWidth + 72f)
            val pillHeight = 148f
            val pillLeft = (OUT_WIDTH - pillWidth) / 2f
            val pillTop = captionZone.centerY() - pillHeight / 2f
            val pillRect = RectF(pillLeft, pillTop, pillLeft + pillWidth, pillTop + pillHeight)

            pillPaint.color = if (isVerse) Color.parseColor("#99241B05") else Color.parseColor("#E6FFFFFF")
            pillBorderPaint.color = if (isVerse) Color.parseColor("#BFF0C964") else Color.parseColor("#59C59B38")
            canvas.drawRoundRect(pillRect, 32f, 32f, pillPaint)
            canvas.drawRoundRect(pillRect, 32f, 32f, pillBorderPaint)

            val yPos = pillRect.centerY() - ((activeWordPaint.descent() + activeWordPaint.ascent()) / 2f)
            val useHighlight = activeIdx == chunk.highlightWordIndex || isVerse
            canvas.drawText(fullLine, pillRect.centerX(), yPos, if (useHighlight) activeWordPaint else wordPaint)
        }
    }

    private fun encodeShrinkSfxTrack(outputFile: File, candidate: CandidateReel): Boolean {
        val totalSamples = maxOf(1, ((candidate.durationMs / 1000.0) * AUDIO_SAMPLE_RATE).toInt())
        val mixBuffer = DoubleArray(totalSamples)
        val sfxPcm = SoundEffects.generateRightShrinkPcm(durationSec = 0.17, amplitudeGain = 0.48)

        for (chunk in candidate.chunks) {
            if (chunk.shrinkRightOnEnd) {
                val triggerMs = maxOf(candidate.startMs, chunk.endMs - 300L) - candidate.startMs
                val startSample = ((triggerMs / 1000.0) * AUDIO_SAMPLE_RATE).toInt().coerceIn(0, totalSamples - 1)
                for (j in sfxPcm.indices) {
                    val idx = startSample + j
                    if (idx < totalSamples) {
                        mixBuffer[idx] += sfxPcm[j].toDouble() / Short.MAX_VALUE.toDouble()
                    }
                }
            }
        }

        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        return try {
            val format = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                AUDIO_SAMPLE_RATE,
                AUDIO_CHANNEL_COUNT
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var audioTrack = -1
            var started = false
            val info = MediaCodec.BufferInfo()

            val frameSamples = 1024
            var sampleCursor = 0
            var ptsUs = 0L

            while (sampleCursor < totalSamples) {
                val inIdx = encoder.dequeueInputBuffer(10_000L)
                if (inIdx >= 0) {
                    val buf = encoder.getInputBuffer(inIdx)
                    buf?.clear()
                    val count = minOf(frameSamples, totalSamples - sampleCursor)
                    for (i in 0 until count) {
                        val clamped = mixBuffer[sampleCursor + i].coerceIn(-1.0, 1.0)
                        val s = (clamped * Short.MAX_VALUE).toInt().toShort()
                        buf?.putShort(s)
                    }
                    sampleCursor += count
                    val isLast = sampleCursor >= totalSamples
                    val flags = if (isLast) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0
                    encoder.queueInputBuffer(inIdx, 0, count * 2, ptsUs, flags)
                    ptsUs += (count * 1_000_000L) / AUDIO_SAMPLE_RATE
                }

                while (true) {
                    val outIdx = encoder.dequeueOutputBuffer(info, 0L)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (!started) {
                            audioTrack = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            started = true
                        }
                    } else if (outIdx >= 0) {
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        if (outBuf != null && started && audioTrack >= 0 && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            muxer.writeSampleData(audioTrack, outBuf, info)
                        }
                        val eos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        encoder.releaseOutputBuffer(outIdx, false)
                        if (eos) break
                    } else {
                        break
                    }
                }
            }

            if (started) muxer.stop()
            true
        } catch (_: Throwable) {
            false
        } finally {
            try {
                encoder?.stop()
                encoder?.release()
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

    private fun muxTracksFinal(
        context: Context,
        sourceUri: Uri,
        videoOnlyFile: File,
        sfxAudioFile: File?,
        finalOutFile: File,
        startUs: Long,
        endUs: Long
    ) {
        val videoExtractor = MediaExtractor()
        val sourceAudioExtractor = MediaExtractor()
        val sfxExtractor = MediaExtractor()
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

            sourceAudioExtractor.setDataSource(context, sourceUri, null)
            var srcAudioTrack = -1
            for (i in 0 until sourceAudioExtractor.trackCount) {
                val mime = sourceAudioExtractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    srcAudioTrack = i
                    sourceAudioExtractor.selectTrack(i)
                    break
                }
            }

            var sfxTrack = -1
            if (sfxAudioFile != null && sfxAudioFile.exists() && sfxAudioFile.length() > 0L) {
                sfxExtractor.setDataSource(sfxAudioFile.absolutePath)
                for (i in 0 until sfxExtractor.trackCount) {
                    val mime = sfxExtractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("audio/")) {
                        sfxTrack = i
                        sfxExtractor.selectTrack(i)
                        break
                    }
                }
            }

            muxer = MediaMuxer(finalOutFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val dstVideoTrack = muxer.addTrack(videoExtractor.getTrackFormat(vTrack))
            val dstSrcAudioTrack = if (srcAudioTrack >= 0) muxer.addTrack(sourceAudioExtractor.getTrackFormat(srcAudioTrack)) else -1
            val dstSfxTrack = if (sfxTrack >= 0) muxer.addTrack(sfxExtractor.getTrackFormat(sfxTrack)) else -1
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

            if (srcAudioTrack >= 0 && dstSrcAudioTrack >= 0) {
                sourceAudioExtractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                while (true) {
                    val sampleTime = sourceAudioExtractor.sampleTime
                    if (sampleTime < 0L || sampleTime > endUs) break
                    val size = sourceAudioExtractor.readSampleData(buf, 0)
                    if (size < 0) break
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = maxOf(0L, sampleTime - startUs)
                    info.flags = sourceAudioExtractor.sampleFlags
                    muxer.writeSampleData(dstSrcAudioTrack, buf, info)
                    sourceAudioExtractor.advance()
                }
            }

            if (sfxTrack >= 0 && dstSfxTrack >= 0) {
                while (true) {
                    val size = sfxExtractor.readSampleData(buf, 0)
                    if (size < 0) break
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = sfxExtractor.sampleTime
                    info.flags = sfxExtractor.sampleFlags
                    muxer.writeSampleData(dstSfxTrack, buf, info)
                    sfxExtractor.advance()
                }
            }

            muxer.stop()
        } catch (_: Throwable) {
        } finally {
            try {
                videoExtractor.release()
            } catch (_: Throwable) {
            }
            try {
                sourceAudioExtractor.release()
            } catch (_: Throwable) {
            }
            try {
                sfxExtractor.release()
            } catch (_: Throwable) {
            }
            try {
                muxer?.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun fastArgbToNv12Into(
        bitmap: Bitmap,
        argb: IntArray,
        yuv: ByteArray,
        width: Int,
        height: Int
    ) {
        bitmap.getPixels(argb, 0, width, 0, 0, width, height)
        var yIndex = 0
        var uvIndex = width * height

        for (j in 0 until height) {
            val rowOffset = j * width
            val evenRow = (j and 1) == 0
            for (i in 0 until width) {
                val pixel = argb[rowOffset + i]
                val r = (pixel ushr 16) and 0xFF
                val g = (pixel ushr 8) and 0xFF
                val b = pixel and 0xFF

                val y = ((66 * r + 129 * g + 25 * b + 128) ushr 8) + 16
                yuv[yIndex++] = (if (y < 0) 0 else if (y > 255) 255 else y).toByte()

                if (evenRow && (i and 1) == 0) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) ushr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) ushr 8) + 128
                    yuv[uvIndex++] = (if (u < 0) 0 else if (u > 255) 255 else u).toByte()
                    yuv[uvIndex++] = (if (v < 0) 0 else if (v > 255) 255 else v).toByte()
                }
            }
        }
    }
}
