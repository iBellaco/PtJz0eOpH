package com.example.service.screen

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min

/**
 * Creates a bounded administrator-only evidence image from an actual captured
 * screen frame. The frame can be the literal MediaProjection capture taken at
 * send time or the scanner's last processed frame when screen capture is not
 * available. In both cases the calibration geometry is drawn on top so the
 * reviewer can compare the saved coordinates with what the visor used.
 */
internal object CalibrationEvidenceImage {
    private const val MAX_BYTES = 420_000

    data class Encoded(
        val base64: String,
        val width: Int,
        val height: Int,
        val ageMs: Long,
        val sha256: String
    )

    fun encode(
        frame: CalibrationEvidenceFrame,
        config: VisionCalibrationConfig,
        visorActive: Boolean = true,
        slotLabels: Map<String, String> = emptyMap(),
        maxBytes: Int = MAX_BYTES
    ): Encoded? {
        val source = frame.bitmap
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return null

        var working: Bitmap? = null
        return try {
            // Keep the captured frame's exact dimensions. The attachment may
            // lower JPEG quality to stay within the Firestore byte budget,
            // but it must never resize the evidence sent to the reviewer.
            working = source.copy(Bitmap.Config.ARGB_8888, true) ?: return null
            if (working!!.width != source.width || working!!.height != source.height) return null

            if (visorActive) drawCalibrationOverlay(working!!, config, slotLabels)
            val bytes = compressBounded(working!!, maxBytes)
            if (bytes.isEmpty() || bytes.size > maxBytes) return null
            val age = (android.os.SystemClock.elapsedRealtime() - frame.capturedAtElapsedMs).coerceAtLeast(0L)
            Encoded(
                base64 = Base64.encodeToString(bytes, Base64.NO_WRAP),
                width = working!!.width,
                height = working!!.height,
                ageMs = age,
                sha256 = sha256(bytes)
            )
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { working?.recycle() }
        }
    }

    private fun drawCalibrationOverlay(
        bitmap: Bitmap,
        config: VisionCalibrationConfig,
        slotLabels: Map<String, String>
    ) {
        val canvas = Canvas(bitmap)
        val width = bitmap.width.toFloat()
        val height = bitmap.height.toFloat()
        val stroke = max(2f, min(width, height) * 0.0022f)

        fun paint(color: Int, style: Paint.Style = Paint.Style.STROKE): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.style = style
            this.strokeWidth = stroke
        }

        val allyPaint = paint(Color.rgb(0, 235, 220))
        val enemyPaint = paint(Color.rgb(255, 78, 112))
        val banPaint = paint(Color.rgb(255, 201, 83))

        for (index in 0..4) {
            canvas.drawOval(
                AdaptiveScreenLayoutEngine.calculateSlotCropRect(bitmap.width, bitmap.height, true, index, config).toRectF(),
                allyPaint
            )
            canvas.drawOval(
                AdaptiveScreenLayoutEngine.calculateSlotCropRect(bitmap.width, bitmap.height, false, index, config).toRectF(),
                enemyPaint
            )
        }

        for (ally in listOf(true, false)) {
            for (region in config.banRegions(ally)) {
                canvas.drawCircle(width * region.x, height * region.y, height * region.radius, banPaint)
            }
        }

        // Label the crop above its rim so the original portrait and game title remain visible.
        fun drawSlotLabels(isAlly: Boolean) {
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = Color.WHITE
                textSize = max(9f, min(20f, height * .016f))
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                textAlign = if (isAlly) Paint.Align.LEFT else Paint.Align.RIGHT
                setShadowLayer(2f, 0f, 0f, Color.BLACK)
            }
            val background = paint(Color.argb(170, 5, 10, 20), Paint.Style.FILL)
            for (index in 0..4) {
                val label = slotLabels["${if (isAlly) "ally" else "enemy"}_$index"] ?: continue
                val crop = AdaptiveScreenLayoutEngine.calculateSlotCropRect(bitmap.width, bitmap.height, isAlly, index, config)
                val x = if (isAlly) crop.left.toFloat() else crop.right.toFloat()
                val available = if (isAlly) width - x else x
                val count = textPaint.breakText(label, true, available.coerceAtLeast(0f), null)
                val text = label.take(count)
                val baseline = crop.top - stroke - textPaint.descent()
                val length = textPaint.measureText(text)
                val left = if (isAlly) x else x - length
                canvas.drawRect(left, baseline + textPaint.ascent(), left + length, baseline + textPaint.descent(), background)
                canvas.drawText(text, x, baseline, textPaint)
            }
        }
        drawSlotLabels(true)
        drawSlotLabels(false)

        // Ban portraits live in a narrow top row, so a full name below every
        // circle would overlap its neighbor. Keep the slot order explicit in
        // two compact legends: BA1..BA5 and BR1..BR5 map to the gold circles.
        fun drawBanLabels(isAlly: Boolean) {
            val prefix = if (isAlly) "BA" else "BR"
            val entries = (0..4).mapNotNull { index ->
                slotLabels["ban_${if (isAlly) "ally" else "enemy"}_$index"]
                    ?.takeIf(String::isNotBlank)
                    ?.let { "$prefix${index + 1}: $it" }
            }
            if (entries.isEmpty()) return

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = max(8f, min(16f, height * .014f))
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setShadowLayer(2f, 0f, 0f, Color.BLACK)
            }
            val maxWidth = width * .47f
            val lines = mutableListOf<String>()
            var current = ""
            entries.joinToString(" · ").split(" ").forEach { word ->
                val candidate = if (current.isBlank()) word else "$current $word"
                if (current.isNotBlank() && textPaint.measureText(candidate) > maxWidth) {
                    lines += current
                    current = word
                } else {
                    current = candidate
                }
            }
            if (current.isNotBlank()) lines += current
            if (lines.isEmpty()) return

            val lineHeight = textPaint.textSize * 1.25f
            val boxLeft = if (isAlly) stroke * 2f else width * .51f
            val boxRight = if (isAlly) width * .49f else width - stroke * 2f
            val boxTop = (height * .105f).coerceAtMost(height - lineHeight * lines.size - stroke * 2f)
            val boxBottom = boxTop + lineHeight * lines.size + stroke * 2f
            val background = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(185, 5, 10, 20)
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(boxLeft, boxTop, boxRight, boxBottom, stroke * 2f, stroke * 2f, background)
            lines.forEachIndexed { lineIndex, line ->
                canvas.drawText(line, boxLeft + stroke * 2f,
                    boxTop + stroke + textPaint.textSize + lineIndex * lineHeight, textPaint)
            }
        }
        drawBanLabels(true)
        drawBanLabels(false)
    }

    private fun compressBounded(bitmap: Bitmap, maxBytes: Int): ByteArray {
        var quality = 82
        var bytes = ByteArray(0)
        // Keep the attachment bounded for Firestore while preserving the
        // original width and height. Lowering JPEG quality is preferable to
        // silently resizing or dropping the evidence.
        while (quality >= 2) {
            ByteArrayOutputStream().use { output ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
                bytes = output.toByteArray()
            }
            if (bytes.size <= maxBytes) return bytes
            quality = if (quality > 22) quality - 10 else quality - 2
        }
        return bytes
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { byte -> "%02x".format(byte) }

    private fun android.graphics.Rect.toRectF() = RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
}
