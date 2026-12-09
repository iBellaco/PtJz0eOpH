package com.example.service.screen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import com.example.data.WildRiftRepository
import com.example.model.Champion
import com.example.model.LaneRole
import com.example.util.AppLogger
import com.example.util.SummonerSpellDetector
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale

enum class DiagnosticStatus {
    CONFIRMADO,
    RECHAZADO,
    AMBIGUO,
    VACIO
}

data class SlotDiagnostic(
    val slotIndex: Int,
    val isAlly: Boolean,
    val roiRect: Rect,
    val candidate1: Champion?,
    val score1: Float,
    val candidate2: Champion?,
    val score2: Float,
    val margin: Float,
    val ocrChampion: Champion?,
    val finalChampion: Champion?,
    val status: DiagnosticStatus,
    val reason: String
) {
    fun toFormattedString(): String {
        val team = if (isAlly) "Aliado" else "Enemigo"
        return """
            [$team Slot $slotIndex]
            ROI: ${roiRect.left},${roiRect.top} → ${roiRect.right},${roiRect.bottom}
            Candidato #1: ${candidate1?.name ?: "Ninguno"} (Score: ${"%.2f".format(Locale.US, score1)})
            Candidato #2: ${candidate2?.name ?: "Ninguno"} (Score: ${"%.2f".format(Locale.US, score2)})
            Margen: ${"%.2f".format(Locale.US, margin)}
            OCR: ${ocrChampion?.name ?: "Ninguno"}
            Estado: $status
            Razón: $reason
        """.trimIndent()
    }
}

data class ScannedSlotInfo(
    val slotIndex: Int,
    val isAlly: Boolean = true,
    var champion: Champion? = null,
    var explicitRole: LaneRole? = null,
    var assignedRole: LaneRole? = null,
    var confidencePercent: Int = 0,
    var isLikelyUnpicked: Boolean = false,
    var auditLog: String? = null,
    var summonerSpells: List<String> = emptyList()
)

data class TextBlockDiagnostic(
    val text: String,
    val rect: Rect,
    val isAlly: Boolean,
    val slotIndex: Int,
    val tag: String,
    val color: Int
)

data class DraftPickTurn(
    val turnNumber: Int, // 1..10
    val isAlly: Boolean,
    val slotIndex: Int // 0..4
)

data class DraftScanResult(
    val allies: List<Champion>,
    val enemies: List<Champion>,
    val alliesBySlot: Map<Int, Champion> = emptyMap(),
    val enemiesBySlot: Map<Int, Champion> = emptyMap(),
    val alliesByRole: Map<LaneRole, Champion> = emptyMap(),
    val enemiesByRole: Map<LaneRole, Champion> = emptyMap(),
    val enemyConfidencesByRole: Map<LaneRole, Int> = emptyMap(),
    val detectedRole: LaneRole? = null,
    val userExplicitlyDetectedRole: LaneRole? = null,
    val detectedFirstPick: Boolean? = null,
    val isLastPickImageRecognized: Boolean = false,
    val isLastPickConfirmed: Boolean = false,
    val isLastPickFinalized: Boolean = false,
    val lastPickChampion: Champion? = null,
    val tenthPickIsAlly: Boolean? = null,
    val tenthPickSlotIndex: Int? = null,
    val detectedRawWords: List<String> = emptyList(),
    val discrepancies: List<String> = emptyList(),
    val diagnostics: List<SlotDiagnostic> = emptyList(),
    val allySummonerNamesBySlot: Map<Int, String> = emptyMap(),
    val allySpellsBySlot: Map<Int, List<String>> = emptyMap(),
    val enemySpellsBySlot: Map<Int, List<String>> = emptyMap(),
    val allySummonerNamesByRole: Map<LaneRole, String> = emptyMap(),
    val allySpellsByRole: Map<LaneRole, List<String>> = emptyMap(),
    val isLegendaryRanked: Boolean = false,
    val isPreparationPhase: Boolean = false,
    val hasDraftActivity: Boolean = false,
    val isSuccessful: Boolean,
    val statusMessage: String,
    val allyRolesBySlot: Map<Int, LaneRole> = emptyMap(),
    val observedTitleIds: Map<Int, String> = emptyMap(),
    val ocrFailure: String? = null,
    val ocrRequestCount: Int = 0,
    /** A rival title was confirmed but no allied title survived this frame. */
    val needsAllyRecovery: Boolean = false
)

/**
 * Último fotograma útil del escáner reservado para la evidencia de calibración.
 * El llamador recibe una copia y es responsable de reciclarla cuando termine.
 */
internal data class CalibrationEvidenceFrame(
    val bitmap: Bitmap,
    val capturedAtElapsedMs: Long,
    val snapshot: CalibrationReportSnapshot? = null
)

internal data class CalibrationPickEvidence(
    val isAlly: Boolean,
    val index: Int,
    val champion: Champion,
    val title: Champion?,
    val image: Champion?
)

internal data class CalibrationReportSnapshot(
    val width: Int,
    val height: Int,
    val viewport: Rect,
    val source: String,
    val config: VisionCalibrationConfig,
    val picks: List<CalibrationPickEvidence>,
    val bans: List<BanSlot>,
    val allyRolesBySlot: Map<Int, LaneRole> = emptyMap(),
    val tenthPickIsAlly: Boolean? = null
) {
    fun hasCompleteSidePicks(): Boolean {
        val confirmed = picks.filter { it.title != null || it.image != null }
        val slots = (0..4).toSet()
        return confirmed.filter { it.isAlly }.map { it.index }.toSet() == slots &&
            confirmed.filterNot { it.isAlly }.map { it.index }.toSet() == slots &&
            confirmed.count { it.title != null } >= 9 &&
            confirmed.map { it.champion.id }.distinct().size == 10
    }

    fun slotLabels(language: String): Map<String, String> = picks.associate { slot ->
        "${if (slot.isAlly) "ally" else "enemy"}_${slot.index}" to slot.champion.getLocalizedName(language)
    }

    /** Labels used by the marked calibration image, including confirmed bans. */
    fun evidenceLabels(language: String): Map<String, String> {
        val labels = mutableMapOf<String, String>()
        // Picks 1–9 are validated by the lane/name text. Only the tenth pick
        // is a portrait recognition, so the marked image must not suggest that
        // the other nine avatars were used as visual detections.
        picks.forEach { slot ->
            val isVisualTenth = slot.index == 4 && tenthPickIsAlly == slot.isAlly
            val recognized = if (isVisualTenth) slot.image ?: slot.champion else slot.title
            recognized?.let {
                labels["${if (slot.isAlly) "ally" else "enemy"}_${slot.index}"] =
                    it.getLocalizedName(language)
            }
        }
        val knownChampions = WildRiftRepository.championSnapshot()
        bans.forEach { ban ->
            if (ban.state != BanState.CONFIRMED) return@forEach
            val id = ban.championId?.trim().orEmpty()
            if (id.isBlank()) return@forEach
            val champion = knownChampions.firstOrNull { it.id.equals(id, ignoreCase = true) }
            labels["ban_${if (ban.side == BanSide.ALLY) "ally" else "enemy"}_${ban.index}"] =
                champion?.getLocalizedName(language) ?: champion?.name ?: id
        }
        return labels
    }

    /** Evidencia compacta y sin datos personales para los informes de soporte. */
    fun detectionEvidenceReport(language: String = "es"): String {
        val pt = language.equals("pt", ignoreCase = true)
        val lines = mutableListOf<String>()
        fun source(text: Champion?, image: Champion?): String = buildList {
            if (text != null) add("texto=${text.name}")
            if (image != null) add(if (pt) "imagem=${image.name}" else "imagen=${image.name}")
        }.joinToString("; ").ifBlank { if (pt) "fonte=N/D" else "fuente=N/D" }
        val picksBySlot = picks.associateBy { it.isAlly to it.index }
        val recognizedPicks = picks
            .filter { it.title != null || it.image != null }
            .distinctBy { it.isAlly to it.index }
        val lastPick = if (tenthPickIsAlly != null) {
            picksBySlot[tenthPickIsAlly to 4]
        } else {
            recognizedPicks.lastOrNull()
        }
        val lastName = lastPick?.champion?.getLocalizedName(language)
            ?.takeIf { it.isNotBlank() } ?: if (pt) "N/D" else "N/D"
        lines += if (pt) {
            "Resumo do reconhecimento: campeões reconhecidos=${recognizedPicks.size}/10; " +
                "sucesso=${if (hasCompleteSidePicks()) "Sim" else "Não"}; " +
                "último campeão reconhecido=$lastName"
        } else {
            "Resumen del reconocimiento: campeones reconocidos=${recognizedPicks.size}/10; " +
                "exitoso=${if (hasCompleteSidePicks()) "Sí" else "No"}; " +
                "último campeón reconocido=$lastName"
        }
        for (isAlly in listOf(true, false)) {
            for (index in 0..4) {
                val slot = picksBySlot[isAlly to index]
                val side = if (isAlly) "Aliado" else "Rival"
                val position = if (pt) "posição" else "slot"
                lines += if (slot == null) {
                    if (pt) "$side $position ${index + 1}: fonte=N/D; confirmado=N/D"
                    else "$side $position ${index + 1}: fuente=N/D; confirmado=N/D"
                } else {
                    "$side $position ${index + 1}: ${source(slot.title, slot.image)}; confirmado=${slot.champion.name}"
                }
            }
        }
        val knownChampions = WildRiftRepository.championSnapshot()
        val bansBySlot = bans.associateBy { it.side to it.index }
        for (side in BanSide.entries) {
            for (index in 0..4) {
                val ban = bansBySlot[side to index]
                val sideName = if (side == BanSide.ALLY) "Aliado" else "Rival"
                val label = if (pt) "Banimento" else "Baneo"
                lines += if (ban == null) {
                    "$label $sideName ${if (pt) "posição" else "slot"} ${index + 1}: estado=N/D; ${if (pt) "imagem" else "imagen"}=N/D"
                } else {
                    val name = knownChampions.firstOrNull { it.id.equals(ban.championId, ignoreCase = true) }?.name
                        ?: ban.championId.orEmpty()
                    val identity = if (ban.state == BanState.CONFIRMED && name.isNotBlank()) {
                        if (pt) "imagem=$name" else "imagen=$name"
                    } else if (name.isNotBlank()) {
                        if (pt) "candidato=$name" else "candidato=$name"
                    } else {
                        if (pt) "imagem=N/D" else "imagen=N/D"
                    }
                    if (pt) {
                        "$label $sideName posição ${index + 1}: $identity; estado=${ban.state.name}; similaridade=${"%.2f".format(Locale.US, ban.similarity)}"
                    } else {
                        "$label $sideName slot ${index + 1}: $identity; estado=${ban.state.name}; similitud=${"%.2f".format(Locale.US, ban.similarity)}"
                    }
                }
            }
        }
        if (lines.isEmpty()) {
            return if (pt) "Evidência de detecção: nenhum campeão confirmado em posições ou banimentos."
            else "Evidencia de detección: no hay campeones confirmados en slots o baneos."
        }
        val heading = if (pt) "Evidência de detecção (fonte)" else "Evidencia de detección (fuente)"
        return buildString {
            appendLine(heading)
            lines.forEach(::appendLine)
        }.trim()
    }
}

object DraftVisionScanner {
    private const val TAG = "DraftVisionScanner"

    /** A consistent diagnostic snapshot; values are sampled on report creation. */
    data class PerformanceSnapshot(
        val autoScanDurationMs: Long,
        val framesReceived: Long,
        val framesProcessed: Long,
        val framesSkipped: Long,
        val captureFps: Float,
        val captureFpsAverage: Float,
        val captureFpsMinimum: Float,
        val captureFpsMaximum: Float,
        val processingFps: Float,
        val processedPercent: Float,
        val skippedPercent: Float,
        val lastOcrRequests: Int,
        val totalOcrRequests: Long
    )
    @Volatile private var overlayMasks = CaptureMaskSnapshot(emptyList())
    @Volatile private var diagnosticMasks = CaptureMaskSnapshot(emptyList())
    internal val screenOverlayBoundsFlow = kotlinx.coroutines.flow.MutableStateFlow<Rect?>(null)
    var overlayRect: Rect?
        get() = overlayMasks.rects.firstOrNull()?.let { Rect(it) }
        set(value) {
            overlayMasks = CaptureMaskSnapshot(listOfNotNull(value?.let { Rect(it) }))
            screenOverlayBoundsFlow.value = value?.let { Rect(it) }
        }
    fun publishScreenOverlay(rect: Rect, screenWidth: Int, screenHeight: Int) {
        overlayMasks = CaptureMaskSnapshot(listOf(Rect(rect)), screenWidth, screenHeight)
        screenOverlayBoundsFlow.value = Rect(rect)
    }
    fun publishScreenDiagnosticText(rects: List<Rect>, screenWidth: Int, screenHeight: Int) {
        diagnosticMasks = CaptureMaskSnapshot(rects.map { Rect(it) }, screenWidth, screenHeight)
    }
    internal fun overlayForFrame(width: Int, height: Int): Rect? = overlayMasks.forFrame(width, height).firstOrNull()
    internal fun diagnosticTextForFrame(width: Int, height: Int): List<Rect> = diagnosticMasks.forFrame(width, height)
    internal val coordinateCaptures = kotlinx.coroutines.flow.MutableStateFlow<CoordinateCaptures?>(null)
    val showCalibrationBoxes = kotlinx.coroutines.flow.MutableStateFlow(false)
    val debugVisualMatches = kotlinx.coroutines.flow.MutableStateFlow<Map<String, String>>(emptyMap())
    val allyRolesBySlotFlow = kotlinx.coroutines.flow.MutableStateFlow<Map<Int, LaneRole>>(emptyMap())
    var debugTextRects: List<Rect>
        get() = diagnosticMasks.rects.map { Rect(it) }
        set(value) { diagnosticMasks = CaptureMaskSnapshot(value.map { Rect(it) }) }

    val isVisionEngineBusy = kotlinx.coroutines.flow.MutableStateFlow(false)
    val liveScanFps = kotlinx.coroutines.flow.MutableStateFlow(0f)
    val framesSkippedCount = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val lastProcessingDurationMs = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val framesReceivedCount = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val framesProcessedCount = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val lastFrameAtMillis = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val lastFrameWidth = kotlinx.coroutines.flow.MutableStateFlow(0)
    val lastFrameHeight = kotlinx.coroutines.flow.MutableStateFlow(0)
    val processingAverageDurationMs = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val processingMinDurationMs = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val processingMaxDurationMs = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val fpsAverage = kotlinx.coroutines.flow.MutableStateFlow(0f)
    val fpsMinimum = kotlinx.coroutines.flow.MutableStateFlow(0f)
    val fpsMaximum = kotlinx.coroutines.flow.MutableStateFlow(0f)
    val calibrationSourceFlow = kotlinx.coroutines.flow.MutableStateFlow("sin captura")
    private val performanceLock = Any()
    private val calibrationEvidenceLock = Any()
    private const val CALIBRATION_EVIDENCE_INTERVAL_MS = 900L
    private var latestCalibrationEvidence: CalibrationEvidenceFrame? = null
    private var lastCalibrationEvidenceCopyAtElapsedMs: Long = 0L
    private var totalProcessingDurationMs = 0L
    private var fpsSampleCount = 0L
    private var receivedFpsWindowStartedAt = 0L
    private var receivedFpsWindowCount = 0L
    private var autoScanStartedAt = 0L
    private var totalAutoScanDurationMs = 0L
    private val lastOcrRequests = kotlinx.coroutines.flow.MutableStateFlow(0)
    private var totalOcrRequests = 0L
    val isFirstPickState = kotlinx.coroutines.flow.MutableStateFlow<Boolean?>(null)

    val allySlotRolesCache = mutableMapOf<Int, LaneRole>()
    val allySlotOcrLaneCache = mutableMapOf<Int, LaneRole>()
    private val bannedPortraitScanner = BannedPortraitScanner()
    internal val banDetectionActiveFlow = kotlinx.coroutines.flow.MutableStateFlow(false)
    internal val banSlotsFlow = kotlinx.coroutines.flow.MutableStateFlow(emptyBanSlots())
    val bannedChampionIdsFlow = kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet())
    val detectedBannedChampionIds: Set<String> get() = bannedChampionIdsFlow.value
    private val banPublicationLock = Any()
    @Volatile private var banGeneration = 0L

    internal fun captureBanFrame(bitmap: Bitmap, pickedIds: Set<String>, refreshGeometry: Boolean = false,
                                 tenthPickSide: BanSide? = null): DraftBanFrame = synchronized(banPublicationLock) {
        banDetectionActiveFlow.value=true
        val config = configForFrame(bitmap, refreshGeometry)
        DraftBanFrame(bitmap.copy(Bitmap.Config.ARGB_8888,false) ?: error("Ban frame unavailable"),
            diagnosticTextForFrame(bitmap.width,bitmap.height)+listOfNotNull(overlayForFrame(bitmap.width,bitmap.height)),
            config,
            pickedIds,banGeneration,tenthPickSide)
    }

    internal fun processBanFrame(frame: DraftBanFrame, context: Context, canPublish: () -> Boolean) {
        if(!synchronized(banPublicationLock) { frame.generation==banGeneration } || !canPublish()) return
        val ids = bannedPortraitScanner.scan(frame.bitmap,context,android.os.SystemClock.elapsedRealtime(),
            frame.masks,frame.config,frame.pickedIds,
            { frame.generation==banGeneration && canPublish() }, frame.tenthPickSide)
        synchronized(banPublicationLock) {
            if(frame.generation!=banGeneration || !canPublish()) return
            banDetectionActiveFlow.value=true
            bannedChampionIdsFlow.value=ids
            banSlotsFlow.value=bannedPortraitScanner.slots
        }
    }

    fun clearDetectedBans() = synchronized(banPublicationLock) {
        banGeneration++
        banDetectionActiveFlow.value = false
        bannedPortraitScanner.reset()
        banSlotsFlow.value = emptyBanSlots()
        bannedChampionIdsFlow.value = emptySet()
    }

    fun recordFrameSkipped() {
        synchronized(performanceLock) { framesSkippedCount.value = framesSkippedCount.value + 1L }
    }

    fun recordFrameReceived(width: Int, height: Int) = synchronized(performanceLock) {
        val now = android.os.SystemClock.elapsedRealtime()
        framesReceivedCount.value = framesReceivedCount.value + 1L
        lastFrameAtMillis.value = now
        lastFrameWidth.value = width
        lastFrameHeight.value = height
        if (receivedFpsWindowStartedAt == 0L) receivedFpsWindowStartedAt = now
        receivedFpsWindowCount++
        val windowMs = now - receivedFpsWindowStartedAt
        if (windowMs >= 1_000L) {
            updateFpsLocked(receivedFpsWindowCount * 1_000f / windowMs.coerceAtLeast(1L))
            receivedFpsWindowStartedAt = now
            receivedFpsWindowCount = 0L
        }
    }

    fun recordFrameProcessed(durationMs: Long) {
        synchronized(performanceLock) {
            framesProcessedCount.value = framesProcessedCount.value + 1L
            lastProcessingDurationMs.value = durationMs
            totalProcessingDurationMs += durationMs.coerceAtLeast(0L)
            processingAverageDurationMs.value = totalProcessingDurationMs / framesProcessedCount.value.coerceAtLeast(1L)
            processingMinDurationMs.value = if (processingMinDurationMs.value == 0L) durationMs else minOf(processingMinDurationMs.value, durationMs)
            processingMaxDurationMs.value = maxOf(processingMaxDurationMs.value, durationMs)
        }
    }

    private fun updateFpsLocked(fps: Float) {
        liveScanFps.value = fps
        if (fps > 0f) {
            fpsSampleCount++
            fpsAverage.value = ((fpsAverage.value * (fpsSampleCount - 1)) + fps) / fpsSampleCount
            fpsMinimum.value = if (fpsMinimum.value == 0f) fps else minOf(fpsMinimum.value, fps)
            fpsMaximum.value = maxOf(fpsMaximum.value, fps)
        }
    }

    fun updateFps(fps: Float) = synchronized(performanceLock) { updateFpsLocked(fps) }

    /** Marks transitions only; there is no background telemetry loop. */
    fun setAutoScanActive(active: Boolean) = synchronized(performanceLock) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (active) {
            if (autoScanStartedAt == 0L) autoScanStartedAt = now
        } else if (autoScanStartedAt != 0L) {
            totalAutoScanDurationMs += (now - autoScanStartedAt).coerceAtLeast(0L)
            autoScanStartedAt = 0L
        }
    }

    fun recordOcrRequests(count: Int) = synchronized(performanceLock) {
        val safeCount = count.coerceAtLeast(0)
        lastOcrRequests.value = safeCount
        totalOcrRequests += safeCount.toLong()
    }

    fun performanceSnapshot(): PerformanceSnapshot = synchronized(performanceLock) {
        val now = android.os.SystemClock.elapsedRealtime()
        val activeMs = totalAutoScanDurationMs + if (autoScanStartedAt != 0L) {
            (now - autoScanStartedAt).coerceAtLeast(0L)
        } else 0L
        val seconds = activeMs / 1_000f
        val received = framesReceivedCount.value
        val processed = framesProcessedCount.value
        val skipped = framesSkippedCount.value
        val considered = (received + skipped).coerceAtLeast(1L)
        val effectiveCaptureFps = if (seconds > 0f) received / seconds else liveScanFps.value
        PerformanceSnapshot(
            autoScanDurationMs = activeMs,
            framesReceived = received,
            framesProcessed = processed,
            framesSkipped = skipped,
            captureFps = effectiveCaptureFps,
            captureFpsAverage = fpsAverage.value,
            captureFpsMinimum = fpsMinimum.value,
            captureFpsMaximum = fpsMaximum.value,
            processingFps = if (seconds > 0f) processed / seconds else 0f,
            processedPercent = if (received > 0L) processed * 100f / received else 0f,
            skippedPercent = skipped * 100f / considered,
            lastOcrRequests = lastOcrRequests.value,
            totalOcrRequests = totalOcrRequests
        )
    }

    internal fun preferFullScreenAllyChampion(fullScreenChampion: Champion?, targetedChampion: Champion?): Champion? =
        fullScreenChampion ?: targetedChampion

    fun computeActiveSelectionTurns(
        sequence: List<DraftPickTurn>,
        allies: Array<Champion?>,
        enemies: Array<Champion?>
    ): List<DraftPickTurn> {
        val active = mutableListOf<DraftPickTurn>()
        val totalConfirmed = allies.count { it != null } + enemies.count { it != null }

        for (turn in sequence) {
            val isPicked = if (turn.isAlly) {
                allies.getOrNull(turn.slotIndex) != null
            } else {
                enemies.getOrNull(turn.slotIndex) != null
            }
            if (!isPicked) {
                active.add(turn)
                break
            }
        }

        // Si ya hay 7 o más selecciones confirmadas en total y el 10º pick no ha sido confirmado,
        // incluir explícitamente el 10º turno en activeTurns para que el escaneo dirigido lo procese
        val tenthTurn = sequence.lastOrNull()
        if (tenthTurn != null && totalConfirmed >= 7) {
            val isTenthPicked = if (tenthTurn.isAlly) {
                allies.getOrNull(tenthTurn.slotIndex) != null
            } else {
                enemies.getOrNull(tenthTurn.slotIndex) != null
            }
            if (!isTenthPicked && !active.any { it.turnNumber == tenthTurn.turnNumber }) {
                active.add(tenthTurn)
            }
        }

        return active
    }

    suspend fun scanActiveSlotDirectly(bitmap: Bitmap, turn: DraftPickTurn, context: Context? = null, confirmedHudPicks: List<Champion> = emptyList()): ScannedSlotInfo? {
        if (turn.turnNumber == 10) {
            if (DraftPickOrderPolicy.tenthSideFromTitles(
                    allySlotNameConfirmed.toList(), enemySlotNameConfirmed.toList()) != turn.isAlly) return null
            val w = bitmap.width
            val h = bitmap.height
            val calib = configForFrame(bitmap)
            val crop = AdaptiveScreenLayoutEngine.extractSlotAvatarBitmap(
                sourceBitmap = bitmap,
                width = w,
                height = h,
                isAlly = turn.isAlly,
                slotIndex = turn.slotIndex,
                config = calib,
                preferSelectedAlly = turn.isAlly
            ) ?: return null

            val otherPicks = getConfirmedPicksExcept(turn, confirmedHudPicks)
            val confirmedChampIds = otherPicks.map { it.id }.toSet() + detectedBannedChampionIds
            val targetChampion = if (turn.isAlly) {
                allySlotConfirmedChampions.getOrNull(turn.slotIndex)
                    ?.takeIf { allySlotNameConfirmed[turn.slotIndex] }
            } else {
                enemySlotConfirmedChampions.getOrNull(turn.slotIndex)
                    ?.takeIf { enemySlotNameConfirmed[turn.slotIndex] }
            }

            val decision = LiteRTVisionClassifier.executeTenthPickInference(
                cropBitmap = crop,
                isAlly = turn.isAlly,
                confirmedChampionIds = confirmedChampIds,
                confirmedPicksCount = otherPicks.size,
                slotIndex = turn.slotIndex,
                context = context,
                confirmedTargetChampion = targetChampion
            )
            try { crop.recycle() } catch (_: Throwable) {}

            if (decision != null) {
                val (champ, conf) = decision
                lastVisualPick = turn.isAlly to champ
                recordVisualEvidence(turn.isAlly, turn.slotIndex, champ)
                return ScannedSlotInfo(
                    slotIndex = turn.slotIndex,
                    isAlly = turn.isAlly,
                    champion = champ,
                    confidencePercent = conf,
                    isLikelyUnpicked = false
                )
            }
        }
        return null
    }

    internal fun getConfirmedPicksExcept(turn: DraftPickTurn, confirmedHudPicks: List<Champion> = emptyList()): List<Champion> {
        val target = (if (turn.isAlly) allySlotConfirmedChampions else enemySlotConfirmedChampions).getOrNull(turn.slotIndex)
        val remembered = allySlotConfirmedChampions.filterIndexed { index, _ ->
            !turn.isAlly || index != turn.slotIndex
        }.filterNotNull() + enemySlotConfirmedChampions.filterIndexed { index, _ ->
            turn.isAlly || index != turn.slotIndex
        }.filterNotNull()
        // Only a complete, unique set of nine HUD picks can recover a transient OCR gap.
        val hud = confirmedHudPicks.takeIf { it.size == 9 && it.map { c -> c.id }.distinct().size == 9 }.orEmpty()
        val uniqueRemembered = remembered.filter { it.id != target?.id }.distinctBy { it.id }
        // An old HUD and a current OCR reading are alternative snapshots, not extra picks.
        // In particular a changed preview must never inflate the count beyond nine.
        if (uniqueRemembered.size == 9) return uniqueRemembered
        val compatibleHud = hud.filter { it.id != target?.id }
        return if (compatibleHud.size == 9 && uniqueRemembered.all { c -> compatibleHud.any { it.id == c.id } })
            compatibleHud else uniqueRemembered
    }

    internal fun getRememberedAllyRoles(currentRoles: Map<Int, LaneRole>): Map<Int, LaneRole> {
        return AllyDraftReconciler.rememberedRoles(currentRoles, allySlotOcrLaneCache)
    }

    fun getAllySlotRole(slotIndex: Int): LaneRole? =
        allySlotOcrLaneCache[slotIndex] ?: allySlotRolesCache[slotIndex]

    /**
     * Devuelve la secuencia real de los 10 turnos del Draft de Wild Rift:
     * - Si PRIMERA SELECCIÓN (Aliado elige primero):
     *   A1 -> E1 -> E2 -> A2 -> A3 -> E3 -> E4 -> A4 -> A5 -> E5 (Pick 10: Rival 5)
     * - Si SIN PRIMERA SELECCIÓN (Rival elige primero):
     *   E1 -> A1 -> A2 -> E2 -> E3 -> A3 -> A4 -> E4 -> E5 -> A5 (Pick 10: Aliado 5)
     */
    fun getDraftPickSequence(isFirstPick: Boolean): List<DraftPickTurn> {
        return if (isFirstPick) {
            listOf(
                DraftPickTurn(1, isAlly = true, slotIndex = 0),   // A1
                DraftPickTurn(2, isAlly = false, slotIndex = 0),  // E1
                DraftPickTurn(3, isAlly = false, slotIndex = 1),  // E2
                DraftPickTurn(4, isAlly = true, slotIndex = 1),   // A2
                DraftPickTurn(5, isAlly = true, slotIndex = 2),   // A3
                DraftPickTurn(6, isAlly = false, slotIndex = 2),  // E3
                DraftPickTurn(7, isAlly = false, slotIndex = 3),  // E4
                DraftPickTurn(8, isAlly = true, slotIndex = 3),   // A4
                DraftPickTurn(9, isAlly = true, slotIndex = 4),   // A5
                DraftPickTurn(10, isAlly = false, slotIndex = 4)  // E5
            )
        } else {
            listOf(
                DraftPickTurn(1, isAlly = false, slotIndex = 0),  // E1
                DraftPickTurn(2, isAlly = true, slotIndex = 0),   // A1
                DraftPickTurn(3, isAlly = true, slotIndex = 1),   // A2
                DraftPickTurn(4, isAlly = false, slotIndex = 1),  // E2
                DraftPickTurn(5, isAlly = false, slotIndex = 2),  // E3
                DraftPickTurn(6, isAlly = true, slotIndex = 2),   // A3
                DraftPickTurn(7, isAlly = true, slotIndex = 3),   // A4
                DraftPickTurn(8, isAlly = false, slotIndex = 3),  // E4
                DraftPickTurn(9, isAlly = false, slotIndex = 4),  // E5
                DraftPickTurn(10, isAlly = true, slotIndex = 4)   // A5
            )
        }
    }

    val alignedConfigFlow = kotlinx.coroutines.flow.MutableStateFlow(VisionCalibrationConfig())
    internal val alignedFrameSizeFlow = kotlinx.coroutines.flow.MutableStateFlow(0 to 0)
    internal val alignedViewportFlow = kotlinx.coroutines.flow.MutableStateFlow(Rect())
    private var alignedBase: VisionCalibrationConfig? = null
    @Volatile private var alignedSize = 0 to 0
    @Synchronized
    internal fun snapshotForLiteralCapture(bitmap: Bitmap): CalibrationReportSnapshot {
        if (bitmap.width >= bitmap.height && activeCaptureDimensions != (bitmap.width to bitmap.height)) {
            configForFrame(bitmap)
        }
        return calibrationReportSnapshot()
    }

    @Synchronized
    internal fun calibrationReportSnapshot(config: VisionCalibrationConfig = alignedConfigFlow.value): CalibrationReportSnapshot {
        val bans = banSlotsFlow.value
        val picks = buildList {
            for (index in 0..4) for (ally in listOf(true, false)) {
                val confirmed = if (ally) allySlotConfirmedChampions[index] else enemySlotConfirmedChampions[index]
                val image = if (ally) allySlotImageEvidence[index] else enemySlotImageEvidence[index]
                val hasTitle = if (ally) allySlotNameConfirmed[index] else enemySlotNameConfirmed[index]
                val champion = confirmed ?: image ?: continue
                add(CalibrationPickEvidence(ally, index, champion, confirmed.takeIf { hasTitle }, image))
            }
        }
        val tenthSide = DraftPickOrderPolicy.tenthSideFromTitles(
            allySlotNameConfirmed.toList(), enemySlotNameConfirmed.toList()
        ) ?: isFirstPickState.value?.not()
        return CalibrationReportSnapshot(alignedSize.first, alignedSize.second, Rect(activeViewport),
            calibrationSourceFlow.value, config.withTrackedBanRegions(bans), picks, bans,
            allyRolesBySlotFlow.value.toMap(), tenthSide)
    }

    /**
     * Conserva una copia del último fotograma que realmente procesó el escáner,
     * manteniendo sus dimensiones originales. No captura la pantalla por
     * separado ni añade otro ciclo de MediaProjection, por lo que no aumenta
     * el consumo de batería de la sesión.
     */
    private fun rememberCalibrationEvidenceFrame(frame: Bitmap, config: VisionCalibrationConfig, capturedAt: Long) {
        if (frame.isRecycled || frame.width <= 0 || frame.height <= 0) return
        // Do not retain screenshots while the overlay is on another screen or
        // while the draft is incomplete. Evidence is a draft-training artifact
        // only, never a continuous monitor of the authorized display.
        val snapshot = calibrationReportSnapshot(config)
        if (!snapshot.hasCompleteSidePicks() || snapshot.tenthPickIsAlly == null) return
        val now = android.os.SystemClock.elapsedRealtime()
        synchronized(calibrationEvidenceLock) {
            if (now - lastCalibrationEvidenceCopyAtElapsedMs < CALIBRATION_EVIDENCE_INTERVAL_MS) return
            val copy = runCatching { frame.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: return
            val previous = latestCalibrationEvidence
            latestCalibrationEvidence = CalibrationEvidenceFrame(copy, capturedAt, snapshot)
            lastCalibrationEvidenceCopyAtElapsedMs = now
            runCatching { previous?.bitmap?.recycle() }
        }
    }

    /** Returns a caller-owned copy of the most recent scanned frame, if one exists. */
    internal fun calibrationEvidenceFrame(): CalibrationEvidenceFrame? = synchronized(calibrationEvidenceLock) {
        val frame = latestCalibrationEvidence ?: return@synchronized null
        val source = frame.bitmap
        if (source.isRecycled) return@synchronized null
        val copy = runCatching { source.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
            ?: return@synchronized null
        frame.copy(bitmap = copy)
    }

    internal fun clearCalibrationEvidenceFrame() = synchronized(calibrationEvidenceLock) {
        runCatching { latestCalibrationEvidence?.bitmap?.recycle() }
        latestCalibrationEvidence = null
        coordinateCaptures.value = null
        lastCalibrationEvidenceCopyAtElapsedMs = 0L
    }
    private var lastAlignmentAt = 0L
    private val geometryStability = DraftGeometryStability()
    private var calibrationContext: android.content.Context? = null
    private var activeCaptureProfile: String? = null
    private var activeCaptureDimensions: Pair<Int, Int>? = null
    private var activeFrameRelativeProfile = false
    private var alignMeasuredSlots = false
    private var fixedEnemySlotGeometry = false
    private var globalCalibrationConfig = VisionCalibrationConfig()
    @Synchronized
    internal fun configForFrame(bitmap: Bitmap, refreshGeometry: Boolean = false): VisionCalibrationConfig {
        val profile = VisionCalibrationConfig.captureProfileKey(bitmap.width, bitmap.height)
        val dimensions = bitmap.width to bitmap.height
        if (profile != activeCaptureProfile || dimensions != activeCaptureDimensions) {
            val profileConfig = calibrationContext?.let { context ->
                VisionCalibrationConfig.loadProfileFromPrefs(context, profile)
            }
            val hasProfiles = calibrationContext?.let { VisionCalibrationConfig.hasCaptureProfiles(it) } ?: false
            val generic = VisionCalibrationConfig.defaultsForDevice(android.os.Build.MANUFACTURER, android.os.Build.MODEL)
            val measured = VisionCalibrationConfig.measuredDefaultForCapture(
                android.os.Build.MANUFACTURER, android.os.Build.MODEL, bitmap.width, bitmap.height)
            val customizedGlobal = globalCalibrationConfig != generic
            val keepCustomizedGlobal = activeCaptureProfile == null && !hasProfiles && customizedGlobal
            val baseline = profileConfig ?: if (keepCustomizedGlobal) globalCalibrationConfig
                else measured ?: if (activeCaptureProfile == null && !hasProfiles) globalCalibrationConfig else generic
            val selected = MeasuredDeviceCalibrationDefaults.alignReportedDeviceRows(
                android.os.Build.MANUFACTURER,
                android.os.Build.MODEL,
                MeasuredDeviceCalibrationDefaults.restoreBanRow(baseline, measured)
            )
            // Older reports also saved untouched factory coordinates. Those still need ring alignment.
            activeFrameRelativeProfile = measured != null && selected.samePickGeometry(measured)
            alignMeasuredSlots = activeFrameRelativeProfile
            fixedEnemySlotGeometry = activeFrameRelativeProfile &&
                android.os.Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true) &&
                android.os.Build.MODEL.equals("24122RKC7G", ignoreCase = true)
            calibrationSourceFlow.value = when {
                profileConfig != null -> "perfil guardado (${profile})"
                activeFrameRelativeProfile -> "perfil medido por dispositivo (${profile})"
                keepCustomizedGlobal -> "calibración global guardada"
                else -> "adaptativa predeterminada"
            }
            calibrationConfig = selected
            calibrationConfigFlow.value = selected
            alignedConfigFlow.value = selected
            activeCaptureProfile = profile
            activeCaptureDimensions = dimensions
            alignedBase = null
        }
        val defaults = VisionCalibrationConfig.defaultsForDevice(android.os.Build.MANUFACTURER, android.os.Build.MODEL)
        val manual = activeFrameRelativeProfile || calibrationConfig.allySlotXRatios != defaults.allySlotXRatios ||
            calibrationConfig.enemySlotXRatios != defaults.enemySlotXRatios ||
            calibrationConfig.allySlotYRatios != defaults.allySlotYRatios ||
            calibrationConfig.enemySlotYRatios != defaults.enemySlotYRatios ||
            calibrationConfig.allySlotDiameterRatios != defaults.allySlotDiameterRatios ||
            calibrationConfig.enemySlotDiameterRatios != defaults.enemySlotDiameterRatios
        val now = android.os.SystemClock.elapsedRealtime()
        // Detect bars at the same cadence as ring alignment, not on every OCR pass.
        // Reinitialization invalidates the viewport too, even when capture dimensions
        // stay identical (full-screen HUD versus the same surface with outer bars).
        val refresh = refreshGeometry || alignedBase == null || alignedSize != (bitmap.width to bitmap.height) || lastAlignmentAt == 0L || now-lastAlignmentAt >= 2000
        val viewportChanged = if (refresh) {
            val detected = DraftFrameGeometry.contentBounds(bitmap)
            (detected != activeViewport).also { activeViewport = detected }
        } else false
        // The reference HUD is already anchored by game height in calculateMultideviceBoxes.
        val base = if (manual) calibrationConfig else DraftFrameGeometry.calculateMultideviceBoxes(
            calibrationConfig, activeViewport, bitmap.width, bitmap.height)
        if (viewportChanged || alignedBase != base || alignedSize != (bitmap.width to bitmap.height)) {
            geometryStability.reset()
            alignedConfigFlow.value = base
            alignedBase = base; alignedSize = bitmap.width to bitmap.height
            lastAlignmentAt = 0L
        }
        if ((!manual || alignMeasuredSlots) && refresh) {
            // Always measure against the viewport baseline. Feeding the previous
            // estimate back as the baseline compounds 0.8/1.2 scale corrections.
            var enemyMeasured = false
            val keepEnemySlotsFixed = alignMeasuredSlots && fixedEnemySlotGeometry
            val measured = DraftRingAlignment.align(bitmap, base,
                overlayForFrame(bitmap.width, bitmap.height), showCalibrationBoxes.value,
                previous = alignedConfigFlow.value, onEnemyMeasured = { enemyMeasured = true },
                bounds = activeViewport, alignEnemy = !keepEnemySlotsFixed)
            // Enemy portraits occupy fixed screen slots during selection. Their
            // appearance changes, but a ring fit must not move the crop column.
            alignedConfigFlow.value = geometryStability.update(measured, enemyMeasured, base, bitmap.height)
        }
        if (refresh) lastAlignmentAt = android.os.SystemClock.elapsedRealtime()
        alignedFrameSizeFlow.value = bitmap.width to bitmap.height
        alignedViewportFlow.value = Rect(activeViewport)
        return alignedConfigFlow.value
    }
    private var activeViewport = android.graphics.Rect()
    @Volatile var calibrationConfig = VisionCalibrationConfig()
    val calibrationConfigFlow = kotlinx.coroutines.flow.MutableStateFlow(VisionCalibrationConfig())

    @Synchronized
    fun initCalibration(context: android.content.Context) {
        alignedSize = 0 to 0
        alignedFrameSizeFlow.value = alignedSize
        activeViewport = Rect()
        alignedViewportFlow.value = Rect()
        calibrationSourceFlow.value = "sin captura"
        calibrationContext = context.applicationContext
        activeCaptureProfile = null
        activeCaptureDimensions = null
        activeFrameRelativeProfile = false
        calibrationConfig = VisionCalibrationConfig.loadFromPrefs(context)
        globalCalibrationConfig = calibrationConfig
        calibrationConfigFlow.value = calibrationConfig
        alignedConfigFlow.value = calibrationConfig
        alignedBase = null
    }

    @Synchronized
    fun updateCalibration(context: android.content.Context, newConfig: VisionCalibrationConfig) {
        val old = calibrationConfig
        if (!old.samePickGeometry(newConfig)) alignMeasuredSlots = false
        if (old.allyBanXRatios != newConfig.allyBanXRatios || old.enemyBanXRatios != newConfig.enemyBanXRatios ||
            old.allyBanYRatios != newConfig.allyBanYRatios || old.enemyBanYRatios != newConfig.enemyBanYRatios ||
            old.allyBanDiameterRatios != newConfig.allyBanDiameterRatios ||
            old.enemyBanDiameterRatios != newConfig.enemyBanDiameterRatios || old.manualAllyBans != newConfig.manualAllyBans ||
            old.manualEnemyBans != newConfig.manualEnemyBans) {
            // Calibration moves the viewer regions, never revokes a confirmed ban.
            bannedPortraitScanner.recalibrate(newConfig)
            banSlotsFlow.value = bannedPortraitScanner.slots
        }
        calibrationConfig = newConfig
        globalCalibrationConfig = newConfig
        calibrationConfigFlow.value = newConfig
        alignedConfigFlow.value = newConfig
        alignedBase = null
        newConfig.saveToPrefs(context)
        activeCaptureProfile?.let { newConfig.saveProfileToPrefs(context, it) }
    }

    /** Persist the editable baseline. Sending a report must preserve the live ring fit. */
    @Synchronized
    fun saveCalibrationForDevice(context: android.content.Context) {
        calibrationConfig.saveToPrefs(context)
        activeCaptureProfile?.let { calibrationConfig.saveProfileToPrefs(context, it) }
    }

    @Synchronized
    fun resetCalibration(context: android.content.Context) {
        calibrationConfig = VisionCalibrationConfig.resetToDefaults(context)
        globalCalibrationConfig = calibrationConfig
        calibrationConfigFlow.value = calibrationConfig
        alignedConfigFlow.value = calibrationConfig
        alignedBase = null
        activeCaptureProfile = null
        activeCaptureDimensions = null
        activeFrameRelativeProfile = false
        calibrationConfig.saveToPrefs(context)
    }

    private var recognizerInstance: com.google.mlkit.vision.text.TextRecognizer? = null
    private val recognizerWarmupMutex = Mutex()
    @Volatile private var recognizerWarmedUp = false

    // Memoria persistente de los nombres de invocador aliados (0..4)
    private val allySummonerNamesCache = mutableMapOf<Int, String>()
    // Memoria persistente del slot asignado al usuario
    private var cachedUserSlotIndex: Int? = null

    // Memoria persistente de campeones confirmados por slot para evitar que desaparezcan al terminar o transicionar
    val allySlotConfirmedChampions = arrayOfNulls<Champion>(5)
    val enemySlotConfirmedChampions = arrayOfNulls<Champion>(5)
    // Se conserva por separado la confirmación del retrato para poder auditar
    // si un nombre vino de OCR o de la imagen del campeón.
    private val allySlotImageEvidence = arrayOfNulls<Champion>(5)
    private val enemySlotImageEvidence = arrayOfNulls<Champion>(5)
    // Origen de la confirmación: solo el nombre del campeón leído por OCR puede bloquear un slot.
    // Las predicciones visuales del décimo pick deben volver a evaluarse en cada fotograma.
    private val allySlotNameConfirmed = BooleanArray(5)
    private val enemySlotNameConfirmed = BooleanArray(5)
    private val titleConfirmation = SlotTitleConfirmation()
    private var lastVisualPick: Pair<Boolean, Champion>? = null

    /** A new tenth-pick portrait removes only the superseded visual preview. */
    internal fun invalidateVisualTenthPick(isAlly: Boolean, previousId: String) {
        val champions = if (isAlly) allySlotConfirmedChampions else enemySlotConfirmedChampions
        val titles = if (isAlly) allySlotNameConfirmed else enemySlotNameConfirmed
        val images = if (isAlly) allySlotImageEvidence else enemySlotImageEvidence
        if (!titles[4] && champions[4]?.id == previousId) champions[4] = null
        if (images[4]?.id == previousId) images[4] = null
        if (lastVisualPick?.first == isAlly && lastVisualPick?.second?.id == previousId) lastVisualPick = null
    }
    private val slotLifecycle = DraftSlotLifecycle()

    private fun recordVisualEvidence(isAlly: Boolean, slotIndex: Int, champion: Champion) {
        if (slotIndex !in 0..4) return
        if (isAlly) allySlotImageEvidence[slotIndex] = champion
        else enemySlotImageEvidence[slotIndex] = champion
    }

    fun resetSlotLifecycle() = slotLifecycle.reset()

    fun observeSelectionSlots(bitmap: Bitmap, confirmedPicksCount: Int,
        nowMillis: Long = System.nanoTime() / 1_000_000): DraftSlotLifecycle.Observation {
        if (bitmap.isRecycled) return DraftSlotLifecycle.Observation.DISAPPEARING
        // Before title nine, visibility cannot end the draft. OCR still reads this frame.
        if (!slotLifecycle.needsVisibilityCheck(confirmedPicksCount)) return DraftSlotLifecycle.Observation.ACTIVE
        if (bitmap.width < bitmap.height) return slotLifecycle.observe(false,confirmedPicksCount>=9, nowMillis)
        val config = configForFrame(bitmap)
        var visibleSlots = 0
        for (isAlly in listOf(true, false)) {
            for (index in 0..4) {
                val crop = AdaptiveScreenLayoutEngine.extractSlotAvatarBitmap(
                    bitmap, bitmap.width, bitmap.height, isAlly, index, config)
                try {
                    if (crop != null && !crop.isRecycled && LiteRTVisionClassifier.hasSlotRing(crop, isAlly)) {
                        if (++visibleSlots == 3) return slotLifecycle.observe(true, confirmedPicksCount >= 9, nowMillis)
                    }
                } finally { crop?.recycle() }
            }
        }
        // One circular decoration in the loading screen is not a visible draft.
        return slotLifecycle.observe(false, confirmedPicksCount >= 9, nowMillis)
    }

    internal fun completeSideEvidence(bitmap: Bitmap, capturedAt: Long): CalibrationEvidenceFrame? {
        if (bitmap.width <= bitmap.height || showCalibrationBoxes.value) return null
        val snapshot = calibrationReportSnapshot()
        if (!snapshot.hasCompleteSidePicks() ||
            snapshot.width != bitmap.width || snapshot.height != bitmap.height ||
            snapshot.tenthPickIsAlly == null) return null
        // Slots 1–9 are text detections. Confirm only the visual tenth portrait
        // here; the complete snapshot already proves that both sides contain
        // five distinct picks, so no circles are drawn for the other avatars.
        val tenth = snapshot.picks.firstOrNull {
            it.isAlly == snapshot.tenthPickIsAlly && it.index == 4
        } ?: return null
        val crop = AdaptiveScreenLayoutEngine.extractSlotAvatarBitmap(
            bitmap, bitmap.width, bitmap.height, tenth.isAlly, tenth.index, snapshot.config,
            preferSelectedAlly = tenth.isAlly
        ) ?: return null
        try {
            if (!LiteRTVisionClassifier.hasSlotRing(crop, tenth.isAlly)) return null
        } finally { crop.recycle() }
        return CalibrationEvidenceFrame(bitmap, capturedAt, snapshot)
    }

    // Filtros de estabilización temporal (anti-parpadeo y anti-oscilación)
    private class SlotTemporalFilter {
        private var lastConfirmedChampion: Champion? = null

        fun process(candidate: Champion?, isUnpicked: Boolean, persistentCache: Champion?): Champion? {
            if (isUnpicked) {
                lastConfirmedChampion = null
                return null
            }
            val champ = candidate ?: persistentCache ?: lastConfirmedChampion
            if (champ != null) {
                lastConfirmedChampion = champ
                return champ
            }
            return null
        }

        fun reset() {
            lastConfirmedChampion = null
        }
    }

    private var observedFirstPick: Boolean? = null
    internal fun recoverFirstPick(allies: Int, rivals: Int, indicator: Boolean? = null): Boolean? {
        // Partial OCR counts are not a new draft order. The tenth-side evidence below
        // remains authoritative; a manual choice is handled by currentIsFirstPick.
        val observed = observedFirstPick ?: indicator ?: DraftPickOrderPolicy.inferFirstPick(allies, rivals)
        if (observed != null) observedFirstPick = observed
        return observed
    }
    private var isLegendaryRankedCache = false
    private val allySlotFilters = Array(5) { SlotTemporalFilter() }
    private val enemySlotFilters = Array(5) { SlotTemporalFilter() }
    // A lane title after a confirmed ally pick must repeat in complete OCR
    // passes before it can undo that selection. This is independent per row.
    private val allyUnpickedTitleEvidence = IntArray(5)

    fun resetSlotMemory(preserveBans: Boolean = false) {
        titleConfirmation.reset()
        lastVisualPick = null
        slotLifecycle.reset()
        observedFirstPick = null
        // Reset the viewer together with the internal order, including a new
        // draft that retains bans. Otherwise it displays the previous tenth side.
        isFirstPickState.value = null
        isLegendaryRankedCache = false
        cachedUserSlotIndex = null
        allySlotRolesCache.clear()
        allySlotOcrLaneCache.clear()
        allyRolesBySlotFlow.value = emptyMap()
        debugTextRects = emptyList()
        allySummonerNamesCache.clear()
        allySlotConfirmedChampions.fill(null)
        enemySlotConfirmedChampions.fill(null)
        allySlotImageEvidence.fill(null)
        enemySlotImageEvidence.fill(null)
        allySlotNameConfirmed.fill(false)
        enemySlotNameConfirmed.fill(false)
        if (!preserveBans) clearDetectedBans()
        allySlotFilters.forEach { it.reset() }
        enemySlotFilters.forEach { it.reset() }
        allyUnpickedTitleEvidence.fill(0)
        LiteRTVisionClassifier.reset()
        debugVisualMatches.value = emptyMap()
        AppLogger.d(TAG, "Memoria de roles, invocadores y motor LiteRT reiniciada por completo")
    }

    fun clearSessionState() {
        setAutoScanActive(false)
        resetSlotMemory()
        clearCalibrationEvidenceFrame()
        overlayRect = null
        debugTextRects = emptyList()
        showCalibrationBoxes.value = false
        isVisionEngineBusy.value = false
        updateFps(0f)
        framesSkippedCount.value = 0L
        lastProcessingDurationMs.value = 0L
        synchronized(performanceLock) {
            framesReceivedCount.value = 0L
            framesProcessedCount.value = 0L
            lastFrameAtMillis.value = 0L
            lastFrameWidth.value = 0
            lastFrameHeight.value = 0
            processingAverageDurationMs.value = 0L
            processingMinDurationMs.value = 0L
            processingMaxDurationMs.value = 0L
            fpsAverage.value = 0f
            fpsMinimum.value = 0f
            fpsMaximum.value = 0f
            totalProcessingDurationMs = 0L
            fpsSampleCount = 0L
            receivedFpsWindowStartedAt = 0L
            receivedFpsWindowCount = 0L
            totalAutoScanDurationMs = 0L
            autoScanStartedAt = 0L
            lastOcrRequests.value = 0
            totalOcrRequests = 0L
        }
        synchronized(this) {
            calibrationSourceFlow.value = "sin captura"
            activeCaptureProfile = null
            activeCaptureDimensions = null
            alignedBase = null
            alignedSize = 0 to 0
            alignedFrameSizeFlow.value = alignedSize
            activeViewport = Rect()
            alignedViewportFlow.value = Rect()
            alignedConfigFlow.value = calibrationConfig
        }
    }

    private fun getRecognizer(): com.google.mlkit.vision.text.TextRecognizer? {
        if (recognizerInstance == null) {
            try {
                recognizerInstance = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            } catch (e: Throwable) {
                AppLogger.e(TAG, "ML Kit TextRecognizer init warning", e)
            }
        }
        return recognizerInstance
    }

    /** Load the on-device text model before the first large draft frame. The
     * warm-up contains no game text and cannot confirm a slot or champion. */
    suspend fun warmUpTextRecognizer(): Boolean = recognizerWarmupMutex.withLock {
        if (recognizerWarmedUp) return@withLock true
        val recognizer = getRecognizer() ?: return@withLock false
        val sample = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.BLACK)
        }
        try {
            recognizer.process(InputImage.fromBitmap(sample, 0)).await()
            recognizerWarmedUp = true
            true
        } catch (error: Throwable) {
            AppLogger.w(TAG, "No se pudo precargar OCR local: ${error.message}")
            false
        } finally {
            sample.recycle()
        }
    }

    suspend fun scanDraftFromBitmap(
        bitmap: Bitmap,
        context: android.content.Context? = null,
        currentIsFirstPick: Boolean? = null,
        currentActiveRole: LaneRole? = null,
        confirmedHudPicks: List<Champion> = emptyList(),
        detectBannedPortraits: Boolean = false,
        namesOnly: Boolean = false,
        quickTitlePass: Boolean = false
    ): DraftScanResult {
        require(!quickTitlePass || namesOnly) { "A bounded title pass cannot request full metadata" }
        if (bitmap.isRecycled || bitmap.width < bitmap.height) {
            return DraftScanResult(emptyList(), emptyList(), isSuccessful = false, statusMessage = "Orientación no horizontal")
        }

        return try {
            val recognizer = getRecognizer() ?: return DraftScanResult(emptyList(), emptyList(), isSuccessful = false, statusMessage = "OCR no disponible")

        val width = bitmap.width
        val height = bitmap.height
        val frameOverlay = overlayForFrame(width, height)
        val frameDiagnosticTexts = diagnosticTextForFrame(width, height)
        if (context != null) {
            TenthPickDiagnosticManager.init(context)
        }
        val allChamps = WildRiftRepository.championSnapshot()
        var ocrFailure: String? = null
        var ocrRequestCount = 0
        val auditList = mutableListOf<String>()
        val defaultRolesList = listOf(LaneRole.TOP, LaneRole.JUNGLE, LaneRole.MID, LaneRole.ADC, LaneRole.SUPPORT)
        val currentScanFrameOcrLanes = mutableMapOf<Int, LaneRole>()
        val previousLanes = allySlotOcrLaneCache.toMap()
        val freshAllyChampions = mutableMapOf<Int, Champion>()

        // Calibración adaptativa multipantalla para cualquier relación de aspecto (16:9, 18:9, 19.5:9, 20:9, 21:9, tablets)
        val calib = configForFrame(bitmap)
        val capturedAt = android.os.SystemClock.elapsedRealtime()

        // 5 slots para aliados y 5 slots para enemigos
        val allySlots = (0..4).map { ScannedSlotInfo(slotIndex = it, isAlly = true) }
        val enemySlots = (0..4).map { ScannedSlotInfo(slotIndex = it, isAlly = false) }
        val detectedWords = mutableListOf<String>()
        var userDetectedLane: LaneRole? = null
        var userSlotIndex: Int? = null
        var userExplicitlyConfirmed = false
        val userHighlightScores = mutableMapOf<Int, Float>()
        var detectedFirstPick: Boolean? = null
        val allySlotTexts = Array(5) { mutableListOf<Pair<String, Rect?>>() }
        val enemySlotTexts = Array(5) { mutableListOf<Pair<String, Rect?>>() }
        val allyOcrChampions = Array<Champion?>(5) { null }
        val enemyOcrChampions = Array<Champion?>(5) { null }
        val textDiagnosticsList = mutableListOf<TextBlockDiagnostic>()
        val targetedAllyReadings = Array(5) { AllyDraftNameReader.Reading() }
        val targetedEnemyReadings = Array(5) { AllyDraftNameReader.Reading() }
        val targetedEnemyChampions = Array<Champion?>(5) { null }

        // -----------------------------------------------------------------------------------------
        // PASO 1: OCR DIRECTO CON MÁXIMA FIDELIDAD ÓPTICA
        // -----------------------------------------------------------------------------------------
        var isLegendaryRanked = if (namesOnly) isLegendaryRankedCache else false
        var isPreparationPhase = false
        var isActiveSelectionDetected = false
        var isPreparationBannerDetected = false
        try {
            // Diagnostic labels are our output, never evidence about the game.
            // Las etiquetas laterales del diagnóstico se dibujan fuera de la ventana central.
            // Deben excluirse siempre; de lo contrario el OCR puede leer "Pantheon" del propio overlay.
            val exclusions = frameDiagnosticTexts
            // namesOnly is the live draft fast path. All ten title rows are read
            // below from calibrated regions, so a second OCR request
            // over the entire 1920x863 frame is both redundant and extremely
            // expensive on an emulator/low-end device. Full scans retain the
            // whole-screen request for banners, account identity and metadata.
            val visionText: com.google.mlkit.vision.text.Text? = if (namesOnly) null else {
                val ocrBitmap = if (exclusions.isEmpty()) bitmap else
                    bitmap.copy(Bitmap.Config.ARGB_8888, true) ?: bitmap
                try {
                    if (ocrBitmap !== bitmap) {
                        val canvas = android.graphics.Canvas(ocrBitmap)
                        val paint = android.graphics.Paint().apply { color = android.graphics.Color.BLACK }
                        exclusions.forEach { canvas.drawRect(it, paint) }
                    }
                    ocrRequestCount++
                    recognizer.process(InputImage.fromBitmap(ocrBitmap, 0)).await()
                } finally { if (ocrBitmap !== bitmap) ocrBitmap.recycle() }
            }

            // Read every player title in one request, including the visible portion
            // of a name band partly covered by the central assistant window.
            val atlas = if (quickTitlePass) DraftNameAtlas.createColumns(bitmap, calib, exclusions + listOfNotNull(frameOverlay))
                else DraftNameAtlas.create(bitmap,calib,exclusions+listOfNotNull(frameOverlay))
            try {
                val detectedTitleLines=mutableMapOf<Pair<Boolean,Int>,MutableList<Rect>>()
                val contextDonors=mutableMapOf<Pair<Boolean,Int>,Rect>()
                val fallbackLaneSlots=mutableSetOf<Int>()
                suspend fun readTitles(input: DraftNameAtlas): com.google.mlkit.vision.text.Text {
                ocrRequestCount++
                val text = recognizer.process(InputImage.fromBitmap(input.bitmap,0)).await()
                val lines = text.textBlocks.flatMap { it.lines }
                for (tile in input.tiles) {
                    if (tile.laneOnly) {
                        val pairs = lines.filter { line -> line.boundingBox?.let {
                            tile.region.contains(it)
                        } == true }.sortedBy { it.boundingBox!!.left }.map { line ->
                            line.text to (line.boundingBox!!.centerY() - tile.region.top)
                        }
                        val lane = AllyDraftNameReader.readTitleRows(pairs,
                            (tile.region.height() * .30f).toInt(), emptyList(), tile.titleMaxY).lane
                        if (lane != null) {
                            fallbackLaneSlots += tile.slot
                            targetedAllyReadings[tile.slot] = AllyDraftNameReader.preferOriginal(
                                targetedAllyReadings[tile.slot], AllyDraftNameReader.Reading(lane = lane))
                        }
                        continue
                    }
                    if (tile.contextual) {
                        val pairs = lines.mapNotNull { line ->
                            val words = line.elements.filter { element ->
                                element.boundingBox?.let {
                                    tile.region.contains(it.centerX(), it.centerY())
                                } == true
                            }.sortedBy { it.boundingBox!!.left }
                            if (words.isEmpty()) null else words.joinToString(" ") { it.text } to
                                (words.first().boundingBox!!.centerY()-tile.region.top)
                        }
                        val reading = AllyDraftNameReader.readTitleRows(pairs,0,allChamps,tile.titleMaxY)
                        // Contextual crops place readable donor text on both
                        // sides of the target. ML Kit may return the target as
                        // a separate element (for example VI) while the full
                        // line is "ORN VI ORNH". The line-level reader must
                        // reject that mixed line, but the element whose bounds
                        // are inside the target crop is valid evidence. Accept
                        // it only when that target region has one complete
                        // champion title.
                        val contextualElements = lines.flatMap { line ->
                            line.elements.filter { element ->
                                element.boundingBox?.let {
                                    tile.region.contains(it.centerX(), it.centerY())
                                } == true
                            }.map { it.text }
                        }
                        val elementReading = AllyDraftNameReader.readContextualElements(contextualElements, allChamps)
                        val resolvedReading = if (reading.champion == null && reading.lane == null &&
                            !reading.unpicked && elementReading.champion != null) {
                            elementReading
                        } else reading
                        val readings = if(tile.ally) targetedAllyReadings else targetedEnemyReadings
                        readings[tile.slot] = AllyDraftNameReader.preferContextualTarget(
                            readings[tile.slot], resolvedReading)
                        continue
                    }
                    val selected = lines.filter { line ->
                        line.boundingBox?.let { tile.region.contains(it.centerX(),it.centerY()) &&
                            it.centerY()-tile.region.top>=tile.titleMinY } == true
                    }
                    // In a focused recovery crop the title legitimately starts
                    // at the left edge. Do not discard it as if it were the
                    // mastery badge; the title reader still requires a whole
                    // champion name or a complete lane title.
                    val titleLines = selected
                    // Keep unknown native line boxes for a tighter pixel-only
                    // re-read. Never accept their partial text as a champion.
                    val original=atlas.tiles.single { it.original && it.ally==tile.ally && it.slot==tile.slot }
                    for(line in titleLines) {
                        val box=line.boundingBox!!
                        val y=box.centerY()-tile.region.top
                        if(y>minOf(tile.titleMaxY,(tile.region.height()*.85f).toInt())) continue
                        if(AllyDraftNameReader.read(listOf(line.text),allChamps).let {
                            it.champion!=null || it.lane!=null || it.ambiguous }) continue
                        val mapped=DraftNameAtlas.mapDetectedLine(original,tile,box)
                        if(mapped.width()>0 && mapped.height()>0) {
                            val candidates=detectedTitleLines.getOrPut(tile.ally to tile.slot) { mutableListOf() }
                            if(mapped !in candidates) candidates+=mapped
                        }
                    }
                    val titlePairs = titleLines.sortedBy { it.boundingBox!!.left }.map {
                        it.text to (it.boundingBox!!.centerY()-tile.region.top)
                    }
                    val reading = AllyDraftNameReader.readTitleRows(titlePairs,
                        (tile.region.height()*.30f).toInt(),allChamps,tile.titleMaxY)
                    val readings = if(tile.ally) targetedAllyReadings else targetedEnemyReadings
                    // Every alternative obeys the same title-row bounds. A
                    // short nickname below the title is never a fallback.
                    readings[tile.slot]=AllyDraftNameReader.preferOriginal(readings[tile.slot],reading)
                    if (reading.champion != null && !reading.ambiguous) {
                        titleLines.firstOrNull { line ->
                            AllyDraftNameReader.read(listOf(line.text),allChamps).champion?.id == reading.champion.id
                        }?.boundingBox?.let { box ->
                            val mapped = DraftNameAtlas.mapDetectedLine(original,tile,box)
                            if(mapped.width()>0 && mapped.height()>0) contextDonors[tile.ally to tile.slot] = mapped
                        }
                    }
                }
                return text
                }
                fun unresolvedReading(tile: DraftNameAtlas.Tile) =
                    (if(tile.ally) targetedAllyReadings else targetedEnemyReadings)[tile.slot].let {
                        !it.ambiguous && it.champion==null && it.lane==null && !it.unpicked
                    }
                suspend fun readAlternatives(inputs: List<DraftNameAtlas>) {
                    try {
                        val pages=DraftNameAtlas.packAlternatives(inputs)
                        try {
                            for(page in pages) {
                                // Do not spend another native request on slots
                                // already resolved by an earlier page.
                                if(page.tiles.any(::unresolvedReading)) readTitles(page)
                            }
                        } finally { pages.forEach { it.bitmap.recycle() } }
                    } finally { inputs.forEach { it.bitmap.recycle() } }
                }
                readTitles(atlas)

                // If the rival side is readable but the allied side is empty,
                // treat that as a geometry/OCR recovery state instead of a
                // completed one-sided scan. A widened left-only atlas retries
                // the same title rows on the current frame, preserving masks
                // and using only actual OCR text as identity evidence.
                val rivalTitleVisible = targetedEnemyReadings.any {
                    it.champion != null && !it.ambiguous
                }
                val alliedTitleMissing = targetedAllyReadings.none {
                    it.champion != null && !it.ambiguous
                }
                if (rivalTitleVisible && alliedTitleMissing) {
                    val recovery = DraftNameAtlas.createAllyRecovery(
                        bitmap, calib, exclusions + listOfNotNull(frameOverlay)
                    )
                    try { readTitles(recovery) } finally { recovery.bitmap.recycle() }
                }
                val missingLanes = (0..4).filter { slot ->
                    slot !in previousLanes && targetedAllyReadings[slot].let {
                        !it.ambiguous && it.champion == null && it.lane == null
                    }
                }
                if (missingLanes.isNotEmpty()) {
                    val lanes = DraftNameAtlas.createAllyLanes(bitmap, calib,
                        exclusions + listOfNotNull(frameOverlay), missingLanes)
                    try { readTitles(lanes) } finally { lanes.bitmap.recycle() }
                }
                val unresolved = atlas.tiles.filter { tile -> !quickTitlePass && tile.original &&
                    (if(tile.ally) targetedAllyReadings else targetedEnemyReadings)[tile.slot].let {
                        !it.ambiguous && it.champion==null && it.lane==null && !it.unpicked
                    }
                }.mapNotNull { tile -> DraftNameAtlas.titleFocusBounds(atlas,tile)?.let { tile to it } }
                if (unresolved.isNotEmpty() && !quickTitlePass) {
                    val retry = DraftNameAtlas.retryUnresolved(atlas,unresolved.map { it.first })
                    try { readTitles(retry) } finally { retry.bitmap.recycle() }
                }
                // Publish readable titles after at most two native requests on
                // live frames. Empty enemy slots/background must not make every
                // pick wait for the complete recovery chain. Periodic full scans
                // retain every recovery below for difficult names and badges.
                // When lanes are missing, the second request reads their shifted
                // bands instead of repeating the selected-title crop.
                if (!quickTitlePass) {
                // Keep the recovery bounded: the previous global multiscale pass
                // created several large OCR requests per unresolved slot and made
                // 640x360 hit the 60-second frame deadline. One shared page now
                // contains only the focused row and its badge-suppressed sibling.
                val focusedAlternatives=mutableListOf<DraftNameAtlas>()
                try {
                    for((tile,bounds) in unresolved) if(unresolvedReading(tile)) {
                        val focused=DraftNameAtlas.focusTitle(atlas,tile,bounds)
                        focusedAlternatives += focused
                        if(tile.ally) {
                            focusedAlternatives += DraftNameAtlas.withoutLeadingBadge(atlas,tile)
                        }
                    }
                    if(focusedAlternatives.isNotEmpty()) readAlternatives(focusedAlternatives)
                } catch(error:Throwable) {
                    focusedAlternatives.forEach { if(!it.bitmap.isRecycled) it.bitmap.recycle() }
                    throw error
                }
                val measuredRetries = unresolved.filter { unresolvedReading(it.first) }.map { (tile,bounds) ->
                    // First use measured native text boxes. If the detector did
                    // not find a line, also isolate the calibrated title row;
                    // the untouched full band has already been read above.
                    val detected=detectedTitleLines[tile.ally to tile.slot].orEmpty()
                    val fallback=Rect(bounds.left,(tile.region.height()*.30f).toInt(),bounds.right,
                        minOf(tile.titleMaxY+(tile.region.height()*.12f).toInt(),(tile.region.height()*.90f).toInt()))
                    // The second measured box reads MEL in the native 640x360
                    // evidence; discarding it after the first unreadable box
                    // made recovery impossible. The full row stays available.
                    val candidates=if(detected.isNotEmpty()) detected.distinct().take(2)
                        else listOf(fallback)
                    tile to candidates
                }
                // Batch equal recovery stages across slots instead of waiting
                // for up to four native requests per unresolved slot. Packing
                // preserves every crop pixel, mask and title-row boundary.
                // Keep both measured candidates and native-size recovery; no
                // portrait may replace a missing title among picks 1–9.
                for(candidateIndex in 0..1) {
                    for(nativeSize in listOf(false,true)) {
                        val inputs=mutableListOf<DraftNameAtlas>()
                        try {
                            for((tile,candidates) in measuredRetries) {
                                if(!unresolvedReading(tile)) continue
                                val line=candidates.getOrNull(candidateIndex) ?: continue
                                val focused=DraftNameAtlas.focusDetectedLine(atlas,tile,line)
                                if(nativeSize) {
                                    try { inputs += DraftNameAtlas.nativeTextSizes(focused,line.height()) }
                                    finally { focused.bitmap.recycle() }
                                } else inputs += focused
                            }
                            if(inputs.isNotEmpty()) readAlternatives(inputs)
                        } catch(error:Throwable) {
                            inputs.forEach { if(!it.bitmap.isRecycled) it.bitmap.recycle() }
                            throw error
                        }
                    }
                }
                // Keep established OCR image sizes unchanged. Color separation is
                // a final independent request over the same title pixels. It is
                // also required for short allied titles: on the 1920x924 P20
                // geometry ML Kit sees neither VI nor a native line box in the
                // intact band, while the badge-suppressed color crop retains both
                // glyphs. Pack all unresolved crops so this remains one bounded
                // request rather than one request per slot.
                val colorAlternatives=mutableListOf<DraftNameAtlas>()
                try {
                    for((tile,bounds) in unresolved) if(unresolvedReading(tile)) {
                        colorAlternatives += DraftNameAtlas.focusTitle(atlas,tile,bounds,colorOnly=true)
                    }
                    if(colorAlternatives.isNotEmpty()) readAlternatives(colorAlternatives)
                } catch(error:Throwable) {
                    colorAlternatives.forEach { if(!it.bitmap.isRecycled) it.bitmap.recycle() }
                    throw error
                }
                // ML Kit can reject a real two-letter title as an icon when a
                // mastery badge and its wide empty margin share the same crop.
                // Retry only still-unresolved allied rows with the badge-cleared
                // captured pixels at ordinary OCR sizes. No expected title or
                // portrait result participates in this recovery.
                val shortAlternatives=mutableListOf<DraftNameAtlas>()
                try {
                    for((tile,_) in unresolved) if(tile.ally && unresolvedReading(tile)) {
                        DraftNameAtlas.shortAlliedTitleAlternatives(atlas,tile)?.let(shortAlternatives::add)
                        DraftNameAtlas.shortAlliedTitleAlternatives(atlas,tile,binary=false)?.let(shortAlternatives::add)
                        DraftNameAtlas.shortAlliedTitleAlternatives(atlas,tile,neutralOnly=true)?.let(shortAlternatives::add)
                    }
                    if(shortAlternatives.isNotEmpty()) readAlternatives(shortAlternatives)
                } catch(error:Throwable) {
                    shortAlternatives.forEach { if(!it.bitmap.isRecycled) it.bitmap.recycle() }
                    throw error
                }
                val repeatedShortAlternatives=mutableListOf<DraftNameAtlas>()
                try {
                    for((tile,_) in unresolved) if(tile.ally && unresolvedReading(tile)) {
                        DraftNameAtlas.repeatedShortAlliedTitleAlternative(atlas,tile)
                            ?.let(repeatedShortAlternatives::add)
                        DraftNameAtlas.repeatedShortAlliedTitleAlternative(atlas,tile,neutralOnly=true)
                            ?.let(repeatedShortAlternatives::add)
                        DraftNameAtlas.repeatedShortAlliedTitleAlternative(atlas,tile,neutralOnly=true,binary=false)
                            ?.let(repeatedShortAlternatives::add)
                    }
                    if(repeatedShortAlternatives.isNotEmpty()) readAlternatives(repeatedShortAlternatives)
                } catch(error:Throwable) {
                    repeatedShortAlternatives.forEach { if(!it.bitmap.isRecycled) it.bitmap.recycle() }
                    throw error
                }
                fun needsContextualRecovery(tile: DraftNameAtlas.Tile): Boolean {
                    val reading = targetedAllyReadings[tile.slot]
                    return tile.ally && !reading.ambiguous && reading.champion == null && !reading.unpicked &&
                        (reading.lane == null || tile.slot in fallbackLaneSlots)
                }
                val contextualCandidates = (unresolved.map { it.first } + atlas.tiles.filter { tile ->
                    tile.original && tile.ally && tile.slot in fallbackLaneSlots
                }).distinctBy { it.ally to it.slot }
                for (tile in contextualCandidates) if (needsContextualRecovery(tile)) {
                    val donorEntry = contextDonors.entries.filter { it.key != (tile.ally to tile.slot) }
                        .maxByOrNull { it.value.width().toFloat()/it.value.height() } ?: continue
                    val donor = atlas.tiles.single { it.original && it.ally == donorEntry.key.first && it.slot == donorEntry.key.second }
                    val contextual = DraftNameAtlas.contextualTitle(atlas,tile,donor,donorEntry.value) ?: continue
                    try { readTitles(contextual) } finally { contextual.bitmap.recycle() }
                }
                val observedTitleIds=(targetedAllyReadings.toList()+targetedEnemyReadings.toList())
                    .mapNotNull { it.champion?.id }.toSet()
                if(observedTitleIds.size<9 && unresolved.any { (tile,_) ->
                    unresolvedReading(tile)
                }) {
                    val scene=DraftNameAtlas.sceneTitles(bitmap,calib,exclusions+listOfNotNull(frameOverlay))
                    try {
                        val sceneText = readTitles(scene)
                        // The 1920x889 native evidence reads VI with a scene
                        // donor but not with the widest enhanced-atlas donor.
                        // Use those actual scene boxes after the ordinary scene
                        // pass, keeping the successful earlier recovery intact.
                        val titleBoxes = sceneText.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                            val reading = AllyDraftNameReader.read(listOf(line.text), allChamps)
                            line.boundingBox?.takeIf { reading.champion != null && !reading.ambiguous }
                        }
                        for (tile in contextualCandidates) if (needsContextualRecovery(tile)) {
                            for ((donor, bounds) in DraftNameAtlas.sceneContextSources(atlas, scene, titleBoxes, tile)) {
                                if (!needsContextualRecovery(tile)) break
                                val contextual = DraftNameAtlas.contextualTitle(atlas, tile, donor, bounds) ?: continue
                                try { readTitles(contextual) } finally { contextual.bitmap.recycle() }
                            }
                        }
                    } finally { scene.bitmap.recycle() }
                }
                // Native OCR evidence on a small capture locates a useful donor
                // differently from the enlarged scene. Retry those original
                // pixels only after all existing recoveries failed. Donors are
                // restricted to complete titles in other calibrated bands;
                // only the target's central crop can contribute its identity.
                if (bitmap.width < 1920 && contextualCandidates.any(::needsContextualRecovery)) {
                    val nativeScene = DraftNameAtlas.sceneTitles(bitmap, calib,
                        exclusions + listOfNotNull(frameOverlay), nativeSize = true)
                    try {
                        ocrRequestCount++
                        val nativeText = recognizer.process(InputImage.fromBitmap(nativeScene.bitmap, 0)).await()
                        val titleBoxes = nativeText.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                            val reading = AllyDraftNameReader.read(listOf(line.text), allChamps)
                            line.boundingBox?.takeIf { reading.champion != null && !reading.ambiguous }
                        }
                        for (tile in contextualCandidates) if (needsContextualRecovery(tile)) {
                            for ((donor, bounds) in DraftNameAtlas.sceneContextSources(atlas, nativeScene, titleBoxes, tile)) {
                                if (!needsContextualRecovery(tile)) break
                                val contextual = DraftNameAtlas.contextualTitle(atlas, tile, donor, bounds) ?: continue
                                try { readTitles(contextual) } finally { contextual.bitmap.recycle() }
                            }
                        }
                    } finally { nativeScene.bitmap.recycle() }
                }
                }
                for (slot in 0..4) {
                    targetedEnemyChampions[slot] = targetedEnemyReadings[slot].let {
                        it.champion.takeUnless { _ -> it.ambiguous }
                    }
                }
            } finally { atlas.bitmap.recycle() }

            // Detección proactiva de Clasificatoria Legendaria en pantalla completa
            if (!namesOnly) isLegendaryRanked = DraftValidationLayer.isLegendaryRankedDraft(
                fullOcrText = visionText?.text.orEmpty(),
                hasRealSummonerNames = allySummonerNamesCache.isNotEmpty()
            )
            isLegendaryRankedCache = isLegendaryRanked
            if (isLegendaryRanked) {
                AppLogger.d(TAG, "Clasificatoria Legendaria detectada en pantalla (Nombres anónimos). Búsqueda de invocadores desactivada.")
                allySummonerNamesCache.clear()
            }

            for (block in visionText?.textBlocks.orEmpty()) {
                for (line in block.lines) {
                    val text = line.text.trim()
                    if (text.isBlank() || text.length < 2) continue

                    val box = line.boundingBox
                    if (box != null && frameOverlay != null) {
                        if (android.graphics.Rect.intersects(box, frameOverlay)) {
                            continue // Ignorar texto que cae dentro de la ventana flotante
                        }
                    }

                    val centerY = box?.centerY() ?: 0
                    val centerX = box?.centerX() ?: 0
                    val xRatio = if (width > 0) centerX.toFloat() / width.toFloat() else 0.5f
                    val yRatio = if (height > 0) centerY.toFloat() / height.toFloat() else 0.5f

                    val lowerText = text.lowercase(Locale.ROOT)
                    val isAssistantOverlayText = lowerText.contains("campeones confirmados") || 
                                                 lowerText.contains("escaneo manual") || 
                                                 lowerText.contains("modo manual") ||
                                                 lowerText.contains("coach") ||
                                                 lowerText.contains("visor") ||
                                                 lowerText.contains("aliado") || lowerText.contains("rival")
                    if (isAssistantOverlayText) continue

                    val textNormLine = DraftValidationLayer.normalize(lowerText)

                    // Detección de Selección Activa en la cabecera / pantalla (Ej: "LOS OPONENTES ESTÁN ELIGIENDO", "ELIGE TU CAMPEÓN")
                    val isSelectionPhaseText = textNormLine.contains("estan eligiendo") || 
                                               textNormLine.contains("estao escolhendo") || 
                                               textNormLine.contains("are picking") || 
                                               textNormLine.contains("are choosing") ||
                                               textNormLine.contains("elige tu") || 
                                               textNormLine.contains("escolha seu") || 
                                               textNormLine.contains("choose your") || 
                                               textNormLine.contains("bloquea") || 
                                               textNormLine.contains("bloqueie") || 
                                               textNormLine.contains("ban a")
                    if (isSelectionPhaseText) {
                        isActiveSelectionDetected = true
                    }

                    if (yRatio < 0.22f && (textNormLine.contains("fase de preparacion") || 
                        textNormLine.contains("fase de preparacao") || 
                        textNormLine.contains("preparation phase") ||
                        (textNormLine.contains("preparaci") && !textNormLine.contains("preselecci")) ||
                        (textNormLine.contains("preparaç") && !textNormLine.contains("pre-seleç")))) {
                        isPreparationBannerDetected = true
                    }

                    // EXCLUSIÓN DEL OVERLAY FLOTANTE DEL ASISTENTE
                    if (box != null && frameOverlay != null && android.graphics.Rect.intersects(box, frameOverlay)) {
                        continue
                    }

                    // Detección automática de Primera / Segunda Selección por texto y ubicación espacial superior
                    val textNorm = DraftValidationLayer.normalize(text)

                    val hasPrimera = textNorm.contains("primera eleccion") || textNorm.contains("primera seleccion") ||
                                     textNorm.contains("primer pick") || textNorm.contains("first pick") ||
                                     textNorm.contains("1a eleccion") || textNorm.contains("1ª eleccion") ||
                                     textNorm.contains("1.a eleccion") || textNorm.contains("1.ª eleccion") ||
                                     textNorm.contains("1a seleccion") || textNorm.contains("1ª seleccion") ||
                                     textNorm.contains("1.a seleccion") || textNorm.contains("1.ª seleccion") ||
                                     textNorm.contains("primeira escolha") || textNorm.contains("primeira selecao")

                    val hasSegunda = textNorm.contains("segunda eleccion") || textNorm.contains("segunda seleccion") ||
                                     textNorm.contains("segundo pick") || textNorm.contains("second pick") ||
                                     textNorm.contains("2a eleccion") || textNorm.contains("2ª eleccion") ||
                                     textNorm.contains("2.a eleccion") || textNorm.contains("2.ª eleccion") ||
                                     textNorm.contains("2a seleccion") || textNorm.contains("2ª seleccion") ||
                                     textNorm.contains("2.a seleccion") || textNorm.contains("2.ª seleccion") ||
                                     textNorm.contains("segunda escolha") || textNorm.contains("segunda selecao")

                    // Detectar en la cabecera superior extrema donde aparecen los banners oficiales
                    if (yRatio < 0.25f && (xRatio < 0.40f || xRatio > 0.60f)) {
                        if (hasPrimera) {
                            if (xRatio > 0.50f) {
                                detectedFirstPick = false
                                AppLogger.d(TAG, "OCR Primera Selección detectada en lado RIVAL (xRatio=$xRatio) -> Aliados = Segunda Selección")
                            } else {
                                detectedFirstPick = true
                                AppLogger.d(TAG, "OCR Primera Selección detectada en lado ALIADO (xRatio=$xRatio) -> Aliados = Primera Selección")
                            }
                        } else if (hasSegunda) {
                            if (xRatio > 0.50f) {
                                detectedFirstPick = true
                                AppLogger.d(TAG, "OCR Segunda Selección detectada en lado RIVAL (xRatio=$xRatio) -> Aliados = Primera Selección")
                            } else {
                                detectedFirstPick = false
                                AppLogger.d(TAG, "OCR Segunda Selección detectada en lado ALIADO (xRatio=$xRatio) -> Aliados = Segunda Selección")
                            }
                        }
                    }

                    // Si el texto es una indicación de primera/segunda selección o ruido de interfaz general, descartarlo
                    if (hasPrimera || hasSegunda || DraftValidationLayer.isNoiseText(text)) {
                        continue
                    }

                    // Ignorar cualquier texto generado por el overlay de depuración
                    if (text.contains("[") || text.contains("]") ||
                        text.contains("VISUAL", ignoreCase = true) || text.contains("VIS:", ignoreCase = true) ||
                        text.contains("OCR", ignoreCase = true) || text.contains("INVOCADOR", ignoreCase = true) ||
                        text.contains("CAMPEÓN", ignoreCase = true) || text.contains("CAMPEON", ignoreCase = true) ||
                        text.contains("RIVAL", ignoreCase = true) || text.contains("VACÍO", ignoreCase = true) ||
                        text.contains("VACIO", ignoreCase = true) || text.contains("CONFIRMADO", ignoreCase = true) ||
                        text.contains("AMBIGUO", ignoreCase = true) || text.contains("⚡") || text.contains("🐛") ||
                        text.contains("Diagnóstico", ignoreCase = true) || text.contains("Diagnostico", ignoreCase = true) ||
                        text.contains("Score", ignoreCase = true)) continue
                    
                    detectedWords.add(text)

                    // Header names are not evidence of bans; only stable header portraits qualify.
                    if (yRatio < 0.12f) continue
                    if (yRatio > 0.880f) continue

                    val boxLeftRatio = if (box != null && width > 0) box.left.toFloat() / width.toFloat() else xRatio
                    val boxRightRatio = if (box != null && width > 0) box.right.toFloat() / width.toFloat() else xRatio

                    val isAllyCol = (xRatio in calib.allyOcrMinX..calib.allyOcrMaxX) ||
                            (xRatio < 0.32f && (boxLeftRatio <= calib.allyOcrMaxX && boxRightRatio >= calib.allyOcrMinX))
                    val isEnemyCol = (xRatio in calib.enemyOcrMinX..calib.enemyOcrMaxX) ||
                            (xRatio > 0.78f && (boxLeftRatio <= calib.enemyOcrMaxX && boxRightRatio >= calib.enemyOcrMinX))

                    // 1.1 COLUMNA ALIADA (Texto a la derecha del avatar aliado)
                    if (isAllyCol) {
                        var bestSlot = -1
                        var minDiff = 0.095f
                        for (s in 0..4) {
                            val diff = kotlin.math.abs(yRatio - calib.allySlotYRatios[s])
                            if (diff < minDiff) {
                                minDiff = diff
                                bestSlot = s
                            }
                        }
                        if (bestSlot != -1) {
                            allySlotTexts[bestSlot].add(Pair(text, box))
                        }
                    }
                    // 1.2 COLUMNA ENEMIGA (Texto a la izquierda del avatar rival)
                    else if (isEnemyCol) {
                        var bestSlot = -1
                        var minDiff = 0.095f
                        for (s in 0..4) {
                            val diff = kotlin.math.abs(yRatio - calib.enemySlotYRatios[s])
                            if (diff < minDiff) {
                                minDiff = diff
                                bestSlot = s
                            }
                        }
                        if (bestSlot != -1) {
                            enemySlotTexts[bestSlot].add(Pair(text, box))
                        }
                    }
                }
            }

            if (isActiveSelectionDetected) {
                isPreparationPhase = false
                AppLogger.d(TAG, "OCR: Selección activa en curso detectada ('Están eligiendo / Elige / Bloquea'). Fase de Preparación desactivada.")
            } else if (isPreparationBannerDetected) {
                isPreparationPhase = true
                AppLogger.d(TAG, "OCR: Banner 'Fase de Preparación' confirmado en cabecera.")
            }

            userExplicitlyConfirmed = false
            val currentUserNameClean = if (!namesOnly && !isLegendaryRanked) {
                try {
                    val u1 = com.example.util.SubscriptionManager.userName.value.trim().lowercase(Locale.ROOT).replace(" ", "")
                    val u2 = com.example.util.AuthManager.getAuth()?.currentUser?.displayName?.trim()?.lowercase(Locale.ROOT)?.replace(" ", "") ?: ""
                    val u3 = try { if (context != null) com.example.data.AccountProfileManager.getActiveProfile(context).name.trim().lowercase(Locale.ROOT).replace(" ", "") else "" } catch (_: Exception) { "" }
                    listOf(u1, u2, u3, "yo", "tu").filter { it.isNotBlank() }
                } catch (_: Exception) {
                    listOf("yo", "tu")
                }
            } else {
                emptyList()
            }

            val tentativeFirstPick = detectedFirstPick ?: currentIsFirstPick ?: false
            currentScanFrameOcrLanes.clear()

            // Procesar textos aliados: Detección estricta de Línea 1 (Rol o Campeón) y Línea 2 (Nombre de Invocador)
            for (i in 0..4) {
                val slot = allySlots[i]
                val entries = allySlotTexts[i]

                var detectedRoleInSlot: LaneRole? = null
                var detectedChampInSlot: Champion? = null
                val summonerCandidates = mutableListOf<String>()

                val titleRect = AdaptiveScreenLayoutEngine.calculateSlotNameRect(width, height, true, i, calib)
                val titleLines = entries.filter { (_, box) -> box != null && titleRect.contains(box.centerX(), box.centerY()) }
                    .map { it.first to it.second!!.centerY() }
                val isolated = targetedAllyReadings[i]
                val reading = if (isolated.ambiguous || isolated.lane != null ||
                    isolated.champion != null || isolated.unpicked) isolated
                    else AllyDraftNameReader.readTitleRows(titleLines, (titleRect.height() * 0.30f).toInt(), allChamps,
                        (height * (calib.allySlotYRatios[i] + 0.005f * calib.nameBandScale)).toInt())
                detectedRoleInSlot = reading.lane
                val stableTitle = titleConfirmation.observe(true, i,
                    reading.champion?.id ?: reading.lane?.let { "lane:${it.name}" },
                    exhaustive = !quickTitlePass)
                detectedChampInSlot = reading.champion.takeIf { stableTitle }
                if (detectedRoleInSlot != null && (stableTitle || allySlotConfirmedChampions[i] == null)) {
                    currentScanFrameOcrLanes[i] = detectedRoleInSlot
                    slot.explicitRole = detectedRoleInSlot
                }
                if (detectedChampInSlot != null) freshAllyChampions[i] = detectedChampInSlot
                if (entries.isNotEmpty()) {
                    // 3. ANALIZAR NOMBRE DE INVOCADOR / TAG DE USUARIO:
                    for ((line, box) in entries) {
                        val safeBox = box ?: Rect(0, 0, 10, 10)
                        if (DraftValidationLayer.isNoiseText(line)) continue

                        val lineNorm = DraftValidationLayer.normalize(line).lowercase(Locale.ROOT)

                        // DETECCIÓN INFALIBLE DEL SLOT DEL USUARIO EN WILD RIFT:
                        // 1) En Wild Rift, el indicador/botón "Porcentaje de victorias..." ("Taxa de vit...", "Win rate...")
                        //    aparece ÚNICAMENTE en el slot del propio usuario local.
                        val isWinRateIndicator = lineNorm.contains("porcentaje de vic") ||
                            lineNorm.contains("porcentaje de") ||
                            lineNorm.contains("porcentaje") ||
                            lineNorm.contains("taxa de vit") ||
                            lineNorm.contains("taxa de") ||
                            lineNorm.contains("win rate") ||
                            lineNorm.contains("winrate")

                        val selfMarker = AllyDraftNameReader.identifiesUser(line, emptyList())
                        val isPlayerNameLine = box != null && box.centerY() > height * (calib.allySlotYRatios[i] + 0.005f * calib.nameBandScale)
                        if (isPlayerNameLine && box != null) {
                            val score = AllyPlayerSlotDetector.score(bitmap, box)
                            if (score > (userHighlightScores[i] ?: 0f)) userHighlightScores[i] = score
                        }
                        val isUserTag = !isLegendaryRanked && (selfMarker ||
                            (isPlayerNameLine && AllyDraftNameReader.identifiesUser(line, currentUserNameClean)))

                        if (isUserTag) {
                            userSlotIndex = i
                            userExplicitlyConfirmed = true
                            textDiagnosticsList.add(
                                TextBlockDiagnostic(
                                    text = line,
                                    rect = safeBox,
                                    isAlly = true,
                                    slotIndex = i,
                                    tag = "¡TU SLOT!",
                                    color = android.graphics.Color.YELLOW
                                )
                            )
                            AppLogger.d(TAG, "Slot del usuario confirmado explícitamente en Slot Aliado $i ('$line')")
                        }

                        val strippedCandidate = DraftValidationLayer.stripLeadingMasteryOrRoleIcon(line)
                        if (!isLegendaryRanked && line.length in 2..24 && !line.startsWith("(") && !line.endsWith(")") &&
                            !isWinRateIndicator &&
                            DraftValidationLayer.parseRoleFromText(line) == null &&
                            DraftValidationLayer.parseRoleFromText(strippedCandidate) == null &&
                            ChampionNameResolver.findChampionInText(line, allChamps) == null &&
                            ChampionNameResolver.findChampionInText(strippedCandidate, allChamps) == null) {
                            summonerCandidates.add(line)
                        }
                    }
                }

                // Guardar nombre de invocador detectado al instante
                if (summonerCandidates.isNotEmpty() && !isLegendaryRanked) {
                    val candidateName = summonerCandidates.first()
                    if (!candidateName.lowercase(Locale.ROOT).startsWith("jugador en") &&
                        !candidateName.lowercase(Locale.ROOT).startsWith("jogador na")) {
                        isLegendaryRanked = false
                        isLegendaryRankedCache = false
                        allySummonerNamesCache[i] = candidateName
                        textDiagnosticsList.add(
                            TextBlockDiagnostic(
                                text = candidateName,
                                rect = entries.lastOrNull()?.second ?: Rect(0, 0, 10, 10),
                                isAlly = true,
                                slotIndex = i,
                                tag = "INVOCADOR: $candidateName",
                                color = android.graphics.Color.WHITE
                            )
                        )
                    }
                }

                // REGLAS ESTRICTAS DEL USUARIO:
                // "al seleccionar el campeón es porque has tomado su nombre lo cual es 100% correcto y no deberías quitarlo"
                // Si el OCR detecta un campeón en este slot, se confirma al 100%.
                // Si en frames subsiguientes no se detecta nuevo texto, se MANTIENE intacto el campeón ya confirmado.
                if (detectedChampInSlot != null) {
                    allyUnpickedTitleEvidence[i] = 0
                    allySlotConfirmedChampions[i] = detectedChampInSlot
                    allySlotNameConfirmed[i] = true
                    allyOcrChampions[i] = detectedChampInSlot
                    slot.champion = detectedChampInSlot
                    slot.confidencePercent = 100
                    slot.isLikelyUnpicked = false
                } else if (allySlotConfirmedChampions[i] != null) {
                    val existingChamp = allySlotConfirmedChampions[i]
                    val unpickedEvidence = AllyDraftReconciler.nextConfirmedUnpickedEvidence(
                        alreadyConfirmed = true,
                        freshChampionObserved = reading.champion != null,
                        stableLaneObserved = detectedRoleInSlot != null && stableTitle,
                        exhaustiveRead = !quickTitlePass,
                        previousEvidence = allyUnpickedTitleEvidence[i]
                    )
                    allyUnpickedTitleEvidence[i] = unpickedEvidence
                    if (AllyDraftReconciler.shouldClearConfirmedChampion(unpickedEvidence)) {
                        // A deliberate unpick is the only per-slot transition
                        // that can erase a confirmed ally before the session
                        // reset. One mismatched lane title must never do it.
                        allySlotConfirmedChampions[i] = null
                        allySlotNameConfirmed[i] = false
                        allyOcrChampions[i] = null
                        slot.champion = null
                        slot.confidencePercent = 0
                        slot.isLikelyUnpicked = true
                        allySlotFilters[i].reset()
                        allyUnpickedTitleEvidence[i] = 0
                    } else {
                        // Mantener el campeón ya confirmado previamente.
                        allyOcrChampions[i] = existingChamp
                        slot.champion = existingChamp
                        slot.confidencePercent = 100
                        slot.isLikelyUnpicked = false
                    }
                } else if (detectedRoleInSlot != null && stableTitle) {
                    // El slot está mostrando el nombre de la línea asignada (ej. "CALLE CENTRAL", "APOYO", "JUNGLA").
                    // Sin un campeón confirmado, esto indica que sigue vacío.
                    allySlotConfirmedChampions[i] = null
                    allySlotNameConfirmed[i] = false
                    allyOcrChampions[i] = null
                    slot.champion = null
                    slot.confidencePercent = 0
                    slot.isLikelyUnpicked = true
                } else {
                    // El slot aún no ha seleccionado ningún campeón
                    allySlotConfirmedChampions[i] = null
                    allySlotNameConfirmed[i] = false
                    allyOcrChampions[i] = null
                    slot.champion = null
                    slot.confidencePercent = 0
                    slot.isLikelyUnpicked = true
                    allySlotFilters[i].reset()
                    allyUnpickedTitleEvidence[i] = 0
                }
            }

            // The local player row is tinted warm yellow in Wild Rift. OCR can
            // lose the username, especially after the row changes from its
            // lane title to the selected champion, so use the color only as a
            // slot identity signal and keep the role from that same slot.
            AllyPlayerSlotDetector.choose(userHighlightScores)?.let { highlightedSlot ->
                if (userSlotIndex == null || userSlotIndex != highlightedSlot) {
                    AppLogger.d(TAG, "Slot del usuario confirmado por resaltado amarillo: $highlightedSlot")
                }
                userSlotIndex = highlightedSlot
                userExplicitlyConfirmed = true
            }

            // Un campeón confirmado por el lado aliado no puede quedar vivo en la memoria rival.
            val currentAllyIds = allySlotConfirmedChampions.mapNotNull { it?.id }.toSet()
            for (i in 0..4) {
                if (currentAllyIds.contains(enemySlotConfirmedChampions[i]?.id)) {
                    enemySlotConfirmedChampions[i] = null
                    enemyOcrChampions[i] = null
                    enemySlots[i].champion = null
                    enemySlots[i].isLikelyUnpicked = true
                }
            }

            // Remove stale copies when an already selected champion moves to another slot.
            for ((slotIndex, champion) in freshAllyChampions) {
                for (other in 0..4) {
                    if (other != slotIndex && allySlots[other].champion?.id == champion.id &&
                        freshAllyChampions[other]?.id != champion.id) {
                        allySlots[other].champion = null
                        allySlots[other].isLikelyUnpicked = true
                        allySlotConfirmedChampions[other] = null
                        allyOcrChampions[other] = null
                        allySlotFilters[other].reset()
                        allyUnpickedTitleEvidence[other] = 0
                    }
                }
            }
            // Once a champion is locked, its lane belongs to that physical
            // screen row. A partial OCR read of a neighbouring title must not
            // move an ADC (or any selected ally) into Jungle or another role.
            var resolvedRoles = AllyDraftReconciler.observedRolesKeepingConfirmedSlots(
                currentScanFrameOcrLanes,
                previousLanes,
                allySlotConfirmedChampions.indices.filter { allySlotConfirmedChampions[it] != null }.toSet()
            )

            // Solo identidad observada y línea del mismo puesto pueden confirmar tu línea.
            if (userSlotIndex != null) {
                cachedUserSlotIndex = userSlotIndex
            } else if (cachedUserSlotIndex != null) {
                userSlotIndex = cachedUserSlotIndex
                userExplicitlyConfirmed = true
            }

            val uIdx = userSlotIndex
            if (uIdx != null && uIdx in 0..4) {
                val explicitRole = resolvedRoles[uIdx]
                if (explicitRole != null) {
                    userDetectedLane = explicitRole
                    AppLogger.d(TAG, "Rol de usuario confirmado explícitamente en Slot $uIdx -> ${userDetectedLane.shortName}")
                } else {
                    userExplicitlyConfirmed = false
                    userDetectedLane = currentActiveRole
                }
            } else if (currentActiveRole != null) {
                userDetectedLane = currentActiveRole
            }

            // If the current frame has a reliable local-player marker but the
            // lane title was already replaced, the active lane is still tied
            // to that same slot. Remove a stale duplicate before publishing.
            // The configured active role is a recommendation preference, not
            // evidence for the physical highlighted player row. Using it as a
            // fallback here used to reassign a detected ADC to Jungle whenever
            // its lane title had already changed to the champion name.
            val roleToPin = if (uIdx != null && userExplicitlyConfirmed) resolvedRoles[uIdx] else null
            resolvedRoles = AllyDraftReconciler.pinUserSlotRole(resolvedRoles, uIdx, roleToPin)
            allySlotOcrLaneCache.clear()
            allySlotOcrLaneCache.putAll(resolvedRoles)
            allySlotRolesCache.clear()
            allySlotRolesCache.putAll(resolvedRoles)
            for (slot in allySlots) slot.explicitRole = resolvedRoles[slot.slotIndex]

            // Para el lado rival: Analizamos el texto de cada slot.
            // En Wild Rift, cuando un rival fija o selecciona un campeón, el nombre aparece en texto:
            // "ANNIE", "VOLIBEAR", "SERAPHINE", "ASHE", "SHYVANA", "YUUMI", "SAMIRA", etc.
            // Mientras no seleccione, muestra "Jugador 1", "Jugador 2", etc.
            for (i in 0..4) {
                var detectedEnemyChamp: Champion? = null
                val enemyEntries = enemySlotTexts[i]

                for ((line, box) in enemyEntries) {
                    val safeBox = box ?: Rect(0, 0, 10, 10)
                    if (DraftValidationLayer.isNoiseText(line)) continue

                    val strippedLine = DraftValidationLayer.stripLeadingMasteryOrRoleIcon(line)
                    val cleanLine = line.replace(Regex("^[^a-zA-Z0-9]+"), "").trim()
                    val lineWithoutLeadingArtifact = if (cleanLine.length > 2 && (cleanLine[1] == ' ' || cleanLine[2] == ' ')) {
                        cleanLine.dropWhile { it != ' ' }.trim()
                    } else cleanLine
                    val tokens = cleanLine.split(Regex("\\s+"))
                    val tokenAfter1 = if (tokens.size > 1) tokens.drop(1).joinToString(" ") else null
                    val tokenAfter2 = if (tokens.size > 2) tokens.drop(2).joinToString(" ") else null
                    val tokenLast = if (tokens.isNotEmpty()) tokens.last() else null

                    val matched = ChampionNameResolver.findChampionInText(strippedLine, allChamps)
                        ?: ChampionNameResolver.findChampionInText(cleanLine, allChamps)
                        ?: ChampionNameResolver.findChampionInText(lineWithoutLeadingArtifact, allChamps)
                        ?: ChampionNameResolver.findChampionInText(line, allChamps)
                        ?: (if (tokenAfter1 != null) ChampionNameResolver.findChampionInText(tokenAfter1, allChamps) else null)
                        ?: (if (tokenAfter2 != null) ChampionNameResolver.findChampionInText(tokenAfter2, allChamps) else null)
                        ?: (if (tokenLast != null) ChampionNameResolver.findChampionInText(tokenLast, allChamps) else null)

                    if (matched != null) {
                        detectedEnemyChamp = matched
                        textDiagnosticsList.add(
                            TextBlockDiagnostic(
                                text = line,
                                rect = safeBox,
                                isAlly = false,
                                slotIndex = i,
                                tag = "RIVAL: ${matched.name}",
                                color = android.graphics.Color.RED
                            )
                        )
                        AppLogger.d(TAG, "OCR Rival Slot $i -> Campeón 100%: ${matched.name}")
                        break
                    }
                }

                detectedEnemyChamp = (targetedEnemyChampions[i] ?: detectedEnemyChamp).takeIf {
                    titleConfirmation.observe(false, i, it?.id, exhaustive = !quickTitlePass)
                }

                // REGLAS ESTRICTAS DEL USUARIO:
                // Si el OCR detecta un campeón en el slot rival, se confirma al 100% y se guarda en memoria.
                // Si en fotogramas posteriores no se detecta nuevo texto, se MANTIENE intacto el campeón ya confirmado.
                if (detectedEnemyChamp != null) {
                    enemySlotConfirmedChampions[i] = detectedEnemyChamp
                    enemySlotNameConfirmed[i] = true
                    enemyOcrChampions[i] = detectedEnemyChamp
                    enemySlots[i].champion = detectedEnemyChamp
                    enemySlots[i].confidencePercent = 100
                    enemySlots[i].isLikelyUnpicked = false
                } else if (enemySlotConfirmedChampions[i] != null && enemySlotNameConfirmed[i]) {
                    val existingEnemy = enemySlotConfirmedChampions[i]
                    enemyOcrChampions[i] = existingEnemy
                    enemySlots[i].champion = existingEnemy
                    enemySlots[i].confidencePercent = 100
                    enemySlots[i].isLikelyUnpicked = false
                } else {
                    enemySlotConfirmedChampions[i] = null
                    enemySlotNameConfirmed[i] = false
                    enemyOcrChampions[i] = null
                    enemySlots[i].champion = null
                    enemySlots[i].confidencePercent = 0
                    enemySlots[i].isLikelyUnpicked = true
                    enemySlotFilters[i].reset()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.e(TAG, "Error durante el análisis OCR", e)
            ocrFailure = e.stackTraceToString()
        }

        // -----------------------------------------------------------------------------------------
        // PASO 2: ASIGNACIÓN DE ROLES EXPLÍCITOS (Solo cuando hay texto comprobado)
        // -----------------------------------------------------------------------------------------
        for (i in 0..4) {
            val slot = allySlots[i]
            if (slot.explicitRole == null) {
                slot.explicitRole = allySlotRolesCache[i]
            }
        }
        // No forzamos roles naturales aquí, DraftValidationLayer se encarga de usar el índice del slot si hace falta.

        // -----------------------------------------------------------------------------------------
        // PASO 3: EVALUACIÓN DE SLOTS Y DIAGNÓSTICO EN TIEMPO REAL (100% BASADO EN OCR Y ROLES)
        // -----------------------------------------------------------------------------------------
        val allySlotYRatios = calib.allySlotYRatios
        val enemySlotYRatios = calib.enemySlotYRatios
        val diagnosticsList = mutableListOf<SlotDiagnostic>()

        // 3.1 Aliados: Si se detectó el nombre del campeón en el slot, se asocia directamente a la línea memorizada de ese slot
        for (i in 0..4) {
            val slot = allySlots[i]
            val roiRect = AdaptiveScreenLayoutEngine.calculateSlotCropRect(width, height, true, i, calib)

            val ocrChamp = allyOcrChampions[i]
            val roleForSlot = allySlotRolesCache[i]
            val isUnpicked = (slot.champion == null && allySlotConfirmedChampions[i] == null)

            val finalChamp = allySlotFilters[i].process(ocrChamp, isUnpicked = isUnpicked, persistentCache = allySlotConfirmedChampions[i])
            
            if (finalChamp != null) {
                allySlotConfirmedChampions[i] = finalChamp
                slot.champion = finalChamp
                slot.confidencePercent = 100
                slot.explicitRole = roleForSlot
                slot.assignedRole = roleForSlot
            } else {
                slot.champion = null
                slot.confidencePercent = 0
                slot.explicitRole = roleForSlot
            }

            val diagStatus = if (finalChamp != null) DiagnosticStatus.CONFIRMADO else DiagnosticStatus.VACIO
            val diagReason = if (finalChamp != null) {
                "Campeón confirmado por nombre OCR: ${finalChamp.name} -> ${roleForSlot?.shortName ?: "Línea pendiente"}"
            } else {
                "Esperando selección en carril ${roleForSlot?.shortName ?: "Línea pendiente"} (${allySummonerNamesCache[i] ?: "Invocador"})"
            }

            val diagnostic = SlotDiagnostic(
                slotIndex = i,
                isAlly = true,
                roiRect = roiRect,
                candidate1 = finalChamp,
                score1 = if (finalChamp != null) 1.0f else 0.0f,
                candidate2 = null,
                score2 = 0f,
                margin = if (finalChamp != null) 1.0f else 0f,
                ocrChampion = ocrChamp,
                finalChampion = finalChamp,
                status = diagStatus,
                reason = diagReason
            )
            diagnosticsList.add(diagnostic)
            AppLogger.d(TAG, diagnostic.toFormattedString())
        }

        // 3.2 Rivales: Se detecta el nombre del campeón cuando desaparece 'Jugador X'
        for (i in 0..4) {
            val slot = enemySlots[i]
            val roiRect = AdaptiveScreenLayoutEngine.calculateSlotCropRect(width, height, false, i, calib)

            val ocrChamp = enemyOcrChampions[i]
            val isUnpicked = (slot.champion == null && enemySlotConfirmedChampions[i] == null)

            val finalChamp = enemySlotFilters[i].process(ocrChamp, isUnpicked = isUnpicked, persistentCache = enemySlotConfirmedChampions[i])

            if (finalChamp != null) {
                enemySlotConfirmedChampions[i] = finalChamp
                slot.champion = finalChamp
                slot.confidencePercent = 100
            } else {
                slot.champion = null
                slot.confidencePercent = 0
            }

            val diagStatus = if (finalChamp != null) DiagnosticStatus.CONFIRMADO else DiagnosticStatus.VACIO
            val diagReason = if (finalChamp != null) {
                "Campeón rival confirmado por OCR: ${finalChamp.name}"
            } else {
                "Slot rival esperando selección (Jugador ${i + 1})"
            }

            val diagnostic = SlotDiagnostic(
                slotIndex = i,
                isAlly = false,
                roiRect = roiRect,
                candidate1 = finalChamp,
                score1 = if (finalChamp != null) 1.0f else 0.0f,
                candidate2 = null,
                score2 = 0f,
                margin = if (finalChamp != null) 1.0f else 0f,
                ocrChampion = ocrChamp,
                finalChampion = finalChamp,
                status = diagStatus,
                reason = diagReason
            )
            diagnosticsList.add(diagnostic)
            AppLogger.d(TAG, diagnostic.toFormattedString())
        }

        // -----------------------------------------------------------------------------------------
        // PASO 3.3: ESCANEO DE HECHIZOS DE INVOCADOR ALIADOS (SUMMONER SPELLS)
        // -----------------------------------------------------------------------------------------
        // En Wild Rift, los hechizos aliados se sitúan en el extremo izquierdo de la pantalla:
        val spellSize = (height * calib.spellSizeRatio).toInt().coerceAtLeast(18)
        val spellLeft = (width * calib.spellLeftRatio).toInt().coerceIn(0, width - spellSize)
        val spellRight = spellLeft + spellSize

        val allySpellsMap = mutableMapOf<Int, MutableList<String>>()
        val detectedSpellsList = mutableListOf<com.example.util.SummonerSpellDetector.SpellMatch>()

        if (!namesOnly) for (i in 0..4) {
            val yCenter = (height * (allySlotYRatios[i] + calib.spellYOffsetRatio)).toInt()

            val spell1Top = (yCenter - spellSize - (height * 0.003f).toInt()).coerceIn(0, height - spellSize)
            val spell1Bottom = spell1Top + spellSize
            val spell2Top = (yCenter + (height * 0.003f).toInt()).coerceIn(0, height - spellSize)
            val spell2Bottom = spell2Top + spellSize

            val allyCandidateRects = listOf(
                // Hechizo 1 (arriba)
                Rect(spellLeft, spell1Top, spellRight, spell1Bottom),
                // Hechizo 2 (abajo)
                Rect(spellLeft, spell2Top, spellRight, spell2Bottom)
            )

            val allySlotSpells = mutableListOf<String>()
            for (r in allyCandidateRects) {
                if (allySlotSpells.size >= 2) break
                try {
                    val crop = Bitmap.createBitmap(bitmap, r.left, r.top, r.width(), r.height())
                    val match = SummonerSpellDetector.detectSpell(crop, r)
                    crop.recycle()
                    if (match != null && !allySlotSpells.contains(match.spellName)) {
                        allySlotSpells.add(match.spellName)
                        detectedSpellsList.add(match)
                    }
                } catch (_: Exception) {}
            }
            if (allySlotSpells.isNotEmpty()) {
                allySpellsMap[i] = allySlotSpells
            }
            allySlots[i].summonerSpells = allySlotSpells
        }

        // -----------------------------------------------------------------------------------------
        // PASO 3.4: RECONOCIMIENTO VISUAL INTELIGENTE DEL 10º PICK (ÚLTIMO PICK DEL DRAFT)
        // En Wild Rift, cuando el último jugador selecciona su campeón, la partida transiciona
        // inmediatamente a la pantalla de carga del juego, por lo que el nombre textual desaparece
        // y el OCR no puede leerlo.
        // La secuencia de selección según el orden de Draft:
        // - Si el Equipo Aliado es Primer Pick (1A -> 2E -> 2A -> 2E -> 2A -> 1E):
        //   El 10º pick es RIVAL (el último campeón enemigo). Se aplica reconocimiento visual al slot rival restante.
        // - Si el Equipo Aliado es Segundo Pick (1E -> 2A -> 2E -> 2A -> 2E -> 1A):
        //   El 10º pick es ALIADO (el último campeón aliado). Se aplica reconocimiento visual al slot aliado restante.
        // -----------------------------------------------------------------------------------------
        val totalAllyOcr = allySlotNameConfirmed.count { it }
        val totalEnemyOcr = enemySlotNameConfirmed.count { it }

        // Recover the order from a valid prefix even when auto-scan starts late.
        // Ambiguous prefixes preserve observed order; only an explicit manual choice overrides it.
        val missingTenthSide = DraftPickOrderPolicy.tenthSideFromTitles(
            allySlotNameConfirmed.toList(), enemySlotNameConfirmed.toList())
        detectedFirstPick = if (missingTenthSide != null) {
            DraftPickOrderPolicy.firstPickFromTenthSide(missingTenthSide).also { observedFirstPick = it }
        } else recoverFirstPick(totalAllyOcr, totalEnemyOcr, detectedFirstPick)

        val effectiveFirstPick = currentIsFirstPick ?: detectedFirstPick ?: false
        // Unknown is not "rivals first": the viewer must not label the wrong
        // tenth side before an observed title sequence or manual choice exists.
        isFirstPickState.value = currentIsFirstPick ?: detectedFirstPick
        val pickSequence = getDraftPickSequence(effectiveFirstPick)

        // -----------------------------------------------------------------------------------------
        // PASO 3.5: MOTOR RECONOCIMIENTO DE RETRATOS LOCALES PARA EL 10º PICK
        // REGLA CRÍTICA:
        // - Si Rival es 1ª Selección (isFirstPick == false) -> 10º Pick es ALIADO 5 (isAlly = true, slotIndex = 4).
        // - Si Aliado es 1ª Selección (isFirstPick == true) -> 10º Pick es RIVAL 5 (isAlly = false, slotIndex = 4).
        // Se activa cuando las 9 selecciones previas están listas o el slot objetivo está pendiente.
        // -----------------------------------------------------------------------------------------
        val tenthTurn = pickSequence.last()
        val tenthIsAlly = tenthTurn.isAlly
        val tenthSlotIndex = tenthTurn.slotIndex
        val tenthPickSideHint = when {
            missingTenthSide != null -> if (missingTenthSide) BanSide.ALLY else BanSide.ENEMY
            currentIsFirstPick != null -> if (tenthIsAlly) BanSide.ALLY else BanSide.ENEMY
            detectedFirstPick != null -> if (tenthIsAlly) BanSide.ALLY else BanSide.ENEMY
            else -> null
        }

        val draftVisible = allyOcrChampions.any { it != null } || enemyOcrChampions.any { it != null } ||
            currentScanFrameOcrLanes.isNotEmpty() || isActiveSelectionDetected || isPreparationPhase
        if (detectBannedPortraits) banDetectionActiveFlow.value = true
        if (!namesOnly && detectBannedPortraits && draftVisible) {
            val exclusions = frameDiagnosticTexts + listOfNotNull(frameOverlay)
            val pickedIds = (allyOcrChampions.filterNotNull() + enemyOcrChampions.filterNotNull()).map { it.id }.toSet()
            bannedChampionIdsFlow.value = bannedPortraitScanner.scan(bitmap, context,
                android.os.SystemClock.elapsedRealtime(), exclusions, calib, pickedIds,
                tenthPickSide = tenthPickSideHint)
            banSlotsFlow.value = bannedPortraitScanner.slots
        }

        val otherPicks = getConfirmedPicksExcept(tenthTurn, confirmedHudPicks)
        val confirmedPicksCount = otherPicks.size
        val confirmedChampIds = otherPicks.map { it.id }.toSet() + detectedBannedChampionIds

        var detectedTenthChampion: Champion? = null
        var isTenthConfirmed = false

        val targetSlot = if (tenthIsAlly) allySlots[tenthSlotIndex] else enemySlots[tenthSlotIndex]
        val targetNameConfirmed = if (tenthIsAlly) allySlotNameConfirmed[tenthSlotIndex] else enemySlotNameConfirmed[tenthSlotIndex]
        val targetAlreadyConfirmed = targetNameConfirmed &&
            (if (tenthIsAlly) allySlotConfirmedChampions[tenthSlotIndex] != null else enemySlotConfirmedChampions[tenthSlotIndex] != null)

        // EXTRACCIÓN Y ANÁLISIS EN VIVO CONTINUO DEL 10º PICK (Reconocimiento visual local):
        // Se extrae el recorte del slot en cada fotograma para alimentar el visor en tiempo real y permitir pruebas del usuario en todo momento.
        val tenthCrop: Bitmap? = if (namesOnly) null else AdaptiveScreenLayoutEngine.extractSlotAvatarBitmap(
            sourceBitmap = bitmap,
            width = width,
            height = height,
            isAlly = tenthIsAlly,
            slotIndex = tenthSlotIndex,
            config = calib
        )

        if (tenthCrop != null && !tenthCrop.isRecycled) {
            TenthPickDiagnosticManager.recordTenthPickCrop(
                cropBitmap = tenthCrop,
                isAlly = tenthIsAlly,
                slotIndex = tenthSlotIndex,
                stage = "CROP_EXTRACTED",
                context = context
            )
        }

        val liteRTDecision = if (namesOnly) null else LiteRTVisionClassifier.executeTenthPickInference(
            cropBitmap = tenthCrop,
            isAlly = tenthIsAlly,
            confirmedChampionIds = confirmedChampIds,
            confirmedPicksCount = confirmedPicksCount,
            slotIndex = tenthSlotIndex,
            context = context,
            confirmedTargetChampion = targetSlot.champion?.takeIf { targetNameConfirmed },
            allowVisualConfirmation = missingTenthSide == tenthIsAlly
        )

        if (liteRTDecision != null && confirmedPicksCount >= 9) {
            val (champWinner, confidence) = liteRTDecision
            if (currentIsFirstPick == null) {
                detectedFirstPick = DraftPickOrderPolicy.firstPickFromTenthSide(tenthIsAlly)
                isFirstPickState.value = detectedFirstPick!!
            }
            lastVisualPick = tenthIsAlly to champWinner
            recordVisualEvidence(tenthIsAlly, tenthSlotIndex, champWinner)
            detectedTenthChampion = champWinner
            isTenthConfirmed = true
            if (tenthIsAlly) {
                allySlots[tenthSlotIndex].champion = champWinner
                allySlots[tenthSlotIndex].confidencePercent = confidence
                allySlots[tenthSlotIndex].isLikelyUnpicked = false
                allySlotConfirmedChampions[tenthSlotIndex] = champWinner
            } else {
                enemySlots[tenthSlotIndex].champion = champWinner
                enemySlots[tenthSlotIndex].confidencePercent = confidence
                enemySlots[tenthSlotIndex].isLikelyUnpicked = false
                enemySlotConfirmedChampions[tenthSlotIndex] = champWinner
            }
            AppLogger.d(TAG, "Reconocimiento visual local decidió el 10º Pick -> ${champWinner.name} ($confidence%)")
        } else if (targetAlreadyConfirmed || lastVisualPick?.first == tenthIsAlly) {
            // Preservar la confirmación previa del 10º pick en el modelo de juego
            val cachedChamp = if (targetAlreadyConfirmed) {
                if (tenthIsAlly) allySlotConfirmedChampions[tenthSlotIndex] else enemySlotConfirmedChampions[tenthSlotIndex]
            } else lastVisualPick?.second
            if (cachedChamp != null) {
                detectedTenthChampion = cachedChamp
                isTenthConfirmed = true
                if (tenthIsAlly) {
                    allySlotConfirmedChampions[tenthSlotIndex] = cachedChamp
                    allySlots[tenthSlotIndex].champion = cachedChamp
                    allySlots[tenthSlotIndex].confidencePercent = 100
                    allySlots[tenthSlotIndex].isLikelyUnpicked = false
                } else {
                    enemySlotConfirmedChampions[tenthSlotIndex] = cachedChamp
                    enemySlots[tenthSlotIndex].champion = cachedChamp
                    enemySlots[tenthSlotIndex].confidencePercent = 100
                    enemySlots[tenthSlotIndex].isLikelyUnpicked = false
                }
            }
        }

        try { tenthCrop?.recycle() } catch (_: Throwable) {}
        
        // Allied lanes require slot-local evidence. Champion affinity is not
        // evidence of the player's assigned lane, especially for flex picks.
        val resolvedAlliedRoles = AllyDraftReconciler.observedRoles(
            allySlotOcrLaneCache,
            allySlotRolesCache
        )
        // 4.1 Aliados: cada slot conserva la línea leída en su propia banda.
        val alliesMap = mutableMapOf<LaneRole, Champion>()
        val allyConfidences = mutableMapOf<LaneRole, Int>()

        for (i in 0..4) {
            val slot = allySlots[i]
            val role = resolvedAlliedRoles[i] ?: continue
            slot.assignedRole = role
            slot.explicitRole = role
            val champ = slot.champion
            if (champ != null) {
                alliesMap[role] = champ
                allyConfidences[role] = slot.confidencePercent.coerceIn(1, 100)
                AppLogger.d(TAG, "Aliado Slot $i (${role.shortName}) -> ${champ.name}")
            }
        }

        // 4.2 Enemigos: Asignación validada por roles primarios y secundarios de los picks seleccionados
        val standardRoles = listOf(LaneRole.TOP, LaneRole.JUNGLE, LaneRole.MID, LaneRole.ADC, LaneRole.SUPPORT)
        val validEnemySlots = enemySlots.filter { it.champion != null }
        val enemyResolved = DraftValidationLayer.resolveTeamRolesDetailed(validEnemySlots, allChamps, auditList, isAllyTeam = false)
        val enemiesMap = enemyResolved.assignments.toMutableMap()

        val assignedEnemyChamps = enemiesMap.values.map { it.id }.toSet()
        for (slot in validEnemySlots) {
            val champ = slot.champion ?: continue
            if (!assignedEnemyChamps.contains(champ.id)) {
                val availableRoles = standardRoles.filter { !enemiesMap.containsKey(it) }
                val targetRole = availableRoles.firstOrNull()
                if (targetRole != null) {
                    enemiesMap[targetRole] = champ
                    slot.assignedRole = targetRole
                    AppLogger.d(TAG, "Rival ${champ.name} preservado y asignado a ${targetRole.shortName}")
                }
            }
        }

        // Deduplicación: Un campeón aliado jamás puede aparecer en el equipo enemigo
        val allyChampIds = allySlots.mapNotNull { it.champion?.id }.toSet()
        val finalEnemiesMap = enemiesMap.filterNot { allyChampIds.contains(it.value.id) }
        val enemyConfidences = enemyResolved.confidences.filterKeys { finalEnemiesMap.containsKey(it) }

        // Los datos aliados siguen la misma línea observada que el campeón.
        val allySummonerNamesByRole = mutableMapOf<LaneRole, String>()
        val allySpellsByRole = mutableMapOf<LaneRole, List<String>>()

        for (i in 0..4) {
            val slot = allySlots[i]
            val role = allySlotRolesCache[i]
            if (role != null) {
                val sName = allySummonerNamesCache[i]
                if (!sName.isNullOrBlank()) {
                    allySummonerNamesByRole[role] = sName
                }
                val sp = allySpellsMap[i]
                if (!sp.isNullOrEmpty()) {
                    allySpellsByRole[role] = sp
                }
            }
        }

        val alliesBySlotMap = allySlots.mapNotNull { s -> s.champion?.let { s.slotIndex to it } }.toMap()
        val enemiesBySlotMap = enemySlots.mapNotNull { s -> s.champion?.let { s.slotIndex to it } }.toMap()

        val visualMatches = mutableMapOf<String, String>()
        for (i in 0..4) {
            // Solo publicamos identidades que el motor ya tiene asociadas al
            // puesto. No convertimos la línea observada ni el ordinal en un
            // supuesto campeón: si falta una confirmación, el visor conserva
            // «Aliado/Rival N» como marcador honesto.
            val allyChampionName = alliesBySlotMap[i]?.name
                ?: allySlotConfirmedChampions[i]?.name
                ?: allySlotImageEvidence[i]?.name
            if (!allyChampionName.isNullOrBlank()) visualMatches["ally_$i"] = allyChampionName

            val enemyChampionName = enemiesBySlotMap[i]?.name
                ?: enemySlotConfirmedChampions[i]?.name
                ?: enemySlotImageEvidence[i]?.name
            if (!enemyChampionName.isNullOrBlank()) visualMatches["enemy_$i"] = enemyChampionName
        }
        allyRolesBySlotFlow.value = resolvedAlliedRoles
        debugVisualMatches.value = visualMatches

        val allyChampsList = alliesBySlotMap.values.distinctBy { it.id }
        val enemyChampsList = finalEnemiesMap.values.toList()
        val total = allyChampsList.size + enemyChampsList.size
        val needsAllyRecovery = DraftSideRecoveryPolicy.needsAllyRecovery(allyChampsList, enemyChampsList)

        val hasDraftActivity = total > 0 || currentScanFrameOcrLanes.isNotEmpty() || allySummonerNamesCache.isNotEmpty() || userDetectedLane != null || detectedFirstPick != null || isLegendaryRanked || isPreparationPhase

        val statusMsg = when {
            isLegendaryRanked && total == 0 -> "Clasificatoria Legendaria (Nombres anónimos)"
            isLegendaryRanked -> "Clasificatoria Legendaria • $total picks detectados"
            total == 0 && allySummonerNamesCache.isNotEmpty() -> "Invocadores aliados detectados (${allySummonerNamesCache.size}/5)"
            total == 0 -> "Esperando selección en directo..."
            needsAllyRecovery -> "Rivales detectados; escaneando el lado aliado..."
            total == 10 -> {
                val tenthChamp = if (tenthIsAlly) allySlots[tenthSlotIndex].champion else enemySlots[tenthSlotIndex].champion
                if (tenthChamp != null) {
                    "10/10 Completo • 10º Pick confirmado (${tenthChamp.name})"
                } else {
                    "10/10 Completo • Selección finalizada"
                }
            }
            total in 1..9 -> "$total/10 picks detectados con certeza"
            auditList.isNotEmpty() -> "Detectados: $total picks (${auditList.size} adaptaciones)"
            else -> "Detectados: $total picks con certeza"
        }

        rememberCalibrationEvidenceFrame(bitmap, calib, capturedAt)
        recordOcrRequests(ocrRequestCount)
        return DraftScanResult(
            allies = allyChampsList,
            enemies = enemyChampsList,
            alliesBySlot = alliesBySlotMap,
            enemiesBySlot = enemiesBySlotMap,
            alliesByRole = alliesMap,
            allyRolesBySlot = resolvedAlliedRoles,
            enemiesByRole = finalEnemiesMap,
            enemyConfidencesByRole = enemyConfidences,
            detectedRole = userDetectedLane,
            userExplicitlyDetectedRole = if (userExplicitlyConfirmed) userDetectedLane else null,
            detectedFirstPick = detectedFirstPick,
            isLastPickImageRecognized = detectedTenthChampion != null,
            isLastPickConfirmed = isTenthConfirmed,
            isLastPickFinalized = isTenthConfirmed && (targetAlreadyConfirmed ||
                (LiteRTVisionClassifier.reportFlow.value.isSelectionFinalized &&
                 LiteRTVisionClassifier.reportFlow.value.pickedChampion?.id == detectedTenthChampion?.id)),
            lastPickChampion = detectedTenthChampion,
            tenthPickIsAlly = tenthIsAlly,
            tenthPickSlotIndex = tenthSlotIndex,
            detectedRawWords = detectedWords,
            discrepancies = auditList,
            diagnostics = diagnosticsList,
            allySummonerNamesBySlot = allySummonerNamesCache.toMap(),
            allySpellsBySlot = allySpellsMap.mapValues { it.value.toList() },
            enemySpellsBySlot = emptyMap(),
            allySummonerNamesByRole = allySummonerNamesByRole,
            allySpellsByRole = allySpellsByRole,
            isLegendaryRanked = isLegendaryRanked,
            isPreparationPhase = isPreparationPhase,
            hasDraftActivity = hasDraftActivity,
            isSuccessful = ocrFailure == null && (hasDraftActivity || isTenthConfirmed),
            statusMessage = statusMsg,
            observedTitleIds = (targetedAllyReadings.mapIndexedNotNull { i, reading ->
                reading.champion?.takeUnless { reading.ambiguous }?.let { i to it.id }
            } + targetedEnemyReadings.mapIndexedNotNull { i, reading ->
                reading.champion?.takeUnless { reading.ambiguous }?.let { (i + 5) to it.id }
            }).toMap(),
            ocrFailure = ocrFailure,
            ocrRequestCount = ocrRequestCount,
            needsAllyRecovery = needsAllyRecovery
        )
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Excepción no controlada en scanDraftFromBitmap prevenida", t)
            DraftScanResult(emptyList(), emptyList(), isSuccessful = false, statusMessage = "Error en escaneo",
                ocrFailure = t.stackTraceToString())
        }
    }
}
