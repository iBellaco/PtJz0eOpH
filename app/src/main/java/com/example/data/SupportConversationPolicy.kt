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
        "COORDENADAS", "CALIBRACION", "CALIBRAÇÃO", "DIAGNOSTICO", "STREAMER", "PREMIUM"
    )
    fun ticketTag(data: Map<String, Any>, fallback: String = "SOPORTE"): String {
        val tags = listOf("tag", "type", "category").mapNotNull { (data[it] as? String)?.takeIf(String::isNotBlank) }
        return tags.firstOrNull(::isAdministratorOnly) ?: tags.firstOrNull() ?: fallback
    }
    fun isClosed(status: String): Boolean = status.trim().uppercase(Locale.ROOT) in setOf("SOLVED", "SOLUCIONADO", "RESUELTO", "CLOSED", "CERRADO", "COMPLETED", "COMPLETADO", "ACCEPTED", "REJECTED")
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
        val initial = listOf(
            SupportMessageEntry(id = "${reportId}_initial", senderName = userName, senderRole = "USER", text = text, timestampMillis = timestamp),
            SupportMessageEntry(id = "${reportId}_system", senderName = "Sistema Coach", senderRole = "SYSTEM", text = greeting, timestampMillis = timestamp + 1, isGreeting = true)
        )
        val answers = legacyReply.split("\n\n---\n\n").map { it.trim() }
            .filter { it.isNotBlank() && !SupportReplyManager.isDefaultGreeting(it) }
            .mapIndexed { index, reply -> SupportMessageEntry(
                id = if (index == 0) "${reportId}_legacy_reply" else "${reportId}_legacy_reply_$index",
                senderName = legacyAuthor, senderRole = "SUPPORT", text = reply, timestampMillis = legacyTimestamp + index
            ) }
        return initial + answers
    }
    fun encode(message: SupportMessageEntry, senderUid: String = ""): Map<String, Any> = mapOf(
        "id" to message.id, "senderName" to message.senderName, "senderRole" to message.senderRole,
        "senderEmail" to message.senderEmail.orEmpty(), "senderUid" to senderUid,
        "text" to message.text, "timestampMillis" to message.timestampMillis, "isGreeting" to message.isGreeting
    )
    fun decode(value: Any?): List<SupportMessageEntry> = (value as? List<*>)?.mapNotNull { raw ->
        val row = raw as? Map<*, *> ?: return@mapNotNull null
        val text = row["text"] as? String ?: return@mapNotNull null
        SupportMessageEntry(id = row["id"] as? String ?: "legacy_${row["timestampMillis"]}_${text.hashCode()}",
            senderName = row["senderName"] as? String ?: "", senderRole = row["senderRole"] as? String ?: "SUPPORT",
            senderEmail = (row["senderEmail"] as? String)?.takeIf { it.isNotBlank() }, text = text,
            timestampMillis = (row["timestampMillis"] as? Number)?.toLong() ?: 0L, isGreeting = row["isGreeting"] == true)
    }.orEmpty()
}
