package com.example.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import com.example.model.Champion
import com.example.ui.theme.*
import com.example.util.championStatPercent

@Composable
fun ChampionRateLine(champion: Champion, includeWin: Boolean = false,
    includePick: Boolean = true, includeBan: Boolean = true,
    winRate: Double = champion.winrate, pickRate: Double = champion.pickRate,
    banRate: Double = champion.banRate,
    compactLabels: Boolean = false,
    fontSize: TextUnit = 10.sp) {
    val rates = buildList {
        if (includeWin) add(Triple("WR", championStatPercent(champion, winRate, "wr"), HextechGold))
        if (includePick) add(Triple(if (compactLabels) "P" else "Pick", championStatPercent(champion, pickRate, "pick"), HextechCyan))
        if (includeBan) add(Triple(if (compactLabels) "B" else "Ban", championStatPercent(champion, banRate, "ban"), DangerRed))
    }
    Text(buildAnnotatedString {
        rates.forEachIndexed { index, (label, value, color) ->
            if (index > 0) withStyle(SpanStyle(color = TextMuted)) { append(" • ") }
            withStyle(SpanStyle(color = color)) { append("$label: $value") }
        }
    }, fontSize = fontSize, maxLines = 1)
}
