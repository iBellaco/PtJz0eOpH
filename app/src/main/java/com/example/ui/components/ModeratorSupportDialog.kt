package com.example.ui.components

import com.example.ui.components.CoachButton as Button
import com.example.util.tr

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.FeedbackRepository
import com.example.data.EssenceEconomyRepository
import com.example.data.SupportConversationPolicy
import com.example.data.SupportTicketAccess
import com.example.data.SupportTicketPresentation
import com.example.model.RolePanel
import com.example.model.RolePanelAccess
import com.example.ui.theme.HextechCardBorder
import com.example.ui.theme.HextechCyan
import com.example.ui.theme.HextechCyanContent
import com.example.ui.theme.HextechDarkBg
import com.example.ui.theme.HextechGold
import com.example.ui.theme.HextechSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary
import com.example.util.AuthManager
import com.example.util.SubscriptionManager
import kotlinx.coroutines.launch

/**
 * Support-only moderation surface for the production client. It does not
 * expose account administration or modify the separate management app.
 */
@Composable
fun ModeratorSupportDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val userRole by SubscriptionManager.userRole.collectAsState()
    val secondaryRole by SubscriptionManager.secondaryRole.collectAsState()
    val adminClaim by AuthManager.isAdminClaim.collectAsState()
    val canOpen = RolePanelAccess.canOpen(RolePanel.MODERATION, userRole, secondaryRole, adminClaim)

    if (!canOpen) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    var reports by remember { mutableStateOf<List<com.example.data.remote.model.FeedbackReport>>(emptyList()) }
    var statusMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var selectedReport by remember { mutableStateOf<com.example.data.remote.model.FeedbackReport?>(null) }

    fun key(report: com.example.data.remote.model.FeedbackReport): String = report.id ?: "${report.title}_${report.createdAt}"

    fun loadReports() {
        isLoading = true
        errorMessage = null
        scope.launch {
            val result = FeedbackRepository.getAllFeedbacks()
            if (result.isSuccess) {
                val next = result.getOrDefault(emptyList())
                reports = next
                statusMap = next.associate { report -> key(report) to FeedbackRepository.getReportStatus(context, report) }
                isLoading = false
            } else {
                errorMessage = result.exceptionOrNull()?.message ?: com.example.util.appTr("No se pudieron cargar los reportes.")
                isLoading = false
            }
        }
    }

    LaunchedEffect(userRole, secondaryRole, adminClaim) { loadReports() }

    DisposableEffect(userRole, secondaryRole, adminClaim) {
        var listener: com.google.firebase.firestore.ListenerRegistration? = null
        val job = scope.launch {
            runCatching {
                com.example.data.SupportTicketAccess.migrateLegacyVisibility()
                listener = com.example.data.SupportTicketAccess.staffQuery().addSnapshotListener { snapshot, error ->
                    if (error == null && snapshot != null) {
                        val next = FeedbackRepository.feedbacksFromSnapshot(snapshot)
                        reports = next
                        statusMap = next.associate { report -> key(report) to FeedbackRepository.getReportStatus(context, report) }
                        isLoading = false
                        errorMessage = null
                    }
                }
            }.onFailure {
                errorMessage = com.example.util.appTr("No se pudieron sincronizar los reportes.")
                isLoading = false
            }
        }
        onDispose { job.cancel(); listener?.remove() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(onBack = onDismiss)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(HextechDarkBg)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(HextechSurface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(Brush.linearGradient(listOf(HextechCyan, Color(0xFF2563EB))), RoundedCornerShape(9.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.SupportAgent, contentDescription = null, tint = HextechCyanContent, modifier = Modifier.size(23.dp))
                    }
                    Spacer(Modifier.size(10.dp))
                    Column {
                        Text(tr("Panel de Soporte y Moderación"), color = HextechGold, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(tr("Reportes y sugerencias de la comunidad"), color = TextMuted, fontSize = 11.sp)
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = tr("Cerrar"), tint = TextMuted)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(tr("${reports.size} mensajes visibles para tu rol"), color = TextSecondary, fontSize = 11.sp)
                Button(
                    onClick = { loadReports() },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = HextechSurface),
                    border = BorderStroke(1.dp, HextechCardBorder)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = HextechCyan, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(tr("Actualizar"), color = HextechCyan, fontSize = 10.sp)
                }
            }

            when {
                isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = HextechCyan)
                }
                errorMessage != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(tr(errorMessage!!), color = Color(0xFFFF8A80), textAlign = TextAlign.Center, fontSize = 13.sp)
                }
                reports.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(tr("No hay reportes disponibles para este panel."), color = TextMuted, textAlign = TextAlign.Center, fontSize = 13.sp)
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(reports, key = { key(it) }) { report ->
                        val reportKey = key(report)
                        ComprehensiveFeedbackCard(
                            report = report,
                            currentStatus = statusMap[reportKey] ?: FeedbackRepository.STATUS_PENDING,
                            onSelectStatus = { newStatus ->
                                val previousStatus = statusMap[reportKey] ?: FeedbackRepository.STATUS_PENDING
                                if (!SupportConversationPolicy.canStaffChangeStatus(previousStatus, newStatus)) {
                                    Toast.makeText(
                                        context,
                                        com.example.util.appTr("Un mensaje procesado no puede volver a pendiente"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    scope.launch {
                                        val subscriptionRequest = getFeedbackCategory(report) == "SUBSCRIPTION" &&
                                            SupportTicketAccess.isAdmin()
                                        val subscriptionId = report.subscriptionId.ifBlank {
                                            report.id.orEmpty().removePrefix("subscription_")
                                        }
                                        val result = if (subscriptionRequest && subscriptionId.isNotBlank()) {
                                            EssenceEconomyRepository.resolvePremiumSubscription(
                                                subscriptionId,
                                                SupportTicketPresentation.status(newStatus) == FeedbackRepository.STATUS_ACCEPTED
                                            )
                                        } else {
                                            FeedbackRepository.setFeedbackStatusAndSync(context, report, newStatus)
                                        }
                                        if (result.isSuccess) {
                                            statusMap = statusMap + (reportKey to SupportTicketPresentation.status(newStatus))
                                        } else {
                                            Toast.makeText(
                                                context,
                                                com.example.util.appTr("No se pudo sincronizar el estado"),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                }
                            },
                            onReply = if (SupportConversationPolicy.isClosed(statusMap[reportKey].orEmpty())) null else ({ selectedReport = report }),
                            onReviewVerification = null,
                            onDelete = null,
                            onCopy = {
                                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Reporte", "${report.title}\n${report.cleanDescription}"))
                                Toast.makeText(context, com.example.util.appTr("Reporte copiado"), Toast.LENGTH_SHORT).show()
                            },
                            onOpenImage = {},
                            onItemClick = {},
                            reporter = null,
                            onManageUser = null
                        )
                    }
                }
            }
        }
    }

    selectedReport?.let { report ->
        SupportReplyDialog(
            reportId = report.id ?: key(report),
            reportTitle = report.title,
            reportDescription = report.cleanDescription,
            userEmail = report.userEmail,
            userName = report.parsedUserName ?: report.userName,
            userId = report.userId,
            initialReply = report.adminReply.orEmpty(),
            tag = report.type,
            onDismiss = { selectedReport = null },
            onReplySent = { _, _ ->
                statusMap = statusMap + (key(report) to FeedbackRepository.STATUS_READ)
                selectedReport = null
                loadReports()
            }
        )
    }
}
