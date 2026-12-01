package com.example.data

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.tasks.await

/** Controls that can be hidden from the public Coach surface without removing admin access. */
enum class HubFeature {
    THEME_CUSTOMIZATION,
    INFORMATION,
    SELECTION,
    TIER_LIST,
    CATALOG,
    USER,
    STREAMER_PANEL,
    CREATOR_PANEL,
    SPONSOR_PANEL,
    SUPPORT_MODERATION,
    ACCOUNT_DELETION,
    PLANS,
    SIGN_OUT
}

/** Fail-open policy for the optional viewer buttons inside the Hub. */
data class OverlayAccessSnapshot(
    val hubButtonsVisible: Boolean = true,
    val allowedAccountIds: Set<String> = emptySet(),
    val allowedUserUids: Set<String> = emptySet(),
    val activationButtonEnabled: Boolean = true,
    val themeCustomizationEnabled: Boolean = true,
    val informationEnabled: Boolean = true,
    val selectionEnabled: Boolean = true,
    val tierListEnabled: Boolean = true,
    val catalogEnabled: Boolean = true,
    val userEnabled: Boolean = true,
    val streamerPanelEnabled: Boolean = true,
    val creatorPanelEnabled: Boolean = true,
    val sponsorPanelEnabled: Boolean = true,
    val supportModerationEnabled: Boolean = true,
    val accountDeletionEnabled: Boolean = true,
    val plansEnabled: Boolean = true,
    val signOutEnabled: Boolean = true
) {
    private val effectiveAccounts get() = allowedAccountIds.ifEmpty { allowedUserUids }
    fun hubButtonsVisibleFor(accountId: String?): Boolean = hubButtonsVisible ||
        (!accountId.isNullOrBlank() && accountId in effectiveAccounts)

    fun activationEnabledFor(accountId: String?): Boolean = activationButtonEnabled ||
        (!accountId.isNullOrBlank() && accountId in effectiveAccounts)

    /** Administrators must retain access so they can restore a disabled control. */
    fun featureEnabled(feature: HubFeature, isAdministrator: Boolean = false): Boolean {
        if (isAdministrator) return true
        return when (feature) {
            HubFeature.THEME_CUSTOMIZATION -> themeCustomizationEnabled
            HubFeature.INFORMATION -> informationEnabled
            HubFeature.SELECTION -> selectionEnabled
            HubFeature.TIER_LIST -> tierListEnabled
            HubFeature.CATALOG -> catalogEnabled
            HubFeature.USER -> userEnabled
            HubFeature.STREAMER_PANEL -> streamerPanelEnabled
            HubFeature.CREATOR_PANEL -> creatorPanelEnabled
            HubFeature.SPONSOR_PANEL -> sponsorPanelEnabled
            HubFeature.SUPPORT_MODERATION -> supportModerationEnabled
            HubFeature.ACCOUNT_DELETION -> accountDeletionEnabled
            HubFeature.PLANS -> plansEnabled
            HubFeature.SIGN_OUT -> signOutEnabled
        }
    }
}

object OverlayAccessPolicy {
    private const val COLLECTION = "system_config"
    private const val DOCUMENT = "overlay_access"
    // Documento público que expone solo el estado global del botón, nunca la lista de cuentas.
    private const val ACTIVATION_DOCUMENT = "overlay_activation"

    private fun viewerSnapshot(data: Map<String, Any?>): OverlayAccessSnapshot = OverlayAccessSnapshot(
        hubButtonsVisible = data["hubButtonsVisible"] as? Boolean ?: data["enabled"] as? Boolean ?: true,
        allowedAccountIds = (data["allowedAccountIds"] as? List<*>)?.filterIsInstance<String>()
            ?.map(String::trim)?.filter(String::isNotBlank)?.toSet().orEmpty(),
        allowedUserUids = (data["allowedUserUids"] as? List<*>)?.filterIsInstance<String>()
            ?.map(String::trim)?.filter(String::isNotBlank)?.toSet().orEmpty(),
        themeCustomizationEnabled = data["themeCustomizationEnabled"] as? Boolean ?: true,
        informationEnabled = data["informationEnabled"] as? Boolean ?: true,
        selectionEnabled = data["selectionEnabled"] as? Boolean ?: true,
        tierListEnabled = data["tierListEnabled"] as? Boolean ?: true,
        catalogEnabled = data["catalogEnabled"] as? Boolean ?: true,
        userEnabled = data["userEnabled"] as? Boolean ?: true,
        streamerPanelEnabled = data["streamerPanelEnabled"] as? Boolean ?: true,
        creatorPanelEnabled = data["creatorPanelEnabled"] as? Boolean ?: true,
        sponsorPanelEnabled = data["sponsorPanelEnabled"] as? Boolean ?: true,
        supportModerationEnabled = data["supportModerationEnabled"] as? Boolean ?: true,
        accountDeletionEnabled = data["accountDeletionEnabled"] as? Boolean ?: true,
        plansEnabled = data["plansEnabled"] as? Boolean ?: true,
        signOutEnabled = data["signOutEnabled"] as? Boolean ?: true
    )

    suspend fun load(): OverlayAccessSnapshot {
        val db = FirebaseFirestore.getInstance().collection(COLLECTION)
        val viewer = viewerSnapshot(db.document(DOCUMENT).get().await().data.orEmpty())
        return viewer.copy(activationButtonEnabled =
            db.document(ACTIVATION_DOCUMENT).get().await().getBoolean("enabled") ?: true)
    }

    /** Se actualiza en tiempo real; al faltar conexión, el botón permanece bloqueado hasta la primera lectura. */
    fun observeActivation(onChange: (Boolean) -> Unit): ListenerRegistration {
        var enabled = false
        var globalLoaded = false
        var accountsLoaded = false
        var accounts = OverlayAccessSnapshot(hubButtonsVisible = false)
        fun emit() {
            if (globalLoaded && accountsLoaded) onChange(accounts.copy(activationButtonEnabled = enabled)
                .activationEnabledFor(com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid))
        }
        val config = FirebaseFirestore.getInstance().collection(COLLECTION)
        val exceptions = config.document(DOCUMENT).addSnapshotListener { document, error ->
            if (error == null) { accounts = viewerSnapshot(document?.data.orEmpty()); accountsLoaded = true; emit() }
            else { accounts = OverlayAccessSnapshot(hubButtonsVisible = false); accountsLoaded = true; emit() }
        }
        val global = config.document(ACTIVATION_DOCUMENT)
            .addSnapshotListener { document, error ->
                if (error == null) { enabled = document?.getBoolean("enabled") ?: true; globalLoaded = true; emit() }
            }
        val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
        val authListener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { emit() }
        auth.addAuthStateListener(authListener)
        return ListenerRegistration { exceptions.remove(); global.remove(); auth.removeAuthStateListener(authListener) }
    }

    /**
     * Observes the public Hub switches. Missing or temporarily unavailable config
     * keeps the existing UI available; only an explicit false disables a feature.
     */
    fun observeHubAccess(onChange: (OverlayAccessSnapshot) -> Unit): ListenerRegistration {
        val registration = try {
            val config = FirebaseFirestore.getInstance().collection(COLLECTION)
            config.document(DOCUMENT).addSnapshotListener { document, error ->
                onChange(if (error == null) viewerSnapshot(document?.data.orEmpty()) else OverlayAccessSnapshot())
            }
        } catch (_: IllegalStateException) {
            onChange(OverlayAccessSnapshot())
            ListenerRegistration { }
        }
        return registration
    }

    suspend fun save(snapshot: OverlayAccessSnapshot) {
        val db = FirebaseFirestore.getInstance()
        val config = db.collection(COLLECTION)
        val batch = db.batch()
        batch.set(config.document(DOCUMENT),
            mapOf("hubButtonsVisible" to snapshot.hubButtonsVisible,
                "allowedAccountIds" to snapshot.allowedAccountIds.toList().sorted(),
                "themeCustomizationEnabled" to snapshot.themeCustomizationEnabled,
                "informationEnabled" to snapshot.informationEnabled,
                "selectionEnabled" to snapshot.selectionEnabled,
                "tierListEnabled" to snapshot.tierListEnabled,
                "catalogEnabled" to snapshot.catalogEnabled,
                "userEnabled" to snapshot.userEnabled,
                "streamerPanelEnabled" to snapshot.streamerPanelEnabled,
                "creatorPanelEnabled" to snapshot.creatorPanelEnabled,
                "sponsorPanelEnabled" to snapshot.sponsorPanelEnabled,
                "supportModerationEnabled" to snapshot.supportModerationEnabled,
                "accountDeletionEnabled" to snapshot.accountDeletionEnabled,
                "plansEnabled" to snapshot.plansEnabled,
                "signOutEnabled" to snapshot.signOutEnabled,
                "updatedAt" to com.google.firebase.Timestamp.now()))
        batch.set(config.document(ACTIVATION_DOCUMENT),
            mapOf("enabled" to snapshot.activationButtonEnabled,
                "updatedAt" to com.google.firebase.Timestamp.now()))
        batch.commit().await()
    }
}
