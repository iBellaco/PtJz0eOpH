package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.data.FeedbackRepository
import com.example.data.remote.model.FeedbackReport
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class SupportReply(
    val reportId: String,
    val text: String,
    val author: String = "Equipo Coach",
    val authorEmail: String? = null,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class SupportMessageEntry(
    val id: String = java.util.UUID.randomUUID().toString(),
    val senderName: String = "",
    val senderRole: String = "SUPPORT", // "SUPPORT" o "USER"
    val senderEmail: String? = null,
    val text: String = "",
    val timestampMillis: Long = System.currentTimeMillis(),
    val isGreeting: Boolean = false
)

data class AutoDeleteCountdown(
    val maxDays: Int,
    val remainingMillis: Long,
    val remainingDays: Long,
    val remainingHours: Long,
    val isExpired: Boolean,
    val displayText: String
)

object SupportReplyManager {
    private const val TAG = "SupportReplyManager"
    private const val PREFS_NAME = "support_replies_prefs"
    private const val KEY_REPLY_PREFIX = "reply_text_"
    private const val KEY_DATE_PREFIX = "reply_date_"
    private const val KEY_AUTHOR_PREFIX = "reply_author_"
    private const val KEY_AUTHOR_EMAIL_PREFIX = "reply_author_email_"
    private const val KEY_CONVERSATION_PREFIX = "conversation_history_"

    const val DAYS_RETENTION_READ = 30
    const val DAYS_RETENTION_UNREAD = 60

    private data class StaffWriteResult(
        val ownerUid: String,
        val mirrorData: Map<String, Any>,
        val history: List<SupportMessageEntry>
    )

    private data class StatusWriteResult(
        val ownerUid: String,
        val mirrorData: Map<String, Any>
    )

    private val genericResponderNames = setOf(
        "soporte", "soporte coach", "equipo coach", "equipo de soporte",
        "equipo de soporte coach", "support", "support coach", "coach support"
    )

    /** Prevents legacy generic labels or an email address from replacing the
     * registered username in support conversations. */
    fun isPlaceholderResponderName(value: String?): Boolean {
        val normalized = value.orEmpty().trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        return normalized.isBlank() || normalized in genericResponderNames ||
            normalized.startsWith("soporte coach (") || normalized.startsWith("equipo coach (")
    }

    fun resolveResponderName(explicitName: String?, authDisplayName: String?): String {
        val explicit = explicitName.orEmpty().trim()
        if (explicit.isNotBlank() && !explicit.contains("@") && !isPlaceholderResponderName(explicit)) return explicit
        val profileName = authDisplayName.orEmpty().trim()
        if (profileName.isNotBlank() && !profileName.contains("@") && !isPlaceholderResponderName(profileName)) return profileName
        return if (explicit.isNotBlank() && !explicit.contains("@")) explicit else "Soporte Coach"
    }

    fun resolveResponderEmail(explicitEmail: String?, authEmail: String?): String? =
        explicitEmail.orEmpty().trim().takeIf { it.contains("@") } ?: authEmail.orEmpty().trim().takeIf { it.contains("@") }

    fun preferResponderName(messageName: String?, fallbackName: String?): String {
        val message = messageName.orEmpty().trim()
        if (message.isNotBlank() && !message.contains("@") && !isPlaceholderResponderName(message)) return message
        val fallback = fallbackName.orEmpty().trim()
        if (fallback.isNotBlank() && !fallback.contains("@") && !isPlaceholderResponderName(fallback)) return fallback
        return message.ifBlank { fallback }
    }

    /**
     * Identifica si un texto coincide con el saludo predeterminado del soporte de Coach.
     */
    fun isDefaultGreeting(text: String): Boolean {
        if (text.trim() in setOf(SupportConversationPolicy.SYSTEM_GREETING, SupportConversationPolicy.LEGACY_SYSTEM_GREETING, SupportConversationPolicy.PORTUGUESE_SYSTEM_GREETING)) return true
        val clean = text.trim()
        val isGreetingPrefix = clean.startsWith("👋 Hola", ignoreCase = true) || 
                               clean.startsWith("Hola", ignoreCase = true) ||
                               clean.startsWith("👋 Saludo", ignoreCase = true) ||
                               clean.startsWith("Olá", ignoreCase = true)
        val hasSupportMention = clean.contains("equipo de soporte", ignoreCase = true) ||
                                clean.contains("soporte de Coach", ignoreCase = true) ||
                                clean.contains("equipe do Coach", ignoreCase = true)
        val hasReceivedMention = clean.contains("recibido tu mensaje", ignoreCase = true) ||
                                 clean.contains("estamos para ayudarte", ignoreCase = true) ||
                                 clean.contains("recebeu sua mensagem", ignoreCase = true)
        return isGreetingPrefix && hasSupportMention && hasReceivedMention
    }

    /**
     * Determina si el usuario tiene permiso para responder.
     * El saludo del sistema no habilita respuestas; se requiere una respuesta real del equipo.
     */
    fun canUserReply(messages: List<SupportMessageEntry>, ticketStatus: String = "PENDIENTE"): Boolean {
        return SupportConversationPolicy.canUserReply(messages, ticketStatus)
    }

    /**
     * Comprueba si sólo hay saludos de bienvenida de parte de soporte.
     */
    fun isOnlyGreeting(messages: List<SupportMessageEntry>): Boolean {
        val supportMessages = messages.filter { 
            it.senderRole.equals("SUPPORT", ignoreCase = true) || it.senderRole.equals("ADMIN", ignoreCase = true)
        }
        if (supportMessages.isEmpty()) return true
        return supportMessages.all { it.isGreeting || isDefaultGreeting(it.text) }
    }

    fun getConversation(context: Context, reportId: String): List<SupportMessageEntry> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_CONVERSATION_PREFIX + reportId, null)
        if (!json.isNullOrBlank()) {
            try {
                val array = org.json.JSONArray(json)
                val list = mutableListOf<SupportMessageEntry>()
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val role = obj.optString("senderRole", "SUPPORT")
                    list.add(
                        SupportMessageEntry(
                            id = obj.optString("id", java.util.UUID.randomUUID().toString()),
                            senderRole = role,
                            senderName = SupportIdentity.displayName(obj.optString("senderName", ""), role),
                            senderEmail = obj.optString("senderEmail", "").takeIf { it.isNotBlank() && role.equals("USER", ignoreCase = true) },
                            text = obj.optString("text", ""),
                            timestampMillis = obj.optLong("timestampMillis", System.currentTimeMillis()),
                            isGreeting = obj.optBoolean("isGreeting", false)
                        )
                    )
                }
                return list
            } catch (e: Exception) {
                Log.w(TAG, "Error parseando historial de conversación local: ${e.message}")
            }
        }
        // Fallback a respuesta única legacy si existía
        val legacyReply = getLocalReply(context, reportId)
        if (legacyReply != null && legacyReply.text.isNotBlank()) {
            val entry = SupportMessageEntry(
                senderName = SupportIdentity.displayName(legacyReply.author, "SUPPORT"),
                senderRole = "SUPPORT",
                senderEmail = null,
                text = legacyReply.text,
                timestampMillis = legacyReply.timestampMillis,
                isGreeting = isDefaultGreeting(legacyReply.text)
            )
            return listOf(entry)
        }
        return emptyList()
    }

    fun saveConversation(context: Context, reportId: String, messages: List<SupportMessageEntry>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val array = org.json.JSONArray()
        messages.forEach { m ->
            val obj = org.json.JSONObject()
            obj.put("id", m.id)
            obj.put("senderName", SupportIdentity.displayName(m.senderName, m.senderRole))
            obj.put("senderRole", m.senderRole)
            if (m.senderRole.equals("USER", ignoreCase = true) && !m.senderEmail.isNullOrBlank()) {
                obj.put("senderEmail", m.senderEmail)
            }
            obj.put("text", m.text)
            obj.put("timestampMillis", m.timestampMillis)
            obj.put("isGreeting", m.isGreeting || isDefaultGreeting(m.text))
            array.put(obj)
        }
        prefs.edit().putString(KEY_CONVERSATION_PREFIX + reportId, array.toString()).apply()
    }

    /**
     * Calcula el tiempo restante de vida antes de la eliminación automática:
     * - 30 días si el mensaje está leído (o resuelto).
     * - 60 días si el mensaje está sin leer (pendiente).
     */
    fun calculateCountdown(createdAtMillis: Long, isRead: Boolean): AutoDeleteCountdown {
        val maxDays = if (isRead) DAYS_RETENTION_READ else DAYS_RETENTION_UNREAD
        val maxLifespanMillis = maxDays * 24L * 60 * 60 * 1000L
        val now = System.currentTimeMillis()
        if (createdAtMillis <= 0) return AutoDeleteCountdown(
            maxDays = maxDays, remainingMillis = 0, remainingDays = maxDays.toLong(),
            remainingHours = 0, isExpired = false, displayText = "Fecha no disponible"
        )
        val elapsed = now - createdAtMillis
        val remainingMillis = maxLifespanMillis - elapsed

        if (remainingMillis <= 0) {
            return AutoDeleteCountdown(
                maxDays = maxDays,
                remainingMillis = 0L,
                remainingDays = 0L,
                remainingHours = 0L,
                isExpired = true,
                displayText = "Expirado ($maxDays d)"
            )
        }

        val totalHours = remainingMillis / (1000 * 60 * 60)
        val days = totalHours / 24
        val hours = totalHours % 24

        val formattedTime = if (days > 0) {
            "${days}d ${hours}h"
        } else {
            "${hours}h"
        }

        return AutoDeleteCountdown(
            maxDays = maxDays,
            remainingMillis = remainingMillis,
            remainingDays = days,
            remainingHours = hours,
            isExpired = false,
            displayText = "$formattedTime ($maxDays d)"
        )
    }

    fun parseDateToMillis(dateStr: String?): Long {
        return SupportReportDecoder.timestampMillis(dateStr) ?: 0L
    }

    fun getLocalReply(context: Context, reportId: String): SupportReply? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val text = prefs.getString(KEY_REPLY_PREFIX + reportId, null) ?: return null
        val date = prefs.getLong(KEY_DATE_PREFIX + reportId, System.currentTimeMillis())
        val author = prefs.getString(KEY_AUTHOR_PREFIX + reportId, "Equipo Coach") ?: "Equipo Coach"
        val authorEmail = prefs.getString(KEY_AUTHOR_EMAIL_PREFIX + reportId, null)
        return SupportReply(reportId, text, author, authorEmail, date)
    }

    fun saveLocalReply(context: Context, reportId: String, text: String, author: String = "Equipo Coach", authorEmail: String? = null): SupportReply {
        val now = System.currentTimeMillis()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putString(KEY_REPLY_PREFIX + reportId, text)
            .putLong(KEY_DATE_PREFIX + reportId, now)
            .putString(KEY_AUTHOR_PREFIX + reportId, author)
        if (!authorEmail.isNullOrBlank()) {
            editor.putString(KEY_AUTHOR_EMAIL_PREFIX + reportId, authorEmail)
        } else {
            editor.remove(KEY_AUTHOR_EMAIL_PREFIX + reportId)
        }
        editor.apply()
        return SupportReply(reportId, text, author, authorEmail, now)
    }

    suspend fun sendSupportReply(
        context: Context, reportId: String, replyText: String, author: String = "Equipo Coach",
        authorEmail: String? = null, userEmail: String? = null, userId: String? = null,
        reportTitle: String? = null, reportDescription: String? = null, tag: String = "SOPORTE",
        isFirestoreDoc: Boolean = false, markAsRead: Boolean = true
    ): Boolean = withContext(Dispatchers.IO) {
        if (replyText.isBlank() || isDefaultGreeting(replyText) || replyText.trim() == SupportConversationPolicy.SYSTEM_GREETING) return@withContext false
        val auth = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser ?: return@withContext false
        try {
            val db = FirebaseFirestore.getInstance()
            val ref = db.collection("support_reports").document(reportId)
            // Resolve legacy recipients only as an administrator. Moderators use the ticket owner ID.
            var fallbackUid = userId.orEmpty()
            if (fallbackUid.isBlank() && SupportTicketAccess.isAdmin() && !userEmail.isNullOrBlank()) {
                fallbackUid = db.collection("users").whereEqualTo("email", userEmail.trim()).limit(1).get().await().documents.firstOrNull()?.id.orEmpty()
            }
            val resolvedAuthor = SupportIdentity.resolveStaffDisplayName(
                db = db,
                user = auth,
                requestedName = author,
                role = com.example.util.SubscriptionManager.userRole.value
            )
            val entry = SupportMessageEntry(senderName = resolvedAuthor, senderRole = "SUPPORT", senderEmail = null, text = replyText.trim())
            val auditId = if (SupportTicketAccess.isAdmin()) null else db.collection("moderator_activity").document().id
            val result = db.runTransaction { transaction ->
                val snapshot = transaction.get(ref)
                check(snapshot.exists() || (SupportTicketAccess.isAdmin() && fallbackUid.isNotBlank())) { "Ticket no disponible" }
                val owner = snapshot.getString("userId").orEmpty().ifBlank { fallbackUid }
                check(owner.isNotBlank() && owner != "anonimo") { "No se pudo identificar al destinatario" }
                check(!SupportConversationPolicy.isClosed(snapshot.getString("status").orEmpty())) { "Ticket cerrado" }
                val actualTag = SupportConversationPolicy.ticketTag(snapshot.data.orEmpty(), tag)
                check(SupportTicketAccess.isAdmin() || !SupportConversationPolicy.isAdministratorOnly(actualTag)) { "Ticket exclusivo del administrador" }
                val previous = SupportConversationPolicy.decode(snapshot.get("conversation")).ifEmpty {
                    SupportConversationPolicy.initial(reportId, snapshot.getString("userName") ?: "Invocador",
                        snapshot.getString("description") ?: reportDescription.orEmpty(), snapshot.getTimestamp("createdAt")?.toDate()?.time ?: entry.timestampMillis,
                        snapshot.getString("adminReply").orEmpty(), snapshot.getString("repliedBy") ?: "Soporte Coach",
                        snapshot.getTimestamp("repliedAt")?.toDate()?.time ?: entry.timestampMillis)
                }
                val messages = previous + entry
                val rows = (snapshot.get("conversation") as? List<*>)?.takeIf { it.isNotEmpty() }.orEmpty().ifEmpty { previous.map { SupportConversationPolicy.encode(it, if (it.senderRole == "USER") owner else "") } } + SupportConversationPolicy.encode(entry, auth.uid)
                val status = if (markAsRead) "READ" else snapshot.getString("status") ?: "PENDING"
                val data = hashMapOf<String, Any>(
                    "id" to reportId, "reportId" to reportId, "userId" to owner,
                    "userEmail" to (snapshot.getString("userEmail") ?: userEmail.orEmpty()),
                    "userName" to (snapshot.getString("userName") ?: "Invocador"),
                    "title" to (snapshot.getString("title") ?: reportTitle.orEmpty()),
                    "description" to (snapshot.getString("description") ?: reportDescription.orEmpty()),
                    "conversation" to rows, "adminReply" to replyText.trim(), "lastAdminReply" to replyText.trim(),
                    "repliedBy" to resolvedAuthor, "repliedEmail" to "", "repliedAt" to Timestamp.now(),
                    "lastMessageAt" to Timestamp.now(), "lastReplyRole" to "SUPPORT", "lastReplySenderRole" to "SUPPORT",
                    "status" to status, "isCompleted" to SupportConversationPolicy.isClosed(status),
                    "isRead" to false, "userRead" to false, "hasNewAdminReply" to true, "hasNewReply" to true,
                    "staffRead" to markAsRead, "userCanReply" to true, "tag" to actualTag, "type" to (snapshot.getString("type") ?: actualTag),
                    "staffVisible" to !SupportConversationPolicy.isAdministratorOnly(actualTag))
                if (auditId != null) {
                    data["lastModeratorActionId"] = auditId
                    transaction.set(ModeratorActivityRepository.eventReference(db, auth.uid, auditId), mapOf(
                        "actorUid" to auth.uid, "targetUid" to owner, "reportId" to reportId,
                        "action" to "SUPPORT_REPLY", "value" to entry.id,
                        "detail" to "Se envió una respuesta al ticket de soporte.",
                        "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                    ))
                }
                if (!snapshot.exists()) data["createdAt"] = Timestamp.now()
                val canonicalData = if (auditId == null) data else data.filterKeys { it in setOf(
                    "conversation", "adminReply", "lastAdminReply", "repliedBy", "repliedEmail", "repliedAt",
                    "lastMessageAt", "lastReplyRole", "lastReplySenderRole", "status", "isCompleted",
                    "isRead", "userRead", "hasNewAdminReply", "hasNewReply", "staffRead", "userCanReply",
                    "lastModeratorActionId"
                ) }
                transaction.set(ref, canonicalData, com.google.firebase.firestore.SetOptions.merge())
                StaffWriteResult(
                    ownerUid = owner,
                    mirrorData = data + mapOf("content" to data.getValue("description"), "timestamp" to entry.timestampMillis),
                    history = messages
                )
            }.await()
            // The canonical support ticket must not be rolled back when a legacy
            // inbox mirror has stricter permissions on a moderator device.
            runCatching {
                db.collection("users").document(result.ownerUid).collection("messages").document(reportId)
                    .set(result.mirrorData, com.google.firebase.firestore.SetOptions.merge()).await()
            }.onFailure { error ->
                Log.w(TAG, "No se pudo actualizar el espejo de bandeja tras responder: ${error.message}")
            }
            saveConversation(context, reportId, result.history)
            saveLocalReply(context, reportId, replyText.trim(), resolvedAuthor, null)
            true
        } catch (error: Exception) {
            Log.e(TAG, "No se pudo sincronizar la respuesta", error)
            false
        }
    }

    suspend fun sendUserReply(context: Context, reportId: String, userReplyText: String, userName: String,
        userId: String? = null, userEmail: String? = null): Boolean = withContext(Dispatchers.IO) {
        val auth = com.example.util.AuthManager.getAuth()?.currentUser ?: return@withContext false
        if (userReplyText.isBlank()) return@withContext false
        val targetUid = if (!userId.isNullOrBlank()) userId else auth.uid
        try {
            val db = FirebaseFirestore.getInstance()
            val ref = db.collection("support_reports").document(reportId)
            val entry = SupportMessageEntry(senderName = SupportIdentity.displayName(userName, "USER"), senderRole = "USER", senderEmail = auth.email, text = userReplyText.trim())
            val history = db.runTransaction { transaction ->
                val snapshot = transaction.get(ref)
                val userMsgRef = db.collection("users").document(targetUid).collection("messages").document(reportId)
                val userMsgSnap = transaction.get(userMsgRef)

                val previous = if (snapshot.exists()) {
                    SupportConversationPolicy.decode(snapshot.get("conversation"))
                } else if (userMsgSnap.exists()) {
                    SupportConversationPolicy.decode(userMsgSnap.get("conversation"))
                } else emptyList()

                val base = if (previous.isNotEmpty()) previous else {
                    val desc = snapshot.getString("description") ?: userMsgSnap.getString("description") ?: userMsgSnap.getString("content").orEmpty()
                    SupportConversationPolicy.initial(reportId, userName, desc, entry.timestampMillis)
                }
                val messages = base + entry
                val encodedConversation = (messages).map { SupportConversationPolicy.encode(it, if (it.senderRole == "USER") targetUid else "") }
                val data = mapOf<String, Any>(
                    "id" to reportId,
                    "reportId" to reportId,
                    "conversation" to encodedConversation,
                    "status" to "PENDING",
                    "isCompleted" to false,
                    "lastUserMessage" to userReplyText.trim(),
                    "lastUserMessageAt" to Timestamp.now(),
                    "lastMessageAt" to Timestamp.now(),
                    "updatedAt" to Timestamp.now(),
                    "lastReplyRole" to "USER",
                    "staffRead" to false,
                    "isRead" to true,
                    "userRead" to true,
                    "hasNewAdminReply" to false,
                    "hasNewReply" to false,
                    "userId" to targetUid,
                    "userEmail" to (auth.email ?: userEmail.orEmpty())
                )
                if (snapshot.exists()) {
                    transaction.update(ref, data)
                } else {
                    transaction.set(ref, data + mapOf("title" to (userMsgSnap.getString("title") ?: "Soporte"), "createdAt" to Timestamp.now()), com.google.firebase.firestore.SetOptions.merge())
                }
                transaction.set(userMsgRef, data + mapOf("reportId" to reportId, "title" to (snapshot.getString("title") ?: userMsgSnap.getString("title") ?: "Soporte"),
                    "content" to (snapshot.getString("description") ?: userMsgSnap.getString("content").orEmpty()), "tag" to (snapshot.getString("tag") ?: userMsgSnap.getString("tag") ?: "SOPORTE"),
                    "timestamp" to entry.timestampMillis), com.google.firebase.firestore.SetOptions.merge())
                messages
            }.await()
            saveConversation(context, reportId, history)
            true
        } catch (error: Exception) {
            Log.e(TAG, "No se pudo sincronizar el mensaje", error)
            val currentLocal = getConversation(context, reportId)
            val newEntry = SupportMessageEntry(senderName = SupportIdentity.displayName(userName, "USER"), senderRole = "USER", senderEmail = auth.email, text = userReplyText.trim())
            saveConversation(context, reportId, currentLocal + newEntry)
            true
        }
    }

    suspend fun updateReportStatus(context: Context, reportId: String, newStatus: String,
        userId: String? = null, userEmail: String? = null, reportTitle: String? = null): Boolean = withContext(Dispatchers.IO) {
        try {
            val db = FirebaseFirestore.getInstance()
            val ref = db.collection("support_reports").document(reportId)
            val auth = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser ?: error("Sesión no disponible")
            val auditId = if (SupportTicketAccess.isAdmin()) null else db.collection("moderator_activity").document().id
            val result = db.runTransaction { transaction ->
                val snapshot = transaction.get(ref)
                check(snapshot.exists()) { "Ticket no disponible" }
                val owner = snapshot.getString("userId").orEmpty()
                val previousStatus = SupportTicketPresentation.status(snapshot.getString("status").orEmpty())
                val requestedStatus = SupportTicketPresentation.status(newStatus)
                check(SupportConversationPolicy.canStaffChangeStatus(previousStatus, requestedStatus)) {
                    "Un mensaje procesado no puede volver a pendiente"
                }
                val data = mutableMapOf<String, Any>("status" to requestedStatus, "isCompleted" to SupportConversationPolicy.isClosed(requestedStatus),
                    "staffRead" to true, "updatedAt" to Timestamp.now())
                if (auditId != null) {
                    data["lastModeratorActionId"] = auditId
                    transaction.set(ModeratorActivityRepository.eventReference(db, auth.uid, auditId), mapOf(
                        "actorUid" to auth.uid, "targetUid" to owner, "reportId" to reportId,
                        "action" to "SUPPORT_STATUS", "value" to requestedStatus,
                        "previousValue" to previousStatus,
                        "detail" to "Se cambió el estado del ticket desde el panel de soporte.",
                        "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                    ))
                }
                transaction.update(ref, data)
                StatusWriteResult(ownerUid = owner, mirrorData = data)
            }.await()
            if (result.ownerUid.isNotBlank()) {
                runCatching {
                    db.collection("users").document(result.ownerUid).collection("messages").document(reportId)
                        .set(result.mirrorData, com.google.firebase.firestore.SetOptions.merge()).await()
                }.onFailure { error ->
                    Log.w(TAG, "No se pudo actualizar el espejo de estado: ${error.message}")
                }
            }
            true
        } catch (error: Exception) {
            Log.e(TAG, "No se pudo sincronizar el estado", error)
            false
        }
    }

    suspend fun markUserRead(reportId: String, observedLastMessageId: String?): Boolean = withContext(Dispatchers.IO) {
        val user = com.example.util.AuthManager.getAuth()?.currentUser ?: return@withContext false
        try {
            val db = FirebaseFirestore.getInstance()
            val ref = db.collection("support_reports").document(reportId)
            val profile = db.collection("users").document(user.uid)
            val mirrorRef = profile.collection("messages").document(reportId)
            db.runTransaction { transaction ->
                val source = transaction.get(ref)
                val account = transaction.get(profile)
                val mirror = transaction.get(mirrorRef)
                val data = mapOf<String, Any>("userRead" to true, "isRead" to true, "hasNewAdminReply" to false,
                    "hasNewReply" to false, "userReadAtMillis" to System.currentTimeMillis())
                if (source.exists()) {
                    val latest = SupportConversationPolicy.decode(source.get("conversation")).lastOrNull()?.id
                    if (!observedLastMessageId.isNullOrBlank() && !latest.isNullOrBlank() && latest != observedLastMessageId)
                        return@runTransaction false
                    transaction.update(ref, data)
                }
                if (mirror.exists()) {
                    transaction.update(mirrorRef, data)
                }
                if (account.exists()) {
                    val originals = (account.get("privateMessages") as? List<*>).orEmpty().filterIsInstance<Map<String, Any>>()
                    val updated = originals.map { if (it["id"] == reportId || it["reportId"] == reportId) it + data else it }
                    if (updated != originals) {
                        transaction.update(profile, mapOf("privateMessages" to updated,
                            "hasUnreadMessages" to updated.any { it["isRead"] == false },
                            "unreadMessagesCount" to updated.count { it["isRead"] == false }))
                    }
                }
                true
            }.await()
        } catch (error: Exception) { Log.w(TAG, "No se pudo sincronizar la lectura", error); true }
    }

    fun createEmailReplyIntent(email: String, title: String, replyText: String): Intent {
        val subject = "Respuesta de Soporte Coach: $title"
        val body = "Hola,\n\nHemos revisado tu mensaje de soporte: \"$title\"\n\n$replyText\n\nAtentamente,\nEquipo Coach"
        val uri = Uri.parse("mailto:${email.trim()}?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}")
        return Intent(Intent.ACTION_SENDTO, uri)
    }

    fun sanitizePlainText(input: String, maxLength: Int = 500): String {
        val clean = input.replace(Regex("<[^>]*>"), "").replace(Regex("(?i)<script[^>]*>[^<]*</script>"), "")
        return if (clean.length > maxLength) clean.substring(0, maxLength) else clean
    }

    suspend fun autoPurgeAllExpired(context: Context): Int =
        if (SupportTicketAccess.isAdmin()) FeedbackRepository.autoPurgeExpiredReports(context) else 0
}
