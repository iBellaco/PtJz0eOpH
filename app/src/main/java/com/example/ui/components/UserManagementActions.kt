package com.example.ui.components

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.example.data.AvatarCatalog
import com.example.model.AppUserRole
import com.example.ui.theme.*
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.util.UUID
import kotlinx.coroutines.launch

internal suspend fun applyPremiumDuration(uid: String, days: Int, extendExisting: Boolean = true): Map<String, Any> {
    return com.example.data.AdminPremiumRepository.change(uid, days, extendExisting)
}

internal suspend fun removePremiumFromUser(uid: String): Map<String, Any> {
    return com.example.data.AdminPremiumRepository.change(uid, 0)
}

internal fun updateUserVerification(
    context: Context,
    uid: String,
    isVerified: Boolean,
    onSuccess: () -> Unit
) {
    val db = FirebaseFirestore.getInstance()
    val updatePayload = hashMapOf<String, Any>(
        "isVerified" to isVerified,
        "verified" to isVerified,
        "lastModifiedByAdmin" to System.currentTimeMillis()
    )

    db.collection("users").document(uid)
        .set(updatePayload, SetOptions.merge())
        .addOnSuccessListener {
            val msg = if (isVerified) "Verificación otorgada exitosamente" else "Verificación revocada"
            Toast.makeText(context, com.example.util.appTr(msg), Toast.LENGTH_SHORT).show()
            onSuccess()
        }
        .addOnFailureListener { e ->
            Toast.makeText(context, com.example.util.appTr("Error al actualizar verificación: ${e.message}"), Toast.LENGTH_LONG).show()
        }
}

internal fun resetUserHardwareSlots(
    context: Context,
    uid: String,
    onSuccess: () -> Unit
) {
    val db = FirebaseFirestore.getInstance()
    val updatePayload = hashMapOf<String, Any>(
        "registeredDevices" to emptyList<String>(),
        "sessionToken" to "",
        "slotsResetTimestamp" to System.currentTimeMillis()
    )

    db.collection("users").document(uid)
        .set(updatePayload, SetOptions.merge())
        .addOnSuccessListener {
            onSuccess()
        }
        .addOnFailureListener { e ->
            Toast.makeText(context, com.example.util.appTr("Error al reiniciar slots: ${e.message}"), Toast.LENGTH_LONG).show()
        }
}

internal fun giftSingleAvatarToUser(
    context: Context,
    uid: String,
    avatarId: String,
    onSuccess: () -> Unit
) {
    val db = FirebaseFirestore.getInstance()
    val userRef = db.collection("users").document(uid)

    userRef.update("unlockedAvatars", FieldValue.arrayUnion(avatarId))
        .addOnSuccessListener {
            onSuccess()
        }
        .addOnFailureListener { e ->
            // Si el campo no existía aún, usamos set con merge
            val updateData = hashMapOf<String, Any>(
                "unlockedAvatars" to listOf("default_poro", avatarId)
            )
            userRef.set(updateData, SetOptions.merge())
                .addOnSuccessListener { onSuccess() }
                .addOnFailureListener { err ->
                    Toast.makeText(context, com.example.util.appTr("Error: ${err.message}"), Toast.LENGTH_LONG).show()
                }
        }
}

internal fun giftAllAvatarsToUser(
    context: Context,
    uid: String,
    onSuccess: () -> Unit
) {
    val db = FirebaseFirestore.getInstance()
    val allIds = AvatarCatalog.avatars.map { it.id }

    val updateData = hashMapOf<String, Any>(
        "unlockedAvatars" to allIds,
        "avatarAllAccessGranted" to true
    )

    db.collection("users").document(uid)
        .set(updateData, SetOptions.merge())
        .addOnSuccessListener {
            onSuccess()
        }
        .addOnFailureListener { e ->
            Toast.makeText(context, com.example.util.appTr("Error al regalar avatares: ${e.message}"), Toast.LENGTH_LONG).show()
        }
}

internal fun revokeSingleAvatarFromUser(
    context: Context,
    uid: String,
    avatarId: String,
    currentEquippedAvatarId: String? = null,
    onSuccess: () -> Unit
) {
    val db = FirebaseFirestore.getInstance()
    val userRef = db.collection("users").document(uid)

    val updates = mutableMapOf<String, Any>(
        "unlockedAvatars" to FieldValue.arrayRemove(avatarId),
        "avatarAllAccessGranted" to false
    )
    if (currentEquippedAvatarId == avatarId) {
        updates["avatarId"] = "default_poro"
    }

    userRef.update(updates)
        .addOnSuccessListener {
            onSuccess()
        }
        .addOnFailureListener { e ->
            Toast.makeText(context, com.example.util.appTr("Error al quitar avatar: ${e.message}"), Toast.LENGTH_LONG).show()
        }
}

internal fun revokeAllExclusiveAvatarsFromUser(
    context: Context,
    uid: String,
    onSuccess: () -> Unit
) {
    val db = FirebaseFirestore.getInstance()
    val userRef = db.collection("users").document(uid)

    val defaultAvatars = listOf("default_poro")
    val updateData = hashMapOf<String, Any>(
        "unlockedAvatars" to defaultAvatars,
        "avatarAllAccessGranted" to false,
        "avatarId" to "default_poro"
    )

    userRef.set(updateData, SetOptions.merge())
        .addOnSuccessListener {
            onSuccess()
        }
        .addOnFailureListener { e ->
            Toast.makeText(context, com.example.util.appTr("Error al remover avatares: ${e.message}"), Toast.LENGTH_LONG).show()
        }
}

internal fun updateUserRoleInCloud(
    context: Context,
    uid: String,
    targetRoleId: String,
    onError: (Throwable) -> Unit = {},
    onSuccess: (newRole: String, isBanned: Boolean, inheritedUntil: Long?) -> Unit
) {
    if (targetRoleId == "admin") {
        Toast.makeText(context, com.example.util.appTr("Operación denegada: No se puede asignar el rol de Administrador por directivas de seguridad."), Toast.LENGTH_LONG).show()
        onError(IllegalStateException(com.example.util.appTr("No tienes permisos para esta operación")))
        return
    }

    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
        runCatching { com.example.data.AdminRoleRepository.change(uid, targetRoleId) }
            .onSuccess { response ->
                val account = response["account"] as? Map<*, *>
                val inherited = (account?.get("premiumUntil") as? Number)?.toLong()
                val roleName = AppUserRole.fromId(targetRoleId).displayName
                Toast.makeText(context, com.example.util.appTr("Rol actualizado a $roleName"), Toast.LENGTH_SHORT).show()
                onSuccess(targetRoleId, targetRoleId == "banned", inherited)
            }.onFailure {
                onError(it)
                if (it !is com.example.data.EconomyPendingException) Toast.makeText(context, com.example.util.appTr(it.message ?: "No se pudo completar la operación. Vuelve a intentarlo."), Toast.LENGTH_LONG).show()
            }
    }
}

internal fun secondaryRoleFrameId(role: String?): String? = when (role.orEmpty().trim().lowercase()) {
    "esmeralda" -> "ESMERALDA"
    "diamante" -> "DIAMANTE"
    "maestro" -> "MAESTRO_FRAME"
    "gran_maestro", "gran maestro" -> "GRAN_MAESTRO_FRAME"
    "aspirante" -> "ASPIRANTE"
    "soberano" -> "SOBERANO"
    else -> null
}

internal fun secondaryRoleFrameAfterChange(
    currentBorder: String,
    previousRole: String?,
    newRole: String?
): String {
    val oldFrame = secondaryRoleFrameId(previousRole)
    return if (oldFrame != null && currentBorder.equals(oldFrame, ignoreCase = true)) {
        secondaryRoleFrameId(newRole) ?: "NONE"
    } else currentBorder
}

internal fun updateUserSecondaryRoleInCloud(
    context: Context,
    uid: String,
    targetSecondaryRoleId: String,
    previousSecondaryRole: String? = null,
    currentRankBorder: String? = null,
    onError: (Throwable) -> Unit = {},
    onSuccess: (newSecondaryRole: String) -> Unit
) {
    val db = FirebaseFirestore.getInstance()
    val userRef = db.collection("users").document(uid)

    fun persist(previousRole: String, existingBorder: String) {
        val updatePayload = hashMapOf<String, Any>(
            "secondaryRole" to targetSecondaryRoleId,
            "last_secondary_role_update" to System.currentTimeMillis()
        )
        val nextBorder = secondaryRoleFrameAfterChange(existingBorder, previousRole, targetSecondaryRoleId)
        // If the user was wearing the old secondary-role frame, replace it in
        // the same write. Unrelated frames selected manually remain intact.
        if (nextBorder != existingBorder) {
            updatePayload["rankBorder"] = nextBorder
        }
        userRef.set(updatePayload, SetOptions.merge())
            .addOnSuccessListener {
                val roleName = if (targetSecondaryRoleId.isNotBlank()) {
                    AppUserRole.fromId(targetSecondaryRoleId).displayName
                } else {
                    "Ninguno"
                }
                Toast.makeText(context, com.example.util.appTr("Rol secundario actualizado a $roleName"), Toast.LENGTH_SHORT).show()
                onSuccess(targetSecondaryRoleId)
            }
            .addOnFailureListener { e ->
                Toast.makeText(context, com.example.util.appTr("Error al actualizar rol secundario: ${e.message}"), Toast.LENGTH_LONG).show()
                onError(e)
            }
    }

    if (previousSecondaryRole != null && currentRankBorder != null) {
        persist(previousSecondaryRole, currentRankBorder)
    } else {
        userRef.get(com.google.firebase.firestore.Source.SERVER)
            .addOnSuccessListener { snapshot ->
                persist(snapshot.getString("secondaryRole").orEmpty(), snapshot.getString("rankBorder").orEmpty())
            }
            .addOnFailureListener(onError)
    }
}

internal fun toggleUserBanStatus(
    context: Context,
    uid: String,
    isBanned: Boolean,
    newRole: String,
    onSuccess: () -> Unit
) {
    updateUserRoleInCloud(context, uid, newRole) { _, _, _ -> onSuccess() }

}

internal fun updateUserEmail(
    context: Context,
    uid: String,
    newEmail: String,
    onSuccess: (String) -> Unit
) {
    val db = FirebaseFirestore.getInstance()
    val updatePayload = hashMapOf<String, Any>(
        "email" to newEmail.trim(),
        "lastModifiedByAdmin" to System.currentTimeMillis()
    )
    db.collection("users").document(uid)
        .set(updatePayload, SetOptions.merge())
        .addOnSuccessListener {
            Toast.makeText(context, com.example.util.appTr("Correo electrónico actualizado exitosamente"), Toast.LENGTH_SHORT).show()
            onSuccess(newEmail.trim())
        }
        .addOnFailureListener { e ->
            Toast.makeText(context, com.example.util.appTr("Error al actualizar correo: ${e.message}"), Toast.LENGTH_LONG).show()
        }
}

/** Updates the public username shown throughout user management and support views. */
internal fun updateUserName(
    context: Context,
    uid: String,
    newName: String,
    onSuccess: (String) -> Unit
) {
    val normalized = newName.trim().replace(Regex("\\s+"), " ")
    if (normalized.length < 3) {
        Toast.makeText(context, com.example.util.appTr("El nombre debe tener al menos 3 caracteres"), Toast.LENGTH_SHORT).show()
        return
    }
    val updatePayload = hashMapOf<String, Any>(
        "name" to normalized,
        "username" to normalized,
        "displayName" to normalized,
        "lastModifiedByAdmin" to System.currentTimeMillis()
    )
    FirebaseFirestore.getInstance().collection("users").document(uid)
        .set(updatePayload, SetOptions.merge())
        .addOnSuccessListener {
            Toast.makeText(context, com.example.util.appTr("Nombre de usuario actualizado"), Toast.LENGTH_SHORT).show()
            onSuccess(normalized)
        }
        .addOnFailureListener { error ->
            Toast.makeText(context, com.example.util.appTr("Error al actualizar nombre: ${error.message}"), Toast.LENGTH_LONG).show()
        }
}

/** Stores the per-account evidence limits and today's used counters managed by an administrator. */
internal fun updateUserEvidenceDailyLimits(
    context: Context,
    uid: String,
    coordinateLimit: Int,
    diagnosticLimit: Int,
    coordinateUsed: Int,
    diagnosticUsed: Int,
    onSuccess: (
        coordinateLimit: Int,
        diagnosticLimit: Int,
        coordinateUsed: Int,
        diagnosticUsed: Int,
        quotaValues: Map<String, Any>
    ) -> Unit,
    onFailure: () -> Unit = {}
) {
    val coordinates = com.example.data.EvidenceSubmissionQuota.normalizeLimit(coordinateLimit)
    val diagnostics = com.example.data.EvidenceSubmissionQuota.normalizeLimit(diagnosticLimit)
    val coordinateUsage = coordinateUsed.coerceIn(0, coordinates)
    val diagnosticUsage = diagnosticUsed.coerceIn(0, diagnostics)
    val payload = hashMapOf<String, Any>(
        "coordinateEvidenceDailyLimit" to coordinates,
        "diagnosticEvidenceDailyLimit" to diagnostics,
        "lastModifiedByAdmin" to System.currentTimeMillis()
    )
    val coordinateQuota = com.example.data.EvidenceSubmissionQuota.managedUsagePayload(
        channel = com.example.data.EvidenceSubmissionQuota.Channel.COORDINATES,
        used = coordinateUsage
    )
    val diagnosticQuota = com.example.data.EvidenceSubmissionQuota.managedUsagePayload(
        channel = com.example.data.EvidenceSubmissionQuota.Channel.DIAGNOSTIC,
        used = diagnosticUsage
    )
    payload.putAll(coordinateQuota)
    payload.putAll(diagnosticQuota)
    FirebaseFirestore.getInstance().collection("users").document(uid)
        .set(payload, SetOptions.merge())
        .addOnSuccessListener {
            Toast.makeText(context, com.example.util.appTr("Uso diario de evidencia actualizado"), Toast.LENGTH_SHORT).show()
            onSuccess(
                coordinates,
                diagnostics,
                coordinateUsage,
                diagnosticUsage,
                coordinateQuota + diagnosticQuota
            )
        }
        .addOnFailureListener { error ->
            Toast.makeText(
                context,
                com.example.util.appTr("No se pudo actualizar el uso diario:") + " ${error.message.orEmpty()}",
                Toast.LENGTH_LONG
            ).show()
            onFailure()
        }
}

internal fun createUserManagementApprovalRequest(
    context: Context,
    requestType: String,
    targetUid: String,
    targetName: String,
    targetEmail: String,
    newValue: String,
    onSuccess: () -> Unit
) {
    val db = FirebaseFirestore.getInstance()
    val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
    val moderator = auth.currentUser

    val reqId = db.collection("moderator_requests").document().id
    val payload = hashMapOf<String, Any>(
        "id" to reqId,
        "requestType" to requestType,
        "targetUid" to targetUid,
        "targetName" to targetName,
        "targetEmail" to targetEmail,
        "newValue" to newValue,
        "requestedByUid" to (moderator?.uid ?: ""),
        "requestedByName" to (com.example.util.SubscriptionManager.userName.value.takeIf { it.isNotBlank() } ?: moderator?.displayName?.takeIf { it.isNotBlank() } ?: "Moderador"),
        "status" to "PENDIENTE",
        "timestamp" to System.currentTimeMillis()
    )

    db.collection("moderator_requests").document(reqId)
        .set(payload)
        .addOnSuccessListener {
            Toast.makeText(context, com.example.util.appTr("Solicitud enviada para aprobación del Administrador"), Toast.LENGTH_LONG).show()
            onSuccess()
        }
        .addOnFailureListener { e ->
            Toast.makeText(context, com.example.util.appTr("Error al crear solicitud: ${e.message}"), Toast.LENGTH_LONG).show()
        }
}
