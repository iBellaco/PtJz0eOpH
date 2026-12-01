package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.HubFeature
import com.example.data.OverlayAccessPolicy
import com.example.data.OverlayAccessSnapshot
import com.example.ui.theme.*
import com.example.util.tr
import kotlinx.coroutines.launch

@Composable
fun AdminOverlayAccessDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var access by remember { mutableStateOf(OverlayAccessSnapshot()) }
    var allowed by remember { mutableStateOf<Set<String>>(emptySet()) }
    var accounts by remember { mutableStateOf<List<Map<String, Any>>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var accountQuery by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val result = runCatching { OverlayAccessPolicy.load() }
        result.onSuccess { snapshot ->
            access = snapshot
            allowed = snapshot.allowedAccountIds.ifEmpty { snapshot.allowedUserUids }
            loaded = true
        }
            .onFailure { error = true }
        loading = false
    }
    DisposableEffect(Unit) {
        val registration = com.example.data.ManagedUsersDirectory.observe { state -> accounts = state.users }
        onDispose { registration.remove() }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = HextechDarkBg, shape = MaterialTheme.shapes.large) {
            val normalizedQuery = accountQuery.trim().lowercase()
            val filteredAccounts = accounts.filter { account ->
                if (normalizedQuery.isBlank()) true else listOf("name", "displayName", "username", "userName", "email")
                    .any { key -> account[key]?.toString()?.lowercase()?.contains(normalizedQuery) == true }
            }
            fun setFeature(feature: HubFeature, enabled: Boolean) {
                access = when (feature) {
                    HubFeature.THEME_CUSTOMIZATION -> access.copy(themeCustomizationEnabled = enabled)
                    HubFeature.INFORMATION -> access.copy(informationEnabled = enabled)
                    HubFeature.SELECTION -> access.copy(selectionEnabled = enabled)
                    HubFeature.TIER_LIST -> access.copy(tierListEnabled = enabled)
                    HubFeature.CATALOG -> access.copy(catalogEnabled = enabled)
                    HubFeature.USER -> access.copy(userEnabled = enabled)
                    HubFeature.STREAMER_PANEL -> access.copy(streamerPanelEnabled = enabled)
                    HubFeature.CREATOR_PANEL -> access.copy(creatorPanelEnabled = enabled)
                    HubFeature.SPONSOR_PANEL -> access.copy(sponsorPanelEnabled = enabled)
                    HubFeature.SUPPORT_MODERATION -> access.copy(supportModerationEnabled = enabled)
                    HubFeature.ACCOUNT_DELETION -> access.copy(accountDeletionEnabled = enabled)
                    HubFeature.PLANS -> access.copy(plansEnabled = enabled)
                    HubFeature.SIGN_OUT -> access.copy(signOutEnabled = enabled)
                }
            }
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 680.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(18.dp)
            ) {
                item {
                    Text(tr("Acceso del Hub"), color = HextechGold, style = MaterialTheme.typography.titleLarge)
                    Text(tr("Controla qué controles se muestran en Coach. Los administradores conservan acceso para poder restaurarlos."), color = TextSecondary)
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                item {
                    Text(tr("Superposición"), color = HextechCyan, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    SwitchRow(tr("Mostrar botones del visor en el Hub"), access.hubButtonsVisible,
                        Modifier.testTag("overlay_access_buttons_visible")) { access = access.copy(hubButtonsVisible = it) }
                    SwitchRow(androidx.compose.ui.res.stringResource(com.example.R.string.overlay_activation_admin_switch), access.activationButtonEnabled,
                        Modifier.testTag("overlay_activation_admin_switch")) { access = access.copy(activationButtonEnabled = it) }
                    Text(androidx.compose.ui.res.stringResource(com.example.R.string.overlay_activation_admin_description), color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall)
                }
                item {
                    Text(tr("Navegación e información"), color = HextechCyan, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    SwitchRow(tr("Personalización de tema"), access.themeCustomizationEnabled, Modifier.testTag("hub_access_theme_customization")) { setFeature(HubFeature.THEME_CUSTOMIZATION, it) }
                    SwitchRow(tr("Información"), access.informationEnabled, Modifier.testTag("hub_access_information")) { setFeature(HubFeature.INFORMATION, it) }
                    SwitchRow(tr("Selección"), access.selectionEnabled, Modifier.testTag("hub_access_selection")) { setFeature(HubFeature.SELECTION, it) }
                    SwitchRow(tr("Clasificación"), access.tierListEnabled, Modifier.testTag("hub_access_tier_list")) { setFeature(HubFeature.TIER_LIST, it) }
                    SwitchRow(tr("Catálogo"), access.catalogEnabled, Modifier.testTag("hub_access_catalog")) { setFeature(HubFeature.CATALOG, it) }
                    SwitchRow(tr("Usuario"), access.userEnabled, Modifier.testTag("hub_access_user")) { setFeature(HubFeature.USER, it) }
                }
                item {
                    Text(tr("Paneles de usuario"), color = HextechCyan, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    SwitchRow(tr("Panel de Streamer"), access.streamerPanelEnabled, Modifier.testTag("hub_access_streamer_panel")) { setFeature(HubFeature.STREAMER_PANEL, it) }
                    SwitchRow(tr("Panel de Creador"), access.creatorPanelEnabled, Modifier.testTag("hub_access_creator_panel")) { setFeature(HubFeature.CREATOR_PANEL, it) }
                    SwitchRow(tr("Panel de Patrocinador"), access.sponsorPanelEnabled, Modifier.testTag("hub_access_sponsor_panel")) { setFeature(HubFeature.SPONSOR_PANEL, it) }
                    SwitchRow(tr("Panel de Soporte y Moderación"), access.supportModerationEnabled, Modifier.testTag("hub_access_support_moderation")) { setFeature(HubFeature.SUPPORT_MODERATION, it) }
                    SwitchRow(tr("Eliminar cuenta"), access.accountDeletionEnabled, Modifier.testTag("hub_access_account_deletion")) { setFeature(HubFeature.ACCOUNT_DELETION, it) }
                    SwitchRow(tr("Planes"), access.plansEnabled, Modifier.testTag("hub_access_plans")) { setFeature(HubFeature.PLANS, it) }
                    SwitchRow(tr("Cerrar sesión"), access.signOutEnabled, Modifier.testTag("hub_access_sign_out")) { setFeature(HubFeature.SIGN_OUT, it) }
                }
                item {
                    Text(androidx.compose.ui.res.stringResource(com.example.R.string.viewer_exceptions), color = TextSecondary, style = MaterialTheme.typography.labelLarge)
                    OutlinedTextField(
                        value = accountQuery,
                        onValueChange = { accountQuery = it },
                        modifier = Modifier.fillMaxWidth().testTag("overlay_account_search"),
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        label = { Text(tr("Buscar por nombre, email o UID...")) }
                    )
                }
                items(filteredAccounts, key = { it["uid"].toString() }) { account ->
                    val id = account["uid"].toString()
                    val label = (account["name"] ?: account["displayName"] ?: account["email"] ?: id).toString()
                    val email = (account["email"] as? String).orEmpty()
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(checked = id in allowed, onCheckedChange = { checked -> allowed = if (checked) allowed + id else allowed - id }, enabled = !loading && !saving,
                            modifier = Modifier.testTag("overlay_account_$id"))
                        Column { Text(label, color = TextPrimary); if (email.isNotBlank() && email != label) Text(email, color = TextSecondary, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                item {
                    if (error) Text(tr("No se pudo cargar la configuración."), color = DangerRed)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onDismiss, enabled = !saving) { Text(tr("Cancelar")) }
                        Button(onClick = {
                            saving = true; error = false
                            scope.launch {
                                runCatching { OverlayAccessPolicy.save(access.copy(allowedAccountIds = allowed)) }
                                    .onFailure { error = true }.onSuccess { onDismiss() }
                                saving = false
                            }
                        }, enabled = loaded && !loading && !saving, modifier = Modifier.heightIn(min = 48.dp).testTag("overlay_access_save")) {
                            Text(tr(if (saving) "Guardando…" else "Guardar"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, modifier: Modifier = Modifier, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = TextPrimary, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = modifier)
    }
}
