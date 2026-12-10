package com.example.data

import java.util.Locale

object SupportConversationPolicy {
    // Keep the accepted wire greeting compatible; UI renders the full localized privacy notice.
    const val LEGACY_SYSTEM_GREETING = "Hola. El sistema ha recibido tu mensaje. El equipo de Coach te responderá aquí."
    const val SYSTEM_GREETING = "Hola. El sistema ha recibido tu mensaje. El equipo de Coach te responderá aquí. Ningún miembro del staff te pedirá información privada sobre tu cuenta de juego ni sobre tu vida personal."
    const val PORTUGUESE_SYSTEM_GREETING = "Olá. O sistema recebeu sua mensagem. A equipe do Coach responderá por aqui."
    fun isSponsor(tag: String): Boolean = tag.trim().uppercase(Locale.ROOT) in setOf("PATROCINADOR", "PATROCINIO", "SPONSOR", "PUBLICIDAD")
    fun isCoordinateReport(data: Map<String, Any>): Boolean = listOf("tag", "type", "category")
        .mapNotNull { data[it] as? String }
        .any { it.trim().uppercase(Locale.ROOT) in setOf("COORDENADAS", "CALIBRACION", "CALIBRAÇÃO") }
    fun isAdministratorOnly(tag: String): Boolean = isSponsor(tag) || tag.trim().uppercase(Locale.ROOT) in setOf(
        "PAGO", "PAYMENT", "PAGAMENTO", "SUSCRIPCION", "SUSCRIPCIÓN", "SUBSCRIPTION", "ASSINATURA",
        "COORDENADAS", "CALIBRACION", "CALIBRAÇÃO", "DIAGNOSTICO", "CRASHEO", "STREAMER", "PREMIUM"
    )
    fun ticketTag(data: Map<String, Any>, fallback: String = "SOPORTE"): String {
        val tags = listOf("tag", "type", "category").mapNotNull { (data[it] as? String)?.takeIf(String::isNotBlank) }
        return tags.firstOrNull(::isAdministratorOnly) ?: tags.firstOrNull() ?: fallback
    }
    fun isClosed(status: String): Boolean = status.trim().uppercase(Locale.ROOT) in setOf("SOLVED", "SOLUCIONADO", "RESUELTO", "CLOSED", "CERRADO", "COMPLETED", "COMPLETADO", "ACCEPTED", "REJECTED")
    /** Staff status actions are one-way: a processed ticket cannot be returned to pending. */
    fun canStaffChangeStatus(previousStatus: String, requestedStatus: String): Boolean {
        val previous = SupportTicketPresentation.status(previousStatus)
        val requested = SupportTicketPresentation.status(requestedStatus)
        return requested != "PENDING" || previous == "PENDING"
    }
    fun canView(role: String, tag: String): Boolean = role == "admin" || (role == "moderador" && !isAdministratorOnly(tag))
    fun hasStaffAnswer(messages: List<SupportMessageEntry>): Boolean = messages.any {
        it.senderRole.uppercase(Locale.ROOT) in setOf("SUPPORT", "ADMIN", "MODERATOR", "MODERADOR") &&
            !it.isGreeting && it.text.isNotBlank() && !SupportReplyManager.isDefaultGreeting(it.text)
    }
    fun canUserReply(messages: List<SupportMessageEntry>, status: String): Boolean =
        !isClosed(status) && hasStaffAnswer(messages)
    fun userHasRead(data: Map<String, Any>): Boolean {
        if (data["userRead"] is Boolean) return data["userRead"] == true && data["hasNewAdminReply"] != true
        return data["isRead"] == true && data["hasNewAdminReply"] != true
    }
    fun initial(reportId: String, userName: String, text: String, timestamp: Long,
        legacyReply: String = "", legacyAuthor: String = "Soporte Coach", legacyTimestamp: Long = timestamp,
        language: String = "es"): List<SupportMessageEntry> {
        val greeting = if (com.example.util.AppLanguage.normalize(language) == "pt") PORTUGUESE_SYSTEM_GREETING else LEGACY_SYSTEM_GREETING
        val safeUserName = SupportIdentity.displayName(userName, "USER")
        val initial = listOf(
            SupportMessageEntry(id = "${reportId}_initial", senderName = safeUserName, senderRole = "USER", text = text, timestampMillis = timestamp),
            SupportMessageEntry(id = "${reportId}_system", senderName = "Sistema Coach", senderRole = "SYSTEM", text = greeting, timestampMillis = timestamp + 1, isGreeting = true)
        )
        val answers = legacyReply.split("\n\n---\n\n").map { it.trim() }
            .filter { it.isNotBlank() && !SupportReplyManager.isDefaultGreeting(it) }
            .mapIndexed { index, reply -> SupportMessageEntry(
                id = if (index == 0) "${reportId}_legacy_reply" else "${reportId}_legacy_reply_$index",
                senderName = SupportIdentity.displayName(legacyAuthor, "SUPPORT"), senderRole = "SUPPORT", text = reply, timestampMillis = legacyTimestamp + index
            ) }
        return initial + answers
    }
    fun encode(message: SupportMessageEntry, senderUid: String = ""): Map<String, Any> {
        val role = message.senderRole.ifBlank { "SUPPORT" }
        val safeName = if (message.senderName.isBlank()) "" else SupportIdentity.displayName(message.senderName, role)
        return mapOf(
            "id" to message.id,
            "senderName" to safeName,
            "senderRole" to role,
            // Staff identity is represented by the registered username only. User
            // email remains a private delivery field when the owner needs it.
            "senderEmail" to if (role.equals("USER", ignoreCase = true)) message.senderEmail.orEmpty() else "",
            "senderUid" to senderUid,
            "text" to message.text,
            "timestampMillis" to message.timestampMillis,
            "isGreeting" to message.isGreeting
        )
    }
    fun decode(value: Any?): List<SupportMessageEntry> = (value as? List<*>)?.mapNotNull { raw ->
        val row = raw as? Map<*, *> ?: return@mapNotNull null
        val text = row["text"] as? String ?: return@mapNotNull null
        val role = row["senderRole"] as? String ?: "SUPPORT"
        val rawName = row["senderName"] as? String ?: ""
        SupportMessageEntry(id = row["id"] as? String ?: "legacy_${row["timestampMillis"]}_${text.hashCode()}",
            senderName = if (rawName.isBlank()) "" else SupportIdentity.displayName(rawName, role), senderRole = role,
            senderEmail = if (role.equals("USER", ignoreCase = true)) (row["senderEmail"] as? String)?.takeIf { it.isNotBlank() } else null, text = text,
            timestampMillis = (row["timestampMillis"] as? Number)?.toLong() ?: 0L, isGreeting = row["isGreeting"] == true)
    }.orEmpty()
}
