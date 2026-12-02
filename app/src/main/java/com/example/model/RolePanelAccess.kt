package com.example.model

enum class RolePanel { ADMINISTRATION, MODERATION, CREATOR, STREAMER, SPONSOR }

/** Administrators inherit every role panel without changing their account role. */
object RolePanelAccess {
    private val administratorLabels = setOf("admin", "administrador")

    private fun normalize(role: String): String = when (val value = role.trim().lowercase(java.util.Locale.ROOT)) {
        "moderator" -> "moderador"
        "sponsor", "patrocinio" -> "patrocinador"
        else -> value
    }

    fun canRedeemEssence(role: String, secondaryRole: String = "", adminClaim: Boolean = false): Boolean =
        false // Retired globally, including privileged sessions and older navigation paths.


    fun isAdministrator(role: String, adminClaim: Boolean = false): Boolean =
        adminClaim && normalize(role) != "banned"

    /** Identifies an administrator for hiding public role surfaces, without granting access. */
    fun isAdministrativeIdentity(role: String, secondaryRole: String = "", adminClaim: Boolean = false): Boolean =
        isAdministrator(role, adminClaim) || normalize(role) in administratorLabels || normalize(secondaryRole) in administratorLabels

    fun canOpen(panel: RolePanel, role: String, secondaryRole: String = "", adminClaim: Boolean = false): Boolean {
        val roles = setOf(role, secondaryRole).map(::normalize)
        if ("banned" in roles) return false
        if (isAdministrator(role, adminClaim)) return true
        return when (panel) {
            RolePanel.ADMINISTRATION -> false
            RolePanel.MODERATION -> "moderador" in roles
            RolePanel.STREAMER -> "streamer" in roles
            RolePanel.SPONSOR -> "patrocinador" in roles
            RolePanel.CREATOR -> roles.none { it in setOf("banned", "guest") }
        }
    }

    /** Public Coach hides management-only streamer and sponsor surfaces from administrators. */
    fun canOpenPublicPanel(panel: RolePanel, role: String, secondaryRole: String = "", adminClaim: Boolean = false): Boolean {
        if (panel in setOf(RolePanel.STREAMER, RolePanel.SPONSOR) &&
            isAdministrativeIdentity(role, secondaryRole, adminClaim)) {
            return false
        }
        return canOpen(panel, role, secondaryRole, adminClaim)
    }

    fun canCreateBuild(role: String, secondaryRole: String = "", adminClaim: Boolean = false): Boolean {
        val roles = setOf(role, secondaryRole).map(::normalize)
        if ("banned" in roles) return false
        if (isAdministrator(role, adminClaim)) return true
        return roles.any { it in setOf("moderador", "streamer", "creador", "creador_lvl2", "creador_lvl3", "creador_lvl4", "creador_lvl5") }
    }
}
