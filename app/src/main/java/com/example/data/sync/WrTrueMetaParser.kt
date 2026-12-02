package com.example.data.sync

import org.json.JSONArray
import org.jsoup.Jsoup
import java.util.Locale

/**
 * Parser for the server boards embedded in wrtruemeta.com/es/tier-list.
 *
 * The page is rendered by Next.js and keeps the published board in the RSC
 * stream instead of a stable HTML table. The stream is decoded as JSON first;
 * then the region array is extracted with a bracket-aware scanner so champion
 * names, URLs and nested player data cannot truncate the board.
 */
object WrTrueMetaParser {
    data class Parsed(
        val tiers: Map<String, String> = emptyMap(),
        val stats: Map<String, ChampionMetaStats> = emptyMap(),
        val roleStats: Map<String, Map<com.example.model.LaneRole, ChampionMetaStats>> = emptyMap()
    )

    fun parse(html: String, source: String): Parsed {
        if (html.isBlank()) return Parsed()
        val marker = regionMarker(source) ?: return Parsed()
        val payload = rscPayload(html)
        val champions = extractArray(payload, marker) ?: return Parsed()
        val tiers = linkedMapOf<String, String>()
        val stats = linkedMapOf<String, ChampionMetaStats>()
        val roles = linkedMapOf<String, MutableMap<com.example.model.LaneRole, ChampionMetaStats>>()

        for (index in 0 until champions.length()) {
            val champion = champions.optJSONObject(index) ?: continue
            val id = RegionalTierParser.canonical(
                champion.optString("slug").ifBlank { champion.optString("name") }
            )
            if (id.length !in 2..30) continue
            val category = normalizeTier(champion.optString("tier"))
            if (category != null) tiers[id] = category

            val winRate = champion.optDouble("wr", Double.NaN)
                .takeIf { it.isFinite() && it in 0.0..100.0 }
            val value = ChampionMetaStats(winRate = winRate, tier = category)
            if (winRate != null) stats[id] = value

            val lane = RegionalTierParser.role(champion.optString("role"))
            if (lane != null && winRate != null) {
                roles.getOrPut(id) { linkedMapOf() }[lane] = value.copy(
                    tier = normalizeTier(champion.optString("tierRole")) ?: category
                )
            }
        }

        return Parsed(tiers, stats, roles.mapValues { it.value.toMap() })
    }

    private fun regionMarker(source: String): String? = when (source.lowercase(Locale.ROOT)) {
        "wrtruemeta_eu" -> "\"champions\":["
        "wrtruemeta_na" -> "\"naChampions\":["
        "wrtruemeta_sea" -> "\"seaChampions\":["
        else -> null
    }

    private fun normalizeTier(value: String): String? = when (value.trim().uppercase(Locale.ROOT)) {
        "GOD", "S+" -> "S+"
        "S" -> "S"
        "A", "A+" -> "A"
        "B" -> "B"
        "C", "D", "ASS", "L" -> "C"
        else -> null
    }

    private fun rscPayload(html: String): String = Jsoup.parse(html).select("script")
        .asSequence()
        .mapNotNull { script ->
            val raw = script.data()
            val push = raw.indexOf("self.__next_f.push(")
            if (push < 0) return@mapNotNull null
            val start = raw.indexOf('[', push)
            val end = raw.lastIndexOf(']')
            if (start < 0 || end <= start) return@mapNotNull null
            runCatching { JSONArray(raw.substring(start, end + 1)).optString(1) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
        }
        .joinToString("\n")

    private fun extractArray(payload: String, marker: String): JSONArray? {
        // The short `champions` key is also used by the site's icon catalog.
        // The last occurrence is the full EU board.
        val markerStart = payload.lastIndexOf(marker)
        if (markerStart < 0) return null
        val start = markerStart + marker.length - 1
        var depth = 0
        var inString = false
        var escaped = false
        var end = -1

        for (index in start until payload.length) {
            val character = payload[index]
            if (inString) {
                if (escaped) escaped = false
                else if (character == '\\') escaped = true
                else if (character == '"') inString = false
                continue
            }
            when (character) {
                '"' -> inString = true
                '[' -> depth++
                ']' -> {
                    depth--
                    if (depth == 0) {
                        end = index + 1
                        break
                    }
                }
            }
        }
        if (end <= start) return null
        return runCatching { JSONArray(payload.substring(start, end)) }.getOrNull()
    }
}
