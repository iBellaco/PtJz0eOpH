package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.DraftBuildPolicy
import com.example.model.Champion
import com.example.model.DraftBuildAdjustment
import com.example.model.DraftBuildAdjustmentKind
import com.example.model.DraftBuildPlan
import com.example.model.LaneRole
import com.example.ui.theme.HextechCardBorder
import com.example.ui.theme.HextechCyan
import com.example.ui.theme.HextechSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.currentAppLanguage
import com.example.util.localizedString
import com.example.util.trStr

/**
 * The only build shown in the draft is the player's confirmed champion build.
 * It is deliberately text-only: the collapsed control does not repeat an avatar
 * or consume space with object icons, and the expanded content names the exact
 * drafted champions that changed each object, boot or rune.
 */
@Composable
internal fun DraftBuildAdvice(
    champion: Champion,
    role: LaneRole,
    allies: List<Champion>,
    enemies: List<Champion>,
    opponent: Champion?
) {
    val language = currentAppLanguage()
    // Build the key from the current contents rather than list identity: overlay
    // slots can mutate in place as each pick is confirmed.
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
    var expanded by rememberSaveable(champion.id, role.name) { mutableStateOf(false) }
    val toggleLabel = if (expanded) {
        localizedString(R.string.draft_build_hide)
    } else {
        localizedString(R.string.draft_build_show)
    }
    val buildTitle = localizedString(R.string.draft_build_chip_title)
    val summary = draftSummary(plan, language)
    val buildDescription = "$buildTitle. $summary. $toggleLabel"

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("draft_build_${champion.id}")
                .semantics { contentDescription = buildDescription }
                .coachClickable(onClickLabel = toggleLabel) { expanded = !expanded },
            shape = RoundedCornerShape(12.dp),
            color = HextechSurface,
            border = BorderStroke(1.1.dp, HextechCyan.copy(alpha = 0.82f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = buildTitle,
                        color = HextechCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = summary,
                        color = TextSecondary,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (expanded) "−" else "+",
                    color = HextechCyan,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Light
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            DraftBuildDetails(
                plan = plan,
                language = language,
                modifier = Modifier.testTag("draft_build_details_${champion.id}")
            )
        }
    }
}

@Composable
private fun DraftBuildDetails(plan: DraftBuildPlan, language: String, modifier: Modifier = Modifier) {
    val itemAdjustments = plan.adjustments.filter { it.kind == DraftBuildAdjustmentKind.ITEM }
    val bootAdjustment = plan.adjustments.firstOrNull { it.kind == DraftBuildAdjustmentKind.BOOTS }
    val runeAdjustments = plan.adjustments.filter { it.kind == DraftBuildAdjustmentKind.RUNE }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = HextechSurface.copy(alpha = 0.72f),
        border = BorderStroke(0.8.dp, HextechCardBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (plan.matchupChampions.isNotEmpty()) {
                DraftBuildTextSection(
                    title = localizedString(R.string.draft_build_section_matchup),
                    lines = listOf(plan.matchupChampions.joinToString(" · ") { trStr(language, it) }),
                    accent = HextechCyan
                )
            }
            DraftBuildTextSection(
                title = localizedString(R.string.draft_build_section_core),
                lines = plan.coreItems.map { trStr(language, it) },
                accent = TextPrimary
            )
            bootAdjustment?.let {
                DraftBuildTextSection(
                    title = localizedString(R.string.draft_build_section_boots),
                    lines = listOf(it.asDraftBuildLine(language)),
                    accent = HextechCyan
                )
            } ?: plan.boots?.let { boots ->
                DraftBuildTextSection(
                    title = localizedString(R.string.draft_build_section_boots),
                    lines = listOf(trStr(language, boots)),
                    accent = TextPrimary
                )
            }
            if (itemAdjustments.isNotEmpty()) {
                DraftBuildTextSection(
                    title = localizedString(R.string.draft_build_section_options),
                    lines = itemAdjustments.map { it.asDraftBuildLine(language) },
                    accent = HextechCyan
                )
            } else {
                Text(
                    text = localizedString(R.string.draft_build_no_adjustments),
                    color = TextMuted,
                    fontSize = 10.sp,
                    lineHeight = 13.sp
                )
            }
            val runeLines = plan.runes.map { rune ->
                runeAdjustments.firstOrNull { it.choice.equals(rune, ignoreCase = true) }
                    ?.asDraftBuildLine(language)
                    ?: trStr(language, rune)
            }
            DraftBuildTextSection(
                title = localizedString(R.string.draft_build_section_runes),
                lines = runeLines,
                accent = TextPrimary
            )
            DraftBuildTextSection(
                title = localizedString(R.string.draft_build_section_spells),
                lines = plan.spells.map { trStr(language, it) },
                accent = TextPrimary
            )
        }
    }
}

@Composable
private fun DraftBuildTextSection(title: String, lines: List<String>, accent: Color) {
    if (lines.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        lines.forEach { line ->
            Text(
                text = line,
                color = TextPrimary,
                fontSize = 10.sp,
                lineHeight = 13.sp
            )
        }
    }
}

@Composable
private fun DraftBuildAdjustment.asDraftBuildLine(language: String): String {
    val context = buildList {
        against.takeIf { it.isNotEmpty() }?.let { rivals ->
            add("${localizedString(R.string.draft_build_against)} ${rivals.joinToString(", ") { trStr(language, it) }}")
        }
        with.takeIf { it.isNotEmpty() }?.let { allies ->
            add("${localizedString(R.string.draft_build_with)} ${allies.joinToString(", ") { trStr(language, it) }}")
        }
    }.joinToString(" · ")
    return listOf(trStr(language, choice), context).filter { it.isNotBlank() }.joinToString(" · ")
}

@Composable
private fun draftSummary(plan: DraftBuildPlan, language: String): String {
    val targets = plan.adjustments.flatMap { it.against }.distinct().take(3)
        .ifEmpty { plan.matchupChampions.take(3) }
    return if (targets.isEmpty()) {
        localizedString(R.string.draft_build_waiting_for_rivals)
    } else {
        "${localizedString(R.string.draft_build_against)} ${targets.joinToString(" · ") { trStr(language, it) }}"
    }
}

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
