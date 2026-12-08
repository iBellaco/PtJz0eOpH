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
        tenthPickIsAlly: Boolean? = null,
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

            if (visorActive) drawCalibrationOverlay(working!!, config, slotLabels, tenthPickIsAlly)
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
        slotLabels: Map<String, String>,
        tenthPickIsAlly: Boolean?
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
            for (ally in listOf(true, false)) {
                val marker = if (ally) allyPaint else enemyPaint
                if (index == 4 && tenthPickIsAlly == ally) {
                    canvas.drawOval(AdaptiveScreenLayoutEngine.calculateSlotCropRect(
                        bitmap.width, bitmap.height, ally, index, config,
                        preferSelectedAlly = ally
                    ).toRectF(), marker)
                } else {
                    canvas.drawRect(AdaptiveScreenLayoutEngine.calculateSlotNameRect(
                        bitmap.width, bitmap.height, ally, index, config
                    ).toRectF(), marker)
                }
            }
        }

        for (ally in listOf(true, false)) {
            for (region in config.banRegions(ally)) {
                canvas.drawCircle(width * region.x, height * region.y, height * region.radius, banPaint)
            }
        }

        // Label the actual text band for picks 1–9. Only the final pick uses a portrait marker.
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
                val crop = if (index == 4 && tenthPickIsAlly == isAlly)
                    AdaptiveScreenLayoutEngine.calculateSlotCropRect(bitmap.width, bitmap.height, isAlly, index,
                        config, preferSelectedAlly = isAlly)
                else AdaptiveScreenLayoutEngine.calculateSlotNameRect(bitmap.width, bitmap.height, isAlly, index, config)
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

        // Put each detected ban name directly below its own portrait. Do not
        // draw a legend or a background box: the reviewer must be able to
        // associate the name with the exact avatar that was detected.
        fun drawBanLabels(isAlly: Boolean) {
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = max(7f, min(14f, height * .018f))
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
                setShadowLayer(2f, 0f, 0f, Color.BLACK)
            }
            val regions = config.banRegions(isAlly)
            for (index in 0..4) {
                val label = slotLabels["ban_${if (isAlly) "ally" else "enemy"}_$index"]
                    ?.trim()
                    ?.takeIf(String::isNotBlank)
                    ?: continue
                val region = regions.getOrNull(index) ?: continue
                val centerX = width * region.x
                val centerY = height * region.y
                val previousX = regions.getOrNull(index - 1)?.let { width * it.x }
                val nextX = regions.getOrNull(index + 1)?.let { width * it.x }
                val gap = min(
                    previousX?.let { kotlin.math.abs(centerX - it) } ?: Float.MAX_VALUE,
                    nextX?.let { kotlin.math.abs(it - centerX) } ?: Float.MAX_VALUE
                )
                val maxLabelWidth = (gap * .90f).coerceAtLeast(textPaint.textSize * 2f)
                textPaint.textSize = max(7f, min(14f, height * .018f))
                val measured = textPaint.measureText(label)
                if (measured > maxLabelWidth && measured > 0f) {
                    textPaint.textSize = max(7f, textPaint.textSize * maxLabelWidth / measured)
                }
                val fitted = if (textPaint.measureText(label) <= maxLabelWidth) label else {
                    val count = textPaint.breakText(label, true, maxLabelWidth, null)
                    if (count <= 1) label.take(1) else label.take(count - 1) + "…"
                }
                val baseline = centerY + height * region.radius + stroke + textPaint.textSize
                canvas.drawText(fitted, centerX, baseline, textPaint)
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
