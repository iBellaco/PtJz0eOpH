package com.example.ui.components

import com.example.ui.components.CoachFilterChip as FilterChip

import com.example.ui.components.CoachButton as Button
import com.example.ui.components.CoachTextButton as TextButton
import com.example.ui.components.CoachIconButton as IconButton

import com.example.util.tr
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.example.ui.components.coachClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.AppNotice
import com.example.data.AppNoticeManager
import com.example.data.staleSponsorSubmissionIds
import com.example.ui.theme.*
import com.example.util.NoticeMediaStorageManager
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.UUID

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SponsorCpmPanelDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val authUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
    val userEmail = authUser?.email ?: "patrocinador@coach.app"
    val coroutineScope = rememberCoroutineScope()
    LaunchedEffect(authUser?.uid) {
        // The administrator claim may have been granted while this panel was
        // open. Refresh only when the panel is entered so the sponsor form is
        // not disabled by a stale token and no continuous monitoring is added.
        if (authUser != null) com.example.util.AuthManager.refreshClaims()
    }
    var remoteOwnAds by remember(authUser?.uid) { mutableStateOf<List<AppNotice>?>(null) }
    var remoteStatuses by remember(authUser?.uid) { mutableStateOf(emptyMap<String, String>()) }
    var adsUnavailable by remember(authUser?.uid) { mutableStateOf(false) }
    var adsCached by remember(authUser?.uid) { mutableStateOf(false) }
    val outbox = remember(authUser?.uid) { com.example.data.SponsorSubmissionStore(context, authUser?.uid.orEmpty()) }
    var unconfirmed by remember(authUser?.uid) { mutableStateOf(outbox.read()) }
    var outboxReconciled by remember(authUser?.uid) { mutableStateOf(false) }
    var sendingIds by remember(authUser?.uid) { mutableStateOf(emptySet<String>()) }
    var submissionMessage by remember(authUser?.uid) { mutableStateOf<String?>(null) }
    val canSubmit = sessionPanelAccess(com.example.model.RolePanel.SPONSOR)
    val isAdministrator = sessionPanelAccess(com.example.model.RolePanel.ADMINISTRATION)
    fun submit(submission: com.example.data.SponsorSubmission): Boolean {
        if (submission.notice.id in sendingIds) return false
        if (!outbox.save(submission)) {
            submissionMessage = context.getString(com.example.R.string.operation_storage_failed)
            return false
        }
        unconfirmed = outbox.read()
        sendingIds = sendingIds + submission.notice.id
        coroutineScope.launch {
            try {
                AppNoticeManager.submitPendingSponsorNotice(context, submission.notice, submission.expectedCost)
                outbox.complete(submission.notice.id)
                unconfirmed = outbox.read()
                submissionMessage = context.getString(com.example.R.string.sponsor_review_confirmed)
            } catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (_: com.example.data.EconomyPendingException) {
                submissionMessage = context.getString(com.example.R.string.sponsor_submission_pending)
            }
            catch (error: Exception) {
                submissionMessage = error.message ?: com.example.util.appTr("No se pudo completar la operación. Vuelve a intentarlo.")
            } finally { sendingIds = sendingIds - submission.notice.id }
        }
        return true
    }
    DisposableEffect(authUser?.uid) {
        val uid = authUser?.uid
        val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        val ads = uid?.let { db.collection("pending_sponsor_ads").whereEqualTo("userId", it)
            .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { snapshot, error ->
                adsUnavailable = error != null
                adsCached = snapshot?.metadata?.isFromCache == true
                if (error == null) {
                    val rows = snapshot?.documents.orEmpty()
                    remoteOwnAds = rows.map { com.example.data.SponsorReviewPolicy.notice(it.id, it.data.orEmpty()) }
                    remoteStatuses = rows.associate { it.id to it.getString("status").orEmpty() }
                }
            }
        }
        onDispose { ads?.remove() }
    }
    LaunchedEffect(remoteOwnAds, adsCached) {
        if (!adsCached) {
            remoteOwnAds.orEmpty().forEach { outbox.complete(it.id) }
            val local = outbox.read()
            val serverIds = AppNoticeManager.authoritativePendingSponsorIds(
                context, local.map { it.notice.id }.toSet()
            )
            if (serverIds != null) {
                staleSponsorSubmissionIds(local, serverIds, System.currentTimeMillis())
                    .forEach { outbox.complete(it) }
                outboxReconciled = true
                unconfirmed = outbox.read()
            }
        }
    }

    val allNotices by AppNoticeManager.notices.collectAsState()
    val currentBlueEssence by com.example.util.SubscriptionManager.blueEssence.collectAsState()
    var showBuyEssenceDialog by remember { mutableStateOf(false) }

    if (showBuyEssenceDialog) {
        BuyEssenceDialog(isAdmin = false, onDismiss = { showBuyEssenceDialog = false })
    }

    // Lista local de anuncios pendientes (guardados en SharedPreferences para evitar que desaparezcan)
    // Use the same durable outbox used by AppNoticeManager so approval and
    // deletion cannot leave a stale local request in a second preference file.
    val prefs = context.getSharedPreferences("sponsor_ads_prefs", Context.MODE_PRIVATE)
    val legacyPrefs = context.getSharedPreferences("sponsor_pending_ads", Context.MODE_PRIVATE)
    var localPendingAds by remember {
        mutableStateOf<List<AppNotice>>(
            try {
                val json = prefs.getString("pending_ads", null)
                    ?: legacyPrefs.getString("pending_ads", "[]") ?: "[]"
                val jsonArray = org.json.JSONArray(json)
                val list = mutableListOf<AppNotice>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    list.add(
                        AppNotice(
                            id = obj.optString("id", ""),
                            title = obj.optString("title", ""),
                            content = obj.optString("content", ""),
                            videoUrl = obj.optString("videoUrl", ""),
                            videoUrlEs = obj.optString("videoUrlEs", ""),
                            videoUrlPt = obj.optString("videoUrlPt", ""),
                            expandedImageUrl = obj.optString("expandedImageUrl", ""),
                            expandedImageUrlEs = obj.optString("expandedImageUrlEs", ""),
                            expandedImageUrlPt = obj.optString("expandedImageUrlPt", ""),
                            externalUrl = obj.optString("externalUrl", ""),
                            tag = obj.optString("tag", "Publicidad"),
                            budget = obj.optDouble("budget", 0.0),
                            budgetUnit = obj.optString("budgetUnit", "day"),
                            durationValue = obj.optInt("durationValue", 1),
                            durationUnit = obj.optString("durationUnit", "day"),
                            approvedAtMillis = obj.optLong("approvedAtMillis", 0L),
                            expiresAtMillis = obj.optLong("expiresAtMillis", 0L),
                            isApproved = obj.optBoolean("isApproved", false),
                            isEnabled = obj.optBoolean("isEnabled", false),
                            sponsorEmail = obj.optString("sponsorEmail", ""),
                            chargedEssence = obj.optLong("chargedEssence", 0L),
                            languageScope = com.example.data.SponsorReviewPolicy.normalizeLanguageScope(obj.optString("languageScope", "ALL"))
                        )
                    )
                }
                list
            } catch (e: Exception) { emptyList() }
        )
    }

    val now = System.currentTimeMillis()
    val sevenDaysMillis = 7 * 24 * 60 * 60 * 1000L

    val myNotices = remember(allNotices, userEmail, localPendingAds, remoteOwnAds, now) {
        val remoteAds = remoteOwnAds ?: allNotices.filter { it.sponsorEmail.equals(userEmail, true) }
        val localFiltered = if (remoteOwnAds != null) emptyList() else localPendingAds.filter { it.sponsorEmail.equals(userEmail, true) }
        val remoteAdIds = remoteAds.map { it.id }.toSet()
        val combined = remoteAds + localFiltered.filter { it.id !in remoteAdIds }

        // Conservar visibles durante 7 días después de haber expirado con contador regresivo de eliminación
        combined.filter { notice ->
            if (notice.expiresAtMillis > 0L) {
                val isExpired = now >= notice.expiresAtMillis
                if (isExpired) {
                    val elapsedSinceExp = now - notice.expiresAtMillis
                    elapsedSinceExp <= sevenDaysMillis // Retener durante 7 días
                } else true
            } else true
        }
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var showConfirmReviewDialog by remember { mutableStateOf(false) }
    var titleInput by remember { mutableStateOf("") }
    var contentInput by remember { mutableStateOf("") }
    var horizontalMediaInput by remember { mutableStateOf("") } // Banner horizontal o video horizontal
    var horizontalMediaEsInput by remember { mutableStateOf("") }
    var horizontalMediaPtInput by remember { mutableStateOf("") }
    var verticalMediaInput by remember { mutableStateOf("") } // Media vertical para pantalla completa
    var verticalMediaEsInput by remember { mutableStateOf("") }
    var verticalMediaPtInput by remember { mutableStateOf("") }
    var externalUrlInput by remember { mutableStateOf("") }
    var titleColor by remember { mutableStateOf("#FFD700") }
    var durationValueInput by remember { mutableStateOf("") }
    var selectedDurationUnit by remember { mutableStateOf("day") } // "hour", "day", "week", "month" (sin opción de 1 año)
    var selectedLanguageScope by remember { mutableStateOf("") }
    var isUploadingMedia by remember { mutableStateOf(false) }

    var isHorizontalVideo by remember { mutableStateOf(false) }
    var isHorizontalEsVideo by remember { mutableStateOf(false) }
    var isHorizontalPtVideo by remember { mutableStateOf(false) }
    var isVerticalVideo by remember { mutableStateOf(false) }
    var isVerticalEsVideo by remember { mutableStateOf(false) }
    var isVerticalPtVideo by remember { mutableStateOf(false) }
    var noticeToDelete by remember { mutableStateOf<AppNotice?>(null) }

    var currentMinute by remember { mutableStateOf(System.currentTimeMillis() / 60000L) }
    LaunchedEffect(Unit) {
        while (true) {
            // Prices change on minute boundaries, not every ten seconds.
            kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L)
            currentMinute = System.currentTimeMillis() / 60000L
        }
    }

    val durationValueInt = remember(durationValueInput) {
        durationValueInput.toIntOrNull()?.coerceAtLeast(1) ?: 1
    }

    // El cálculo toma en cuenta ÚNICAMENTE los anuncios de publicidad actualmente vigentes y no expirados
    val activeAdsCount = remember(allNotices, currentMinute) {
        val nowCurrent = System.currentTimeMillis()
        val activePublicidadAds = allNotices.filter { notice ->
            val isPubTag = notice.tag.equals("Publicidad", ignoreCase = true) ||
                           notice.tag.equals("Ads", ignoreCase = true) ||
                           notice.tag.equals("PUBLICIDAD", ignoreCase = true)
            val isLive = notice.isApproved && notice.isEnabled && (notice.expiresAtMillis == 0L || notice.expiresAtMillis > nowCurrent)
            isPubTag && isLive
        }
        activePublicidadAds.size
    }
    val publicationsMultiplier = remember(activeAdsCount) {
        when (activeAdsCount) {
            0, 1 -> 1.0
            2 -> 1.7
            3 -> 2.3
            else -> 2.8 + 0.5 * (activeAdsCount - 3)
        }
    }

    val audienceForecast = remember(selectedLanguageScope) {
        com.example.data.SponsorAudiencePricing.forecast(selectedLanguageScope)
    }

    // El presupuesto se calcula de forma justa y accesible para una aplicación en crecimiento
    val autoBudget = remember(
        selectedDurationUnit,
        durationValueInt,
        isHorizontalVideo,
        isHorizontalEsVideo,
        isHorizontalPtVideo,
        isVerticalVideo,
        isVerticalEsVideo,
        isVerticalPtVideo,
        horizontalMediaInput,
        horizontalMediaEsInput,
        horizontalMediaPtInput,
        verticalMediaInput,
        verticalMediaEsInput,
        verticalMediaPtInput,
        externalUrlInput,
        activeAdsCount,
        selectedLanguageScope
    ) {
        val dailyRate = com.example.data.SponsorAudiencePricing.dailyRate(selectedLanguageScope)
        val unitPrice = when (selectedDurationUnit) {
            "hour" -> dailyRate / 24.0
            "day" -> dailyRate
            "week" -> dailyRate * 7.0
            "month" -> dailyRate * 30.0
            else -> dailyRate
        }
        var total = unitPrice * durationValueInt

        if (isHorizontalVideo || isHorizontalEsVideo || isHorizontalPtVideo || isVerticalVideo || isVerticalEsVideo || isVerticalPtVideo) {
            total += 1.00 * durationValueInt
        } else if (horizontalMediaInput.isNotBlank() || horizontalMediaEsInput.isNotBlank() || horizontalMediaPtInput.isNotBlank() || verticalMediaInput.isNotBlank() || verticalMediaEsInput.isNotBlank() || verticalMediaPtInput.isNotBlank()) {
            total += 0.50 * durationValueInt
        }

        if (externalUrlInput.isNotBlank()) {
            total += 0.50 * durationValueInt
        }

        // Más anuncios activos optimizan el costo en lugar de encarecerlo (eficiencia compartida de tráfico)
        val efficiencyDiscount = 1.0 / (1.0 + (activeAdsCount - 1).coerceIn(0, 10) * 0.1)
        total *= efficiencyDiscount
        String.format(Locale.US, "%.2f", total.coerceAtLeast(if (dailyRate > 0.0) 0.10 else 0.0))
    }

    // Launcher para seleccionar multimedia horizontal (imágenes PNG/JPG, videos solo MP4 máx 15s, validación estricta de tamaño recomendado)
    val horizontalPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val validation = NoticeMediaUtils.validateMediaForSlot(context, uri, isVerticalSlot = false)
        if (!validation.isValid) {
            Toast.makeText(context, com.example.util.appTr(validation.errorMessage ?: "El archivo no cumple con el tamaño o proporción recomendada"), Toast.LENGTH_LONG).show()
            return@rememberLauncherForActivityResult
        }

        val isVideo = validation.isVideo
        isUploadingMedia = true
        coroutineScope.launch {
            val result = if (isVideo) {
                NoticeMediaStorageManager.uploadOrSaveVideo(context, uri)
            } else {
                NoticeMediaStorageManager.convertImageToCloudDataUrl(context, uri)
            }
            horizontalMediaInput = result
            isHorizontalVideo = isVideo
            isUploadingMedia = false
            Toast.makeText(context, com.example.util.appTr("Multimedia horizontal válida cargada (${validation.width}x${validation.height})"), Toast.LENGTH_SHORT).show()
        }
    }

    val horizontalEsPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val validation = NoticeMediaUtils.validateMediaForSlot(context, uri, isVerticalSlot = false)
        if (!validation.isValid) {
            Toast.makeText(context, com.example.util.appTr(validation.errorMessage ?: "El archivo no cumple con el tamaño o proporción recomendada"), Toast.LENGTH_LONG).show()
            return@rememberLauncherForActivityResult
        }
        isUploadingMedia = true
        coroutineScope.launch {
            horizontalMediaEsInput = if (validation.isVideo) NoticeMediaStorageManager.uploadOrSaveVideo(context, uri)
            else NoticeMediaStorageManager.convertImageToCloudDataUrl(context, uri)
            isHorizontalEsVideo = validation.isVideo
            isUploadingMedia = false
            Toast.makeText(context, com.example.util.appTr("Banner de Español cargado ({0}x{1})").replace("{0}", validation.width.toString()).replace("{1}", validation.height.toString()), Toast.LENGTH_SHORT).show()
        }
    }

    val horizontalPtPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val validation = NoticeMediaUtils.validateMediaForSlot(context, uri, isVerticalSlot = false)
        if (!validation.isValid) {
            Toast.makeText(context, com.example.util.appTr(validation.errorMessage ?: "El archivo no cumple con el tamaño o proporción recomendada"), Toast.LENGTH_LONG).show()
            return@rememberLauncherForActivityResult
        }
        isUploadingMedia = true
        coroutineScope.launch {
            horizontalMediaPtInput = if (validation.isVideo) NoticeMediaStorageManager.uploadOrSaveVideo(context, uri)
            else NoticeMediaStorageManager.convertImageToCloudDataUrl(context, uri)
            isHorizontalPtVideo = validation.isVideo
            isUploadingMedia = false
            Toast.makeText(context, com.example.util.appTr("Banner de Português cargado ({0}x{1})").replace("{0}", validation.width.toString()).replace("{1}", validation.height.toString()), Toast.LENGTH_SHORT).show()
        }
    }

    // Launcher para seleccionar multimedia vertical (imágenes PNG/JPG, videos solo MP4 máx 15s, validación estricta de tamaño recomendado)
    val verticalPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val validation = NoticeMediaUtils.validateMediaForSlot(context, uri, isVerticalSlot = true)
        if (!validation.isValid) {
            Toast.makeText(context, com.example.util.appTr(validation.errorMessage ?: "El archivo no cumple con el tamaño o proporción recomendada"), Toast.LENGTH_LONG).show()
            return@rememberLauncherForActivityResult
        }

        val isVideo = validation.isVideo
        isUploadingMedia = true
        coroutineScope.launch {
            val result = if (isVideo) {
                NoticeMediaStorageManager.uploadOrSaveVideo(context, uri)
            } else {
                NoticeMediaStorageManager.convertImageToCloudDataUrl(context, uri)
            }
            verticalMediaInput = result
            isVerticalVideo = isVideo
            isUploadingMedia = false
            Toast.makeText(context, com.example.util.appTr("Multimedia vertical válida cargada (${validation.width}x${validation.height})"), Toast.LENGTH_SHORT).show()
        }
    }

    val verticalEsPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val validation = NoticeMediaUtils.validateMediaForSlot(context, uri, isVerticalSlot = true)
        if (!validation.isValid) {
            Toast.makeText(context, com.example.util.appTr(validation.errorMessage ?: "El archivo no cumple con el tamaño o proporción recomendada"), Toast.LENGTH_LONG).show()
            return@rememberLauncherForActivityResult
        }
        isUploadingMedia = true
        coroutineScope.launch {
            verticalMediaEsInput = if (validation.isVideo) NoticeMediaStorageManager.uploadOrSaveVideo(context, uri)
            else NoticeMediaStorageManager.convertImageToCloudDataUrl(context, uri)
            isVerticalEsVideo = validation.isVideo
            isUploadingMedia = false
            Toast.makeText(context, com.example.util.appTr("Multimedia vertical en Español cargada ({0}x{1})").replace("{0}", validation.width.toString()).replace("{1}", validation.height.toString()), Toast.LENGTH_SHORT).show()
        }
    }

    val verticalPtPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val validation = NoticeMediaUtils.validateMediaForSlot(context, uri, isVerticalSlot = true)
        if (!validation.isValid) {
            Toast.makeText(context, com.example.util.appTr(validation.errorMessage ?: "El archivo no cumple con el tamaño o proporción recomendada"), Toast.LENGTH_LONG).show()
            return@rememberLauncherForActivityResult
        }
        isUploadingMedia = true
        coroutineScope.launch {
            verticalMediaPtInput = if (validation.isVideo) NoticeMediaStorageManager.uploadOrSaveVideo(context, uri)
            else NoticeMediaStorageManager.convertImageToCloudDataUrl(context, uri)
            isVerticalPtVideo = validation.isVideo
            isUploadingMedia = false
            Toast.makeText(context, com.example.util.appTr("Multimedia vertical de Português cargada ({0}x{1})").replace("{0}", validation.width.toString()).replace("{1}", validation.height.toString()), Toast.LENGTH_SHORT).show()
        }
    }

    Dialog(
        onDismissRequest = {
            if (showBuyEssenceDialog) {
                showBuyEssenceDialog = false
            } else {
                onDismiss()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false
        )
    ) {
        BackHandler(enabled = true) {
            if (showBuyEssenceDialog) {
                showBuyEssenceDialog = false
            } else {
                onDismiss()
            }
        }
        Surface(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            shape = RoundedCornerShape(16.dp),
            color = HextechDarkBg,
            border = BorderStroke(1.dp, HextechGold.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
            PanelReadControl(com.example.data.NotificationPanel.SPONSOR)
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Campaign, contentDescription = null, tint = HextechGold, modifier = Modifier.size(28.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(tr("Panel CPM/RPM de Patrocinador"), color = HextechGold, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text(tr("Gestiona tus anuncios publicitarios y presupuestos"), color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = com.example.util.trNullable("Cerrar"), tint = Color.White)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Calendario de Disponibilidad (Lo primero que ven antes de publicar un anuncio)
                AdAvailabilityCalendarPanel(allNotices = allNotices)

                Spacer(modifier = Modifier.height(14.dp))

                // Action Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(com.example.util.tr("Tus Anuncios (${myNotices.size})"), color = HextechCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Button(
                        onClick = {
                            titleInput = ""
                            contentInput = ""
                            horizontalMediaInput = ""
                            verticalMediaInput = ""
                            externalUrlInput = ""
                            selectedDurationUnit = "day"
                            selectedLanguageScope = ""
                            durationValueInput = "1"
                            showCreateDialog = true
                        },
                        enabled = canSubmit,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("sponsor_new_ad"),
                        colors = ButtonDefaults.buttonColors(containerColor = HextechGold, contentColor = HextechGoldContent),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = HextechGoldContent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("Nuevo Anuncio"), color = HextechGoldContent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                EconomyPendingStatus(alwaysVisible = true)
                if (adsUnavailable || adsCached) Text(stringResource(com.example.R.string.sponsor_unavailable),
                    color = HextechGold, modifier = Modifier.testTag("sponsor_sync_error"))
                submissionMessage?.let { Text(it, color = HextechGold, modifier = Modifier.testTag("sponsor_submission_status")) }
                if (outboxReconciled && unconfirmed.isNotEmpty()) {
                    Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
                        unconfirmed.forEach { submission ->
                            Text(submission.notice.title + " · " + tr("Estado: por confirmar"), color = TextSecondary)
                            TextButton(onClick = { submit(submission) }, enabled = canSubmit && submission.notice.id !in sendingIds,
                                modifier = Modifier.heightIn(min = 48.dp).testTag("sponsor_check_${submission.notice.id}")) {
                                Text(if (submission.notice.id in sendingIds) tr("Consultando solicitud…")
                                    else stringResource(com.example.R.string.sponsor_check_submission))
                            }
                        }
                    }
                }

                // List of notices
                if (remoteOwnAds == null && !adsUnavailable) {
                    Text(stringResource(com.example.R.string.sponsor_loading), modifier = Modifier.testTag("sponsor_loading"))
                } else if (myNotices.isEmpty() && !adsUnavailable && !adsCached && unconfirmed.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.AdsClick, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(48.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(tr("No tienes anuncios publicados."), color = TextSecondary, fontSize = 14.sp)
                            Text(tr("Crea uno y espera la aprobación del administrador."), color = TextSecondary.copy(alpha = 0.7f), fontSize = 11.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(myNotices, key = { it.id }) { notice ->
                            SponsorNoticeCard(notice = notice, serverStatus = remoteStatuses[notice.id].orEmpty(), onDelete = {
                                noticeToDelete = notice
                            })
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        val quantityLabel = when (selectedDurationUnit) {
            "hour" -> "Cantidad de horas"
            "day" -> "Cantidad de días"
            "week" -> "Cantidad de semanas"
            "month" -> "Cantidad de meses"
            else -> "Cantidad"
        }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = HextechSurface,
            title = { Text(tr("Publicar Anuncio CPM/RPM"), color = HextechGold, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Calendario de Programación y Disponibilidad (Visible antes de publicar)
                    Text(tr("Calendario de Disponibilidad Actual:"), color = HextechCyan, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    AdAvailabilityCalendarPanel(allNotices = allNotices)

                    Spacer(modifier = Modifier.height(4.dp))

                    // Título Obligatorio
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text(androidx.compose.ui.res.stringResource(com.example.R.string.optional_media_title)) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = HextechGold,
                            unfocusedBorderColor = HextechSurfaceVariant,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )

                    // Opción de Color del Título
                    Text(tr("Color del Título:"), color = HextechCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val colorsList = listOf(
                            "Dorado" to "#FFD700",
                            "Cian" to "#00F2FE",
                            "Blanco" to "#FFFFFF",
                            "Verde" to "#00FF66",
                            "Naranja" to "#FF9900",
                            "Rojo" to "#FF3333",
                            "Morado" to "#CC66FF"
                        )
                        colorsList.forEach { (name, hex) ->
                            val isSelected = titleColor.equals(hex, true)
                            val parsedColor = try { Color(android.graphics.Color.parseColor(hex)) } catch (_: Exception) { HextechGold }
                            Button(
                                onClick = { titleColor = hex },
                                shape = RoundedCornerShape(6.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isSelected) parsedColor else HextechSurfaceVariant,
                                    contentColor = if (isSelected) AppThemeManager.readableOn(parsedColor) else TextPrimary
                                ),
                                border = BorderStroke(1.dp, parsedColor)
                            ) {
                                Text(com.example.util.tr(name), color = if (isSelected) AppThemeManager.readableOn(parsedColor) else parsedColor, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // Multimedia Horizontal (uno general o uno por idioma cuando se selecciona Español + Português)
                    Text(tr("1. Multimedia Horizontal (Banner de Inicio):"), color = HextechCyan, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    Text(tr("• Medidas recomendadas: 1920 x 1080 px (Relación 16:9)\n• Formatos: PNG, JPG/JPEG (máx 5 MB) o Video MP4 (máx 15s y 10 MB)"), color = TextSecondary, fontSize = 10.sp)

                    if (selectedLanguageScope == com.example.data.SponsorReviewPolicy.LANGUAGE_BOTH) {
                        Text(tr("Esta campaña requiere un banner horizontal para cada idioma."), color = HextechGold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Button(
                            onClick = { horizontalEsPicker.launch(arrayOf("image/jpeg", "image/jpg", "image/png", "video/mp4")) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = HextechSurfaceVariant), shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, HextechGold)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = HextechGold)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(tr(if (horizontalMediaEsInput.isBlank()) "Seleccionar banner en Español" else "Cambiar banner en Español"), color = Color.White, fontSize = 12.sp)
                        }
                        Text(if (horizontalMediaEsInput.isBlank()) tr("Falta banner en Español") else tr("Banner en Español listo"), color = if (horizontalMediaEsInput.isBlank()) DangerRed else Color(0xFF10B981), fontSize = 10.sp)
                        Button(
                            onClick = { horizontalPtPicker.launch(arrayOf("image/jpeg", "image/jpg", "image/png", "video/mp4")) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = HextechSurfaceVariant), shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, HextechCyan)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = HextechCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(tr(if (horizontalMediaPtInput.isBlank()) "Seleccionar banner en Português" else "Cambiar banner en Português"), color = Color.White, fontSize = 12.sp)
                        }
                        Text(if (horizontalMediaPtInput.isBlank()) tr("Falta banner en Português") else tr("Banner en Português listo"), color = if (horizontalMediaPtInput.isBlank()) DangerRed else Color(0xFF10B981), fontSize = 10.sp)
                    } else if (selectedLanguageScope == com.example.data.SponsorReviewPolicy.LANGUAGE_ES) {
                        Button(
                            onClick = { horizontalEsPicker.launch(arrayOf("image/jpeg", "image/jpg", "image/png", "video/mp4")) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = HextechSurfaceVariant), shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, HextechGold)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = HextechGold)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(tr(if (horizontalMediaEsInput.isBlank()) "Seleccionar banner en Español" else "Cambiar banner en Español"), color = Color.White, fontSize = 12.sp)
                        }
                        Text(if (horizontalMediaEsInput.isBlank()) tr("Banner en Español opcional") else tr("Banner en Español listo"), color = if (horizontalMediaEsInput.isBlank()) TextSecondary else Color(0xFF10B981), fontSize = 10.sp)
                    } else if (selectedLanguageScope == com.example.data.SponsorReviewPolicy.LANGUAGE_PT) {
                        Button(
                            onClick = { horizontalPtPicker.launch(arrayOf("image/jpeg", "image/jpg", "image/png", "video/mp4")) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = HextechSurfaceVariant), shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, HextechCyan)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = HextechCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(tr(if (horizontalMediaPtInput.isBlank()) "Seleccionar banner en Português" else "Cambiar banner en Português"), color = Color.White, fontSize = 12.sp)
                        }
                        Text(if (horizontalMediaPtInput.isBlank()) tr("Banner en Português opcional") else tr("Banner en Português listo"), color = if (horizontalMediaPtInput.isBlank()) TextSecondary else Color(0xFF10B981), fontSize = 10.sp)
                    } else {
                        Button(
                            onClick = { horizontalPicker.launch(arrayOf("image/jpeg", "image/jpg", "image/png", "video/mp4")) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = HextechSurfaceVariant), shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, HextechGold)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = HextechGold)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(com.example.util.tr(if (horizontalMediaInput.isBlank()) "Seleccionar desde Galería (Horizontal)" else "Cambiar Multimedia Horizontal"), color = Color.White, fontSize = 12.sp)
                        }
                    }

                    // Preview Horizontal: muestra el medio correspondiente al idioma elegido.
                    val horizontalPreviewUrl = when (selectedLanguageScope) {
                        com.example.data.SponsorReviewPolicy.LANGUAGE_ES -> horizontalMediaEsInput
                        com.example.data.SponsorReviewPolicy.LANGUAGE_PT -> horizontalMediaPtInput
                        com.example.data.SponsorReviewPolicy.LANGUAGE_BOTH -> horizontalMediaEsInput.ifBlank { horizontalMediaPtInput }
                        else -> horizontalMediaInput
                    }
                    if (horizontalPreviewUrl.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(8.dp))
                        ) {
                            Surface(
                                modifier = Modifier.fillMaxSize(),
                                color = HextechDarkBg,
                                border = BorderStroke(1.dp, HextechGold.copy(alpha = 0.8f))
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    NoticeMediaViewer(
                                        mediaUrl = horizontalPreviewUrl,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    when (selectedLanguageScope) {
                                        com.example.data.SponsorReviewPolicy.LANGUAGE_BOTH -> if (horizontalMediaEsInput.isNotBlank()) {
                                            horizontalMediaEsInput = ""
                                            isHorizontalEsVideo = false
                                        } else {
                                            horizontalMediaPtInput = ""
                                            isHorizontalPtVideo = false
                                        }
                                        com.example.data.SponsorReviewPolicy.LANGUAGE_ES -> {
                                            horizontalMediaEsInput = ""
                                            isHorizontalEsVideo = false
                                        }
                                        com.example.data.SponsorReviewPolicy.LANGUAGE_PT -> {
                                            horizontalMediaPtInput = ""
                                            isHorizontalPtVideo = false
                                        }
                                        else -> {
                                            horizontalMediaInput = ""
                                            isHorizontalVideo = false
                                        }
                                    }
                                    Toast.makeText(context, com.example.util.appTr("Multimedia horizontal eliminada"), Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(32.dp)
                                    .background(HextechDarkBg.copy(alpha = 0.85f), RoundedCornerShape(50))
                                    .border(1.dp, DangerRed, RoundedCornerShape(50))
                            ) {
                                Icon(Icons.Default.Close, contentDescription = com.example.util.trNullable("Borrar multimedia"), tint = DangerRed, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Multimedia Vertical (Imagen/Video vertical para modal pantalla completa)
                    Text(tr("2. Multimedia Vertical (Vista Ampliada):"), color = HextechCyan, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    Text(tr("• Medidas recomendadas: 1080 x 1920 px (Relación 9:16)\n• Formatos: PNG, JPG/JPEG (máx 5 MB) o Video MP4 (máx 15s y 10 MB)"), color = TextSecondary, fontSize = 10.sp)

                    val verticalSlotIsBoth = selectedLanguageScope == com.example.data.SponsorReviewPolicy.LANGUAGE_BOTH
                    if (verticalSlotIsBoth) {
                        Text(tr("Esta campaña requiere un medio vertical para cada idioma."), color = HextechGold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    if (verticalSlotIsBoth || selectedLanguageScope == com.example.data.SponsorReviewPolicy.LANGUAGE_ES || selectedLanguageScope == com.example.data.SponsorReviewPolicy.LANGUAGE_PT) {
                        val verticalEs = selectedLanguageScope == com.example.data.SponsorReviewPolicy.LANGUAGE_BOTH || selectedLanguageScope == com.example.data.SponsorReviewPolicy.LANGUAGE_ES
                        val picker = if (verticalEs) verticalEsPicker else verticalPtPicker
                        val value = if (verticalEs) verticalMediaEsInput else verticalMediaPtInput
                        val pickerLabel = when {
                            value.isBlank() && verticalEs -> tr("Seleccionar vertical en Español")
                            value.isBlank() -> tr("Seleccionar vertical en Português")
                            verticalEs -> tr("Cambiar vertical en Español")
                            else -> tr("Cambiar vertical en Português")
                        }
                        val statusLabel = when {
                            value.isBlank() && verticalEs -> tr("Medio vertical en Español opcional")
                            value.isBlank() -> tr("Medio vertical en Português opcional")
                            verticalEs -> tr("Medio vertical en Español listo")
                            else -> tr("Medio vertical en Português listo")
                        }
                        Button(
                            onClick = { picker.launch(arrayOf("image/jpeg", "image/jpg", "image/png", "video/mp4")) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = HextechSurfaceVariant),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (verticalEs) HextechGold else HextechCyan)
                        ) {
                            Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = if (verticalEs) HextechGold else HextechCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(pickerLabel, color = Color.White, fontSize = 12.sp)
                        }
                        Text(
                            statusLabel,
                            color = if (value.isBlank()) TextSecondary else Color(0xFF10B981), fontSize = 10.sp
                        )
                        if (verticalSlotIsBoth) {
                            Button(
                                onClick = { verticalPtPicker.launch(arrayOf("image/jpeg", "image/jpg", "image/png", "video/mp4")) },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = HextechSurfaceVariant),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, HextechCyan)
                            ) {
                                Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = HextechCyan)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(tr(if (verticalMediaPtInput.isBlank()) "Seleccionar vertical en Português" else "Cambiar vertical en Português"), color = Color.White, fontSize = 12.sp)
                            }
                            Text(if (verticalMediaPtInput.isBlank()) tr("Medio vertical en Português opcional") else tr("Medio vertical en Português listo"), color = if (verticalMediaPtInput.isBlank()) TextSecondary else Color(0xFF10B981), fontSize = 10.sp)
                        }
                    } else {
                        Button(
                            onClick = { verticalPicker.launch(arrayOf("image/jpeg", "image/jpg", "image/png", "video/mp4")) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = HextechSurfaceVariant),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, HextechCyan)
                        ) {
                            Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = HextechCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(com.example.util.tr(if (verticalMediaInput.isBlank()) "Seleccionar desde Galería (Vertical)" else "Cambiar Multimedia Vertical"), color = Color.White, fontSize = 12.sp)
                        }
                    }
                    // Preview Vertical del idioma seleccionado; conserva el legado general.
                    val verticalPreviewUrl = when (selectedLanguageScope) {
                        com.example.data.SponsorReviewPolicy.LANGUAGE_ES -> verticalMediaEsInput
                        com.example.data.SponsorReviewPolicy.LANGUAGE_PT -> verticalMediaPtInput
                        com.example.data.SponsorReviewPolicy.LANGUAGE_BOTH -> verticalMediaEsInput.ifBlank { verticalMediaPtInput }
                        else -> verticalMediaInput
                    }
                    if (verticalPreviewUrl.isNotBlank()) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.55f)
                                    .aspectRatio(9f / 16f)
                                    .clip(RoundedCornerShape(8.dp))
                            ) {
                                Surface(
                                    modifier = Modifier.fillMaxSize(),
                                    color = HextechDarkBg,
                                    border = BorderStroke(1.dp, HextechCyan.copy(alpha = 0.8f))
                                ) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        NoticeMediaViewer(
                                            mediaUrl = verticalPreviewUrl,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        when (selectedLanguageScope) {
                                            com.example.data.SponsorReviewPolicy.LANGUAGE_BOTH -> if (verticalMediaEsInput.isNotBlank()) {
                                                verticalMediaEsInput = ""
                                                isVerticalEsVideo = false
                                            } else {
                                                verticalMediaPtInput = ""
                                                isVerticalPtVideo = false
                                            }
                                            com.example.data.SponsorReviewPolicy.LANGUAGE_ES -> {
                                                verticalMediaEsInput = ""
                                                isVerticalEsVideo = false
                                            }
                                            com.example.data.SponsorReviewPolicy.LANGUAGE_PT -> {
                                                verticalMediaPtInput = ""
                                                isVerticalPtVideo = false
                                            }
                                            else -> {
                                                verticalMediaInput = ""
                                                isVerticalVideo = false
                                            }
                                        }
                                        Toast.makeText(context, com.example.util.appTr("Multimedia vertical eliminada"), Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(32.dp)
                                        .background(HextechDarkBg.copy(alpha = 0.85f), RoundedCornerShape(50))
                                        .border(1.dp, DangerRed, RoundedCornerShape(50))
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = com.example.util.trNullable("Borrar multimedia"), tint = DangerRed, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    // Enlace Web Externo (OPCIONAL)
                    OutlinedTextField(
                        value = externalUrlInput,
                        onValueChange = { externalUrlInput = it },
                        label = { Text(tr("Enlace Web Externo (Opcional)")) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = HextechGold,
                            unfocusedBorderColor = HextechSurfaceVariant,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(tr("Idioma de segmentación"), color = HextechCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    val languageScopeDescription = when (selectedLanguageScope) {
                        com.example.data.SponsorReviewPolicy.LANGUAGE_ES -> tr("Solo usuarios con idioma Español verán este anuncio. El precio usa la audiencia y los clics esperados en Español.")
                        com.example.data.SponsorReviewPolicy.LANGUAGE_PT -> tr("Solo usuarios con idioma Português verán este anuncio. El precio usa la audiencia y los clics esperados en Português.")
                        com.example.data.SponsorReviewPolicy.LANGUAGE_BOTH -> tr("Usuarios con Español o Português verán este anuncio. El precio combina ambas audiencias y sus vistas y clics esperados.")
                        else -> tr("Selecciona Español, Português o Español + Português para definir quién verá el anuncio.")
                    }
                    Text(
                        languageScopeDescription,
                        color = TextSecondary, fontSize = 10.sp
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            com.example.data.SponsorReviewPolicy.LANGUAGE_ES to "Español",
                            com.example.data.SponsorReviewPolicy.LANGUAGE_PT to "Português",
                            com.example.data.SponsorReviewPolicy.LANGUAGE_BOTH to "Español + Português"
                        ).forEach { (scopeId, scopeLabel) ->
                            FilterChip(
                                selected = selectedLanguageScope == scopeId,
                                onClick = { selectedLanguageScope = scopeId },
                                label = { Text(tr(scopeLabel), fontSize = 9.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = HextechGold,
                                    selectedLabelColor = HextechGoldContent
                                )
                            )
                        }
                    }

                    // Presupuesto Total (Automático - No Modificable)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = CardDefaults.cardColors(containerColor = HextechDarkBg),
                        border = BorderStroke(1.dp, HextechGold.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(tr("Presupuesto Total (Automático)"), color = TextSecondary, fontSize = 11.sp)
                                Text(tr("Calculado automáticamente (No modificable)"), color = HextechCyan, fontSize = 9.5.sp)
                            }
                            Text(
                                text = com.example.util.tr("$$autoBudget USD"),
                                color = HextechGold,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                        }
                    }

                    // Desglose de presupuesto
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(HextechDarkBg)
                            .padding(12.dp)
                    ) {
                        Text(tr("Desglose del cálculo real y accesible:"), color = HextechGold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(tr("• Tarifa según audiencia (%s): USD %s").format(selectedDurationUnit, autoBudget), color = TextSecondary, fontSize = 10.sp)
                        Text(tr("• Audiencia estimada para la selección: ~%,d vistas y ~%,d clics").format(audienceForecast.expectedViews, audienceForecast.expectedClicks), color = TextSecondary, fontSize = 10.sp)

                        if (isHorizontalVideo || isHorizontalEsVideo || isHorizontalPtVideo || isVerticalVideo || isVerticalEsVideo || isVerticalPtVideo) {
                            Text(tr("• Costo de procesamiento multimedia: +$%s USD").format(String.format(Locale.US, "%.2f", 1.00 * durationValueInt)), color = TextSecondary, fontSize = 10.sp)
                        } else if (horizontalMediaInput.isNotBlank() || horizontalMediaEsInput.isNotBlank() || horizontalMediaPtInput.isNotBlank() || verticalMediaInput.isNotBlank() || verticalMediaEsInput.isNotBlank() || verticalMediaPtInput.isNotBlank()) {
                            Text(tr("• Costo de procesamiento de imagen: +$%s USD").format(String.format(Locale.US, "%.2f", 0.50 * durationValueInt)), color = TextSecondary, fontSize = 10.sp)
                        }

                        if (externalUrlInput.isNotBlank()) {
                            Text(tr("• Redirección externa: +$%s USD").format(String.format(Locale.US, "%.2f", 0.50 * durationValueInt)), color = TextSecondary, fontSize = 10.sp)
                        }

                        Text(tr("• Eficiencia por anuncios activos (%d): tasa optimizada y competitiva").format(activeAdsCount), color = TextSecondary, fontSize = 10.sp)

                        val estimatedVisits = (audienceForecast.expectedViews * durationValueInt).coerceAtLeast(0)
                        val estimatedClicks = (audienceForecast.expectedClicks * durationValueInt).coerceAtLeast(0)

                        androidx.compose.material3.Divider(modifier = Modifier.padding(vertical = 6.dp), color = Color(0xFF334155))
                        Text(tr("Rendimiento Estimado Realista:"), color = HextechCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(com.example.util.tr("• Visitas esperadas: ~%,d".format(Locale.getDefault(), estimatedVisits)), color = TextSecondary, fontSize = 10.sp)
                        Text(com.example.util.tr("• Clics únicos esperados: ~%,d".format(Locale.getDefault(), estimatedClicks)), color = TextSecondary, fontSize = 10.sp)
                    }

                    Text(tr("Duración de la Publicación:"), color = HextechCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)

                    // Cantidad Dinámica según Unidad
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = durationValueInput,
                            onValueChange = { newVal ->
                                if (newVal.all { char -> char.isDigit() }) {
                                    val parsed = newVal.toIntOrNull() ?: 0
                                    val maxVal = when (selectedDurationUnit) {
                                        "hour" -> 12
                                        "day" -> 3
                                        "week" -> 2
                                        "month" -> 6
                                        else -> 1
                                    }
                                    if (parsed <= maxVal) {
                                        durationValueInput = newVal
                                    } else {
                                        durationValueInput = maxVal.toString()
                                        Toast.makeText(context, com.example.util.appTr("Máximo permitido: $maxVal"), Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            label = { Text(com.example.util.tr(quantityLabel)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = HextechGold,
                                unfocusedBorderColor = HextechSurfaceVariant,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            )
                        )
                    }

                    // Selector de Unidades (Sin opción de 1 año)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "hour" to "Horas",
                            "day" to "Días",
                            "week" to "Semanas",
                            "month" to "Meses"
                        ).forEach { (unitId, unitLabel) ->
                            val isSelected = selectedDurationUnit == unitId
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedDurationUnit = unitId
                                    val maxVal = when (unitId) {
                                        "hour" -> 12
                                        "day" -> 3
                                        "week" -> 2
                                        "month" -> 6
                                        else -> 1
                                    }
                                    val current = durationValueInput.toIntOrNull() ?: 1
                                    if (current > maxVal) {
                                        durationValueInput = maxVal.toString()
                                    }
                                },
                                label = { Text(com.example.util.tr(unitLabel), fontSize = 10.sp) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = HextechGold, selectedLabelColor = HextechGoldContent)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    val parsedBudgetVal = autoBudget.replace(',', '.').toDoubleOrNull() ?: 10.0
                    val requiredEssences = (parsedBudgetVal * 10).toLong()
                    // The server remains authoritative for the balance. Do not
                    // block an administrator with a stale balance snapshot while
                    // the profile is synchronizing; a real insufficient balance
                    // is still rejected atomically by the economy service.
                    val hasEnoughEssence = isAdministrator || currentBlueEssence >= requiredEssences

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = HextechSurface,
                        border = BorderStroke(1.dp, if (hasEnoughEssence) HextechGold.copy(alpha = 0.5f) else Color(0xFFEF4444))
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(tr("Costo en Esencias Azules ($1 = 10 EA):"), color = TextSecondary, fontSize = 11.sp)
                                Text(com.example.util.tr("$requiredEssences EA"), color = HextechGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(tr("Tu Saldo Actual:"), color = TextSecondary, fontSize = 11.sp)
                                Text(com.example.util.tr("$currentBlueEssence EA"), color = if (hasEnoughEssence) Color(0xFF10B981) else Color(0xFFEF4444), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            if (!hasEnoughEssence) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Button(
                                    onClick = { showBuyEssenceDialog = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(vertical = 4.dp)
                                ) {
                                    Icon(Icons.Default.AddCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(tr("Recargar Esencias (Insuficientes)"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(tr("Nota: El anuncio requiere la aprobación de un administrador para ser visible en la plataforma. Si el anuncio publicado no es aceptado en 7 días, se hace la devolución de las esencias azules. Al vencer permanecerá 7 días en tu historial con contador antes de su eliminación."), color = TextSecondary, fontSize = 10.sp)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (selectedLanguageScope !in setOf(
                                com.example.data.SponsorReviewPolicy.LANGUAGE_ES,
                                com.example.data.SponsorReviewPolicy.LANGUAGE_PT,
                                com.example.data.SponsorReviewPolicy.LANGUAGE_BOTH
                            )) {
                            Toast.makeText(context, com.example.util.appTr("Selecciona Español, Português o Español + Português antes de publicar"), Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        val parsedBudget = autoBudget.replace(',', '.').toDoubleOrNull() ?: 10.0
                        val requiredEssences = (parsedBudget * 10).toLong()
                        val hasHorizontalMedia = when (selectedLanguageScope) {
                            com.example.data.SponsorReviewPolicy.LANGUAGE_BOTH -> horizontalMediaEsInput.isNotBlank() && horizontalMediaPtInput.isNotBlank()
                            com.example.data.SponsorReviewPolicy.LANGUAGE_ES -> horizontalMediaEsInput.isNotBlank()
                            com.example.data.SponsorReviewPolicy.LANGUAGE_PT -> horizontalMediaPtInput.isNotBlank()
                            else -> horizontalMediaInput.isNotBlank()
                        }
                        val hasVerticalMedia = when (selectedLanguageScope) {
                            com.example.data.SponsorReviewPolicy.LANGUAGE_BOTH -> verticalMediaEsInput.isNotBlank() && verticalMediaPtInput.isNotBlank()
                            com.example.data.SponsorReviewPolicy.LANGUAGE_ES -> verticalMediaEsInput.isNotBlank()
                            com.example.data.SponsorReviewPolicy.LANGUAGE_PT -> verticalMediaPtInput.isNotBlank()
                            else -> verticalMediaInput.isNotBlank()
                        }
                        if (selectedLanguageScope == com.example.data.SponsorReviewPolicy.LANGUAGE_BOTH &&
                            (verticalMediaEsInput.isNotBlank() xor verticalMediaPtInput.isNotBlank())) {
                            Toast.makeText(context, com.example.util.appTr("Selecciona un medio vertical para Español y otro para Português, o deja ambos vacíos"), Toast.LENGTH_LONG).show()
                            return@Button
                        }
                        if (selectedLanguageScope == com.example.data.SponsorReviewPolicy.LANGUAGE_BOTH && !hasHorizontalMedia) {
                            Toast.makeText(context, com.example.util.appTr("Selecciona un banner horizontal para Español y otro para Português"), Toast.LENGTH_LONG).show()
                            return@Button
                        }
                        if (titleInput.trim().isBlank() && !hasHorizontalMedia && !hasVerticalMedia) {
                            Toast.makeText(context, com.example.util.appTr("Agrega un banner o título y mensaje"), Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (!isAdministrator && currentBlueEssence < requiredEssences) {
                            Toast.makeText(context, com.example.util.appTr("No tienes suficientes esencias azules ($requiredEssences EA requeridas). Recarga para publicar."), Toast.LENGTH_LONG).show()
                            showBuyEssenceDialog = true
                            return@Button
                        }

                        // Corroborar solapamiento de fechas y horas con anuncios activos o en cola existentes
                        val propStart = System.currentTimeMillis()
                        val propEnd = AppNoticeManager.calculateExpirationMillis(propStart, durationValueInt, selectedDurationUnit)

                        val hasOverlap = !isAdministrator && (allNotices.any { notice ->
                            val isPubTag = notice.tag.equals("Publicidad", ignoreCase = true) || notice.tag.equals("Ads", ignoreCase = true) || notice.tag.equals("PUBLICIDAD", ignoreCase = true)
                            val isExpired = notice.expiresAtMillis > 0L && notice.expiresAtMillis <= propStart
                            if (isPubTag && !isExpired) {
                                val existingStart = if (notice.approvedAtMillis > 0L) notice.approvedAtMillis else propStart
                                val existingEnd = if (notice.expiresAtMillis > 0L) notice.expiresAtMillis else AppNoticeManager.calculateExpirationMillis(existingStart, notice.durationValue, notice.durationUnit)
                                kotlin.math.max(propStart, existingStart) < kotlin.math.min(propEnd, existingEnd)
                            } else false
                        } || localPendingAds.any { notice ->
                            val existingStart = if (notice.approvedAtMillis > 0L) notice.approvedAtMillis else propStart
                            val existingEnd = if (notice.expiresAtMillis > 0L) notice.expiresAtMillis else AppNoticeManager.calculateExpirationMillis(existingStart, notice.durationValue, notice.durationUnit)
                            kotlin.math.max(propStart, existingStart) < kotlin.math.min(propEnd, existingEnd)
                        })

                        if (hasOverlap) {
                            Toast.makeText(context, com.example.util.appTr("⚠️ El horario o fechas seleccionadas ya están ocupadas por otro anuncio. No se puede publicar ni descontar esencias azules."), Toast.LENGTH_LONG).show()
                            return@Button
                        }

                        showConfirmReviewDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = HextechGold, contentColor = HextechGoldContent),
                    enabled = !isUploadingMedia
                ) {
                    if (isUploadingMedia) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = HextechGoldContent, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(tr("Enviar a Revisión"), color = HextechGoldContent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text(com.example.util.tr("Cancelar"), color = TextSecondary)
                }
            }
        )
    }

    if (showConfirmReviewDialog) {
        val parsedBudget = autoBudget.replace(',', '.').toDoubleOrNull() ?: 10.0
        val requiredEssences = (parsedBudget * 10).toLong()

        AlertDialog(
            onDismissRequest = { showConfirmReviewDialog = false },
            containerColor = HextechSurface,
            title = { Text(tr("⚠️ Advertencia de Envío a Revisión"), color = Color(0xFFEF4444), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        com.example.util.tr("• Una vez enviado el anuncio a revisión, NO SE PUEDE MODIFICAR.\n" +
                        "• Si el anuncio no es aceptado en 7 días, se hace la devolución de las esencias azules.\n" +
                        "• Formatos admitidos: Imágenes en formato PNG o JPG/JPEG y Videos en formato MP4 (máximo 10 segundos).\n" +
                        "• Regla de Seguridad y Enlaces: Está estrictamente prohibido agregar enlaces maliciosos, contenido inapropiado o incumplir las normas comunitarias.\n" +
                        "• Penalización: Si se infringe cualquier regla, el anuncio será rechazado permanentemente y no será publicado."),
                        color = Color.White,
                        fontSize = 12.sp
                    )
                    Text(tr("¿Estás completamente seguro de enviar el anuncio?"), color = HextechGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmReviewDialog = false

                        val newPendingNotice = AppNotice(
                            id = UUID.randomUUID().toString(),
                            title = titleInput.trim(),
                            content = contentInput.trim(),
                            videoUrl = when (selectedLanguageScope) {
                                com.example.data.SponsorReviewPolicy.LANGUAGE_BOTH -> horizontalMediaEsInput.trim()
                                com.example.data.SponsorReviewPolicy.LANGUAGE_ES -> horizontalMediaEsInput.trim()
                                com.example.data.SponsorReviewPolicy.LANGUAGE_PT -> horizontalMediaPtInput.trim()
                                else -> horizontalMediaInput.trim()
                            },
                            videoUrlEs = horizontalMediaEsInput.trim(),
                            videoUrlPt = horizontalMediaPtInput.trim(),
                            expandedImageUrl = verticalMediaInput.trim(),
                            expandedImageUrlEs = verticalMediaEsInput.trim(),
                            expandedImageUrlPt = verticalMediaPtInput.trim(),
                            externalUrl = externalUrlInput.trim(),
                            tag = "PUBLICIDAD",
                            titleColor = titleColor,
                            budget = parsedBudget,
                            budgetUnit = selectedDurationUnit,
                            durationValue = durationValueInt,
                            durationUnit = selectedDurationUnit,
                            isApproved = false,
                            isEnabled = false,
                            sponsorEmail = userEmail,
                            languageScope = com.example.data.SponsorReviewPolicy.normalizeLanguageScope(selectedLanguageScope)
                        )

                        if (submit(com.example.data.SponsorSubmission(newPendingNotice, requiredEssences))) showCreateDialog = false

                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text(tr("Aceptar y Enviar"), color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmReviewDialog = false }) {
                    Text(com.example.util.tr("Cancelar"), color = TextSecondary)
                }
            }
        )
    }

    if (noticeToDelete != null) {
        val targetNotice = noticeToDelete!!
        AlertDialog(
            onDismissRequest = { noticeToDelete = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = DangerRed, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("Eliminar Anuncio"), color = HextechGold, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            },
            text = {
                Text(
                    com.example.util.tr("¿Estás seguro de que deseas eliminar permanentemente el anuncio \"${targetNotice.title}\"? Esta acción no se puede deshacer."),
                    color = Color.White,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val noticeId = targetNotice.id
                        noticeToDelete = null
                        coroutineScope.launch {
                            try {
                                AppNoticeManager.deleteSponsorNotice(context, noticeId)
                                val updatedLocal = localPendingAds.filter { it.id != noticeId }
                                localPendingAds = updatedLocal
                                val jsonArray = org.json.JSONArray()
                                updatedLocal.forEach { n ->
                                    val obj = org.json.JSONObject().put("id", n.id).put("title", n.title)
                                        .put("content", n.content).put("videoUrl", n.videoUrl)
                                        .put("videoUrlEs", n.videoUrlEs).put("videoUrlPt", n.videoUrlPt)
                                        .put("expandedImageUrl", n.expandedImageUrl).put("externalUrl", n.externalUrl)
                                        .put("expandedImageUrlEs", n.expandedImageUrlEs).put("expandedImageUrlPt", n.expandedImageUrlPt)
                                        .put("tag", n.tag).put("titleColor", n.titleColor).put("budget", n.budget)
                                        .put("budgetUnit", n.budgetUnit).put("durationValue", n.durationValue)
                                        .put("durationUnit", n.durationUnit).put("approvedAtMillis", n.approvedAtMillis)
                                        .put("expiresAtMillis", n.expiresAtMillis).put("isApproved", n.isApproved)
                                        .put("isEnabled", n.isEnabled).put("sponsorEmail", n.sponsorEmail)
                                        .put("languageScope", com.example.data.SponsorReviewPolicy.normalizeLanguageScope(n.languageScope))
                                        .put("chargedEssence", n.chargedEssence)
                                    jsonArray.put(obj)
                                }
                                prefs.edit().putString("pending_ads", jsonArray.toString()).apply()
                                Toast.makeText(context, com.example.util.appTr("Anuncio eliminado permanentemente"), Toast.LENGTH_SHORT).show()
                            } catch (error: Exception) {
                                Toast.makeText(context, error.message ?: context.getString(com.example.R.string.sponsor_delete_failed), Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text(com.example.util.tr("Eliminar"), color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { noticeToDelete = null }) {
                    Text(com.example.util.tr("Cancelar"), color = TextSecondary)
                }
            },
            containerColor = HextechSurfaceVariant
        )
    }
}

@Composable
fun SponsorNoticeCard(
    notice: AppNotice,
    serverStatus: String = "",
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    val isExpired = notice.expiresAtMillis > 0L && now >= notice.expiresAtMillis

    val statusText = when {
        serverStatus == "REJECTED" -> stringResource(com.example.R.string.sponsor_rejected)
        serverStatus == "REFUNDED" -> stringResource(com.example.R.string.sponsor_refunded)
        isExpired -> "Finalizado"
        notice.isApproved && notice.isEnabled -> "Aprobado y Activo"
        notice.isApproved -> stringResource(com.example.R.string.sponsor_paused)
        else -> "Pendiente de Aprobación"
    }
    val statusColor = when {
        serverStatus in setOf("REJECTED", "REFUNDED") -> Color(0xFFEF4444)
        isExpired -> Color(0xFFEF4444)
        notice.isApproved -> Color(0xFF10B981)
        else -> Color(0xFFF59E0B)
    }

    val metricsMap by com.example.data.AppNoticeAnalyticsManager.metricsMap.collectAsState()
    val baseCpmRate by com.example.data.AppNoticeAnalyticsManager.baseCpmRate.collectAsState()
    val metrics = metricsMap[notice.id] ?: com.example.data.NoticeMetrics(notice.id)
    val ctr = metrics.ctr
    val mediaMultiplier = if (notice.videoUrl.isNotBlank()) {
        if (notice.videoUrl.contains("video") || notice.videoUrl.endsWith(".mp4") || notice.videoUrl.contains("youtube")) 2.5 else 1.5
    } else 1.0
    val rpm = metrics.calculateRpm(baseCpmRate, mediaMultiplier)
    val effectiveBudget = notice.budget.takeIf { it > 0.0 }
        ?: notice.chargedEssence.takeIf { it > 0L }?.div(10.0)
        ?: 0.0

    val unitLabel = when (notice.durationUnit.lowercase(Locale.ROOT)) {
        "hour", "hours", "hora", "horas" -> "Horas"
        "day", "days", "dia", "dias", "día", "días" -> "Días"
        "week", "weeks", "semana", "semanas" -> "Semanas"
        "month", "months", "mes", "meses" -> "Meses"
        else -> notice.durationUnit
    }

    // Cálculo de eliminación automática en 7 días para anuncios finalizados
    val deletionNoticeStr = if (isExpired && notice.expiresAtMillis > 0L) {
        val remainingDeletionMillis = (notice.expiresAtMillis + 7 * 24 * 60 * 60 * 1000L) - now
        if (remainingDeletionMillis > 0) {
            val totalHours = remainingDeletionMillis / (1000 * 60 * 60)
            val days = totalHours / 24
            val hours = totalHours % 24
            val mins = (remainingDeletionMillis / (1000 * 60)) % 60
            if (days > 0) "Se eliminará del historial en ${days}d ${hours}h"
            else "Se eliminará del historial en ${hours}h ${mins}m"
        } else {
            "Programado para eliminación"
        }
    } else if (notice.expiresAtMillis > 0L) {
        val diff = notice.expiresAtMillis - now
        val hours = diff / (1000 * 60 * 60)
        val days = hours / 24
        if (days > 0) "Expira en: ${days}d ${hours % 24}h"
        else "Expira en: ${hours}h ${(diff / (1000 * 60)) % 60}m"
    } else null

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = HextechSurface),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(com.example.util.tr(notice.title), color = HextechGold, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = statusColor.copy(alpha = 0.2f)
                ) {
                    Text(
                        text = com.example.util.tr(statusText),
                        color = statusColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (notice.content.isNotBlank()) {
                Text(com.example.util.tr(notice.content), color = TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }

            // Statistics Row
            if (notice.isApproved) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .background(HextechDarkBg, RoundedCornerShape(6.dp))
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(com.example.util.tr("Vistas"), color = TextSecondary, fontSize = 10.sp)
                        Text(com.example.util.tr("${metrics.impressions}"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(com.example.util.tr("Clics"), color = TextSecondary, fontSize = 10.sp)
                        Text(com.example.util.tr("${metrics.clicks}"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(com.example.util.tr("CTR"), color = TextSecondary, fontSize = 10.sp)
                        Text(com.example.util.tr(String.format(Locale.US, "%.1f%%", ctr)), color = HextechCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(com.example.util.tr("RPM"), color = TextSecondary, fontSize = 10.sp)
                        Text(com.example.util.tr("$${String.format(Locale.US, "%.2f", rpm)} / 1k"), color = Color(0xFF00FF66), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("${com.example.util.tr("Presupuesto reservado")}: $${String.format(Locale.US, "%.2f", effectiveBudget)} USD", color = HextechCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    if (notice.chargedEssence > 0L) {
                        Text("${com.example.util.tr("Cargo aplicado")}: ${notice.chargedEssence} EA", color = HextechGold, fontSize = 10.sp)
                    }
                    Text(com.example.util.tr("Duración: ${notice.durationValue} $unitLabel"), color = TextSecondary, fontSize = 10.sp)
                    if (deletionNoticeStr != null) {
                        Text(com.example.util.tr(deletionNoticeStr), color = if (isExpired) DangerRed else HextechGold, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    // Botón para copiar estadísticas
                    IconButton(
                        onClick = {
                            val statsText = """
📊 Estadísticas del Anuncio:
• Título: ${notice.title}
• Estado: $statusText
• Vistas (Impresiones): ${metrics.impressions}
• Clics: ${metrics.clicks}
• CTR: ${String.format(Locale.US, "%.1f%%", ctr)}
• RPM efectivo: $${String.format(Locale.US, "%.2f", rpm)} USD / 1,000 impresiones
• Presupuesto reservado: $${String.format(Locale.US, "%.2f", effectiveBudget)} USD
${if (notice.chargedEssence > 0L) "• Cargo aplicado: ${notice.chargedEssence} EA" else ""}
• Duración: ${notice.durationValue} $unitLabel
${if (deletionNoticeStr != null) "• Estado de tiempo: $deletionNoticeStr" else ""}
                            """.trimIndent()
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = ClipData.newPlainText("Estadísticas de Anuncio", statsText)
                            clipboard?.setPrimaryClip(clip)
                            Toast.makeText(context, com.example.util.appTr("Estadísticas copiadas al portapapeles"), Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = com.example.util.trNullable("Copiar estadísticas"), tint = HextechCyan, modifier = Modifier.size(17.dp))
                    }

                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Delete, contentDescription = com.example.util.trNullable("Eliminar"), tint = DangerRed, modifier = Modifier.size(17.dp))
                    }
                }
            }
        }
    }
}
