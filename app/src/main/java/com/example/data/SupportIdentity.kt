package com.example.data

import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * Presentation-only identity rules for support conversations.
 * Email addresses can remain in private persistence fields when required for
 * delivery, but they are never acceptable as a displayed name.
 */
object SupportIdentity {
    // Username fields are ordered before legacy `name`, which may contain an
    // email-derived value in older account documents.
    private val staffNameFields = listOf("username", "userName", "displayName", "summonerName", "name")
    private val genericStaffNames = setOf(
        "soporte", "soporte coach", "equipo coach", "equipo de soporte",
        "support", "support coach", "coach support", "usuario", "invocador",
        "moderador", "moderator", "administrador", "administrator"
    )

    fun isEmailLike(value: String?): Boolean = value?.trim()?.contains("@") == true

    /**
     * Removes private address data from legacy labels such as
     * "Nombre <correo@ejemplo.com>" before the value reaches the UI.
     */
    private fun normalizedCandidate(value: String?): String? {
        val clean = value?.trim()?.takeIf(String::isNotBlank) ?: return null
        val labelled = Regex("""^(.+?)\s*<[^<>]*@[^<>]*>\s*$""")
            .matchEntire(clean)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
        val candidate = labelled?.takeIf(String::isNotBlank) ?: clean
        return candidate.takeIf { !isEmailLike(it) }
    }

    fun firstValid(vararg candidates: String?): String? = candidates
        .asSequence()
        .mapNotNull(::normalizedCandidate)
        .firstOrNull()

    private fun isUsableStaffName(value: String?): Boolean {
        val clean = firstValid(value) ?: return false
        return clean.lowercase(java.util.Locale.ROOT).replace(Regex("\\s+"), " ") !in genericStaffNames
    }

    /**
     * Chooses the public username for a staff message. This is deliberately
     * pure so the send path can be tested without a Firebase session.
     */
    fun chooseStaffDisplayName(
        profileNames: Iterable<String?>,
        requestedName: String?,
        authDisplayName: String?,
        role: String
    ): String {
        profileNames.asSequence()
            .mapNotNull { firstValid(it) }
            .firstOrNull(::isUsableStaffName)
            ?.let { return it }
        if (isUsableStaffName(authDisplayName)) return firstValid(authDisplayName)!!
        if (isUsableStaffName(requestedName)) return firstValid(requestedName)!!
        return fallbackFor(role)
    }

    fun displayName(raw: String?, senderRole: String = "", fallback: String? = null): String {
        val value = firstValid(raw, fallback)
        if (senderRole.uppercase() in setOf("USER", "PLAYER")) return PublicNamePolicy.safe(value)
        return value?.takeIf { it.length <= 24 && it.none { c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT.toInt() } } ?: fallbackFor(senderRole)
    }

    fun fallbackFor(senderRole: String): String = when (senderRole.trim().uppercase()) {
        "USER", "PLAYER" -> "Invocador"
        "MODERATOR", "MODERADOR" -> "Moderador"
        "ADMIN", "ADMINISTRATOR", "ADMINISTRADOR" -> "Administrador"
        "SYSTEM" -> "Sistema Coach"
        else -> "Equipo Coach"
    }

    /** Resolves the signed-in staff member's registered username for audit UI. */
    suspend fun resolveStaffDisplayName(
        db: FirebaseFirestore,
        user: FirebaseUser,
        requestedName: String?,
        role: String
    ): String {
        val registeredNames = runCatching {
            val profile = db.collection("users").document(user.uid).get().await()
            staffNameFields.asSequence()
                .map { profile.getString(it) }
                .toList()
        }.getOrElse { emptyList() }

        return chooseStaffDisplayName(registeredNames, requestedName, user.displayName, role)
    }
}
