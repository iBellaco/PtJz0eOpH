package com.example.service.screen

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val COORDINATE_IMAGE_MAX_BYTES = 190_000

internal data class CoordinateCapturePair(
    val snapshot: CalibrationReportSnapshot,
    val marked: CalibrationEvidenceImage.Encoded,
    val clean: CalibrationEvidenceImage.Encoded
)

internal class CoordinateCaptures(
    val initial: CoordinateCapturePair,
    val complete: CalibrationEvidenceImage.Encoded
) {
    private val sendLock = Mutex()
    private var sent = false

    suspend fun sendOnce(send: suspend () -> Result<Unit>): Result<Unit> = sendLock.withLock {
        if (sent) return@withLock Result.success(Unit)
        send().also { sent = it.isSuccess }
    }

    val photos: List<String> get() = listOf(initial.marked.base64, initial.clean.base64, complete.base64)

    fun description(language: String): String {
        val dimensions = if (language.equals("pt", ignoreCase = true)) {
            "Dimensões originais: captura 1=${initial.marked.width}x${initial.marked.height}; " +
                "captura 2=${initial.clean.width}x${initial.clean.height}; " +
                "captura 3=${complete.width}x${complete.height}."
        } else {
            "Dimensiones originales: captura 1=${initial.marked.width}x${initial.marked.height}; " +
                "captura 2=${initial.clean.width}x${initial.clean.height}; " +
                "captura 3=${complete.width}x${complete.height}."
        }
        return if (language.equals("pt", ignoreCase = true)) {
            "1. Captura com círculos do visor.\n2. A mesma captura sem os círculos.\n" +
                "3. Seleção com cinco aliados e cinco rivais nas laterais.\n$dimensions"
        } else {
            "1. Captura con círculos del visor.\n2. La misma captura sin los círculos.\n" +
                "3. Selección con cinco aliados y cinco rivales en los costados.\n$dimensions"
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
