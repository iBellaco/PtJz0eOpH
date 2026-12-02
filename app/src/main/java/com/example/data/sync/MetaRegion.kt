package com.example.data.sync

import java.util.Locale

/**
 * Competitive datasets shown by the tier list.
 *
 * Global is the default live dataset. China is a separate live dataset backed
 * by the official mainland Tencent feed and is never fused with Global rates.
 */
object MetaRegion {
    const val DEFAULT = "GLOBAL"
    const val EU = "EU"
    const val NA = "NA"
    const val SEA = "SEA"
    const val CHINA = "CHINA"

    /** Rank brackets published by the mainland Tencent feed. */
    data class ChinaEloOption(val id: String, val label: String)

    val chinaEloOptions = listOf(
        ChinaEloOption("1", "Diamante+"),
        ChinaEloOption("2", "Maestro+"),
        ChinaEloOption("3", "Retador"),
        ChinaEloOption("4", "Global")
    )

    const val DEFAULT_CHINA_ELO = "1"

    /** Regions with current server-specific boards published by WrTrueMeta. */
    val WR_TRUE_META_REGIONS = listOf(EU, NA, SEA)

    val available = listOf(DEFAULT, EU, NA, SEA, CHINA)

    /** Regions exposed by the production tier-list selector. */
    val tierListSelectorRegions = listOf(DEFAULT, CHINA)

    fun normalize(value: String?): String = when (value.orEmpty().trim().uppercase(Locale.ROOT)) {
        EU, "EUROPE", "EUW" -> EU
        NA, "NORTH_AMERICA", "NORTH AMERICA" -> NA
        SEA, "SEA_SERVER", "SOUTHEAST_ASIA", "SOUTHEAST ASIA" -> SEA
        CHINA, "CN", "ASIA", "ASIA_CN", "CHINESE", "CHINA_LOCAL" -> CHINA
        else -> DEFAULT
    }

    fun label(region: String): String = when (normalize(region)) {
        EU -> "EU"
        NA -> "NA"
        SEA -> "SEA"
        CHINA -> "China"
        else -> "Global"
    }

    fun isWrTrueMeta(region: String): Boolean = normalize(region) in WR_TRUE_META_REGIONS

    /** WrTrueMeta publishes a reliable current win rate, but not pick/ban rates. */
    fun acceptsWinRateOnly(region: String): Boolean = isWrTrueMeta(region)

    fun chinaEloLabel(id: String): String = chinaEloOptions.firstOrNull { it.id == id }?.label
        ?: chinaEloOptions.first().label

    fun normalizeChinaElo(id: String?): String = chinaEloOptions.firstOrNull { it.id == id }?.id
        ?: DEFAULT_CHINA_ELO

    fun hasLiveRateStats(region: String): Boolean = normalize(region) in
        (setOf(DEFAULT, CHINA) + WR_TRUE_META_REGIONS)
}
