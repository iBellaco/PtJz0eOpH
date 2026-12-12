package com.example.ui.components

import com.example.ui.components.CoachButton as Button
import com.example.ui.components.CoachOutlinedButton as OutlinedButton
import com.example.ui.components.CoachTextButton as TextButton

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.*
import com.example.data.WildRiftRepository
import com.example.data.local.FavoriteChampionsManager
import com.example.model.LaneRole
import com.example.model.PremiumAccessPolicy
import com.example.ui.theme.*
import com.example.util.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionPlansBottomSheet(onDismiss: () -> Unit) {
    val blue by SubscriptionManager.blueEssence.collectAsState()
    val orange by SubscriptionManager.orangeEssence.collectAsState()
    val role by SubscriptionManager.userRole.collectAsState()
    val secondary by SubscriptionManager.secondaryRole.collectAsState()
    val claim by AuthManager.isAdminClaim.collectAsState()
    var selected by remember { mutableStateOf<Pair<EssencePremiumPlan, EssenceCurrency>?>(null) }
    var operationId by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var essenceStoreCurrency by remember { mutableStateOf<EssenceCurrency?>(null) }
    val premiumUntil by SubscriptionManager.premiumUntil.collectAsState()
    val scope = rememberCoroutineScope()
    if (selected == null) {
        ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = HextechDarkBg) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                PremiumPlansOverview(blue, orange)
                PanelReadControl(NotificationPanel.PLANS)
                if (PremiumAccessPolicy.isLifetime(role, secondary, claim)) Text(tr("Tu acceso premium es vitalicio"), color = HextechGold)
                else EssencePlanOptions(
                    blue = blue,
                    orange = orange,
                    enabled = !busy,
                    onChoose = { plan, currency ->
                        operationId = java.util.UUID.randomUUID().toString()
                        feedback = null
                        selected = plan to currency
                    },
                    onBuyEssence = { currency -> essenceStoreCurrency = currency }
                )
                feedback?.let { Text(tr(it), color = HextechCyan) }
                Text(tr("Elige tu plan y confirma. El saldo y la activación Premium se procesan automáticamente."), color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(tr("Cerrar")) }
            }
        }
    }
    selected?.let { (plan, currency) ->
        val planLabel = tr(plan.labelKey)
        val now = System.currentTimeMillis()
        val currentUntil = premiumUntil?.takeIf { it > now }
        val estimatedUntil = PremiumAccessPolicy.extend(currentUntil, plan.days, now)
        val estimatedDate = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }.format(Date(estimatedUntil))
        val balanceAfter = (if (currency == EssenceCurrency.BLUE) blue else orange) - plan.cost(currency)
        AlertDialog(onDismissRequest = { if (!busy) selected = null },
            title = { Text(tr("Confirmar suscripción")) },
            text = { Column {
                Text(
                    tr("Se comprobará que tengas {0} {1} disponibles. No se reservará el saldo: el cargo y la activación son automáticos.")
                        .replace("{0}", plan.cost(currency).toString())
                        .replace("{1}", currency.abbreviation)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    tr(if (currentUntil != null)
                        "Tu Premium actual se conservará y se añadirán {0} días. Fecha final estimada: {1}."
                    else
                        "El plan {0} añadirá {1} días a tu tiempo Premium. Fecha final estimada: {2}.")
                        .replace("{0}", if (currentUntil != null) plan.days.toString() else planLabel)
                        .replace("{1}", if (currentUntil != null) estimatedDate else plan.days.toString())
                        .replace("{2}", estimatedDate)
                )
                Spacer(Modifier.height(8.dp))
                Text(tr("Saldo después del cargo: {0} {1}.")
                    .replace("{0}", balanceAfter.toString())
                    .replace("{1}", currency.abbreviation), color = TextSecondary)
                feedback?.let { Text(tr(it), color = DangerRed) }
            } },
            confirmButton = { TextButton(enabled = !busy, modifier = Modifier.testTag("premium_purchase_confirm"), onClick = {
                if (busy) return@TextButton
                busy = true; feedback = null
                scope.launch {
                    val result = EssenceEconomyRepository.purchase(operationId, plan, currency)
                    busy = false
                    if (result.isSuccess) {
                        selected = null
                        feedback = "Suscripción activada"
                    }
                    else if (result.exceptionOrNull()?.message == "Esencias insuficientes") {
                        selected = null
                        essenceStoreCurrency = currency
                        feedback = "Esencias insuficientes"
                    } else feedback = economyFailure(result.exceptionOrNull())
                }
            }) { Text(tr(if (busy) "Procesando…" else "Confirmar")) } },
            dismissButton = { TextButton(enabled = !busy, onClick = { selected = null; feedback = null }) { Text(tr("Cancelar")) } })
    }
    essenceStoreCurrency?.let { currency ->
        BuyEssenceDialog(
            isAdmin = false,
            initialCurrency = currency.name,
            onDismiss = { essenceStoreCurrency = null }
        )
    }
}

@Composable
fun EssencePlanOptions(blue: Long, orange: Long, enabled: Boolean = true,
    onChoose: (EssencePremiumPlan, EssenceCurrency) -> Unit,
    onBuyEssence: (EssenceCurrency) -> Unit = {}) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        EssencePremiumPlan.entries.forEach { plan ->
            val blueAvailable = blue >= plan.blueCost
            val orangeAvailable = orange >= plan.orangeCost
            Surface(color = HextechSurface, border = BorderStroke(1.dp, if (plan != EssencePremiumPlan.MONTHLY) HextechGold else HextechCyan.copy(alpha = 0.6f)), shape = RoundedCornerShape(20.dp)) {
                Box(Modifier.fillMaxWidth()) {
                    if (plan == EssencePremiumPlan.TWO_YEARS) {
                        BestOfferBadge(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 8.dp)
                                .testTag("premium_best_offer")
                        )
                    }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                            .padding(top = if (plan == EssencePremiumPlan.TWO_YEARS) 36.dp else 0.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(if (plan == EssencePremiumPlan.MONTHLY) Icons.Default.DateRange else Icons.Default.WorkspacePremium,
                                contentDescription = null, tint = if (plan == EssencePremiumPlan.MONTHLY) HextechCyan else HextechGold)
                            Text(
                                tr(plan.labelKey),
                                color = TextPrimary,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (plan != EssencePremiumPlan.MONTHLY) Text(tr("Más tiempo, mejor valor"), color = HextechGold, style = MaterialTheme.typography.labelMedium)
                        Text(tr("{0} días de Premium").replace("{0}", plan.days.toString()), color = TextSecondary)
                        Button(onClick = { if (blueAvailable) onChoose(plan, EssenceCurrency.BLUE) else onBuyEssence(EssenceCurrency.BLUE) }, enabled = enabled,
                            modifier = Modifier.fillMaxWidth().testTag("premium_${plan.name}_BLUE"),
                            shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = HextechCyan, contentColor = HextechCyanContent)) {
                            Text(if (blueAvailable) "${plan.blueCost} ${tr("Esencias Azules")}" else tr("Comprar {0} EA").replace("{0}", plan.blueCost.toString()))
                        }
                        SavingsBadge(plan, EssenceCurrency.BLUE)
                        OutlinedButton(onClick = { if (orangeAvailable) onChoose(plan, EssenceCurrency.ORANGE) else onBuyEssence(EssenceCurrency.ORANGE) }, enabled = enabled,
                            modifier = Modifier.fillMaxWidth().testTag("premium_${plan.name}_ORANGE"), shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFFFF9E1B)), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF9E1B))) {
                            Text(if (orangeAvailable) "${plan.orangeCost} ${tr("Esencias Naranjas")}" else tr("Comprar {0} EN").replace("{0}", plan.orangeCost.toString()))
                        }
                        SavingsBadge(plan, EssenceCurrency.ORANGE)
                        if (!blueAvailable && !orangeAvailable) Text(tr("Esencias insuficientes"), color = TextMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun BestOfferBadge(modifier: Modifier = Modifier) {
    val pulse = rememberInfiniteTransition(label = "premium_best_offer_pulse").animateFloat(
        initialValue = 0.96f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(animation = tween(850), repeatMode = RepeatMode.Reverse),
        label = "premium_best_offer_scale"
    )
    val offerPurple = Color(0xFF5B21B6)
    val offerGold = Color(0xFFFFD166)
    Surface(
        color = offerPurple,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, offerGold),
        modifier = modifier.scale(pulse.value)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = offerGold, modifier = Modifier.size(18.dp))
            Text(tr("Mejor oferta"), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black)
        }
    }
}

@Composable
private fun SavingsBadge(plan: EssencePremiumPlan, currency: EssenceCurrency) {
    val savings = plan.savings(currency)
    if (savings <= 0L) return
    val pulse = rememberInfiniteTransition(label = "premium_savings_${plan.name}_${currency.name}").animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(animation = tween(900), repeatMode = RepeatMode.Reverse),
        label = "premium_savings_scale"
    )
    val abbreviation = currency.abbreviation
    Surface(
        color = HextechGreen.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, HextechGreen.copy(alpha = 0.55f)),
        modifier = Modifier
            .scale(pulse.value)
            .testTag("premium_savings_${plan.name}_${currency.name}")
    ) {
        Text(
            text = tr("Ahorro de {0} $abbreviation").replace("{0}", savings.toString()),
            color = HextechGreen,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

internal fun economyFailure(error: Throwable?): String = when {
    error is com.example.data.PremiumAccessException -> "Verifica tu correo y vuelve a iniciar sesión para suscribirte."
    error is com.example.data.PremiumUnavailableException -> "El servicio de suscripciones no está disponible. Reintenta el mismo plan más tarde para verificar la compra."
    error is com.example.data.PremiumConflictException -> "Hay otra operación asociada a esta compra. Revisa tu historial o contacta con soporte antes de continuar."
    error is com.example.data.EconomyPendingException -> error.message ?: "La solicitud sigue pendiente."
    error is com.example.data.EconomyReviewException -> error.message ?: "La solicitud requiere revisión."
    error is com.example.data.EconomyUnconfirmedException -> error.message ?: "Consulta el estado antes de reintentar."
    generateSequence(error) { it.cause }.any { it is com.google.firebase.firestore.FirebaseFirestoreException && it.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED } ->
        "No se pudo autorizar la operación. No se descontaron esencias."
    error?.message?.contains("Esencias insuficientes") == true -> "Esencias insuficientes"
    else -> "No se pudo completar la operación. Comprueba tu conexión y vuelve a intentarlo."
}

@Composable
internal fun PremiumPlansOverview(blue: Long, orange: Long) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { FavoriteChampionsManager.init(context) }
    val favorites by FavoriteChampionsManager.favoritesFlow.collectAsState()
    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(HextechGold.copy(alpha = 0.15f), HextechSurface)), RoundedCornerShape(24.dp))
        .padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Default.WorkspacePremium, contentDescription = null, tint = HextechGold, modifier = Modifier.size(36.dp))
        Text(tr("Tu próximo nivel en Coach"), color = HextechGold, style = MaterialTheme.typography.labelLarge)
        Text(tr("Suscripción Premium"), color = TextPrimary, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(tr("Herramientas para analizar tus partidas y personalizar tu experiencia."), color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
        DraftFavoriteRecommendations(favorites)
        HorizontalDivider(color = HextechGold.copy(alpha = 0.25f))
        Text(tr("Saldo: $blue EA • $orange EN"), color = HextechCyan, style = MaterialTheme.typography.labelLarge)
        listOf(
            "Escáner Automático del draft (función exclusiva Premium)",
            "Historial del draft y perfiles de prueba",
            "Campeones Favoritos y análisis ampliado",
            "24 ventajas, 24 debilidades y 24 sinergias por campeón",
            "Builds, runas y hechizos adaptados al parche",
            "Tier list y estadísticas actualizadas",
            "Temas de navegación y partículas exclusivos",
            "Avatares y marcos exclusivos"
        ).forEach { benefit ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = HextechGold, modifier = Modifier.size(18.dp))
                Text(tr(benefit), color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun DraftFavoriteRecommendations(favorites: Set<String>) {
    Surface(
        color = HextechDarkBg.copy(alpha = 0.72f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, HextechCyan.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth().testTag("premium_favorite_draft_recommendations")
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("Recomendaciones de draft según tus favoritos"), color = HextechCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(tr("Con cinco favoritos por línea puedes recibir recomendaciones centradas en tu catálogo; los campeones sin estadísticas competitivas se excluyen."), color = TextSecondary, fontSize = 11.sp)
            LaneRole.entries.forEach { role ->
                val count = WildRiftRepository.favoriteChampionCountForRole(role, favorites)
                val ready = count >= 5
                Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(tr(role.shortName), color = TextPrimary, fontSize = 11.sp)
                    Text(tr(if (ready) "Listo para recomendar" else "$count/5 favoritos"), color = if (ready) Color(0xFF10B981) else TextMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
