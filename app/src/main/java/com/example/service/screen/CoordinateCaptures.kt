package com.example.service.screen

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Two Base64 attachments plus the report must remain below Firestore's
// document limit. This bound preserves native pixel dimensions and only
// lowers JPEG quality when the original frame is especially detailed.
private const val COORDINATE_IMAGE_MAX_BYTES = 300_000

internal data class CoordinateCapturePair(
    val snapshot: CalibrationReportSnapshot,
    val marked: CalibrationEvidenceImage.Encoded,
    val clean: CalibrationEvidenceImage.Encoded
)

internal class CoordinateCaptures(
    /** Both images are encoded from the same complete-draft frame. */
    val pair: CoordinateCapturePair
) {
    private val sendLock = Mutex()
    private var sent = false

    suspend fun sendOnce(send: suspend () -> Result<Unit>): Result<Unit> = sendLock.withLock {
        if (sent) return@withLock Result.success(Unit)
        send().also { sent = it.isSuccess }
    }

    val photos: List<String> get() = listOf(pair.marked.base64, pair.clean.base64)

    fun description(language: String): String {
        val dimensions = if (language.equals("pt", ignoreCase = true)) {
            "Dimensões originais: captura 1=${pair.marked.width}x${pair.marked.height}; " +
                "captura 2=${pair.clean.width}x${pair.clean.height}."
        } else {
            "Dimensiones originales: captura 1=${pair.marked.width}x${pair.marked.height}; " +
                "captura 2=${pair.clean.width}x${pair.clean.height}."
        }
        return if (language.equals("pt", ignoreCase = true)) {
            "1. Draft completo: cinco aliados, cinco rivais e banimentos no topo, " +
                "com visor e nomes detectados.\n" +
                "2. O mesmo fotograma original, sem marcações do visor.\n$dimensions"
        } else {
            "1. Draft completo: cinco aliados, cinco rivales y baneos arriba, " +
                "con visor y nombres detectados.\n" +
                "2. El mismo fotograma original, sin marcas del visor.\n$dimensions"
        }
    }
}

/** Both encodings come from one frame so the visor marks can be compared directly. */
internal fun encodeCoordinatePair(frame: CalibrationEvidenceFrame, language: String): CoordinateCapturePair? {
    val snapshot = frame.snapshot ?: return null
    val marked = CalibrationEvidenceImage.encode(frame, snapshot.config, slotLabels = snapshot.evidenceLabels(language),
        tenthPickIsAlly = snapshot.tenthPickIsAlly,
        maxBytes = COORDINATE_IMAGE_MAX_BYTES) ?: return null
    val clean = encodeCleanCoordinates(frame) ?: return null
    return CoordinateCapturePair(snapshot, marked, clean)
}

internal fun encodeCleanCoordinates(frame: CalibrationEvidenceFrame): CalibrationEvidenceImage.Encoded? {
    val snapshot = frame.snapshot ?: return null
    return CalibrationEvidenceImage.encode(frame, snapshot.config, visorActive = false,
        maxBytes = COORDINATE_IMAGE_MAX_BYTES)
}
