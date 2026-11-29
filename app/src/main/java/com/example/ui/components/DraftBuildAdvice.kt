package com.example.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.DraftBuildPolicy
import com.example.model.Champion
import com.example.model.LaneRole
import com.example.ui.theme.TextPrimary
import com.example.util.currentAppLanguage
import com.example.util.localizedString
import com.example.util.trStr

@Composable
internal fun DraftBuildAdvice(champion: Champion, role: LaneRole, allies: List<Champion>,
                              enemies: List<Champion>, opponent: Champion?) {
    val language = currentAppLanguage()
    var expanded by rememberSaveable(champion.id, role) { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded },
        modifier = Modifier.heightIn(min = 48.dp).testTag("draft_build_${champion.id}")) {
        Text(localizedString(if (expanded) R.string.draft_build_hide else R.string.draft_build_show))
    }
    if (!expanded) return
    val plan = remember(champion, role, allies, enemies, opponent, language) {
        DraftBuildPolicy.create(champion, role, allies, enemies, blindPick = enemies.isEmpty() && opponent == null,
            lang = language, laneOpponent = opponent)
    }
    Column {
        DraftBuildRow(R.string.draft_build_core, plan.coreItems, language)
        DraftBuildRow(R.string.draft_build_boots, listOfNotNull(plan.boots), language)
        DraftBuildRow(R.string.draft_build_options, plan.situationalItems, language)
        DraftBuildRow(R.string.draft_build_runes, plan.runes, language)
        plan.reasons.forEach { Text(it, fontSize = 12.sp, color = TextPrimary) }
    }
}

@Composable
private fun DraftBuildRow(label: Int, names: List<String>, language: String) {
    if (names.isNotEmpty()) {
        Text(localizedString(label, names.joinToString(" · ") { trStr(language, it) }),
            fontSize = 12.sp, color = TextPrimary)
    }
}
