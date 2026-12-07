package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.sync.BestBuildWrScraper
import com.example.data.sync.MetaFreshness
import com.example.data.sync.MetaRegion
import com.example.data.sync.ScraperSourceStatus
import com.example.data.WildRiftRepository
import com.example.ui.theme.*
import com.example.util.tr
import kotlinx.coroutines.delay
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Every source problem remains visible; technical detail is opened deliberately. */
@Composable
fun MetaMonitoringCard() {
    val sources by BestBuildWrScraper.sourceStatuses.collectAsState()
    val chinaEloGroups by BestBuildWrScraper.chinaEloGroups.collectAsState()
    val chinaEloLabels = mutableListOf<String>()
    for (option in MetaRegion.chinaEloOptions) {
        val label = chinaEloGroups[option.id]?.label
        if (label != null) chinaEloLabels += tr(label)
    }
    val chinaEloLabelText = chinaEloLabels.joinToString(" · ")
    val chinaEloDetailText = chinaEloLabels.joinToString(", ")
    val health by BestBuildWrScraper.freshness.collectAsState()
    val syncing by BestBuildWrScraper.isSyncing.collectAsState()
    val version by com.example.util.AppUpdateManager.checkStatus.collectAsState()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    var selected by remember { mutableStateOf<ScraperSourceStatus?>(null) }
    LaunchedEffect(Unit) { while (true) { delay(1_000); now = System.currentTimeMillis() } }
    // Monitoring is an administrative overview, not a mirror of the tier-list
    // selector. Keep every configured server visible and label each source so
    // changing the selected tier-list server never hides the other health rows.
    val visibleSources = remember(sources) {
        sources.toList().sortedWith(compareBy<Pair<String, ScraperSourceStatus>> {
            MetaRegion.normalize(it.second.region) != MetaRegion.DEFAULT
        }.thenBy { it.second.name })
    }
    val expected = health.expectedCount.takeIf { it > 0 }
        ?: WildRiftRepository.baseChampionsList.size.takeIf { it > 0 }
        ?: 143
    fun coverage(status: ScraperSourceStatus): Int = status.rosterCount.takeIf { it > 0 }
        ?: maxOf(status.tierCount, status.statsCount)
    fun issue(status: ScraperSourceStatus): String? = when {
        status.lastChecked == 0L -> "Pendiente de comprobación"
        now - status.lastChecked > 3 * MetaFreshness.POLL_INTERVAL_MS -> "Consulta detenida"
        !status.isHealthy -> status.errorMessage ?: "Error de conexión"
        status.partialStatsCount > 0 && status.missingStatsCount > 0 -> "Estadísticas incompletas"
        status.partialStatsCount > 0 -> "Estadísticas parciales"
        status.missingStatsCount > 0 -> "Faltan estadísticas publicadas"
        status.errorMessage != null -> status.errorMessage
        status.lastRatesChangedAt > 0 && now - status.lastRatesChangedAt >= 24 * 60 * 60_000L -> "Tasas sin cambios desde hace 24 horas"
        status.lastChangedAt > 0 && now - status.lastChangedAt >= 24 * 60 * 60_000L -> "Sin cambios desde hace 24 horas"
        else -> null
    }
    fun unchangedFor(status: ScraperSourceStatus): String {
        val since = status.lastChangedAt.takeIf { it > 0L } ?: return "—"
        val seconds = ((now - since).coerceAtLeast(0L)) / 1000L
        val days = seconds / 86_400
        val hours = (seconds % 86_400) / 3_600
        val minutes = (seconds % 3_600) / 60
        return when {
            days > 0 -> "${days}d ${hours}h ${minutes}min"
            hours > 0 -> "${hours}h ${minutes}min"
            else -> "${minutes}min ${seconds % 60}s"
        }
    }
    fun compactIds(ids: List<String>): String = ids.take(12).joinToString(", ") +
        if (ids.size > 12) " … (+${ids.size - 12})" else ""
    fun showCoverageIssue(status: ScraperSourceStatus): Boolean =
        status.errorMessage == null || status.errorMessage.startsWith("Cobertura insuficiente")
    val issues = visibleSources.count { issue(it.second) != null }
    Surface(Modifier.fillMaxWidth().padding(12.dp).testTag("meta_monitoring_card"),
        color = HextechSurface, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, if (issues > 0 || health.stale(now)) HextechGold else HextechCardBorder)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.MonitorHeart, null, tint = HextechCyan, modifier = Modifier.size(22.dp))
                Text(tr("Monitoreo"), Modifier.weight(1f).padding(start = 8.dp), color = HextechGold, fontWeight = FontWeight.Bold)
                Text("${visibleSources.size - issues}/${visibleSources.size} " + tr("sin avisos"),
                    color = if (issues > 0) HextechGold else HextechCyan, fontSize = 12.sp)
            }
            Text(tr(if (syncing) "Comprobando fuentes" else if (health.stale(now)) "Actualización pendiente" else "Consulta automática cada minuto"),
                color = if (health.stale(now)) HextechGold else TextSecondary, fontSize = 11.sp)
            visibleSources.forEach { (id, status) ->
                val problem = issue(status)
                val published = coverage(status)
                val state = problem ?: if (published < expected) "Fuente parcial" else "Funcionando"
                val color = when { !status.isHealthy && status.lastChecked > 0 -> DangerRed
                    problem != null -> HextechGold; else -> HextechCyan }
                CoachTextButton(onClick = { selected = status }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .testTag("meta_source_$id"), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)) {
                    Icon(if (problem == null) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
                        null, tint = color, modifier = Modifier.size(18.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(
                            status.name.substringBefore(" (") + " · " + tr(MetaRegion.label(status.region)),
                            color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                        )
                        Text(tr(state) + " · " + tr("Categorías") + " ${status.tierCount}/$expected · " +
                            tr("Estadísticas completas") + " ${status.statsCount}/$expected" +
                            if (showCoverageIssue(status) && status.partialStatsCount + status.missingStatsCount > 0)
                                " · ${tr("Problemas de cobertura")}: ${status.partialStatsCount + status.missingStatsCount}" else "",
                            color = color, fontSize = 10.sp)
                        if (MetaRegion.normalize(status.region) == MetaRegion.CHINA && chinaEloGroups.isNotEmpty()) {
                            Text(
                                tr("Segmentos Elo") + ": " + chinaEloLabelText,
                                color = TextMuted, fontSize = 9.sp
                            )
                        }
                    }
                    Text(if (status.lastChecked > 0) java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
                        .format(java.util.Date(status.lastChecked)) else "—", color = TextMuted, fontSize = 10.sp)
                }
            }
            HorizontalDivider(color = HextechCardBorder)
            val updated = health.updatedChampionCount.takeIf { it > 0 } ?: health.statsCount
            Text(tr("Estadísticas actuales") + ": $updated/$expected", color = HextechCyan, fontSize = 11.sp)
            val versionFailed = version.lastAttemptAt > version.lastSuccessAt && now - version.lastAttemptAt > 25_000L
            Text(tr(if (versionFailed) "No se pudo comprobar la versión publicada" else "Versión disponible") +
                if (versionFailed) "" else ": " + version.publishedName.ifBlank { "—" },
                color = if (versionFailed) HextechGold else TextMuted, fontSize = 11.sp)
        }
    }
    selected?.let { source ->
        // Keep an open detail synchronized as new responses arrive.
        val status = sources.values.firstOrNull { it.url == source.url } ?: source
        AlertDialog(onDismissRequest = { selected = null }, containerColor = HextechSurface,
            title = { Text(status.name.substringBefore(" (") + " · " + tr(MetaRegion.label(status.region)), color = HextechGold) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr(issue(status) ?: "Funcionando"), color = if (issue(status) != null) HextechGold else HextechCyan)
                Text(tr("Parche") + ": " + status.publishedPatch.ifBlank { "—" })
                Text(tr("Cobertura publicada") + ": ${coverage(status)}/$expected")
                Text(tr("Categorías") + ": ${status.tierCount}/$expected")
                Text(tr("Estadísticas completas") + ": ${status.statsCount}/$expected")
                if (status.partialStatsCount > 0) {
                    Text(tr("Estadísticas parciales") + ": ${status.partialStatsCount}")
                }
                if (status.missingStatsCount > 0) {
                    Text(tr("Sin estadísticas publicadas") + ": ${status.missingStatsCount}")
                }
                if (status.partialStatIds.isNotEmpty()) {
                    Text(tr("Campeones con estadísticas parciales") + ": " + compactIds(status.partialStatIds))
                }
                if (status.missingStatIds.isNotEmpty()) {
                    Text(tr("Campeones sin estadísticas") + ": " + compactIds(status.missingStatIds))
                }
                Text(tr("Historial disponible") + ": ${status.historyCount}/$expected")
                Text(tr("Última consulta válida") + ": " + metaTime(status.lastSuccessAt))
                Text(tr("Último cambio de valores") + ": " + metaTime(status.lastChangedAt))
                Text(tr("Tiempo sin cambios") + ": " + unchangedFor(status))
                Text(tr("Tiempo de respuesta") + ": ${status.responseTimeMs} ms")
                if (MetaRegion.normalize(status.region) == MetaRegion.CHINA && chinaEloGroups.isNotEmpty()) {
                    Text(tr("Segmentos Elo") + ": " + chinaEloDetailText)
                }
            } }, confirmButton = { CoachTextButton(onClick = { selected = null },
                modifier = Modifier.heightIn(min = 48.dp).testTag("close_meta_source_detail")) { Text(tr("Cerrar")) } })
    }
}
