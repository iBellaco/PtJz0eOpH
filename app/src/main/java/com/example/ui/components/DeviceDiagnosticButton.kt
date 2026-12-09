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

private fun thermalStatusLabel(status: Int): String = when (status) {
    PowerManager.THERMAL_STATUS_NONE -> "normal"
    PowerManager.THERMAL_STATUS_LIGHT -> "ligero"
    PowerManager.THERMAL_STATUS_MODERATE -> "moderado"
    PowerManager.THERMAL_STATUS_SEVERE -> "severo: Android puede limitar rendimiento"
    PowerManager.THERMAL_STATUS_CRITICAL -> "crítico"
    PowerManager.THERMAL_STATUS_EMERGENCY -> "emergencia"
    PowerManager.THERMAL_STATUS_SHUTDOWN -> "apagado inminente"
    else -> "desconocido"
}

/** Sends an administrator-only operational diagnostic without visual evidence. */
internal suspend fun submitDeviceDiagnostic(
    context: Context,
    screenCaptureManager: ScreenCaptureManager? = null,
    automatic: Boolean = false,
    autoScanActive: Boolean? = null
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
        val performance = DraftVisionScanner.performanceSnapshot()
        val scanIsActive = autoScanActive ?: com.example.service.screen.TenthPickDiagnosticManager.automaticScanActiveFlow.value
        val lastFrameAge = DraftVisionScanner.lastFrameAtMillis.value.takeIf { it > 0L }?.let {
            (android.os.SystemClock.elapsedRealtime() - it).coerceAtLeast(0L)
        }
        val usage = evidenceReservation.usage
        val report = buildString {
            appendLine("Usuario: $name")
            appendLine("Coach Beta: ${com.example.BuildConfig.VERSION_NAME}")
            appendLine("Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Pantalla: ${metrics.widthPixels}x${metrics.heightPixels}; density=${metrics.density}; font=${context.resources.configuration.fontScale}; orientación=${context.resources.configuration.orientation}")
            appendLine("Captura lista: ${screenCaptureManager?.isReady() == true}; último frame: ${DraftVisionScanner.lastFrameWidth.value}x${DraftVisionScanner.lastFrameHeight.value}; antigüedad: ${lastFrameAge?.let { "${it} ms" } ?: "N/D"}")
            appendLine("Capturas recibidas: ${performance.framesReceived}; tasa efectiva: ${"%.2f".format(java.util.Locale.US, performance.captureFps)} FPS; promedio de ventanas: ${"%.2f".format(java.util.Locale.US, performance.captureFpsAverage)}; rango: ${"%.2f".format(java.util.Locale.US, performance.captureFpsMinimum)}-${"%.2f".format(java.util.Locale.US, performance.captureFpsMaximum)} FPS")
            appendLine("Procesamiento: ${performance.framesProcessed} frames; tasa efectiva: ${"%.2f".format(java.util.Locale.US, performance.processingFps)} FPS; completados: ${"%.1f".format(java.util.Locale.US, performance.processedPercent)}% de las capturas recibidas")
            appendLine("Frames recibidos/procesados/omitidos: ${performance.framesReceived}/${performance.framesProcessed}/${performance.framesSkipped}; omisiones: ${"%.1f".format(java.util.Locale.US, performance.skippedPercent)}% de los ciclos considerados")
            appendLine("Procesamiento último/promedio/mín-máx: ${DraftVisionScanner.lastProcessingDurationMs.value}/${DraftVisionScanner.processingAverageDurationMs.value}/${DraftVisionScanner.processingMinDurationMs.value}-${DraftVisionScanner.processingMaxDurationMs.value} ms")
            appendLine("OCR: ${performance.lastOcrRequests} solicitudes en el último procesamiento; ${performance.totalOcrRequests} acumuladas en la sesión")
            appendLine("Auto-Scan: ${if (scanIsActive) "activo" else "inactivo"}; tiempo efectivo escaneando: ${performance.autoScanDurationMs / 1000}s; visor de geometría: ${if (DraftVisionScanner.showCalibrationBoxes.value) "activo" else "inactivo"}")
            appendLine("FPS del juego / latencia de red: no medidos por Coach")
            appendLine("Diagnósticos enviados hoy: ${usage.used}/${usage.limit}")
            appendLine("Batería: ${batterySession.batteryPercent?.let { "$it%" } ?: "N/D"}; alimentación conectada: ${batterySession.batteryPlugged?.let { if (it) "sí" else "no" } ?: "N/D"}")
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
            appendLine("Adjuntos: ninguno; este diagnóstico operativo no envía capturas, coordenadas ni datos del draft")
            appendLine("Batería inicio/actual: ${batterySession.batteryStartPercent?.let { "$it%" } ?: "N/D"}/${batterySession.batteryPercent?.let { "$it%" } ?: "N/D"}; descenso observado: ${batterySession.batteryDrainPercent?.let { "%.2f%%".format(java.util.Locale.US, it) } ?: "N/D"}; ventana solo descarga: ${if (batterySession.batteryStartPlugged == false && batterySession.batteryPlugged == false) "sí" else "no"}")
            appendLine("Carga acumulada inicio/actual: ${batterySession.chargeStartMah?.let { "%.1f mAh".format(java.util.Locale.US, it) } ?: "N/D"}/${batterySession.chargeMah?.let { "%.1f mAh".format(java.util.Locale.US, it) } ?: "N/D"}; consumo medido: ${batterySession.chargeDrainMah?.let { "%.1f mAh".format(java.util.Locale.US, it) } ?: "N/D"}; fiable: ${batterySession.chargeMeasurementReliable}")
            val sessionHours = batterySession.sessionDurationMs / 3_600_000.0
            val averageDrain = batterySession.chargeDrainMah?.takeIf { sessionHours > 0.0 }
                ?.div(sessionHours)
            appendLine("Consumo medio estimado de la sesión: ${averageDrain?.let { "%.1f mAh/h".format(java.util.Locale.US, it) } ?: "N/D"}; medición del dispositivo completo, no atribuible solo a Coach")
            appendLine("Energía inicio/actual: ${batterySession.energyStartWh?.let { "%.3f Wh".format(java.util.Locale.US, it) } ?: "N/D"}/${batterySession.energyWh?.let { "%.3f Wh".format(java.util.Locale.US, it) } ?: "N/D"}; consumo: ${batterySession.energyDrainWh?.let { "%.3f Wh".format(java.util.Locale.US, it) } ?: "N/D"}; fiable: ${batterySession.energyMeasurementReliable}")
            appendLine("Corriente/voltaje/potencia instantánea: ${batterySession.currentMaSigned?.let { "%+.0f mA".format(java.util.Locale.US, it) } ?: "N/D"}/${batterySession.voltageV?.let { "%.2f V".format(java.util.Locale.US, it) } ?: "N/D"}/${batterySession.powerW?.let { "%.2f W".format(java.util.Locale.US, it) } ?: "N/D"}; sentido: ${batterySession.currentDirection ?: "N/D"}; sensor del dispositivo completo")
            appendLine("Ahorro batería: ${power.isPowerSaveMode}")
            if (Build.VERSION.SDK_INT >= 29) appendLine("Estado térmico Android: ${power.currentThermalStatus} (${thermalStatusLabel(power.currentThermalStatus)})")
            appendLine("CPU del proceso Coach: ${batterySession.processCpuTimeMs?.let { "$it ms acumulados" } ?: "N/D"}; uso durante la sesión: ${batterySession.processCpuPercent?.let { "%.1f%%".format(java.util.Locale.US, it) } ?: "N/D"}")
            appendLine("RAM disponible/total: ${memory.availMem / 1048576}/${memory.totalMem / 1048576} MiB; memoria baja: ${memory.lowMemory}")
            appendLine("Memoria proceso: ${android.os.Debug.getPss()} KiB")
            appendLine("Medición puntual, sin monitoreo continuo; si el escáner estuvo pausado se conserva la última duración registrada.")
        }
        FeedbackRepository.submitFeedback(
            "DIAGNOSTICO",
            context.getString(com.example.R.string.device_diagnostic),
            report,
            imagesBase64 = emptyList(),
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

/** Explicit, one-shot report with administrator-only operational metrics. */
@Composable
fun DeviceDiagnosticButton(
    screenCaptureManager: ScreenCaptureManager? = null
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
                val result = submitDeviceDiagnostic(context, screenCaptureManager)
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
