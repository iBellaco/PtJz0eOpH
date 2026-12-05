package com.example.ui.components

import com.example.ui.components.CoachButton as Button
import com.example.ui.components.CoachOutlinedButton as OutlinedButton
import com.example.util.tr

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.SupportConversationPolicy
import com.example.data.SupportIdentity
import com.example.data.SupportMessageEntry
import com.example.data.SupportReplyManager
import com.example.ui.theme.HextechCardBorder
import com.example.ui.theme.HextechCyan
import com.example.ui.theme.HextechCyanContent
import com.example.ui.theme.HextechDarkBg
import com.example.ui.theme.HextechGold
import com.example.ui.theme.HextechSurface
import com.example.ui.theme.HextechSurfaceVariant
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.SubscriptionManager
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Conversation used by the production support/moderation panel. */
@Composable
fun SupportReplyDialog(
    reportId: String,
    reportTitle: String,
    reportDescription: String,
    userEmail: String,
    userName: String = "",
    userId: String = "",
    initialReply: String = "",
    tag: String = "SOPORTE",
    isFirestoreDoc: Boolean = true,
    onDismiss: () -> Unit,
    onReplySent: (replyText: String, markedAsRead: Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentStaffName by SubscriptionManager.userName.collectAsState()
    val currentRole by SubscriptionManager.userRole.collectAsState()
    val responderName = remember(currentStaffName, currentRole) {
        SupportIdentity.displayName(currentStaffName, currentRole, "Equipo Coach")
    }
    val cleanUserName = remember(userName) { SupportIdentity.displayName(userName, "USER") }
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }
    var replyText by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }
    var showSendConfirmation by remember { mutableStateOf(false) }
    var conversation by remember(reportId, initialReply, reportDescription) {
        mutableStateOf(
            SupportReplyManager.getConversation(context, reportId).ifEmpty {
                val initial = if (reportDescription.isNotBlank()) listOf(
                    SupportMessageEntry(
                        id = "${reportId}_initial",
                        senderName = cleanUserName,
                        senderRole = "USER",
                        text = reportDescription,
                        timestampMillis = System.currentTimeMillis()
                    )
                ) else emptyList()
                if (initialReply.isBlank()) initial else initial + SupportMessageEntry(
                    id = "${reportId}_legacy_reply",
                    senderName = SupportIdentity.displayName("Equipo Coach", "SUPPORT"),
                    senderRole = "SUPPORT",
                    text = initialReply,
                    timestampMillis = System.currentTimeMillis()
                )
            }
        )
    }

    LaunchedEffect(reportId, reportDescription, cleanUserName) {
        if (conversation.none { it.senderRole.equals("USER", ignoreCase = true) } && reportDescription.isNotBlank()) {
            conversation = listOf(
                SupportMessageEntry(
                    id = "${reportId}_initial",
                    senderName = cleanUserName,
                    senderRole = "USER",
                    text = reportDescription,
                    timestampMillis = System.currentTimeMillis()
                )
            ) + conversation
            SupportReplyManager.saveConversation(context, reportId, conversation)
        }
    }

    DisposableEffect(reportId) {
        val listener = FirebaseFirestore.getInstance().collection("support_reports").document(reportId)
            .addSnapshotListener { snapshot, error ->
                if (error == null && snapshot != null && snapshot.exists()) {
                    val remote = SupportConversationPolicy.decode(snapshot.get("conversation"))
                        .map { entry -> entry.copy(senderName = SupportIdentity.displayName(entry.senderName, entry.senderRole)) }
                    if (remote.isNotEmpty()) {
                        conversation = remote
                        SupportReplyManager.saveConversation(context, reportId, remote)
                    }
                }
            }
        onDispose { listener.remove() }
    }

    Dialog(
        onDismissRequest = { if (!isSending) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(HextechDarkBg.copy(alpha = 0.94f))
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier.fillMaxWidth().heightIn(max = 720.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = HextechDarkBg),
                border = BorderStroke(1.5.dp, HextechCyan)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Forum, contentDescription = null, tint = HextechCyan, modifier = Modifier.size(26.dp))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(tr("Conversación de Soporte"), color = HextechGold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text(tr("Usuario: $cleanUserName"), color = HextechCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        androidx.compose.material3.IconButton(
                            onClick = onDismiss,
                            enabled = !isSending,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = tr("Cerrar"), tint = TextMuted)
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(tr(reportTitle.ifBlank { "Ticket de soporte" }), color = HextechCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(tr(reportDescription), color = TextSecondary, fontSize = 11.5.sp, lineHeight = 15.sp)
                    Spacer(Modifier.height(12.dp))

                    Text(tr("Historial de conversación (${conversation.size})"), color = HextechGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    if (conversation.isEmpty()) {
                        Text(tr("Aún no hay mensajes en esta conversación."), color = TextMuted, fontSize = 11.sp)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            conversation.forEach { message ->
                                val isUser = message.senderRole.equals("USER", ignoreCase = true)
                                val displayName = if (isUser) cleanUserName else SupportIdentity.displayName(message.senderName, message.senderRole)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isUser) HextechSurfaceVariant else HextechSurface)
                                        .border(1.dp, if (isUser) HextechGold.copy(alpha = 0.45f) else HextechCyan.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                        .padding(8.dp)
                                ) {
                                    Column {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                                Icon(Icons.Default.Person, contentDescription = null, tint = if (isUser) HextechGold else HextechCyan, modifier = Modifier.size(13.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(displayName, color = if (isUser) HextechGold else HextechCyan, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            Text(dateFormat.format(Date(message.timestampMillis)), color = TextMuted, fontSize = 8.5.sp)
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(tr(message.text), color = TextPrimary, fontSize = 11.5.sp, lineHeight = 15.sp)
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text(tr("Escribir respuesta"), color = HextechCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = replyText,
                        onValueChange = { replyText = SupportReplyManager.sanitizePlainText(it, 500) },
                        placeholder = { Text(tr("Escribe aquí la respuesta para el usuario…"), color = TextMuted, fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = HextechCyan,
                            unfocusedBorderColor = HextechCardBorder,
                            focusedContainerColor = HextechSurface,
                            unfocusedContainerColor = HextechSurface
                        ),
                        shape = RoundedCornerShape(10.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(tr("Responder como: $responderName"), color = TextMuted, fontSize = 10.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDismiss, enabled = !isSending, modifier = Modifier.weight(1f)) {
                            Text(tr("Cancelar"), color = TextSecondary)
                        }
                        Button(
                            onClick = {
                                if (replyText.trim().isBlank()) {
                                    Toast.makeText(context, com.example.util.appTr("El mensaje no puede estar vacío"), Toast.LENGTH_SHORT).show()
                                } else {
                                    showSendConfirmation = true
                                }
                            },
                            enabled = !isSending,
                            modifier = Modifier.weight(1.2f).testTag("support_reply_send"),
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = HextechCyan, contentColor = HextechCyanContent)
                        ) {
                            if (isSending) CircularProgressIndicator(modifier = Modifier.size(16.dp), color = HextechCyanContent, strokeWidth = 2.dp)
                            else Icon(Icons.Default.Send, contentDescription = null, tint = HextechCyanContent, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(tr("Enviar"), color = HextechCyanContent, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (showSendConfirmation) {
        AlertDialog(
            onDismissRequest = { if (!isSending) showSendConfirmation = false },
            title = { Text(tr("Confirmar envío"), color = HextechGold, fontWeight = FontWeight.Bold) },
            text = { Text(tr("¿Quieres enviar esta respuesta al usuario?"), color = TextSecondary) },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        showSendConfirmation = false
                        val cleanText = replyText.trim()
                        isSending = true
                        scope.launch {
                            val sent = SupportReplyManager.sendSupportReply(
                                context = context,
                                reportId = reportId,
                                replyText = cleanText,
                                author = responderName,
                                authorEmail = null,
                                userEmail = userEmail,
                                userId = userId,
                                reportTitle = reportTitle,
                                reportDescription = reportDescription,
                                tag = tag,
                                isFirestoreDoc = isFirestoreDoc,
                                markAsRead = true
                            )
                            isSending = false
                            if (sent) {
                                conversation = SupportReplyManager.getConversation(context, reportId)
                                replyText = ""
                                onReplySent(cleanText, true)
                                Toast.makeText(context, com.example.util.appTr("Respuesta enviada"), Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, com.example.util.appTr("No se pudo enviar la respuesta"), Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    enabled = !isSending
                ) { Text(tr("Confirmar"), color = HextechCyan) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showSendConfirmation = false }, enabled = !isSending) {
                    Text(tr("Cancelar"), color = TextMuted)
                }
            },
            containerColor = HextechSurface
        )
    }
}
