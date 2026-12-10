package com.example.util

import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.example.BuildConfig
import com.example.data.FeedbackRepository
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.FileWriter
import java.io.PrintWriter
import java.io.StringWriter
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Captures uncaught failures and attempts one bounded private upload before the
 * process delegates the crash to Android.
 *
 * The handler first attempts a bounded, private upload through the existing
 * administrator-only CRASHEO support channel. It writes a redacted pending
 * report only when the direct upload cannot complete.
 */
object CrashLogger {
    private const val TAG = "CrashLogger"
    private const val REPORT_TYPE = "CRASHEO"
    private const val DIRECT_SEND_TIMEOUT_MS = 4_000L
    private const val PENDING_DIR = "pending_crash_reports"
    private const val MAX_PENDING_REPORTS = 8
    private const val MAX_STACK_LENGTH = 8_000
    private const val MAX_BREADCRUMB_LENGTH = 6_000

    private val lock = Any()
    private val uploadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val utcFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    @Volatile private var initialized = false
    @Volatile private var uploadInFlight = false
    private var applicationContext: Context? = null
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    private data class PendingReport(
        val id: String,
        val title: String,
        val description: String,
        val userName: String
    )

    fun init(context: Context) {
        synchronized(lock) {
            if (initialized) return
            initialized = true
            val appContext = context.applicationContext
            applicationContext = appContext
            // Remove the legacy always-persistent log. New reports are kept
            // locally only when the private direct upload fails.
            runCatching { File(appContext.filesDir, "crash_log.txt").delete() }
            previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            val delegatedHandler = previousHandler
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                val recoveredBackgroundFailure = isRecoverableBackgroundFailure(thread, throwable)
                persist(
                    context = context.applicationContext,
                    thread = thread,
                    throwable = throwable,
                    severity = if (recoveredBackgroundFailure) "BACKGROUND_UNCAUGHT" else "FATAL_UNCAUGHT"
                )

                if (recoveredBackgroundFailure) {
                    // Preserve the previous non-fatal behavior for known capture
                    // threads, but keep the complete report for the administrator.
                    Log.w(TAG, "Background failure captured without terminating the process")
                } else {
                    delegatedHandler?.uncaughtException(thread, throwable)
                }
            }
        }
    }

    /** Retries reports that could not be sent during the original crash. */
    fun flushPending(context: Context? = null) {
        val appContext = (context ?: applicationContext)?.applicationContext ?: return
        synchronized(lock) {
            if (uploadInFlight) return
            uploadInFlight = true
        }
        uploadScope.launch {
            try {
                val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
                if (user == null || AuthManager.isGuestOrUnauthenticated(user) || !user.isEmailVerified) return@launch

                val directory = File(appContext.filesDir, PENDING_DIR)
                val files = directory.listFiles { file -> file.isFile && file.extension == "json" }
                    ?.sortedBy { it.lastModified() }
                    .orEmpty()
                for (file in files) {
                    val report = read(file)
                    if (report == null) {
                        file.delete()
                        continue
                    }
                    val result = FeedbackRepository.submitFeedback(
                        type = REPORT_TYPE,
                        title = report.title,
                        description = report.description,
                        userName = report.userName,
                        id = report.id,
                        adminOnly = true,
                        writeUserInboxCopy = false,
                        retentionDays = 30
                    )
                    if (result.isSuccess) {
                        file.delete()
                    } else {
                        // Keep the queue for the next start; do not spin or
                        // create duplicates while the service is unavailable.
                        break
                    }
                }
            } catch (error: Exception) {
                Log.w(TAG, "Pending crash reports were kept locally", error)
            } finally {
                synchronized(lock) { uploadInFlight = false }
            }
        }
    }

    private fun persist(context: Context, thread: Thread, throwable: Throwable, severity: String) {
        try {
            val timestamp = System.currentTimeMillis()
            val fingerprint = fingerprint(throwable)
            val id = "crash_${timestamp}_$fingerprint"
            val location = throwable.stackTrace.firstOrNull()?.let {
                "${it.className}.${it.methodName}:${it.lineNumber}"
            } ?: "ubicación no disponible"
            val threadName = DiagnosticPrivacy.redact(thread.name).ifBlank { "desconocido" }
            val message = DiagnosticPrivacy.redact(throwable.message.orEmpty()).ifBlank { "sin mensaje" }
            val causeChain = generateSequence(throwable) { it.cause }
                .take(6)
                .joinToString(" -> ") { it.javaClass.name }
            val stack = stackTrace(throwable)
            val breadcrumbs = AppLogger.logs.value
                .take(30)
                .asReversed()
                .joinToString("\n")
                .let { DiagnosticPrivacy.redact(it).take(MAX_BREADCRUMB_LENGTH) }
                .ifBlank { "Sin eventos registrados." }
            val userName = SubscriptionManager.userName.value.trim()
                .takeIf { it.isNotBlank() && !it.contains("@") }
                ?: "Usuario"
            val description = buildString {
                appendLine("Tipo: $severity")
                appendLine("Fecha UTC: ${formatTimestamp(timestamp)}")
                appendLine("Hilo: $threadName")
                appendLine("Punto detectado: ${DiagnosticPrivacy.redact(location)}")
                appendLine("Excepción: ${throwable.javaClass.name}")
                appendLine("Mensaje: $message")
                appendLine("Causa: ${DiagnosticPrivacy.redact(causeChain)}")
                appendLine("Aplicación: Coach ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("Dispositivo: ${DiagnosticPrivacy.redact("${Build.MANUFACTURER} ${Build.MODEL}")}")
                appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("Proceso: ${Process.myPid()}; tiempo desde arranque: ${SystemClock.elapsedRealtime()} ms")
                appendLine("\nStack trace:\n$stack")
                appendLine("\nÚltimos eventos registrados:\n$breadcrumbs")
                appendLine("\nPrivacidad: este reporte no adjunta capturas, coordenadas ni datos del draft.")
            }
            val title = "Crash Coach: ${throwable.javaClass.simpleName.take(80)}"
            val report = PendingReport(id, title, description.take(30_000), userName)
            if (!sendImmediately(report)) {
                writePending(context, report)
                appendLocalLog(context, timestamp, threadName, severity, throwable, location)
            }
        } catch (error: Exception) {
            Log.w(TAG, "Unable to persist crash report", error)
        }
    }

    /**
     * Makes one bounded upload attempt before the uncaught-exception handler
     * delegates the fatal error. The timeout prevents a broken network from
     * keeping the crashing thread blocked indefinitely.
     */
    private fun sendImmediately(report: PendingReport): Boolean {
        val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
        if (user == null || AuthManager.isGuestOrUnauthenticated(user) || !user.isEmailVerified) return false
        return runCatching {
            runBlocking(Dispatchers.IO) {
                withTimeoutOrNull(DIRECT_SEND_TIMEOUT_MS) {
                    FeedbackRepository.submitFeedback(
                        type = REPORT_TYPE,
                        title = report.title,
                        description = report.description,
                        userName = report.userName,
                        id = report.id,
                        adminOnly = true,
                        writeUserInboxCopy = false,
                        retentionDays = 30
                    ).isSuccess
                } ?: false
            }
        }.onFailure { Log.w(TAG, "Direct crash report upload failed; queuing locally", it) }
            .getOrDefault(false)
    }

    private fun writePending(context: Context, report: PendingReport) {
        val directory = File(context.filesDir, PENDING_DIR).apply { mkdirs() }
        val file = File(directory, "${report.id}.json")
        val temporary = File(directory, "${report.id}.tmp")
        val json = JSONObject()
            .put("id", report.id)
            .put("title", report.title)
            .put("description", report.description)
            .put("userName", report.userName)
        temporary.writeText(json.toString())
        if (!temporary.renameTo(file)) {
            file.writeText(json.toString())
            temporary.delete()
        }

        directory.listFiles { item -> item.isFile && item.extension == "json" }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(MAX_PENDING_REPORTS)
            ?.forEach { it.delete() }
    }

    private fun read(file: File): PendingReport? = runCatching {
        val json = JSONObject(file.readText())
        PendingReport(
            id = json.optString("id").takeIf { it.isNotBlank() } ?: return@runCatching null,
            title = json.optString("title").takeIf { it.isNotBlank() } ?: return@runCatching null,
            description = json.optString("description").takeIf { it.isNotBlank() } ?: return@runCatching null,
            userName = json.optString("userName").takeIf { it.isNotBlank() } ?: "Usuario"
        )
    }.getOrNull()

    private fun appendLocalLog(
        context: Context,
        timestamp: Long,
        threadName: String,
        severity: String,
        throwable: Throwable,
        location: String
    ) {
        val file = File(context.filesDir, "crash_log.txt")
        if (file.length() > 256 * 1024) file.writeText("")
        FileWriter(file, true).use { writer ->
            PrintWriter(writer).use { output ->
                output.println("---- $severity at ${formatTimestamp(timestamp)} ----")
                output.println("Thread: $threadName")
                output.println("Location: ${DiagnosticPrivacy.redact(location)}")
                output.println(throwable.javaClass.name)
                output.println(DiagnosticPrivacy.redact(throwable.message.orEmpty()))
                throwable.stackTrace.take(64).forEach { output.println("at $it") }
                output.println("--------------------------------")
            }
        }
    }

    private fun stackTrace(throwable: Throwable): String {
        val writer = StringWriter()
        PrintWriter(writer).use { throwable.printStackTrace(it) }
        return DiagnosticPrivacy.redact(writer.toString()).take(MAX_STACK_LENGTH)
    }

    private fun formatTimestamp(timestamp: Long): String = synchronized(utcFormat) {
        utcFormat.format(Date(timestamp))
    }

    private fun fingerprint(throwable: Throwable): String {
        val source = buildString {
            append(throwable.javaClass.name)
            throwable.stackTrace.take(8).forEach { append('|').append(it.className).append(':').append(it.lineNumber) }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(source.toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    private fun isRecoverableBackgroundFailure(thread: Thread, throwable: Throwable): Boolean {
        val message = throwable.message.orEmpty()
        val name = thread.name
        val isGmsBrokerSecurityException = throwable is SecurityException &&
            (message.contains("com.google.android.gms") || message.contains("Unknown calling package"))
        return isGmsBrokerSecurityException ||
            name.contains("ScreenCapture", ignoreCase = true) ||
            name.contains("ImageReader", ignoreCase = true) ||
            name.contains("DefaultDispatcher", ignoreCase = true) ||
            message.contains("Buffer", ignoreCase = true) ||
            message.contains("VirtualDisplay", ignoreCase = true) ||
            message.contains("MediaProjection", ignoreCase = true) ||
            message.contains("media projection", ignoreCase = true) ||
            message.contains("bitmap", ignoreCase = true) ||
            message.contains("recycled", ignoreCase = true) ||
            message.contains("View not attached", ignoreCase = true) ||
            message.contains("BadTokenException", ignoreCase = true) ||
            message.contains("updateViewLayout", ignoreCase = true) ||
            message.contains("has already been added", ignoreCase = true)
    }
}
