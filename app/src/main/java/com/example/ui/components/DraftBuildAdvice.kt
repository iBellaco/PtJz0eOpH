package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.DraftBuildPolicy
import com.example.data.WildRiftItemsData
import com.example.data.WildRiftSpellsAndRunes
import com.example.model.Champion
import com.example.model.DraftBuildAdjustmentKind
import com.example.model.DraftBuildPlan
import com.example.model.LaneRole
import com.example.ui.theme.HextechCardBorder
import com.example.ui.theme.HextechCyan
import com.example.ui.theme.HextechDarkBg
import com.example.ui.theme.HextechGold
import com.example.ui.theme.HextechSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.ChampionRoleAdapter
import com.example.util.currentAppLanguage
import com.example.util.localizedString
import com.example.util.trStr

private enum class DraftBuildVisualKind { CORE, SITUATIONAL, BOOTS, RUNE, SPELL }

/** A catalog-backed element rendered by the visual draft build window. */
private data class DraftBuildVisualChoice(
    val id: String,
    val name: String,
    val iconUrl: String,
    val typeLabel: String,
    val details: List<String>,
    val against: List<String>,
    val with: List<String>,
    val counterExplanation: String = "",
    val mandatoryLabel: String? = null,
    val testTag: String
)

private data class DraftBuildChoiceContext(
    val against: List<String>,
    val with: List<String>,
    val reason: String
)

/**
 * The only build shown in the draft belongs to the player's confirmed champion.
 * It opens in a dedicated window so the player can inspect visual catalog assets
 * without expanding a wall of text in the live draft surface.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DraftBuildAdvice(
    champion: Champion,
    role: LaneRole,
    allies: List<Champion>,
    enemies: List<Champion>,
    opponent: Champion?
) {
    val language = currentAppLanguage()
    val fingerprint = draftFingerprint(champion, role, allies, enemies, opponent)
    val plan = remember(fingerprint, language) {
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
    var showBuildWindow by rememberSaveable(champion.id, role.name) { mutableStateOf(false) }
    val buildTitle = localizedString(R.string.draft_build_chip_title)
    val summary = draftSummary(plan, language)
    val openLabel = localizedString(R.string.draft_build_show)
    val buildDescription = "$buildTitle. $summary. $openLabel"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .testTag("draft_build_" + champion.id)
            .semantics { contentDescription = buildDescription }
            .coachClickable(onClickLabel = openLabel) { showBuildWindow = true },
        shape = RoundedCornerShape(12.dp),
        color = HextechSurface,
        border = BorderStroke(1.1.dp, HextechCyan.copy(alpha = 0.82f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(buildTitle, color = HextechCyan, fontSize = 12.sp, fontWeight = FontWeight.Black)
                Text(
                    text = summary,
                    color = TextSecondary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                plan.coreItems.take(3).forEach { itemName ->
                    val item = WildRiftItemsData.getItemByName(itemName)
                    val name = item?.getLocalizedName(language) ?: trStr(language, itemName)
                    AppAssetImage(
                        url = item?.iconUrl.orEmpty(),
                        contentDescription = name,
                        fallbackText = name,
                        modifier = Modifier.size(27.dp),
                        borderColor = HextechGold,
                        shape = RoundedCornerShape(7.dp)
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Text("›", color = HextechCyan, fontSize = 23.sp, fontWeight = FontWeight.Light)
        }
    }

    if (showBuildWindow) {
        DraftBuildDialog(
            champion = champion,
            role = role,
            plan = plan,
            language = language,
            onDismiss = { showBuildWindow = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DraftBuildDialog(
    champion: Champion,
    role: LaneRole,
    plan: DraftBuildPlan,
    language: String,
    onDismiss: () -> Unit
) {
    var selectedChoice by remember(plan, language) { mutableStateOf<DraftBuildVisualChoice?>(null) }
    val coreChoices = remember(plan, champion.id, role, language) {
        plan.coreItems.take(3).map { itemChoice(it, DraftBuildVisualKind.CORE, champion, role, plan, language) }
    }
    val situationalChoices = remember(plan, champion.id, role, language) {
        plan.situationalItems.map { itemChoice(it, DraftBuildVisualKind.SITUATIONAL, champion, role, plan, language) }
    }
    val bootChoices = remember(plan, champion.id, role, language) {
        listOfNotNull(plan.boots?.let { itemChoice(it, DraftBuildVisualKind.BOOTS, champion, role, plan, language) })
    }
    val runeChoices = remember(plan, role, language) { plan.runes.map { runeChoice(it, plan, language) } }
    val spellChoices = remember(plan, role, language) { plan.spells.map { spellChoice(it, role, plan, language) } }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp).testTag("draft_build_dialog"),
            shape = RoundedCornerShape(18.dp),
            color = HextechSurface,
            border = BorderStroke(1.5.dp, HextechGold.copy(alpha = 0.9f))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(plan.title, color = HextechGold, fontSize = 15.sp, fontWeight = FontWeight.Black)
                        Text(
                            champion.getLocalizedName(language) + " · " + trStr(language, role.displayName),
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Surface(
                        modifier = Modifier.size(40.dp).testTag("draft_build_close").coachClickable { onDismiss() },
                        color = HextechDarkBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HextechCardBorder)
                    ) {
                        Text("×", color = TextPrimary, fontSize = 22.sp, textAlign = TextAlign.Center)
                    }
                }

                DraftBuildContextBanner(
                    title = localizedString(R.string.draft_build_section_matchup),
                    value = plan.matchupChampions.takeIf { it.isNotEmpty() }?.joinToString(" · ")
                        ?: localizedString(R.string.draft_build_waiting_for_rivals),
                    color = if (plan.matchupChampions.isEmpty()) TextMuted else HextechCyan
                )
                DraftBuildVisualSection(
                    title = localizedString(R.string.draft_build_section_core),
                    choices = coreChoices,
                    emptyMessage = trStr(language, "Este campeón aún no tiene tres objetos principales publicados para esta línea."),
                    onChoiceSelected = { selectedChoice = it }
                )
                DraftBuildVisualSection(
                    title = localizedString(R.string.draft_build_section_options),
                    choices = situationalChoices,
                    emptyMessage = localizedString(R.string.draft_build_no_adjustments),
                    onChoiceSelected = { selectedChoice = it }
                )
                DraftBuildVisualSection(
                    title = localizedString(R.string.draft_build_section_boots),
                    choices = bootChoices,
                    emptyMessage = trStr(language, "No hay botas publicadas para esta línea."),
                    onChoiceSelected = { selectedChoice = it }
                )
                DraftBuildVisualSection(
                    title = localizedString(R.string.draft_build_section_runes),
                    choices = runeChoices,
                    emptyMessage = trStr(language, "No hay runas publicadas para esta línea."),
                    onChoiceSelected = { selectedChoice = it }
                )
                DraftBuildVisualSection(
                    title = localizedString(R.string.draft_build_section_spells),
                    choices = spellChoices,
                    emptyMessage = trStr(language, "No hay hechizos publicados para esta línea."),
                    onChoiceSelected = { selectedChoice = it }
                )

                if (plan.reasons.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            localizedString(R.string.draft_build_section_reason),
                            color = HextechGold,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        plan.reasons.take(2).forEach { reason ->
                            Text(reason, color = TextSecondary, fontSize = 9.sp, lineHeight = 12.sp)
                        }
                    }
                }
            }
        }
    }

    selectedChoice?.let {
        DraftBuildChoiceDialog(choice = it, language = language, onDismiss = { selectedChoice = null })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DraftBuildVisualSection(
    title: String,
    choices: List<DraftBuildVisualChoice>,
    emptyMessage: String,
    onChoiceSelected: (DraftBuildVisualChoice) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        if (choices.isEmpty()) {
            Text(emptyMessage, color = TextMuted, fontSize = 10.sp, lineHeight = 13.sp)
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                choices.forEach { choice -> DraftBuildVisualSlot(choice) { onChoiceSelected(choice) } }
            }
        }
    }
}

@Composable
private fun DraftBuildVisualSlot(choice: DraftBuildVisualChoice, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .widthIn(min = 74.dp, max = 92.dp)
            .heightIn(min = 88.dp)
            .testTag(choice.testTag)
            .coachClickable(onClickLabel = choice.name, onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = HextechDarkBg.copy(alpha = 0.76f),
        border = BorderStroke(1.dp, HextechCardBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 5.dp).wrapContentHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            AppAssetImage(
                url = choice.iconUrl,
                contentDescription = choice.name,
                fallbackText = choice.name,
                modifier = Modifier.size(38.dp),
                borderColor = HextechGold,
                shape = RoundedCornerShape(9.dp)
            )
            Text(
                choice.name,
                color = TextPrimary,
                fontSize = 8.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            choice.mandatoryLabel?.let {
                Text(it, color = HextechCyan, fontSize = 7.sp, fontWeight = FontWeight.Bold, maxLines = 2, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun DraftBuildContextBanner(title: String, value: String, color: Color) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = color.copy(alpha = 0.10f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(0.8.dp, color.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text(value, color = TextPrimary, fontSize = 9.sp, lineHeight = 12.sp)
        }
    }
}

@Composable
private fun DraftBuildChoiceDialog(
    choice: DraftBuildVisualChoice,
    language: String,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp).testTag("draft_build_element_dialog"),
            shape = RoundedCornerShape(16.dp),
            color = HextechSurface,
            border = BorderStroke(1.5.dp, HextechCyan)
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                AppAssetImage(
                    url = choice.iconUrl,
                    contentDescription = choice.name,
                    fallbackText = choice.name,
                    modifier = Modifier.size(76.dp),
                    borderColor = HextechGold,
                    shape = RoundedCornerShape(14.dp)
                )
                Text(choice.typeLabel, color = HextechCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(choice.name, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                choice.mandatoryLabel?.let {
                    DraftBuildContextBanner(trStr(language, "Regla obligatoria"), it, HextechGold)
                }
                if (choice.details.isNotEmpty()) {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(trStr(language, "Descripción"), color = HextechGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        choice.details.forEach { detail ->
                            Text(detail, color = TextSecondary, fontSize = 11.sp, lineHeight = 15.sp)
                        }
                    }
                }
                if (choice.against.isNotEmpty()) {
                    DraftBuildContextBanner(
                        title = trStr(language, "Usar contra") + ": " + choice.against.joinToString(" · "),
                        value = choice.counterExplanation.ifBlank {
                            trStr(language, "Esta elección se calcula con los campeones confirmados del draft.")
                        },
                        color = HextechCyan
                    )
                }
                if (choice.with.isNotEmpty()) {
                    DraftBuildContextBanner(
                        title = trStr(language, "Priorizar con") + ": " + choice.with.joinToString(" · "),
                        value = trStr(language, "Protege o potencia a ese aliado en este draft."),
                        color = HextechGold
                    )
                }
                if (choice.against.isEmpty() && choice.with.isEmpty()) {
                    Text(
                        localizedString(R.string.draft_build_waiting_for_rivals),
                        color = TextMuted,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

private fun itemChoice(
    rawName: String,
    kind: DraftBuildVisualKind,
    champion: Champion,
    role: LaneRole,
    plan: DraftBuildPlan,
    language: String
): DraftBuildVisualChoice {
    val item = WildRiftItemsData.getItemByName(rawName)
    val name = item?.getLocalizedName(language) ?: trStr(language, rawName)
    val context = plan.contextFor(rawName, kind)
    val mandatory = if (role == LaneRole.SUPPORT && item != null && ChampionRoleAdapter.isSupportStarter(item.name)) {
        trStr(language, "Obligatorio para soporte")
    } else null
    val typeLabel = when (kind) {
        DraftBuildVisualKind.CORE -> trStr(language, "Objeto principal")
        DraftBuildVisualKind.SITUATIONAL -> trStr(language, "Objeto situacional")
        DraftBuildVisualKind.BOOTS -> trStr(language, "Botas")
        else -> trStr(language, "Objeto")
    }
    val details = item?.let {
        listOf(it.getLocalizedStats(language), it.getLocalizedPassive(language), it.getLocalizedCoachTip(language))
            .map(String::trim).filter(String::isNotBlank)
    }.orEmpty()
    val id = item?.id ?: stableBuildId(rawName)
    return DraftBuildVisualChoice(
        id = id,
        name = name,
        iconUrl = item?.iconUrl.orEmpty(),
        typeLabel = typeLabel,
        details = details,
        against = context.against,
        with = context.with,
        counterExplanation = context.reason,
        mandatoryLabel = mandatory,
        testTag = "draft_build_" + kind.name.lowercase() + "_" + id
    )
}

private fun runeChoice(rawName: String, plan: DraftBuildPlan, language: String): DraftBuildVisualChoice {
    val rune = WildRiftSpellsAndRunes.getRuneByName(rawName)
    val name = rune?.getLocalizedName(language) ?: trStr(language, rawName)
    val context = plan.contextFor(rawName, DraftBuildVisualKind.RUNE)
    val id = rune?.id ?: stableBuildId(rawName)
    return DraftBuildVisualChoice(
        id = id,
        name = name,
        iconUrl = rune?.iconUrl.orEmpty(),
        typeLabel = trStr(language, "Runa"),
        details = rune?.getLocalizedDescription(language)?.trim()?.takeIf(String::isNotBlank)?.let(::listOf).orEmpty(),
        against = context.against,
        with = context.with,
        counterExplanation = context.reason,
        testTag = "draft_build_rune_" + id
    )
}

private fun spellChoice(rawName: String, role: LaneRole, plan: DraftBuildPlan, language: String): DraftBuildVisualChoice {
    val spell = WildRiftSpellsAndRunes.getSpellByName(rawName)
    val name = spell?.getLocalizedName(language) ?: trStr(language, rawName)
    val isJungleSpell = spell?.id.equals("smite", ignoreCase = true) ||
        rawName.equals("Aplastar", true) || rawName.equals("Castigo", true)
    val id = spell?.id ?: stableBuildId(rawName)
    return DraftBuildVisualChoice(
        id = id,
        name = name,
        iconUrl = spell?.iconUrl.orEmpty(),
        typeLabel = trStr(language, "Hechizo"),
        details = spell?.getLocalizedDescription(language)?.trim()?.takeIf(String::isNotBlank)?.let(::listOf).orEmpty(),
        against = plan.matchupChampions,
        with = emptyList(),
        mandatoryLabel = if (role == LaneRole.JUNGLE && isJungleSpell) trStr(language, "Obligatorio para jungla") else null,
        testTag = "draft_build_spell_" + id
    )
}

private fun DraftBuildPlan.contextFor(
    choice: String,
    kind: DraftBuildVisualKind
): DraftBuildChoiceContext {
    val adjustmentKind = when (kind) {
        DraftBuildVisualKind.SITUATIONAL -> DraftBuildAdjustmentKind.ITEM
        DraftBuildVisualKind.BOOTS -> DraftBuildAdjustmentKind.BOOTS
        DraftBuildVisualKind.RUNE -> DraftBuildAdjustmentKind.RUNE
        else -> null
    }
    val adjustment = adjustmentKind?.let { expectedKind ->
        adjustments.firstOrNull { it.kind == expectedKind && it.choice.equals(choice, ignoreCase = true) }
    }
    val against = adjustment?.against
        ?: situationalAgainst.entries.firstOrNull { it.key.equals(choice, ignoreCase = true) }?.value
        ?: matchupChampions
    val with = adjustment?.with
        ?: situationalWith.entries.firstOrNull { it.key.equals(choice, ignoreCase = true) }?.value
        ?: emptyList()
    return DraftBuildChoiceContext(
        against = against.distinct(),
        with = with.distinct(),
        reason = adjustment?.reason.orEmpty()
    )
}

@Composable
private fun draftSummary(plan: DraftBuildPlan, language: String): String {
    val targets = plan.adjustments.flatMap { it.against }.distinct().take(3)
        .ifEmpty { plan.matchupChampions.take(3) }
    return if (targets.isEmpty()) {
        localizedString(R.string.draft_build_waiting_for_rivals)
    } else {
        localizedString(R.string.draft_build_against) + " " + targets.joinToString(" · ") { trStr(language, it) }
    }
}

private fun stableBuildId(value: String): String = value.lowercase()
    .replace(Regex("[^a-z0-9]+"), "_")
    .trim('_')
    .ifBlank { "unknown" }

private fun draftFingerprint(
    champion: Champion,
    role: LaneRole,
    allies: List<Champion>,
    enemies: List<Champion>,
    opponent: Champion?
): String = listOf(
    champion.id.lowercase(),
    role.name,
    allies.map { it.id.lowercase() }.filter { it.isNotBlank() && it != "empty" }.sorted().joinToString(","),
    enemies.map { it.id.lowercase() }.filter { it.isNotBlank() && it != "empty" }.sorted().joinToString(","),
    opponent?.id?.lowercase().orEmpty()
).joinToString("|")
