package com.example.ui.components

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.*
import com.example.service.screen.DraftVisionScanner
import com.example.service.screen.ScreenCaptureManager
import kotlinx.coroutines.launch

internal enum class DiagnosticSendError {
    DAILY_LIMIT,
    VERIFIED_EMAIL_REQUIRED
}

internal class DeviceDiagnosticSubmissionException(
    val reason: DiagnosticSendError,
    cause: Throwable? = null
) : IllegalStateException(reason.name, cause)

/** Sends an administrator-only diagnostic with the same evidence as the former button. */
internal suspend fun submitDeviceDiagnostic(
    context: Context,
    screenCaptureManager: ScreenCaptureManager? = null,
    draftDetails: String = "",
    automatic: Boolean = false
): Result<Unit> {
    var reservation: EvidenceSubmissionQuota.Reservation? = null

    try {
        DeviceDiagnosticTelemetry.start(context)
        val user = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
        if (user == null || !user.isEmailVerified) {
            return Result.failure(DeviceDiagnosticSubmissionException(DiagnosticSendError.VERIFIED_EMAIL_REQUIRED))
        }
        val evidenceReservation = EvidenceSubmissionQuota.reserve(EvidenceSubmissionQuota.Channel.DIAGNOSTIC)
            ?: return Result.failure(DeviceDiagnosticSubmissionException(DiagnosticSendError.DAILY_LIMIT))
        reservation = evidenceReservation
        val name = CalibrationUserName.resolve(user)
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val memory = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val metrics = context.resources.displayMetrics
        val batterySession = DeviceDiagnosticTelemetry.snapshot(context)
        val lastFrameAge = DraftVisionScanner.lastFrameAtMillis.value.takeIf { it > 0L }?.let {
            (android.os.SystemClock.elapsedRealtime() - it).coerceAtLeast(0L)
        }
        val language = com.example.util.AppLanguage.current.value
        val attachment = captureCalibrationAttachment(screenCaptureManager, language)
        val snapshot = attachment.snapshot
        val usage = evidenceReservation.usage
        val report = buildString {
            appendLine("Usuario: $name")
            appendLine("Coach Beta: ${com.example.BuildConfig.VERSION_NAME}")
            appendLine("Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Pantalla: ${metrics.widthPixels}x${metrics.heightPixels}; density=${metrics.density}; font=${context.resources.configuration.fontScale}; orientación=${context.resources.configuration.orientation}")
            appendLine("Captura lista: ${screenCaptureManager?.isReady() == true}; último frame: ${DraftVisionScanner.lastFrameWidth.value}x${DraftVisionScanner.lastFrameHeight.value}; antigüedad: ${lastFrameAge?.let { "${it} ms" } ?: "N/D"}")
            appendLine("Escáner: ${"%.2f".format(java.util.Locale.US, DraftVisionScanner.liveScanFps.value)} FPS; promedio: ${"%.2f".format(java.util.Locale.US, DraftVisionScanner.fpsAverage.value)}; rango: ${"%.2f".format(java.util.Locale.US, DraftVisionScanner.fpsMinimum.value)}-${"%.2f".format(java.util.Locale.US, DraftVisionScanner.fpsMaximum.value)} FPS")
            appendLine("Frames recibidos/procesados: ${DraftVisionScanner.framesReceivedCount.value}/${DraftVisionScanner.framesProcessedCount.value}")
            appendLine("Procesamiento último/promedio/mín-máx: ${DraftVisionScanner.lastProcessingDurationMs.value}/${DraftVisionScanner.processingAverageDurationMs.value}/${DraftVisionScanner.processingMinDurationMs.value}-${DraftVisionScanner.processingMaxDurationMs.value} ms")
            appendLine("Fotogramas omitidos: ${DraftVisionScanner.framesSkippedCount.value}; procesando: ${DraftVisionScanner.isVisionEngineBusy.value}")
            appendLine("Calibración: ${snapshot.source}; visor de geometría: ${if (DraftVisionScanner.showCalibrationBoxes.value) "activo" else "inactivo"}; FPS del juego / latencia de red: no medidos")
            appendLine("Diagnósticos enviados hoy: ${usage.used}/${usage.limit}")
            val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            appendLine("Batería: ${if (level >= 0 && scale > 0) "${level * 100 / scale}%" else "N/D"}; carga conectada: ${(battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0}")
            appendLine("Temperatura batería: ${battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)?.takeIf { it >= 0 }?.div(10.0) ?: "N/D"} °C")
            appendLine("Salud batería: ${batterySession.batteryHealth ?: "N/D"}")
            appendLine("Sesión diagnóstico: ${batterySession.sessionDurationMs / 1000}s")
            appendLine("Tiempo de uso de la aplicación: ${batterySession.applicationUsageDurationMs / 1000}s")
            appendLine(
                if (automatic) {
                    "Auto-Scan mantenido antes del envío automático: ${AutomaticEvidencePolicy.DIAGNOSTIC_DELAY_MS / 1000}s"
                } else {
                    "Envío manual de diagnóstico"
                }
            )
            if (draftDetails.isBlank()) {
                appendLine("Draft guardado: no")
            } else {
                appendLine("Detalle del draft:")
                appendLine(draftDetails)
            }
            appendLine(snapshot.detectionEvidenceReport(language))
            appendLine(attachment.description(language))
            appendLine("Batería inicio/actual: ${batterySession.batteryStartPercent?.let { "$it%" } ?: "N/D"}/${batterySession.batteryPercent?.let { "$it%" } ?: "N/D"}; consumo observado: ${batterySession.batteryDrainPercent?.let { "%.2f%%".format(java.util.Locale.US, it) } ?: "N/D"}")
            appendLine("Carga acumulada inicio/actual: ${batterySession.chargeStartMah?.let { "%.1f mAh".format(java.util.Locale.US, it) } ?: "N/D"}/${batterySession.chargeMah?.let { "%.1f mAh".format(java.util.Locale.US, it) } ?: "N/D"}; consumo real medido: ${batterySession.chargeDrainMah?.let { "%.1f mAh".format(java.util.Locale.US, it) } ?: "N/D"}")
            val sessionHours = batterySession.sessionDurationMs / 3_600_000.0
            val averageDrain = batterySession.chargeDrainMah?.takeIf { sessionHours > 0.0 }
                ?.div(sessionHours)
            appendLine("Consumo medio estimado de la sesión: ${averageDrain?.let { "%.1f mAh/h".format(java.util.Locale.US, it) } ?: "N/D"}; medición del dispositivo completo")
            appendLine("Energía inicio/actual: ${batterySession.energyStartWh?.let { "%.3f Wh".format(java.util.Locale.US, it) } ?: "N/D"}/${batterySession.energyWh?.let { "%.3f Wh".format(java.util.Locale.US, it) } ?: "N/D"}; consumo: ${batterySession.energyDrainWh?.let { "%.3f Wh".format(java.util.Locale.US, it) } ?: "N/D"}")
            appendLine("Corriente/voltaje/potencia instantánea: ${batterySession.currentMa?.let { "%.0f mA".format(java.util.Locale.US, it) } ?: "N/D"}/${batterySession.voltageV?.let { "%.2f V".format(java.util.Locale.US, it) } ?: "N/D"}/${batterySession.powerW?.let { "%.2f W".format(java.util.Locale.US, it) } ?: "N/D"}")
            appendLine("Ahorro batería: ${power.isPowerSaveMode}")
            if (Build.VERSION.SDK_INT >= 29) appendLine("Estado térmico Android: ${power.currentThermalStatus}")
            appendLine("RAM disponible/total: ${memory.availMem / 1048576}/${memory.totalMem / 1048576} MiB; memoria baja: ${memory.lowMemory}")
            appendLine("Memoria proceso: ${android.os.Debug.getPss()} KiB")
            appendLine("Medición puntual; escáner pausado puede conservar la última duración registrada.")
        }
        FeedbackRepository.submitFeedback(
            "DIAGNOSTICO",
            context.getString(com.example.R.string.device_diagnostic),
            report,
            imagesBase64 = listOfNotNull(attachment.image?.base64),
            userName = name,
            adminOnly = true,
            writeUserInboxCopy = false
        ).getOrThrow()
        return Result.success(Unit)
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        reservation?.let { reserved ->
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                runCatching { EvidenceSubmissionQuota.rollback(reserved) }
            }
        }
        throw cancelled
    } catch (error: Exception) {
        reservation?.let { reserved -> runCatching { EvidenceSubmissionQuota.rollback(reserved) } }
        return Result.failure(error)
    }
}

/** Explicit, one-shot report with an administrator-only visual evidence attachment. */
@Composable
fun DeviceDiagnosticButton(
    screenCaptureManager: ScreenCaptureManager? = null,
    draftDetails: String = ""
) {
    val isPremium by com.example.util.SubscriptionManager.isPremium.collectAsState()
    if (!isPremium) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    var lastSent by remember { mutableLongStateOf(0L) }
    var sentInThisComposition by remember { mutableIntStateOf(0) }
    val configuredLimit by com.example.util.SubscriptionManager.diagnosticEvidenceDailyLimit.collectAsState()
    LaunchedEffect(Unit) {
        DeviceDiagnosticTelemetry.start(context)
    }
    val remaining = (configuredLimit - sentInThisComposition).coerceAtLeast(0)
    val buttonDescription = context.getString(
        com.example.R.string.diagnostic_button_description,
        remaining,
        configuredLimit
    )
    IconButton(enabled = !sending, modifier = Modifier.size(48.dp).testTag("send_device_diagnostic"), onClick = {
        if (android.os.SystemClock.elapsedRealtime() - lastSent < 60_000 && lastSent != 0L) return@IconButton
        sending = true
        scope.launch {
            try {
                val result = submitDeviceDiagnostic(context, screenCaptureManager, draftDetails)
                if (result.isSuccess) {
                    sentInThisComposition++
                    lastSent = android.os.SystemClock.elapsedRealtime()
                    Toast.makeText(context, context.getString(com.example.R.string.diagnostic_sent_with_remaining, (configuredLimit - sentInThisComposition).coerceAtLeast(0)), Toast.LENGTH_LONG).show()
                } else if ((result.exceptionOrNull() as? DeviceDiagnosticSubmissionException)?.reason == DiagnosticSendError.DAILY_LIMIT) {
                    sentInThisComposition = configuredLimit
                    Toast.makeText(context, context.getString(com.example.R.string.diagnostic_limit_reached), Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(context, context.getString(com.example.R.string.calibration_send_failed), Toast.LENGTH_LONG).show()
                }
            } finally {
                sending = false
            }
        }
    }) {
        if (sending) CircularProgressIndicator(Modifier.size(20.dp))
        else Icon(Icons.Default.Speed, contentDescription = buttonDescription, modifier = Modifier.size(20.dp))
    }
}
