package com.example.data

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await
import java.util.Locale

/**
 * Deterministic, one-time account notices. The stable document IDs make the
 * operation idempotent and avoid a new message on every profile snapshot.
 */
object AutomaticInboxPolicy {
    private const val VERSION = 2
    private val supportedRoles = setOf(
        "free", "premium", "creador", "creador_lvl2", "creador_lvl3", "creador_lvl4", "creador_lvl5",
        "streamer", "moderador", "patrocinador", "admin", "administrador"
    )

    private fun slug(value: String): String = value.trim().lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9_]+"), "_").trim('_').ifBlank { "general" }

    private fun roleLabel(role: String): String = when (slug(role)) {
        "creador", "creador_lvl2", "creador_lvl3", "creador_lvl4", "creador_lvl5" -> "Creador"
        "streamer" -> "Streamer"
        "moderador" -> "Moderador"
        "patrocinador" -> "Patrocinador"
        "admin", "administrador" -> "Administrador"
        "premium" -> "Premium"
        else -> "Cuenta Coach"
    }

    private fun roleBody(role: String): String = when (slug(role)) {
        "creador", "creador_lvl2", "creador_lvl3", "creador_lvl4", "creador_lvl5" ->
            "Reglas de Creador: publica únicamente contenido propio y permitido, respeta a la comunidad y no compartas datos privados. El incumplimiento puede retirar tus beneficios de creador."
        "streamer" ->
            "Reglas de Streamer: usa información veraz, respeta las normas de la comunidad y no publiques material ilegal, engañoso o que exponga datos privados."
        "moderador" ->
            "Reglas de Moderador: actúa con imparcialidad, documenta las decisiones y no uses las herramientas para beneficio personal. El abuso del rol provoca su retiro."
        "patrocinador" ->
            "Reglas de Patrocinador: muestra publicidad identificable, legal y veraz; no publiques enlaces maliciosos ni solicites información privada."
        "admin", "administrador" ->
            "Reglas de Administrador: protege los datos, usa el acceso sólo para tareas autorizadas y deja registro de las acciones administrativas."
        else ->
            "Mantén un trato respetuoso, protege tus credenciales y utiliza Coach conforme a las reglas de la comunidad."
    }

    private fun message(id: String, title: String, content: String, policy: String): Map<String, Any> = mapOf(
        "id" to id, "title" to title, "content" to content, "body" to content,
        "tag" to "POLICY", "type" to "POLICY", "panel" to "INBOX",
        "isRead" to false, "automatic" to true, "automaticPolicy" to true,
        "policyVersion" to VERSION, "policyId" to policy, "createdAt" to System.currentTimeMillis(),
        "timestamp" to System.currentTimeMillis()
    )

    /** Sends only messages that are not already present in the user's inbox. */
    suspend fun ensureForAccount(uid: String, role: String, secondaryRole: String, userName: String, premiumUntil: Long?) {
        if (uid.isBlank()) return
        val primary = slug(role).ifBlank { "free" }
        val messages = mutableListOf<Map<String, Any>>()
        if (primary in supportedRoles) {
            messages += message(
                "coach_policy_role_v${VERSION}_$primary",
                "Reglas de ${roleLabel(role)}",
                "Hola ${userName.ifBlank { "Invocador" }}. ${roleBody(role)}",
                "role_$primary"
            )
        }
        val secondary = slug(secondaryRole)
        if (secondary.isNotBlank() && secondary != "banned") {
            messages += message(
                "coach_policy_secondary_v${VERSION}_$secondary",
                "Reglas de rol secundario",
                "Tu rol secundario es ${roleLabel(secondaryRole)}. ${roleBody(secondaryRole)}",
                "secondary_$secondary"
            )
        }
        if (premiumUntil != null && premiumUntil > System.currentTimeMillis() && primary !in setOf("admin", "administrador", "moderador")) {
            messages += message(
                "coach_policy_premium_v${VERSION}_$premiumUntil",
                "Reglas de tu suscripción Premium",
                "Tu suscripción Premium está activa hasta la fecha indicada en tu perfil. Usa las funciones Premium sólo para partidas propias, no intentes evadir límites ni compartas capturas o datos privados de otras personas. Las infracciones generan un strike; al tercer strike se retira inmediatamente la suscripción.",
                "premium_$premiumUntil"
            )
        }
        if (messages.isEmpty()) return
        val db = FirebaseFirestore.getInstance()
        val profile = db.collection("users").document(uid)
        db.runTransaction { tx ->
            val snapshot = tx.get(profile)
            val legacy = (snapshot.get("privateMessages") as? List<*>)?.filterIsInstance<Map<String, Any>>()?.toMutableList()
                ?: mutableListOf()
            val newMessages = messages.filter { candidate ->
                val ref = profile.collection("messages").document(candidate.getValue("id") as String)
                val existing = tx.get(ref)
                !existing.exists() && legacy.none { it["id"] == candidate["id"] }
            }
            newMessages.forEach { candidate ->
                val id = candidate.getValue("id") as String
                tx.set(profile.collection("messages").document(id), candidate)
                legacy += candidate
            }
            if (newMessages.isNotEmpty()) {
                val unread = InboxNotificationPolicy.unreadKeys(legacy).size
                tx.set(profile, mapOf(
                    "privateMessages" to legacy,
                    "hasUnreadMessages" to (unread > 0),
                    "unreadMessagesCount" to unread
                ), SetOptions.merge())
            }
            true
        }.await()
    }
}
