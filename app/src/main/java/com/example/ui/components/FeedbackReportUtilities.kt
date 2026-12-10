package com.example.ui.components

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import com.example.data.remote.model.FeedbackReport
import java.util.Locale

/** Shared presentation helpers for a player's own feedback cards. */
fun getFeedbackCategory(report: FeedbackReport): String {
    val rawType = report.type.trim().uppercase(Locale.US)
    val description = report.cleanDescription.ifEmpty { report.description }
    val title = report.title

    return when {
        rawType in listOf("PAGO", "PAYMENT", "PAGAMENTO") -> "PAGO"
        rawType in listOf("SUSCRIPCION", "SUSCRIPCIÓN", "SUBSCRIPTION", "ASSINATURA") -> "SUBSCRIPTION"
        com.example.data.SupportConversationPolicy.isSponsor(rawType) -> "PATROCINADOR"
        rawType == "STREAMER" -> "STREAMER"
        rawType == "PREMIUM" -> "PREMIUM"
        rawType == "DIAGNOSTICO" -> "DIAGNOSTIC"
        rawType == "CRASHEO" -> "CRASH"
        rawType in listOf("COORDENADAS", "CALIBRACION", "CALIBRAÇÃO") -> "CALIBRATION"
        rawType in listOf("BUG", "ERROR", "BUG_REPORT", "BUG / ERROR") -> "BUG"
        rawType in listOf("BUILD_SUGGESTION", "BUILD", "SUGERIR BUILD", "SUGERENCIA DE BUILD") ||
            parseBuildSuggestionFromText(description, title) != null -> "BUILD"
        rawType == "VERIFICAR" -> "VERIFY"
        rawType in listOf("SOPORTE", "SUPPORT", "TICKET", "AYUDA", "REPORTE", "REPORT") -> "SUPPORT"
        else -> "SUGGESTION"
    }
}

/** Saves an image that belongs to the current user's feedback card. */
internal fun saveFeedbackBitmapToGallery(context: Context, bitmap: Bitmap) {
    try {
        val filename = "WR_Feedback_${System.currentTimeMillis()}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/WildRiftFeedback")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val imageUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (imageUri != null) {
                resolver.openOutputStream(imageUri)?.use { output ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
                }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(imageUri, values, null, null)
                Toast.makeText(context, com.example.util.appTr(" Captura guardada en Galería (Imágenes)"), Toast.LENGTH_SHORT).show()
                return
            }
        } else {
            val pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            val directory = java.io.File(pictures, "WildRiftFeedback")
            if (!directory.exists()) directory.mkdirs()
            val imageFile = java.io.File(directory, filename)
            java.io.FileOutputStream(imageFile).use { output ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            }
            android.media.MediaScannerConnection.scanFile(
                context,
                arrayOf(imageFile.absolutePath),
                arrayOf("image/png"),
                null
            )
            Toast.makeText(context, com.example.util.appTr(" Captura guardada en Galería (Imágenes)"), Toast.LENGTH_SHORT).show()
            return
        }
    } catch (error: Exception) {
        Toast.makeText(context, com.example.util.appTr("Error al guardar imagen: ${error.localizedMessage ?: "Error desconocido"}"), Toast.LENGTH_SHORT).show()
    }
}
