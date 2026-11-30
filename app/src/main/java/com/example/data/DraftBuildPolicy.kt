package com.example.data

import com.example.model.Champion
import com.example.model.DamageType
import com.example.model.DraftBuildAdjustment
import com.example.model.DraftBuildAdjustmentKind
import com.example.model.DraftBuildPlan
import com.example.model.LaneRole

enum class DraftBuildContext { GENERAL, ONE_VS_ONE, FULL_TEAM }

/**
 * Selects one build for the current draft. Every value returned by this policy is
 * first looked up in the local Coach catalogs, so a missing or stale catalog entry
 * is simply omitted instead of becoming a made-up item, rune, or spell.
 */
object DraftBuildPolicy {
    private val healingThreats = setOf(
        "aatrox", "drmundo", "fiddlesticks", "nami", "olaf", "soraka", "sona",
        "swain", "samira", "vladimir", "warwick", "yuumi"
    )
    private val shieldThreats = setOf(
        "braum", "janna", "karma", "lulu", "lux", "milio", "shen", "sett"
    )
    private val assassinThreats = setOf(
        "akali", "diana", "evelynn", "fizz", "katarina", "kayn", "khazix",
        "talon", "zed", "pyke"
    )
    private val burstThreats = assassinThreats + setOf(
        "annie", "aurelionsol", "brand", "kassadin", "syndra", "veigar", "zoe", "samira"
    )
    private val carryIds = setOf(
        "caitlyn", "draven", "ezreal", "jinx", "kaisa", "kalista", "kogmaw", "lucian",
        "missfortune", "nilah", "samira", "sivir", "smolder", "tristana", "twitch",
        "vayne", "varus", "xayah", "zeri"
    )

    /*
     * These are item identities, not a second generic build catalog.  A match only
     * reorders an item that the selected champion and lane already publish as an
     * allowed situational option.
     */
    private val antiHealingItemIds = setOf(
        "morellonomicon", "mortal_reminder", "thornmail", "chempunk_chainsword"
    )
    private val antiShieldItemIds = setOf("oceanid_s_trident", "serpent_s_fang")
    private val antiFrontlineItemIds = setOf(
        "void_staff", "lord_dominik_s_regards", "blade_of_the_ruined_king",
        "liandry_s_torment", "black_cleaver", "serylda_s_grudge", "terminus",
        "divine_sunderer", "riftmaker"
    )
    private val magicProtectionItemIds = setOf(
        "maw_of_malmortius", "force_of_nature", "banshees_veil", "wits_end"
    )
    private val physicalProtectionItemIds = setOf(
        "thornmail", "frozen_heart", "randuin_s_omen", "death_s_dance"
    )
    private val burstProtectionItemIds = setOf(
        "guardian_angel", "zhonya_s_hourglass", "immortal_shieldbow", "sterak_s_gage",
        "crown_of_the_shattered_queen", "edge_of_night", "death_s_dance",
        "locket_of_the_iron_solari"
    )
    private val carryProtectionItemIds = setOf(
        "knight_s_vow", "zeke_s_convergence", "ardent_censer", "mikael_s_blessing",
        "locket_of_the_iron_solari"
    )

    private data class DraftItemMatch(
        val against: List<Champion> = emptyList(),
        val with: List<Champion> = emptyList(),
        val specificity: Int = 0
    )

    private data class RankedDraftItem(
        val name: String,
        val originalIndex: Int,
        val match: DraftItemMatch,
        val priority: Int
    )

    private fun championKey(champion: Champion): String = champion.id
        .lowercase()
        .replace("_", "")
        .replace("-", "")

    private fun isCarry(champion: Champion): Boolean =
        champion.primaryRole == LaneRole.ADC || championKey(champion) in carryIds

    private fun uniqueChampions(champions: List<Champion>): List<Champion> =
        champions.distinctBy(::championKey)

    private fun itemMatch(
        champion: Champion,
        role: LaneRole,
        itemName: String,
        healingRivals: List<Champion>,
        shieldRivals: List<Champion>,
        frontlineRivals: List<Champion>,
        magicRivals: List<Champion>,
        physicalRivals: List<Champion>,
        burstRivals: List<Champion>,
        controlRivals: List<Champion>,
        carryAllies: List<Champion>
    ): DraftItemMatch {
        val itemId = WildRiftItemsData.getItemByName(itemName)?.id.orEmpty()
        var specificity = 0
        val against = buildList {
            if (itemId in antiHealingItemIds) {
                addAll(healingRivals)
                specificity = maxOf(specificity, 220)
            }
            if (itemId in antiShieldItemIds) {
                addAll(shieldRivals)
                specificity = maxOf(specificity, 210)
            }
            if (itemId in antiFrontlineItemIds) {
                addAll(frontlineRivals)
                specificity = maxOf(specificity, 200)
            }
            if (itemId in magicProtectionItemIds) {
                addAll(magicRivals)
                specificity = maxOf(specificity, 130)
            }
            if (itemId in physicalProtectionItemIds && (champion.isFrontline || role == LaneRole.SUPPORT)) {
                addAll(physicalRivals)
                specificity = maxOf(specificity, 130)
            }
            if (itemId in burstProtectionItemIds) {
                addAll(burstRivals)
                specificity = maxOf(specificity, 180)
            }
            if (itemId == "mikael_s_blessing") {
                addAll(controlRivals)
                specificity = maxOf(specificity, 190)
            }
        }.let(::uniqueChampions)
        val with = if (role == LaneRole.SUPPORT && itemId in carryProtectionItemIds) {
            specificity = maxOf(specificity, 170)
            uniqueChampions(carryAllies)
        } else {
            emptyList()
        }
        return DraftItemMatch(against = against, with = with, specificity = specificity)
    }

    private fun itemPriority(match: DraftItemMatch, laneOpponent: Champion?): Int {
        if (match.against.isEmpty() && match.with.isEmpty()) return 0
        val laneKey = laneOpponent?.let(::championKey)
        val directLaneResponse = laneKey != null && match.against.any { championKey(it) == laneKey }
        return match.specificity + (match.against.size * 12) + (match.with.size * 10) + if (directLaneResponse) 40 else 0
    }

    private fun spell(vararg names: String): List<String> = names.mapNotNull { name ->
        WildRiftSpellsAndRunes.getSpellByName(name)?.name
    }

    private fun resolveItems(names: List<String>): List<String> = names.mapNotNull { raw ->
        WildRiftItemsData.getItemByName(raw)?.name
    }.distinctBy { it.lowercase() }

    private fun resolveRunes(names: List<String>): List<String> = names.mapNotNull { raw ->
        WildRiftSpellsAndRunes.getRuneByName(raw)?.name
    }.distinctBy { it.lowercase() }

    private fun resolveSpells(names: List<String>): List<String> = names.mapNotNull { raw ->
        WildRiftSpellsAndRunes.getSpellByName(raw)?.name
    }.distinctBy { it.lowercase() }

    private fun parseChampionRunes(champion: Champion): List<String> =
        (listOf(champion.recommendedRunes) + champion.runeTreeDetails.split("•", ","))
            .flatMap { it.split(",", "/", "|") }
            .map { it.replace(Regex("\\s*\\(.*?\\)"), "").trim() }
            .map { if (WildRiftSpellsAndRunes.getRuneByName(it) != null) it else it.substringAfter(": ", it) }
            .filter { it.isNotBlank() }

    private fun parseChampionSpells(champion: Champion): List<String> = champion.recommendedSpells
        .flatMap { it.split("+", ",", "/") }
        .map { it.trim() }
        .filter { it.isNotBlank() }

    private val supportQuestItems = setOf("hoz espectral", "escudo reliquia", "guadaña de la niebla negra", "baluarte de la montaña")

    private fun validRunePage(names: List<String>): Boolean = com.example.util.BuildChoiceRules.validRunePage(
        names.map { com.example.util.BuildChoiceRules.RuneChoice(it, WildRiftSpellsAndRunes.getRuneByName(it)?.category.orEmpty()) })

    private fun supportStarter(champion: Champion): String? {
        val tankLike = champion.isFrontline || champion.id in setOf("nautilus", "leona", "alistar", "braum", "thresh")
        return WildRiftItemsData.getItemByName(if (tankLike) "Escudo reliquia" else "Hoz espectral")?.name
    }

    private val immobilizers = setOf("leona", "nautilus", "morgana", "lux", "maokai", "amumu", "sejuani", "veigar", "ashe")

    private fun titleFor(
        champion: Champion,
        role: LaneRole,
        hasHealing: Boolean,
        hasShields: Boolean,
        hasTanks: Boolean,
        hasAssassins: Boolean,
        blindPick: Boolean,
        lang: String,
        context: DraftBuildContext
    ): String {
        val focus = when {
            hasHealing -> if (lang == "pt") "Resposta anti-cura" else "Respuesta anti-curación"
            hasShields -> if (lang == "pt") "Resposta a escudos" else "Respuesta anti-escudos"
            hasTanks -> if (lang == "pt") "Pressão contra tanques" else "Presión contra tanques"
            hasAssassins -> if (lang == "pt") "Proteção contra assassinos" else "Protección contra asesinos"
            blindPick -> if (lang == "pt") "Plano seguro de Blind Pick" else "Plan seguro de Blind Pick"
            else -> if (lang == "pt") "Plano de composição" else "Plan de composición"
        }
        val contextLabel = when (context) {
            DraftBuildContext.ONE_VS_ONE -> if (lang == "pt") "Confronto 1v1" else "Enfrentamiento 1v1"
            DraftBuildContext.FULL_TEAM -> if (lang == "pt") "Composição completa" else "Composición completa"
            DraftBuildContext.GENERAL -> ""
        }
        return listOf("${champion.getLocalizedName(lang)} • ${role.getLocalizedName(lang)}", contextLabel, focus)
            .filter { it.isNotBlank() }
            .joinToString(" • ")
    }

    private fun reason(es: String, pt: String, lang: String): String = if (lang == "pt") pt else es

    fun create(
        champion: Champion,
        role: LaneRole,
        allies: List<Champion>,
        enemies: List<Champion>,
        blindPick: Boolean = false,
        lang: String = "es",
        context: DraftBuildContext = DraftBuildContext.GENERAL,
        laneOpponent: Champion? = null
    ): DraftBuildPlan {
        val rivals = (enemies + listOfNotNull(laneOpponent))
            .filter { it.id.isNotBlank() && it.id != "empty" }.let(::uniqueChampions)
        val activeAllies = allies
            .filter { it.id.isNotBlank() && it.id != "empty" && championKey(it) != championKey(champion) }
            .let(::uniqueChampions)
        val healingRivals = rivals.filter { championKey(it) in healingThreats }
        val shieldRivals = rivals.filter { championKey(it) in shieldThreats }
        val frontlineRivals = rivals.filter { it.isFrontline }
        val assassinRivals = rivals.filter { championKey(it) in assassinThreats }
        val burstRivals = rivals.filter { championKey(it) in burstThreats }
        val magicRivals = rivals.filter { it.damageType == DamageType.MAGIC }
        val physicalRivals = rivals.filter { it.damageType == DamageType.PHYSICAL }
        val controlRivals = rivals.filter { championKey(it) in immobilizers }
        val carryAllies = activeAllies.filter(::isCarry)
        val hasHealing = healingRivals.isNotEmpty()
        val hasShields = shieldRivals.isNotEmpty()
        val hasTanks = frontlineRivals.isNotEmpty()
        val hasAssassins = assassinRivals.isNotEmpty()
        val isPhysical = champion.damageType == DamageType.PHYSICAL
        val damage = DraftDamagePolicy.composition(rivals)
        val mostlyMagic = rivals.size >= 2 && damage[1] >= 70
        val mostlyPhysical = rivals.size >= 2 && damage[0] >= 70
        val directLaneControl = laneOpponent?.let(::championKey)?.let(immobilizers::contains) == true
        val directLaneBurst = laneOpponent?.let(::championKey)?.let(burstThreats::contains) == true
        val heavyControl = controlRivals.size >= 2 || directLaneControl
        val protectCarry = role == LaneRole.SUPPORT && carryAllies.isNotEmpty() && burstRivals.isNotEmpty()

        // Prefer the champion's explicit lane build. Never invent a generic physical top
        // build for a mage, or combine two support quests to fill empty slots.
        val laneBuild = champion.builds.firstOrNull { it.role.equals(role.name, true) }
        val catalogChampionCore = resolveItems(laneBuild?.coreItems?.takeIf { it.isNotEmpty() }
            ?: champion.coreItems.takeIf { role == champion.primaryRole }.orEmpty())
        val core = buildList {
            if (role == LaneRole.SUPPORT) {
                (catalogChampionCore.firstOrNull { it.equals("Hoz espectral", true) || it.equals("Escudo reliquia", true) }
                    ?: supportStarter(champion))?.let(::add)
            }
            addAll(catalogChampionCore.filterNot { it.lowercase() in supportQuestItems })
        }.distinctBy { it.lowercase() }.take(3)

        // The catalog remains the source of truth. The current draft can only
        // surface an authored situational choice when a confirmed champion
        // actually triggers it; it never injects a generic item merely because
        // another champion was selected.
        val rankedSituational = resolveItems(laneBuild?.situationalItems ?: champion.situationalItems)
            .filterNot { it.lowercase() in supportQuestItems }
            .filterNot { it.lowercase() in core.map(String::lowercase) }
            .mapIndexed { originalIndex, item ->
                val match = itemMatch(
                    champion = champion,
                    role = role,
                    itemName = item,
                    healingRivals = healingRivals,
                    shieldRivals = shieldRivals,
                    frontlineRivals = frontlineRivals,
                    magicRivals = magicRivals,
                    physicalRivals = physicalRivals,
                    burstRivals = burstRivals,
                    controlRivals = controlRivals,
                    carryAllies = carryAllies
                )
                RankedDraftItem(item, originalIndex, match, itemPriority(match, laneOpponent))
            }
            .sortedWith(compareByDescending<RankedDraftItem> { it.priority }.thenBy { it.originalIndex })
        val selectedSituational = rankedSituational
            .filter { it.match.against.isNotEmpty() || it.match.with.isNotEmpty() }
            .take(3)
        val situational = selectedSituational.map { it.name }
        val situationalAgainst: Map<String, List<String>> = selectedSituational
            .filter { it.match.against.isNotEmpty() }
            .associate { ranked ->
                ranked.name to ranked.match.against.map { it.getLocalizedName(lang) }.distinct()
            }
        val situationalWith: Map<String, List<String>> = selectedSituational
            .filter { it.match.with.isNotEmpty() }
            .associate { ranked ->
                ranked.name to ranked.match.with.map { it.getLocalizedName(lang) }.distinct()
            }

        val runesFromChampion = resolveRunes(laneBuild?.runes?.takeIf { it.isNotBlank() }?.split(",")?.map { it.trim() }
            ?: parseChampionRunes(champion))
        val baseRunes = runesFromChampion.takeIf(::validRunePage).orEmpty()
        val situationalRune = when {
            heavyControl -> "Perseverancia"
            directLaneBurst || hasAssassins -> "Revestimiento de Huesos"
            laneOpponent?.isRanged == true && !champion.isRanged && role != LaneRole.JUNGLE -> "Fuerzas Renovadas"
            hasTanks && champion.isRanged -> "Derribado"
            else -> null
        }
        // Slot four is the off-branch rune. Keep the authored page if the swap is illegal.
        val runes = if (baseRunes.isNotEmpty() && situationalRune != null) {
            (baseRunes.take(4) + situationalRune).takeIf(::validRunePage) ?: baseRunes
        } else baseRunes
        val runeTargets = when {
            heavyControl -> controlRivals
            directLaneBurst -> listOfNotNull(laneOpponent).filter { championKey(it) in burstThreats }
                .ifEmpty { burstRivals }
            hasAssassins -> assassinRivals
            laneOpponent?.isRanged == true && !champion.isRanged && role != LaneRole.JUNGLE -> listOfNotNull(laneOpponent)
            hasTanks && champion.isRanged -> frontlineRivals
            else -> emptyList()
        }.let(::uniqueChampions)
        val baseBoot = laneBuild?.bootBase?.let { WildRiftItemsData.getItemByName(it)?.name }
        val prefersMercury = mostlyMagic || heavyControl || laneOpponent?.damageType == DamageType.MAGIC
        val prefersArmor = mostlyPhysical || laneOpponent?.damageType == DamageType.PHYSICAL
        val preferredBoot = when {
            prefersMercury -> "Botas de mercurio"
            prefersArmor -> "Botas blindadas"
            else -> null
        }
        val boots = resolveItems(laneBuild?.situationalBoots.orEmpty()).firstOrNull { it.equals(preferredBoot, true) } ?: baseBoot
        val bootTargets = when {
            prefersMercury -> uniqueChampions(
                listOfNotNull(laneOpponent).filter { it.damageType == DamageType.MAGIC || championKey(it) in immobilizers } +
                    magicRivals + controlRivals
            )
            prefersArmor -> uniqueChampions(
                listOfNotNull(laneOpponent).filter { it.damageType == DamageType.PHYSICAL } + physicalRivals
            )
            else -> emptyList()
        }

        val championSpells = resolveSpells(laneBuild?.spells ?: parseChampionSpells(champion))
        val spells = when (role) {
            // Aplastar is mandatory for every jungler.  Put it first before using
            // any authored second spell so an old creator record cannot displace it.
            LaneRole.JUNGLE -> (spell("Castigo", "Aplastar") + championSpells + spell("Destello"))
                .distinctBy { it.lowercase() }
                .take(2)
            LaneRole.SUPPORT -> {
                val second = if (hasAssassins || directLaneBurst) "Extenuación" else "Prender"
                (spell("Destello", second) + championSpells).distinctBy { it.lowercase() }.take(2)
            }
            else -> (championSpells + spell("Destello", if (hasAssassins || directLaneBurst) "Extenuación" else "Prender"))
                .distinctBy { it.lowercase() }.take(2)
        }

        val adjustments = buildList {
            selectedSituational.forEach { ranked ->
                add(
                    DraftBuildAdjustment(
                        kind = DraftBuildAdjustmentKind.ITEM,
                        choice = ranked.name,
                        against = ranked.match.against.map { it.getLocalizedName(lang) }.distinct(),
                        with = ranked.match.with.map { it.getLocalizedName(lang) }.distinct()
                    )
                )
            }
            if (!boots.isNullOrBlank() && !boots.equals(baseBoot, ignoreCase = true)) {
                add(
                    DraftBuildAdjustment(
                        kind = DraftBuildAdjustmentKind.BOOTS,
                        choice = boots,
                        against = bootTargets.map { it.getLocalizedName(lang) }.distinct()
                    )
                )
            }
            if (runes != baseRunes && !situationalRune.isNullOrBlank()) {
                add(
                    DraftBuildAdjustment(
                        kind = DraftBuildAdjustmentKind.RUNE,
                        choice = situationalRune,
                        against = runeTargets.map { it.getLocalizedName(lang) }.distinct()
                    )
                )
            }
        }

        val reasons = buildList {
            val priorityRivals = selectedSituational.flatMap { it.match.against }.let(::uniqueChampions)
            val priorityAllies = selectedSituational.flatMap { it.match.with }.let(::uniqueChampions)
            if (priorityRivals.isNotEmpty()) {
                val names = priorityRivals.take(4).joinToString { it.getLocalizedName(lang) }
                add(reason(
                    "Las opciones situacionales se reordenan por las selecciones rivales: $names.",
                    "As opções situacionais são reordenadas pelas escolhas inimigas: $names.",
                    lang
                ))
            }
            if (priorityAllies.isNotEmpty()) {
                val names = priorityAllies.take(3).joinToString { it.getLocalizedName(lang) }
                add(reason(
                    "La protección se prioriza por tu aliado seleccionado: $names.",
                    "A proteção é priorizada pelo aliado escolhido: $names.",
                    lang
                ))
            }
            if (runes != baseRunes && runeTargets.isNotEmpty()) {
                val names = runeTargets.take(3).joinToString { it.getLocalizedName(lang) }
                add(reason(
                    "$situationalRune se activa contra $names.",
                    "$situationalRune é ativada contra $names.",
                    lang
                ))
            }
            if (boots != baseBoot && bootTargets.isNotEmpty()) {
                val names = bootTargets.take(3).joinToString { it.getLocalizedName(lang) }
                add(if (prefersMercury)
                    reason("$boots se priorizan contra $names.", "$boots são priorizadas contra $names.", lang)
                    else reason("$boots se priorizan contra $names.", "$boots são priorizadas contra $names.", lang))
            }
            if (protectCarry) add(reason("Reserva protección para tu tirador cuando entre una amenaza explosiva rival.", "Reserve proteção para seu atirador quando entrar uma ameaça explosiva inimiga.", lang))
            if (core.size < 3 || runes.isEmpty()) add(reason("Base incompleta para este campeón y línea: revisa sus builds; no se rellenan huecos con opciones genéricas.", "Base incompleta para este campeão e rota: confira suas builds; as lacunas não são preenchidas com opções genéricas.", lang))
            if (hasHealing) add(reason("Si la curación decide los combates, coordina quién puede aplicar anti-curación de forma constante sin retrasar su pico esencial.", "Se a cura decide as lutas, combinem quem pode aplicar anti-cura de forma constante sem atrasar seu pico essencial.", lang))
            if (hasShields) add(reason("Si los escudos absorben tu ventana de daño, compara una opción anti-escudos compatible con retrasar tu objeto principal.", "Se os escudos absorvem sua janela de dano, compare uma opção anti-escudos compatível com o atraso do seu item principal.", lang))
            if (hasTanks) add(reason("Confirma las resistencias compradas antes de priorizar penetración; vida y resistencia no requieren la misma respuesta.", "Confirme as resistências compradas antes de priorizar penetração; vida e resistência não exigem a mesma resposta.", lang))
            if (hasAssassins) add(reason("Prioriza supervivencia y control del ritmo contra entradas explosivas.", "Prioriza sobrevivência e controle do ritmo contra entradas explosivas.", lang))
            if (allies.any { it.isFrontline } && champion.isRanged) add(reason("Aprovecha la primera línea aliada para jugar a distancia.", "Aproveita a linha de frente aliada para jogar à distância.", lang))
            if (isPhysical && !hasHealing && !hasTanks && !hasAssassins && !hasShields) add(reason("Mantiene el pico de poder propio del campeón y su función principal.", "Mantém o pico de poder do campeão e sua função principal.", lang))
        }

        return DraftBuildPlan(
            title = titleFor(champion, role, hasHealing, hasShields, hasTanks, hasAssassins, blindPick, lang, context),
            coreItems = core,
            situationalItems = situational,
            runes = runes,
            spells = spells,
            reasons = reasons,
            matchupChampions = rivals.map { it.getLocalizedName(lang) },
            situationalAgainst = situationalAgainst,
            situationalWith = situationalWith,
            boots = boots,
            adjustments = adjustments
        )
    }
}
