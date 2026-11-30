package com.example.latent.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.example.latent.R
import com.example.latent.model.FocusSession
import com.example.latent.model.StickerStyle
import com.example.latent.model.TimerOverlayStyle
import com.example.latent.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.Locale

data class ExportedVideoResult(
    val cacheFile: File,
    val shareUri: Uri,
    val galleryUri: Uri?,
)

object VideoExporter {

    private const val WIDTH = 720
    private const val HEIGHT = 1280
    private const val FPS = 24
    private const val BIT_RATE = 3_500_000

    suspend fun exportSessionVideo(
        context: Context,
        session: FocusSession,
        stickerStyle: StickerStyle,
        timerOverlayStyle: TimerOverlayStyle,
        trimStartFrac: Float,
        trimEndFrac: Float,
        playbackSpeed: Float,
        saveToGallery: Boolean,
    ): Result<ExportedVideoResult> = withContext(Dispatchers.IO) {
        runCatching {
            val rawFrames = TimelapseRenderer.loadSessionBitmaps(
                session = session,
                targetCount = 48,
                width = WIDTH,
                height = HEIGHT,
            )
            val startIdx = (trimStartFrac * rawFrames.lastIndex).toInt().coerceIn(0, rawFrames.lastIndex)
            val endIdx = (trimEndFrac * rawFrames.lastIndex).toInt().coerceIn(startIdx, rawFrames.lastIndex)
            val trimmed = rawFrames.subList(startIdx, endIdx + 1)

            val baseClipSec = 10f * (trimEndFrac - trimStartFrac).coerceAtLeast(0.1f)
            val finalDurationSec = (baseClipSec / playbackSpeed.coerceIn(0.5f, 3.0f)).coerceIn(1.5f, 20f)
            val totalOutputFrames = (finalDurationSec * FPS).toInt().coerceAtLeast(24)

            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(exportDir, "latent_${session.id}_${System.currentTimeMillis()}.mp4")

            val serifTypeface = ResourcesCompat.getFont(context, R.font.gambarino_regular) ?: Typeface.SERIF
            val sansTypeface = ResourcesCompat.getFont(context, R.font.instrument_sans_variable) ?: Typeface.SANS_SERIF
            val monoTypeface = ResourcesCompat.getFont(context, R.font.commit_mono_regular) ?: Typeface.MONOSPACE

            encodeFramesToMp4(
                outFile = outFile,
                frames = trimmed,
                totalOutputFrames = totalOutputFrames,
                session = session,
                stickerStyle = stickerStyle,
                timerOverlayStyle = timerOverlayStyle,
                serif = serifTypeface,
                sans = sansTypeface,
                mono = monoTypeface,
            )

            rawFrames.forEach { if (!it.isRecycled) it.recycle() }

            val galleryUri = if (saveToGallery) saveMp4ToMediaStore(context, outFile, session) else null
            val shareUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile,
            )
            ExportedVideoResult(
                cacheFile = outFile,
                shareUri = shareUri,
                galleryUri = galleryUri,
            )
        }
    }

    private fun encodeFramesToMp4(
        outFile: File,
        frames: List<Bitmap>,
        totalOutputFrames: Int,
        session: FocusSession,
        stickerStyle: StickerStyle,
        timerOverlayStyle: TimerOverlayStyle,
        serif: Typeface,
        sans: Typeface,
        mono: Typeface,
    ) {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = codec.createInputSurface()
        codec.start()

        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false
        val bufferInfo = MediaCodec.BufferInfo()

        fun drainEncoder(endOfStream: Boolean) {
            if (endOfStream) codec.signalEndOfInputStream()
            while (true) {
                val idx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    idx == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) break
                    idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    idx >= 0 -> {
                        val encoded = codec.getOutputBuffer(idx)
                        if (encoded != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0 && muxerStarted) {
                            encoded.position(bufferInfo.offset)
                            encoded.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, encoded, bufferInfo)
                        }
                        codec.releaseOutputBuffer(idx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }
        }

        try {
            val srcRect = Rect(0, 0, WIDTH, HEIGHT)
            val dstRect = RectF(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat())

            for (frameIdx in 0 until totalOutputFrames) {
                val frac = frameIdx.toFloat() / (totalOutputFrames - 1).coerceAtLeast(1)
                val bmpIdx = (frac * (frames.size - 1)).toInt().coerceIn(0, frames.lastIndex)
                val frameBitmap = frames[bmpIdx]

                val canvas = inputSurface.lockCanvas(null)
                try {
                    canvas.drawBitmap(frameBitmap, srcRect, dstRect, null)
                    drawScrim(canvas)
                    val hasTimer = timerOverlayStyle != TimerOverlayStyle.NONE
                    val hasSticker = stickerStyle != StickerStyle.NONE
                    drawTimerOverlay(canvas, timerOverlayStyle, session, frac, sans, mono, hasSticker)
                    drawStickerOverlay(canvas, stickerStyle, session, serif, sans, mono, hasTimer)
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }
                drainEncoder(false)
            }
            drainEncoder(true)
        } finally {
            try { codec.stop() } catch (_: Exception) {}
            try { codec.release() } catch (_: Exception) {}
            try { inputSurface.release() } catch (_: Exception) {}
            if (muxerStarted) {
                try { muxer.stop() } catch (_: Exception) {}
            }
            try { muxer.release() } catch (_: Exception) {}
        }
    }

    private fun drawScrim(canvas: Canvas) {
        val scrim = Paint().apply {
            color = 0x3A000000
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), scrim)
    }

    private fun drawStickerOverlay(
        canvas: Canvas,
        style: StickerStyle,
        session: FocusSession,
        serif: Typeface,
        sans: Typeface,
        mono: Typeface,
        hasTimer: Boolean,
    ) {
        if (style == StickerStyle.NONE) return
        val paper = 0xFFF7F3EA.toInt()
        val cx = WIDTH / 2f
        var y = HEIGHT * if (hasTimer) 0.62f else 0.50f

        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = paper
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(sans, Typeface.BOLD)
            textSize = 24f
            letterSpacing = 0.18f
            setShadowLayer(12f, 0f, 2f, 0x88000000.toInt())
        }
        val durPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = paper
            textAlign = Paint.Align.CENTER
            typeface = serif
            textSize = 68f
            setShadowLayer(14f, 0f, 3f, 0x88000000.toInt())
        }
        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xDDF7F3EA.toInt()
            textAlign = Paint.Align.CENTER
            typeface = mono
            textSize = 20f
            setShadowLayer(10f, 0f, 2f, 0x88000000.toInt())
        }
        val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE8C95F.toInt()
            textAlign = Paint.Align.CENTER
            typeface = serif
            textSize = 28f
            setShadowLayer(10f, 0f, 2f, 0x88000000.toInt())
        }

        val durStr = Formatters.formatHoursMinutes((session.durationSeconds / 60).coerceAtLeast(1))
        val showTag = style in listOf(StickerStyle.CLASSIC, StickerStyle.TAG_DURATION, StickerStyle.TAG)
        val showDur = style in listOf(StickerStyle.CLASSIC, StickerStyle.TAG_DURATION, StickerStyle.DURATION_DATE, StickerStyle.DURATION)
        val showDate = style in listOf(StickerStyle.CLASSIC, StickerStyle.DURATION_DATE)

        if (showTag) {
            canvas.drawText(session.tag.uppercase(Locale.US), cx, y, tagPaint)
            y += 66f
        }
        if (showDur) {
            canvas.drawText(durStr, cx, y, durPaint)
            y += 40f
        }
        if (showDate) {
            canvas.drawText(session.dateLabel, cx, y, datePaint)
            y += 42f
        }
        canvas.drawText("Latent.", cx, y, markPaint)
    }

    private fun drawTimerOverlay(
        canvas: Canvas,
        style: TimerOverlayStyle,
        session: FocusSession,
        frac: Float,
        sans: Typeface,
        mono: Typeface,
        hasSticker: Boolean,
    ) {
        if (style == TimerOverlayStyle.NONE) return
        val cx = WIDTH / 2f
        val cy = HEIGHT * if (hasSticker) 0.20f else 0.24f
        val elapsed = (session.durationSeconds * frac).toInt()
        val remaining = (session.durationSeconds - elapsed).coerceAtLeast(0)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF7F3EA.toInt()
            textAlign = Paint.Align.CENTER
            typeface = mono
            textSize = 54f
            setShadowLayer(12f, 0f, 2f, 0x88000000.toInt())
        }

        when (style) {
            TimerOverlayStyle.STOPWATCH -> {
                canvas.drawText(Formatters.formatClockCompact(elapsed), cx, cy, textPaint)
            }
            TimerOverlayStyle.TIMER -> {
                canvas.drawText(Formatters.formatClockCompact(remaining), cx, cy, textPaint)
            }
            TimerOverlayStyle.CLOCK -> {
                val (t, ampm) = Formatters.formatWallClock(session.startedAtMillis + elapsed * 1000L)
                canvas.drawText("$t $ampm", cx, cy, textPaint.apply { textSize = 46f })
            }
            TimerOverlayStyle.RING -> {
                val radius = 112f
                val bgRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = 6f
                    color = 0x33F7F3EA
                }
                val fgRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = 6f
                    strokeCap = Paint.Cap.ROUND
                    color = 0xFFF7F3EA.toInt()
                }
                canvas.drawCircle(cx, cy, radius, bgRing)
                val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
                canvas.drawArc(oval, -90f, 360f * (1f - frac), false, fgRing)
                canvas.drawText(Formatters.formatHms(remaining), cx, cy + 16f, textPaint.apply {
                    textSize = 36f
                    typeface = sans
                })
            }
            TimerOverlayStyle.NONE -> Unit
        }
    }

    private fun saveMp4ToMediaStore(context: Context, file: File, session: FocusSession): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "Latent_${session.tag}_${session.id}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Latent")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { out ->
            FileInputStream(file).use { input -> input.copyTo(out) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        return uri
    }
}
