package com.example.latent.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.Base64
import androidx.camera.core.ImageProxy
import com.example.latent.model.FocusSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class TimelapseCaptureBuffer(private val sessionDir: File) {
    private val frameFiles = mutableListOf<File>()
    private var captureIntervalMs = 1200L
    private var lastCaptureAt = 0L
    private var sequence = 0

    companion object {
        private const val MAX_FRAMES = 96
        private const val TARGET_WIDTH = 540
        private const val TARGET_HEIGHT = 960
    }

    @Synchronized
    fun shouldCaptureNow(nowMillis: Long): Boolean {
        return nowMillis - lastCaptureAt >= captureIntervalMs
    }

    @Synchronized
    fun saveCameraFrame(image: ImageProxy, nowMillis: Long) {
        if (nowMillis - lastCaptureAt < captureIntervalMs) return
        lastCaptureAt = nowMillis
        try {
            val raw = image.toBitmap()
            val rotated = rotateAndCropVertical(raw, image.imageInfo.rotationDegrees)
            if (rotated !== raw) raw.recycle()
            val outFile = File(sessionDir, "f_${"%05d".format(++sequence)}.jpg")
            FileOutputStream(outFile).use { fos ->
                rotated.compress(Bitmap.CompressFormat.JPEG, 82, fos)
            }
            rotated.recycle()
            frameFiles.add(outFile)
            thinIfNeeded()
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun snapshotFramePaths(): List<String> = frameFiles.filter { it.exists() }.map { it.absolutePath }

    @Synchronized
    fun frameCount(): Int = frameFiles.size

    private fun thinIfNeeded() {
        if (frameFiles.size <= MAX_FRAMES) return
        val kept = mutableListOf<File>()
        frameFiles.forEachIndexed { idx, file ->
            if (idx % 2 == 0) {
                kept.add(file)
            } else {
                file.delete()
            }
        }
        frameFiles.clear()
        frameFiles.addAll(kept)
        captureIntervalMs = (captureIntervalMs * 2L).coerceAtMost(30_000L)
    }

    private fun rotateAndCropVertical(src: Bitmap, rotationDegrees: Int): Bitmap {
        val matrix = Matrix().apply {
            if (rotationDegrees != 0) postRotate(rotationDegrees.toFloat())
        }
        val oriented = if (rotationDegrees != 0) {
            Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        } else {
            src
        }

        val targetRatio = TARGET_WIDTH.toFloat() / TARGET_HEIGHT.toFloat()
        val srcRatio = oriented.width.toFloat() / oriented.height.toFloat()
        val cropW: Int
        val cropH: Int
        val cropX: Int
        val cropY: Int
        if (srcRatio > targetRatio) {
            cropH = oriented.height
            cropW = (cropH * targetRatio).toInt().coerceAtMost(oriented.width)
            cropX = (oriented.width - cropW) / 2
            cropY = 0
        } else {
            cropW = oriented.width
            cropH = (cropW / targetRatio).toInt().coerceAtMost(oriented.height)
            cropX = 0
            cropY = (oriented.height - cropH) / 2
        }
        val cropped = Bitmap.createBitmap(oriented, cropX, cropY, cropW, cropH)
        if (oriented !== src) oriented.recycle()
        val scaled = Bitmap.createScaledBitmap(cropped, TARGET_WIDTH, TARGET_HEIGHT, true)
        if (scaled !== cropped) cropped.recycle()
        return scaled
    }
}

object TimelapseRenderer {

    private const val SHARED_FRAME_WIDTH = 240
    private const val SHARED_FRAME_HEIGHT = 426
    private const val MAX_SHARED_FRAMES = 14
    private const val MAX_SHARED_TOTAL_CHARS = 550_000

    /** Compresses up to [maxFrames] keyframes from local files into Base64 JPEGs safe for Firestore (< 1 MB doc). */
    suspend fun encodeSharedFrames(
        session: FocusSession,
        maxFrames: Int = MAX_SHARED_FRAMES,
        width: Int = SHARED_FRAME_WIDTH,
        height: Int = SHARED_FRAME_HEIGHT,
    ): List<String> = withContext(Dispatchers.IO) {
        if (session.sharedFrames.isNotEmpty() && session.framePaths.isEmpty()) {
            return@withContext session.sharedFrames
        }
        val existing = session.framePaths.map(::File).filter { it.exists() }
        if (existing.isEmpty()) return@withContext emptyList()

        val startIdx = (session.trimStartFrac * existing.lastIndex).toInt().coerceIn(0, existing.lastIndex)
        val endIdx = (session.trimEndFrac * existing.lastIndex).toInt().coerceIn(startIdx, existing.lastIndex)
        val trimmed = existing.subList(startIdx, endIdx + 1)
        val step = (trimmed.size.toFloat() / maxFrames).coerceAtLeast(1f)

        val encoded = mutableListOf<String>()
        var totalChars = 0
        var idx = 0f
        while (idx < trimmed.size && encoded.size < maxFrames) {
            runCatching {
                val bmp = BitmapFactory.decodeFile(trimmed[idx.toInt()].absolutePath) ?: return@runCatching
                val scaled = if (bmp.width == width && bmp.height == height) {
                    bmp
                } else {
                    Bitmap.createScaledBitmap(bmp, width, height, true).also {
                        if (it !== bmp) bmp.recycle()
                    }
                }
                val baos = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 62, baos)
                scaled.recycle()
                val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                if (totalChars + b64.length <= MAX_SHARED_TOTAL_CHARS) {
                    encoded.add(b64)
                    totalChars += b64.length
                }
            }
            idx += step
        }
        encoded
    }

    suspend fun loadSessionBitmaps(
        session: FocusSession,
        targetCount: Int = 24,
        width: Int = 540,
        height: Int = 960,
    ): List<Bitmap> = withContext(Dispatchers.IO) {
        val existing = session.framePaths.map(::File).filter { it.exists() }
        if (existing.isNotEmpty()) {
            val step = (existing.size.toFloat() / targetCount).coerceAtLeast(1f)
            val sampled = mutableListOf<Bitmap>()
            var idx = 0f
            while (idx < existing.size && sampled.size < targetCount) {
                BitmapFactory.decodeFile(existing[idx.toInt()].absolutePath)?.let { bmp ->
                    val scaled = if (bmp.width == width && bmp.height == height) bmp
                    else Bitmap.createScaledBitmap(bmp, width, height, true).also {
                        if (it !== bmp) bmp.recycle()
                    }
                    sampled.add(scaled)
                }
                idx += step
            }
            if (sampled.isNotEmpty()) return@withContext sampled
        }

        // Decode cloud-synced timelapse frames for shared Friends / Study Group sessions
        if (session.sharedFrames.isNotEmpty()) {
            val decoded = session.sharedFrames.mapNotNull { b64 ->
                runCatching {
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@mapNotNull null
                    if (bmp.width == width && bmp.height == height) {
                        bmp
                    } else {
                        Bitmap.createScaledBitmap(bmp, width, height, true).also {
                            if (it !== bmp) bmp.recycle()
                        }
                    }
                }.getOrNull()
            }
            if (decoded.isNotEmpty()) return@withContext decoded
        }

        // Fallback: generate rich atmospheric desk/study timelapse sequence for Camera-Off or seeded sessions
        List(targetCount) { i ->
            renderSyntheticStudyFrame(
                seed = session.syntheticSceneSeed,
                tagColorHex = session.tagColorHex,
                progress = i.toFloat() / (targetCount - 1).coerceAtLeast(1),
                width = width,
                height = height,
            )
        }
    }

    fun renderSyntheticStudyFrame(
        seed: Int,
        tagColorHex: Long,
        progress: Float,
        width: Int = 540,
        height: Int = 960,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // Warm low-key studio ambiance shifting slowly over the session ("day-to-night" lamp shift)
        val topPalette = when (seed % 4) {
            0 -> intArrayOf(0xFF1E1914.toInt(), 0xFF14110E.toInt())
            1 -> intArrayOf(0xFF181A1F.toInt(), 0xFF111012.toInt())
            2 -> intArrayOf(0xFF1F1815.toInt(), 0xFF120F0E.toInt())
            else -> intArrayOf(0xFF161B17.toInt(), 0xFF0E0E0D.toInt())
        }
        val bgPaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                topPalette[0], topPalette[1], Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Desk surface & warm lamp glow moving subtly as time passes
        val lampX = width * (0.28f + 0.44f * progress)
        val lampY = height * (0.26f + 0.08f * sin(progress * PI.toFloat()))
        val accentArgb = tagColorHex.toInt()
        val warmGold = 0xFFE8C95F.toInt()

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(
                lampX, lampY, width * 0.85f,
                intArrayOf(
                    Color.argb(65, Color.red(warmGold), Color.green(warmGold), Color.blue(warmGold)),
                    Color.argb(28, Color.red(accentArgb), Color.green(accentArgb), Color.blue(accentArgb)),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(lampX, lampY, width * 0.85f, glowPaint)

        // Stylized desk & laptop / notebook silhouettes shifting subtly like a real timelapse
        val deskTop = height * 0.58f
        val deskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1B1815.toInt()
        }
        canvas.drawRect(0f, deskTop, width.toFloat(), height.toFloat(), deskPaint)

        val deskEdge = Paint().apply {
            color = 0x22F7F3EA
            strokeWidth = 2f
        }
        canvas.drawLine(0f, deskTop, width.toFloat(), deskTop, deskEdge)

        // Minimalist laptop/screen glow
        val screenRect = RectF(width * 0.22f, deskTop - height * 0.16f, width * 0.78f, deskTop - 6f)
        val screenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF24211D.toInt()
        }
        canvas.drawRoundRect(screenRect, 14f, 14f, screenPaint)

        val innerRect = RectF(screenRect.left + 8f, screenRect.top + 8f, screenRect.right - 8f, screenRect.bottom - 8f)
        val codeLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(70, 247, 243, 234)
            strokeWidth = 4f
            strokeCap = Paint.Cap.ROUND
        }
        val lines = 6
        for (l in 0 until lines) {
            val y = innerRect.top + 18f + l * 18f
            val frac = 0.35f + 0.55f * ((sin((progress * 10f + l).toDouble()).toFloat() + 1f) * 0.5f)
            canvas.drawLine(innerRect.left + 12f, y, innerRect.left + (innerRect.width() - 24f) * frac, y, codeLinePaint)
        }

        // Notebook / coffee mug motion arc
        val mugCx = width * (0.76f + 0.03f * cos(progress * 4f * PI.toFloat()))
        val mugCy = deskTop + height * 0.09f
        val mugPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2C2824.toInt() }
        canvas.drawCircle(mugCx, mugCy, width * 0.055f, mugPaint)
        val coffeePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3E2B1E.toInt() }
        canvas.drawCircle(mugCx, mugCy, width * 0.042f, coffeePaint)

        // Notebook pages flipping/progressing
        val bookRect = RectF(width * 0.16f, deskTop + height * 0.06f, width * 0.58f, deskTop + height * 0.22f)
        val bookPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFEAE3D5.toInt() }
        canvas.drawRoundRect(bookRect, 10f, 10f, bookPaint)

        val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x661A1508
            strokeWidth = 3f
            strokeCap = Paint.Cap.ROUND
        }
        val writtenLines = (2 + (progress * 6f).toInt()).coerceAtMost(7)
        for (row in 0 until writtenLines) {
            val ly = bookRect.top + 18f + row * 14f
            if (ly < bookRect.bottom - 12f) {
                canvas.drawLine(bookRect.left + 16f, ly, bookRect.right - 22f, ly, inkPaint)
            }
        }

        return bmp
    }
}
