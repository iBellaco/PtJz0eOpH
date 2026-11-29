package com.example.data

import com.example.model.Champion
import com.example.model.DamageType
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
            .filter { it.id.isNotBlank() && it.id != "empty" }.distinctBy { it.id }
        val ids = rivals.map { it.id.lowercase().replace("_", "") }.toSet()
        val hasHealing = ids.any { it in healingThreats }
        val hasShields = ids.any { it in shieldThreats }
        val hasTanks = rivals.count { it.isFrontline } >= 2
        val hasAssassins = ids.count { it in assassinThreats } >= 1
        val isPhysical = champion.damageType == DamageType.PHYSICAL
        val isMagic = champion.damageType == DamageType.MAGIC
        val damage = DraftDamagePolicy.composition(rivals)
        val mostlyMagic = rivals.size >= 2 && damage[1] >= 70
        val mostlyPhysical = rivals.size >= 2 && damage[0] >= 70
        val heavyControl = ids.count { it in immobilizers } >= 2
        val protectCarry = role == LaneRole.SUPPORT && allies.any { it.id != champion.id && it.primaryRole == LaneRole.ADC } && hasAssassins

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

        val championSituational = resolveItems(laneBuild?.situationalItems ?: champion.situationalItems)
        val situationalCandidates = buildList {
            val threats = buildList {
                if (protectCarry) add("Medallón de los Solari de Hierro")
                if (hasHealing) {
                    if (champion.isFrontline) add("Malla de espinas")
                    add(if (isMagic) "Morellonomicón" else "Recordatorio letal")
                }
                if (hasShields) add(if (isMagic) "Tridente de Oceánida" else "Colmillo de serpiente")
                if (hasTanks) add(if (isMagic) "Bastón del Vacío" else "Recuerdos de Lord Dominik")
                if (hasAssassins) add(if (isMagic) "Reloj de Arena de Zhonya" else "Ángel de la guarda")
                if (mostlyMagic) addAll(listOf("Fauces de Malmortius", "Fuerza de la naturaleza"))
                if (mostlyPhysical && champion.isFrontline) addAll(listOf("Corazón de hielo", "Malla de espinas"))
            }
            // Threats reorder compatible, champion-specific options, not its archetype.
            addAll(resolveItems(threats).filter { it in championSituational })
            addAll(championSituational)
        }
        val situational = resolveItems(situationalCandidates)
            .filterNot { it.lowercase() in supportQuestItems }
            .filterNot { it.lowercase() in core.map(String::lowercase) }
            .take(4)

        val situationalAgainst: Map<String, List<String>> = buildMap<String, List<String>> {
            fun register(item: String, targets: List<Champion>) {
                val resolved = WildRiftItemsData.getItemByName(item)?.name ?: return
                if (resolved !in situational || targets.isEmpty()) return
                val names = targets.map { it.getLocalizedName(lang) }.distinct()
                put(resolved, (this[resolved].orEmpty() + names).distinct())
            }
            val healingRivals = rivals.filter { it.id.lowercase().replace("_", "") in healingThreats }
            val shieldRivals = rivals.filter { it.id.lowercase().replace("_", "") in shieldThreats }
            val assassinRivals = rivals.filter { it.id.lowercase().replace("_", "") in assassinThreats }
            val tankRivals = rivals.filter { it.isFrontline }
            val magicRivals = rivals.filter { it.damageType == DamageType.MAGIC }
            val physicalRivals = rivals.filter { it.damageType == DamageType.PHYSICAL }

            if (protectCarry) register("Medallón de los Solari de Hierro", assassinRivals)
            if (hasHealing) {
                register(if (isMagic) "Morellonomicón" else "Recordatorio letal", healingRivals)
                if (champion.isFrontline) register("Malla de espinas", healingRivals)
            }
            if (hasShields) register(if (isMagic) "Tridente de Oceánida" else "Colmillo de serpiente", shieldRivals)
            if (hasTanks) register(if (isMagic) "Bastón del Vacío" else "Recuerdos de Lord Dominik", tankRivals)
            if (hasAssassins) register(if (isMagic) "Reloj de Arena de Zhonya" else "Ángel de la guarda", assassinRivals)
            if (mostlyMagic) {
                register("Fauces de Malmortius", magicRivals)
                register("Fuerza de la naturaleza", magicRivals)
            }
            if (mostlyPhysical && champion.isFrontline) {
                register("Corazón de hielo", physicalRivals)
                register("Malla de espinas", physicalRivals)
            }
        }

        val runesFromChampion = resolveRunes(laneBuild?.runes?.takeIf { it.isNotBlank() }?.split(",")?.map { it.trim() }
            ?: parseChampionRunes(champion))
        val baseRunes = runesFromChampion.takeIf(::validRunePage).orEmpty()
        val situationalRune = when {
            heavyControl -> "Perseverancia"
            hasAssassins -> "Revestimiento de Huesos"
            laneOpponent?.isRanged == true && !champion.isRanged && role != LaneRole.JUNGLE -> "Fuerzas Renovadas"
            hasTanks && champion.isRanged -> "Derribado"
            else -> null
        }
        // Slot four is the off-branch rune. Keep the authored page if the swap is illegal.
        val runes = if (baseRunes.isNotEmpty() && situationalRune != null) {
            (baseRunes.take(4) + situationalRune).takeIf(::validRunePage) ?: baseRunes
        } else baseRunes
        val baseBoot = laneBuild?.bootBase?.let { WildRiftItemsData.getItemByName(it)?.name }
        val preferredBoot = when {
            mostlyMagic || heavyControl -> "Botas de mercurio"
            mostlyPhysical -> "Botas blindadas"
            else -> null
        }
        val boots = resolveItems(laneBuild?.situationalBoots.orEmpty()).firstOrNull { it.equals(preferredBoot, true) } ?: baseBoot

        val championSpells = resolveSpells(laneBuild?.spells ?: parseChampionSpells(champion))
        val spells = when (role) {
            LaneRole.JUNGLE -> (spell("Destello", "Aplastar") + championSpells).distinctBy { it.lowercase() }.take(2)
            LaneRole.SUPPORT -> {
                val second = if (hasAssassins) "Extenuación" else "Prender"
                (spell("Destello", second) + championSpells).distinctBy { it.lowercase() }.take(2)
            }
            else -> (championSpells + spell("Destello", if (hasAssassins) "Extenuación" else "Prender"))
                .distinctBy { it.lowercase() }.take(2)
        }

        val reasons = buildList {
            if (runes != baseRunes) add(when (situationalRune) {
                "Perseverancia" -> reason("Ajusta la runa secundaria para resistir las inmovilizaciones rivales.", "Ajuste a runa secundária para resistir às imobilizações inimigas.", lang)
                "Revestimiento de Huesos" -> reason("La runa secundaria reduce el daño de los golpes sucesivos de un asesino.", "A runa secundária reduz o dano dos golpes sucessivos de um assassino.", lang)
                "Fuerzas Renovadas" -> reason("La regeneración ayuda a sostener la línea contra el hostigamiento a distancia.", "A regeneração ajuda a sustentar a rota contra a pressão à distância.", lang)
                else -> reason("Aprovecha el daño adicional mientras la primera línea rival conserva mucha vida.", "Aproveite o dano adicional enquanto a linha de frente inimiga ainda tem muita vida.", lang)
            })
            if (boots != baseBoot) add(if (mostlyMagic || heavyControl)
                reason("Prioriza botas de mercurio ante el daño mágico o las inmovilizaciones del rival.", "Priorize os Passos de Mercúrio contra dano mágico ou imobilizações.", lang)
                else reason("Prioriza armadura en las botas ante la composición de daño físico.", "Priorize armadura nas botas contra a composição de dano físico.", lang))
            if (protectCarry) add(reason("Reserva protección para tu tirador cuando entre el asesino rival.", "Reserve proteção para seu atirador quando o assassino inimigo entrar.", lang))
            add(reason("Plan condicionado al draft: no conocemos oro, inventarios ni enfriamientos de la partida.", "Plano condicionado à seleção: não conhecemos ouro, inventários nem recargas da partida.", lang))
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
            boots = boots
        )
    }
}
