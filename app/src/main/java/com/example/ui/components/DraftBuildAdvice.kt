package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.DraftBuildPolicy
import com.example.data.WildRiftItemsData
import com.example.data.WildRiftSpellsAndRunes
import com.example.model.Champion
import com.example.model.DraftBuildPlan
import com.example.model.DraftSlot
import com.example.model.LaneRole
import com.example.ui.theme.AllyBlue
import com.example.ui.theme.DangerRed
import com.example.ui.theme.HextechCardBorder
import com.example.ui.theme.HextechCyan
import com.example.ui.theme.HextechDarkBg
import com.example.ui.theme.HextechGold
import com.example.ui.theme.HextechGoldLight
import com.example.ui.theme.HextechSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.currentAppLanguage
import com.example.util.localizedString
import com.example.util.tr
import com.example.util.trStr

private data class BuildCatalogEntry(val name: String, val iconUrl: String)

private data class DraftBuildSubject(
    val champion: Champion,
    val role: LaneRole,
    val isEnemy: Boolean
)

/**
 * A visual, tappable build label. The plan is recalculated from the current
 * draft every time a champion, role, ally or enemy changes; it is not a static
 * recommendation copied from the first pick.
 */
@Composable
internal fun DraftBuildAdvice(
    champion: Champion,
    role: LaneRole,
    allies: List<Champion>,
    enemies: List<Champion>,
    opponent: Champion?,
    compact: Boolean = false,
    teamLabel: String? = null,
    accentColor: Color = HextechCyan
) {
    val language = currentAppLanguage()
    var showDialog by rememberSaveable(champion.id, role.name, compact) { mutableStateOf(false) }
    val plan = remember(champion, role, allies, enemies, opponent, language) {
        DraftBuildPolicy.create(
            champion = champion,
            role = role,
            allies = allies,
            enemies = enemies,
            blindPick = enemies.isEmpty() && opponent == null,
            lang = language,
            laneOpponent = opponent
        )
    }
    val coreItems = remember(plan, champion) {
        plan.coreItems.mapIndexedNotNull { index, name -> itemEntry(champion, name, index, core = true) }
    }
    val situationalItems = remember(plan, champion) {
        plan.situationalItems.mapIndexedNotNull { index, name -> itemEntry(champion, name, index, core = false) }
    }
    val boots = remember(plan, champion) { plan.boots?.let { itemEntry(champion, it, 0, core = false) } }
    val runes = remember(plan, champion) {
        plan.runes.mapIndexedNotNull { index, name -> runeEntry(champion, name, index) }
    }
    val spells = remember(plan) {
        plan.spells.mapNotNull { name ->
            WildRiftSpellsAndRunes.getSpellByName(name)?.let { BuildCatalogEntry(name, it.iconUrl) }
        }
    }
    val previewEntries = (coreItems + listOfNotNull(boots) + runes).take(4)
    val pulse = rememberInfiniteTransition(label = "draft-build-${champion.id}-${role.name}")
    val glowAlpha by pulse.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.58f,
        animationSpec = infiniteRepeatable(tween(1300), RepeatMode.Reverse),
        label = "draft-build-glow"
    )
    val pulseScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.018f,
        animationSpec = infiniteRepeatable(tween(1300), RepeatMode.Reverse),
        label = "draft-build-scale"
    )
    val championName = champion.getLocalizedName(language)
    val openLabel = localizedString(R.string.draft_build_chip_hint)

    Surface(
        modifier = Modifier
            .then(if (compact) Modifier.widthIn(min = 190.dp, max = 224.dp) else Modifier.fillMaxWidth())
            .heightIn(min = if (compact) 72.dp else 78.dp)
            .graphicsLayer {
                scaleX = pulseScale
                scaleY = pulseScale
            }
            .testTag("draft_build_${champion.id}")
            .semantics {
                contentDescription = "$championName. $openLabel"
            }
            .coachClickable(onClickLabel = openLabel) { showDialog = !showDialog },
        shape = RoundedCornerShape(13.dp),
        color = HextechSurface,
        border = BorderStroke(1.2.dp, accentColor.copy(alpha = glowAlpha))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChampionAvatar(
                champion = champion,
                size = if (compact) 34.dp else 42.dp,
                showTierBadge = false,
                borderColor = accentColor
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = accentColor, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = localizedString(R.string.draft_build_chip_title),
                        color = accentColor,
                        fontSize = if (compact) 10.sp else 11.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    teamLabel?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = tr(it),
                            color = TextSecondary,
                            fontSize = 9.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = "$championName · ${role.getLocalizedName(language)}",
                    color = TextPrimary,
                    fontSize = if (compact) 10.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (previewEntries.isNotEmpty()) {
                    Row(
                        modifier = Modifier.heightIn(min = 28.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        previewEntries.forEachIndexed { index, entry ->
                            AppAssetImage(
                                url = entry.iconUrl,
                                contentDescription = entry.name,
                                fallbackText = entry.name,
                                modifier = Modifier.size(if (compact) 24.dp else 27.dp),
                                borderColor = accentColor.copy(alpha = 0.8f),
                                shape = RoundedCornerShape(5.dp)
                            )
                            if (index == previewEntries.lastIndex && (coreItems.size + situationalItems.size + spells.size) > previewEntries.size) {
                                Text("+", color = TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    Text(
                        text = localizedString(R.string.draft_build_no_catalog_preview),
                        color = TextMuted,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = openLabel, tint = HextechGoldLight, modifier = Modifier.size(18.dp))
        }
    }

    if (showDialog) {
        DraftBuildDialog(
            champion = champion,
            role = role,
            plan = plan,
            coreItems = coreItems,
            boots = boots,
            situationalItems = situationalItems,
            runes = runes,
            spells = spells,
            language = language,
            accentColor = accentColor,
            onDismiss = { showDialog = false }
        )
    }
}

/** Shows one live visual build label for every selected ally and rival. */
@Composable
internal fun DraftBuildRoster(
    allySlots: List<DraftSlot>,
    enemySlots: List<DraftSlot>,
    selectedOwnChampionId: String? = null,
    unassignedAllies: List<Champion> = emptyList(),
    modifier: Modifier = Modifier
) {
    val validAllySlots = remember(allySlots, unassignedAllies) {
        (allySlots + unassignedAllies.map { DraftSlot(it, it.primaryRole) })
            .filterNot { it.champion.id.isBlank() || it.champion.id.equals("empty", true) }
            .distinctBy { it.champion.id }
    }
    val validEnemySlots = remember(enemySlots) {
        enemySlots
            .filterNot { it.champion.id.isBlank() || it.champion.id.equals("empty", true) }
            .distinctBy { it.champion.id }
    }
    if (validAllySlots.isEmpty() && validEnemySlots.isEmpty()) return

    val allyChampions = validAllySlots.map { it.champion }
    val enemyChampions = validEnemySlots.map { it.champion }
    val subjects = remember(validAllySlots, validEnemySlots, selectedOwnChampionId) {
        buildList {
            validAllySlots.forEach { slot ->
                if (slot.champion.id != selectedOwnChampionId) add(DraftBuildSubject(slot.champion, slot.assignedRole, false))
            }
            validEnemySlots.forEach { slot -> add(DraftBuildSubject(slot.champion, slot.assignedRole, true)) }
        }
    }
    if (subjects.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth().testTag("draft_build_roster"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = HextechGold, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = localizedString(R.string.draft_build_live_title),
                color = HextechGold,
                fontSize = 13.sp,
                fontWeight = FontWeight.Black
            )
        }
        Text(
            text = localizedString(R.string.draft_build_live_subtitle),
            color = TextSecondary,
            fontSize = 10.sp,
            lineHeight = 14.sp
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            subjects.forEach { subject ->
                key("${if (subject.isEnemy) "enemy" else "ally"}-${subject.champion.id}-${subject.role.name}") {
                    val ownTeam = if (subject.isEnemy) enemyChampions else allyChampions
                    val opposingTeam = if (subject.isEnemy) allyChampions else enemyChampions
                    val opponent = (if (subject.isEnemy) validAllySlots else validEnemySlots)
                        .firstOrNull { it.assignedRole == subject.role }
                        ?.champion
                    DraftBuildAdvice(
                        champion = subject.champion,
                        role = subject.role,
                        allies = ownTeam,
                        enemies = opposingTeam,
                        opponent = opponent,
                        compact = true,
                        teamLabel = if (subject.isEnemy) "Rival" else "Aliado",
                        accentColor = if (subject.isEnemy) DangerRed else AllyBlue
                    )
                }
            }
        }
    }
}

@Composable
private fun DraftBuildDialog(
    champion: Champion,
    role: LaneRole,
    plan: DraftBuildPlan,
    coreItems: List<BuildCatalogEntry>,
    boots: BuildCatalogEntry?,
    situationalItems: List<BuildCatalogEntry>,
    runes: List<BuildCatalogEntry>,
    spells: List<BuildCatalogEntry>,
    language: String,
    accentColor: Color,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.86f)
                .testTag("draft_build_dialog"),
            shape = RoundedCornerShape(18.dp),
            color = HextechDarkBg,
            border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.75f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ChampionAvatar(champion = champion, size = 38.dp, showTierBadge = false, borderColor = accentColor)
                    Spacer(Modifier.width(7.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = localizedString(R.string.draft_build_dialog_title, champion.getLocalizedName(language)),
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            text = localizedString(R.string.draft_build_dialog_subtitle, role.getLocalizedName(language)),
                            color = accentColor,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp).testTag("draft_build_close")) {
                        Icon(Icons.Default.Close, contentDescription = localizedString(R.string.draft_build_close), tint = TextSecondary)
                    }
                }

                Text(plan.title, color = TextSecondary, fontSize = 9.sp, lineHeight = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)

                DraftBuildContextSummary(plan, language, accentColor)

                DraftBuildSection(localizedString(R.string.draft_build_section_core), coreItems, language, accentColor)
                boots?.let {
                    DraftBuildSection(localizedString(R.string.draft_build_section_boots), listOf(it), language, accentColor)
                }
                DraftBuildSection(
                    localizedString(R.string.draft_build_section_options),
                    situationalItems,
                    language,
                    accentColor,
                    plan.situationalAgainst,
                    plan.situationalWith
                )
                DraftBuildSection(
                    localizedString(
                        R.string.draft_build_runes,
                        ""
                    ),
                    runes,
                    language,
                    HextechGold
                )
                DraftBuildSection(localizedString(R.string.draft_build_section_spells), spells, language, HextechCyan)

            }
        }
    }
}

@Composable
private fun DraftBuildContextSummary(plan: DraftBuildPlan, language: String, accentColor: Color) {
    if (plan.matchupChampions.isEmpty() && plan.reasons.isEmpty()) return
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = HextechSurface,
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(0.8.dp, HextechCardBorder)
    ) {
        Column(Modifier.padding(horizontal = 7.dp, vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (plan.matchupChampions.isNotEmpty()) {
                Text(
                    text = "${localizedString(R.string.draft_build_section_matchup)}: " +
                        plan.matchupChampions.joinToString(" · ") { trStr(language, it) },
                    color = HextechGold,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            plan.reasons.firstOrNull()?.let { reason ->
                Text(
                    text = "${localizedString(R.string.draft_build_section_reason)}: ${tr(reason)}",
                    color = accentColor,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DraftBuildSection(
    title: String,
    entries: List<BuildCatalogEntry>,
    language: String,
    accentColor: Color,
    against: Map<String, List<String>> = emptyMap(),
    with: Map<String, List<String>> = emptyMap()
) {
    if (entries.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, color = accentColor, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top
        ) {
            entries.forEachIndexed { index, entry ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(min = 42.dp, max = 72.dp)
                        .testTag("draft_build_catalog_${index}_${entry.name.hashCode()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    AppAssetImage(
                        url = entry.iconUrl,
                        contentDescription = entry.name,
                        fallbackText = entry.name,
                        modifier = Modifier.size(35.dp),
                        borderColor = accentColor.copy(alpha = 0.75f),
                        shape = RoundedCornerShape(6.dp)
                    )
                    Text(
                        text = trStr(language, entry.name),
                        color = TextPrimary,
                        fontSize = 7.5.sp,
                        lineHeight = 8.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    val contextLabels = buildList {
                        against[entry.name]?.takeIf { it.isNotEmpty() }?.let { targets ->
                            add(
                                "${localizedString(R.string.draft_build_against)} " +
                                    targets.joinToString(", ") { trStr(language, it) }
                            )
                        }
                        with[entry.name]?.takeIf { it.isNotEmpty() }?.let { allies ->
                            add(
                                "${localizedString(R.string.draft_build_with)} " +
                                    allies.joinToString(", ") { trStr(language, it) }
                            )
                        }
                    }
                    if (contextLabels.isNotEmpty()) {
                        Text(
                            text = contextLabels.joinToString(" · "),
                            color = accentColor,
                            fontSize = 6.5.sp,
                            lineHeight = 7.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

private fun itemEntry(champion: Champion, name: String, index: Int, core: Boolean): BuildCatalogEntry? {
    val catalogItem = WildRiftItemsData.getItemByName(name)
    val fallback = if (core) {
        champion.coreItems.zip(champion.coreItemsIcons).firstOrNull { it.first.equals(name, true) }?.second
            ?: champion.coreItemsIcons.getOrNull(index)
    } else {
        champion.situationalItems.zip(champion.situationalItemsIcons).firstOrNull { it.first.equals(name, true) }?.second
            ?: champion.situationalItemsIcons.getOrNull(index)
    }
    val icon = catalogItem?.iconUrl?.takeIf { it.isNotBlank() } ?: fallback.orEmpty()
    return BuildCatalogEntry(name, icon)
}

private fun runeEntry(champion: Champion, name: String, index: Int): BuildCatalogEntry? {
    val rune = WildRiftSpellsAndRunes.getRuneByName(name)
    val icon = rune?.iconUrl?.takeIf { it.isNotBlank() }
        ?: champion.primaryRuneIconUrl.takeIf { index == 0 && it.isNotBlank() }
        ?: return null
    return BuildCatalogEntry(name, icon)
}
