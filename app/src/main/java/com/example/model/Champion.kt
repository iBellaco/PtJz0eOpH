package com.example.model

import kotlinx.serialization.Serializable

@Serializable
enum class LaneRole(val displayName: String, val shortName: String) {
    TOP("Línea de Barón", "Top"),
    JUNGLE("Jungla", "Jungla"),
    MID("Línea Central", "Mid"),
    ADC("Línea de Dragón", "Dúo"),
    SUPPORT("Soporte", "Soporte");

    val iconResId: Int
        get() = when (this) {
            TOP -> com.example.R.drawable.ic_role_baron
            JUNGLE -> com.example.R.drawable.ic_role_jungle
            MID -> com.example.R.drawable.ic_role_mid
            ADC -> com.example.R.drawable.ic_role_dragon
            SUPPORT -> com.example.R.drawable.ic_role_support
        }

    fun getLocalizedName(lang: String): String = when (lang) {
        "pt" -> when (this) {
            TOP -> "Rota do Barão (Topo)"
            JUNGLE -> "Selva"
            MID -> "Rota do Meio"
            ADC -> "Rota do Dragão (Duo)"
            SUPPORT -> "Suporte"
        }
        else -> displayName
    }
}

@Serializable
enum class DamageType(val displayName: String) {
    PHYSICAL("Físico"),
    MAGIC("Mágico"),
    TRUE_HYBRID("Híbrido / Verdadero")
}


@Serializable
data class ChampionSkill(
    val slot: String = "", // "P", "1", "2", "3", "4"
    val slotName: String = "", // "Pasiva", "Habilidad 1", "Habilidad 2", "Habilidad 3", "Definitiva"
    val name: String = "",
    val nameEn: String = "",
    val namePt: String = "",
    val iconUrl: String = "",
    val description: String = "",
    val descriptionEn: String = "",
    val descriptionPt: String = "",
    val cooldown: String = ""
) {
    fun getLocalizedName(lang: String): String = when (lang) {
        "pt" -> com.example.util.trStr("pt", namePt.ifBlank { name })
        else -> name
    }

    fun getLocalizedDescription(lang: String): String = when (lang) {
        "pt" -> com.example.util.trStr("pt", descriptionPt.ifBlank { description })
        else -> description
    }
}


@Serializable
data class ItemSwap(
    val coreItem: String,
    val coreItemIcon: String,
    val altItem: String,
    val altItemIcon: String,
    val reasonTitle: String,
    val reasonDesc: String,
    val againstWho: String
)

@Serializable
data class ChampionBuild(
    val id: String = "",
    val title: String = "",
    val role: String = "",
    val items: List<String> = emptyList(),
    val coreItems: List<String> = emptyList(),
    val situationalItems: List<String> = emptyList(),
    val runes: String = "",
    val spells: List<String> = emptyList(),
    val bootBase: String = "",
    val bootUpgrade: String = "",
    val situationalBoots: List<String> = emptyList()
)

@Serializable
data class ChampionLaneStats(
    val winRate: Double = Double.NaN,
    val pickRate: Double = Double.NaN,
    val banRate: Double = Double.NaN,
    val winRateDelta: Double = 0.0,
    val pickRateDelta: Double = 0.0,
    val banRateDelta: Double = 0.0,
    /** Tier published for this lane by a region-specific source, when available. */
    val tier: String = ""
)

@Serializable
data class Champion(
    val id: String = "",
    val name: String = "",
    val nameEn: String = "",
    val namePt: String = "",
    val title: String = "",
    val titleEn: String = "",
    val titlePt: String = "",
    val ddragonId: String = "",
    val avatarUrl: String = "",
    val primaryRole: LaneRole = LaneRole.MID,
    val secondaryRoles: List<LaneRole> = emptyList(),
    val tier: String = "B", // "S+", "S", "A+", "A", "B"
    /** Movimiento de categoría en la última sincronización: positivo sube, negativo baja; la magnitud es el número de categorías. */
    val tierMovement: Int = 0,
    val hasRegionalStats: Boolean = true,
    val statsCheckedAt: Long = 0L,
    val winrate24h: Double? = null,
    val winrate12h: Double? = null,
    val historyUsesDailyReports: Boolean = false,
    val history24hAt: Long = 0L,
    val history12hAt: Long = 0L,
    val has24hComparison: Boolean = false,
    val winrate: Double = 50.0, // e.g. 53.8
    val pickRate: Double = 0.0,
    val banRate: Double = 0.0,
    val winrateDelta: Double = 0.0, // vs. ayer (+0.3%, -0.2%)
    val pickRateDelta: Double = 0.0,
    val banRateDelta: Double = 0.0,
    val laneStats: Map<String, ChampionLaneStats> = emptyMap(),
    val cnTier: String = "", // Clasificación heredada del catálogo; la vista China usa el feed vivo.
    val damageType: DamageType = DamageType.PHYSICAL,
    val summary: String = "",
    val advantageAgainst: List<String> = emptyList(),
    val counteredBy: List<String> = emptyList(),
    val synergies: List<String> = emptyList(),
    val tacticalAdvice: String = "",
    val recommendedRunes: String = "",
    val runeTreeDetails: String = "",
    val primaryRuneIconUrl: String = "",
    val recommendedSpells: List<String> = emptyList(),
    val spellsIcons: List<String> = emptyList(),
    val coreItems: List<String> = emptyList(),
    val coreItemsIcons: List<String> = emptyList(),
    val situationalItems: List<String> = emptyList(),
    val situationalItemsIcons: List<String> = emptyList(),
    val build2Runes: String = "",
    val build2Spells: List<String> = emptyList(),
    val itemSwaps: List<ItemSwap> = emptyList(),
    val skillOrder: String = "",
    val skills: List<ChampionSkill> = emptyList(),
    val isRanged: Boolean = false,
    val isFrontline: Boolean = false,
    val wildRiftFireUrl: String = "https://www.wildriftfire.com/tier-list",
    val wrMetaUrl: String = "https://wr-meta.com/",
    val wildRiftCoreUrl: String = "https://wildriftcore.com/es/",
    val bestBuildWrUrl: String = "https://bestbuildwr.com/"
    , val builds: List<ChampionBuild> = emptyList()
) {
    fun getLocalAvatarUri(): String = "file:///android_asset/champions/$id.png"

    fun getLocalizedName(lang: String): String = when (lang) {
        "pt" -> com.example.util.trStr("pt", namePt.ifBlank { name })
        else -> name
    }

    fun getLocalizedTitle(lang: String): String = when (lang) {
        "pt" -> com.example.util.trStr("pt", titlePt.ifBlank { title })
        else -> title
    }

    fun getLocalizedSummary(lang: String): String = when (lang) {
        "pt" -> com.example.util.trStr("pt", summary)
        else -> summary
    }
}

@Serializable
data class WildRiftItem(
    val id: String,
    val name: String,
    val nameEn: String = "",
    val namePt: String = "",
    val category: String,
    val goldCost: Int,
    val stats: String,
    val statsEn: String = "",
    val statsPt: String = "",
    val passive: String,
    val passiveEn: String = "",
    val passivePt: String = "",
    val coachTip: String = "",
    val coachTipEn: String = "",
    val coachTipPt: String = "",
    val iconUrl: String,
    val color: String = "",
    val evolvesFrom: String = ""
) {
    /** Etiqueta estable para mostrar el catálogo sin cambiar las claves de filtrado internas. */
    val displayCategory: String
        get() = if (category.equals("Defensa", ignoreCase = true)) {
            "Objetos Defensivos"
        } else {
            category
        }

    val isEvolution: Boolean
        get() = evolvesFrom.isNotBlank() || goldCost == 0
    fun getLocalizedName(lang: String): String = when (lang) {
        "pt" -> com.example.util.trStr("pt", namePt.ifBlank { name })
        else -> name
    }

    fun getLocalizedStats(lang: String): String = when (lang) {
        "pt" -> com.example.util.trStr("pt", statsPt.ifBlank { stats })
        else -> stats
    }

    fun getLocalizedPassive(lang: String): String = when (lang) {
        "pt" -> com.example.util.trStr("pt", passivePt.ifBlank { passive })
        else -> passive
    }

    fun getLocalizedCoachTip(lang: String): String = when (lang) {
        "pt" -> com.example.util.trStr("pt", coachTipPt.ifBlank { coachTip })
        else -> coachTip
    }

    fun getStatsList(lang: String): List<String> {
        val raw = getLocalizedStats(lang)
        if (raw.isBlank()) return emptyList()
        return raw.split(Regex("[•\n]"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
    }

    fun getThemeColor(): androidx.compose.ui.graphics.Color = when (color) {
        "red" -> androidx.compose.ui.graphics.Color(0xFFE53935)
        "orange" -> androidx.compose.ui.graphics.Color(0xFFFF7A00)
        "blue" -> androidx.compose.ui.graphics.Color(0xFF29B6F6)
        "green" -> androidx.compose.ui.graphics.Color(0xFF66BB6A)
        "purple" -> androidx.compose.ui.graphics.Color(0xFFAB47BC)
        "yellow" -> androidx.compose.ui.graphics.Color(0xFFFFD54F)
        else -> androidx.compose.ui.graphics.Color(0xFFC8AA6E)
    }
}

@Serializable
data class SummonerSpellItem(
    val id: String,
    val name: String,
    val nameEn: String = "",
    val namePt: String = "",
    val cooldown: String,
    val iconUrl: String,
    val description: String,
    val descriptionEn: String = "",
    val descriptionPt: String = "",
    val category: String = "Hechizos"
) {
    fun getLocalizedName(lang: String): String = when (lang) {
        "pt" -> com.example.util.trStr("pt", namePt.ifBlank { name })
        else -> name
    }

    fun getLocalizedDescription(lang: String): String = when (lang) {
        "pt" -> com.example.util.trStr("pt", descriptionPt.ifBlank { description })
        else -> description
    }
}

@Serializable
data class RuneItem(
    val id: String,
    val name: String,
    val nameEn: String = "",
    val namePt: String = "",
    val category: String, // "Clave", "Dominación", "Precisión", "Valor", "Inspiración"
    val iconUrl: String,
    val description: String,
    val descriptionEn: String = "",
    val descriptionPt: String = ""
) {
    fun getLocalizedName(lang: String): String = when (lang) {
        "pt" -> com.example.util.trStr("pt", namePt.ifBlank { name })
        else -> name
    }

    fun getLocalizedDescription(lang: String): String = when (lang) {
        "pt" -> com.example.util.trStr("pt", descriptionPt.ifBlank { description })
        else -> description
    }
}

@Serializable
data class MapObjectiveItem(
    val id: String,
    val name: String,
    val nameEn: String = "",
    val namePt: String = "",
    val spawnTime: String,
    val respawnTime: String,
    val iconUrl: String,
    val buffDescription: String,
    val tactics: String
)

@Serializable
data class DraftSlot(
    val champion: Champion,
    val assignedRole: LaneRole = champion.primaryRole,
    val confidence: Int? = null,
    val summonerName: String? = null,
    val spells: List<String> = emptyList()
)

@Serializable
data class DraftAnalysisResult(
    val physicalDamagePercent: Int,
    val magicDamagePercent: Int,
    val trueDamagePercent: Int,
    val allyPhysicalDamagePercent: Int = 0,
    val allyMagicDamagePercent: Int = 0,
    val allyTrueDamagePercent: Int = 0,
    val allyCompositionWarning: String? = null,
    val frontlineStatus: String,
    val directMatchupWarning: String?,
    val directCounterBestPick: String?,
    val isFirstPickMode: Boolean = false,
    val bestOverallPick: DraftRecommendation? = null,
    val recommendations: List<DraftRecommendation>,
    /** Build calculated for the champion already assigned to the user's lane. */
    val draftBuild: DraftBuildPlan? = null,
    /** Context-specific plans shown inside the selected champion detail. */
    val draftBuilds: DraftBuildPlanBundle = DraftBuildPlanBundle()
)

/** A single, draft-specific plan. Names are resolved from the in-app catalogs before display. */
@Serializable
data class DraftBuildPlan(
    val title: String,
    val coreItems: List<String> = emptyList(),
    val situationalItems: List<String> = emptyList(),
    val runes: List<String> = emptyList(),
    val spells: List<String> = emptyList(),
    val reasons: List<String> = emptyList(),
    /** Champions used to calculate this plan, kept visible so the user can verify its scope. */
    val matchupChampions: List<String> = emptyList(),
    /** Situational catalog items mapped to the drafted champions that triggered them. */
    val situationalAgainst: Map<String, List<String>> = emptyMap(),
    /** Ally picks that make a protective support option more valuable in this draft. */
    val situationalWith: Map<String, List<String>> = emptyMap(),
    val boots: String? = null,
    /**
     * Concrete changes made by the confirmed draft.  Keeping the triggering
     * champions alongside each choice lets the interface explain the change
     * instead of showing a generic list of objects or runes.
     */
    val adjustments: List<DraftBuildAdjustment> = emptyList()
)

@Serializable
enum class DraftBuildAdjustmentKind { ITEM, BOOTS, RUNE }

@Serializable
data class DraftBuildAdjustment(
    val kind: DraftBuildAdjustmentKind,
    val choice: String,
    val against: List<String> = emptyList(),
    val with: List<String> = emptyList(),
    val reason: String = ""
)

/** Separate plans prevent a lane matchup from being confused with a team-wide plan. */
@Serializable
data class DraftBuildPlanBundle(
    val oneVsOne: DraftBuildPlan? = null,
    val fullTeam: DraftBuildPlan? = null,
    val general: DraftBuildPlan? = null
) {
    fun preferred(): DraftBuildPlan? = fullTeam ?: oneVsOne ?: general
}

@Serializable
data class DraftRecommendation(
    val champion: Champion,
    val estimatedWinrate: Double,
    val advantageBadge: String,
    val tacticalReason: String,
    val runes: String,
    val synergyDetails: String = "",
    val counterDetails: String = "",
    val draftFitScore: Double = estimatedWinrate,
    val draftBuild: DraftBuildPlan? = null,
    val draftBuilds: DraftBuildPlanBundle = DraftBuildPlanBundle()
)

@Serializable
data class MetaDataSource(
    val id: String,
    val name: String,
    val nameEn: String = "",
    val namePt: String = "",
    val description: String,
    val descriptionEn: String = "",
    val descriptionPt: String = "",
    val url: String,
    val focusArea: String,
    val badge: String = "Sincronizado"
)
