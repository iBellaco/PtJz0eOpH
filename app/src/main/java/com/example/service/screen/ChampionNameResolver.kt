package com.example.service.screen

import com.example.data.WildRiftRepository
import com.example.model.Champion
import com.example.model.LaneRole
import java.text.Normalizer
import java.util.Locale

object ChampionNameResolver {

    // Palabras reservadas de la UI de Wild Rift que nunca deben confundirse con campeones
    private val UI_IGNORE_WORDS = setOf(
        "jugador", "player", "jogador", "draft", "coach", "tier", "tiers", "champs", "campeon", "campeones",
        "campeao", "campeões", "champion", "champions",
        "equipo", "aliado", "aliados", "enemigo", "enemigos", "rival", "rivales", "victoria", "derrota", "carril", "baron", "barón", "central", "medio",
        "jungla", "duo", "dúo", "soporte", "apoyo", "tirador", "marca", "estelar", "eterna", "maestria", "maestría",
        "nivel", "combatanos", "combatamos", "juntos", "bloquear", "elegir", "seleccion", "selección", "eleccion", "elección", "fase",
        "preseleccion", "preselección", "pre-seleccion", "eligiendo", "esperando", "seleccionando", "escolhendo", "aguardando",
        "selecting", "choosing", "waiting", "bloqueando", "banning", "swap", "cambiar", "trocar", "orden", "turno",
        "ban", "bans", "auto", "scan", "activo", "asistente", "detener", "ajustes", "ajuste", "versus", "vs",
        "tarjeta", "aumento", "usó", "uso", "excelente", "composicion", "composición", "oponentes", "buscando",
        "primera", "segunda", "escolha", "selecao", "seleção", "pick", "picks",
        "destello", "flash", "castigo", "smite", "ignicion", "ignición", "ignite", "prender", "incendiar",
        "curacion", "curación", "cura", "heal", "barrera", "barrier", "extenuacion", "extenuación", "exaustao",
        "exaustão", "exhaust", "fantasmal", "fantasma", "ghost", "claridad", "teletransporte", "teleport",
        "hechizo", "hechizos", "feitiço", "feitiços", "spells", "spell", "tu", "tú", "you", "voce", "você", "yo", "eu"
    )

    // Mapa exhaustivo de nombres de Wild Rift a sus IDs canónicos
    private val KNOWN_CHAMPIONS_MAP = mapOf(
        "aatrox" to "aatrox",
        "ahri" to "ahri",
        "akali" to "akali",
        "akshan" to "akshan",
        "alistar" to "alistar",
        "ambessa" to "ambessa",
        "amumu" to "amumu",
        "annie" to "annie",
        "ashe" to "ashe",
        "aurelion sol" to "aurelion_sol",
        "aurelionsol" to "aurelion_sol",
        "aurora" to "aurora",
        "bard" to "bard",
        "bardo" to "bard",
        "blitzcrank" to "blitzcrank",
        "brand" to "brand",
        "braum" to "braum",
        "caitlyn" to "caitlyn",
        "camille" to "camille",
        "cho'gath" to "cho_gath",
        "chogath" to "cho_gath",
        "corki" to "corki",
        "darius" to "darius",
        "diana" to "diana",
        "dr. mundo" to "dr_mundo",
        "dr mundo" to "dr_mundo",
        "drmundo" to "dr_mundo",
        "mundo" to "dr_mundo",
        "draven" to "draven",
        "ekko" to "ekko",
        "evelynn" to "evelynn",
        "ezreal" to "ezreal",
        "fiddlesticks" to "fiddlesticks",
        "fiora" to "fiora",
        "fizz" to "fizz",
        "galio" to "galio",
        "garen" to "garen",
        "gnar" to "gnar",
        "gragas" to "gragas",
        "graves" to "graves",
        "gwen" to "gwen",
        "hecarim" to "hecarim",
        "heimerdinger" to "heimerdinger",
        "hwei" to "hwei",
        "irelia" to "irelia",
        "janna" to "janna",
        "jarvan iv" to "jarvan_iv",
        "jarvan 4" to "jarvan_iv",
        "jarvan" to "jarvan_iv",
        "jax" to "jax",
        "jack" to "jax",
        "jayce" to "jayce",
        "jhin" to "jhin",
        "jinx" to "jinx",
        "k'sante" to "k_sante",
        "ksante" to "k_sante",
        "kai'sa" to "kai_sa",
        "kaisa" to "kai_sa",
        "kalista" to "kalista",
        "karma" to "karma",
        "kassadin" to "kassadin",
        "katarina" to "katarina",
        "kayle" to "kayle",
        "kayn" to "kayn",
        "kennen" to "kennen",
        "kha'zix" to "kha_zix",
        "khazix" to "kha_zix",
        "kindred" to "kindred",
        "kog'maw" to "kog_maw",
        "kogmaw" to "kog_maw",
        "lee sin" to "lee_sin",
        "leesin" to "lee_sin",
        "leona" to "leona",
        "lillia" to "lillia",
        "lissandra" to "lissandra",
        "lucian" to "lucian",
        "lulu" to "lulu",
        "lux" to "lux",
        "malphite" to "malphite",
        "malzahar" to "malzahar",
        "maokai" to "maokai",
        "master yi" to "master_yi",
        "masteryi" to "master_yi",
        "mel" to "mel",
        "milio" to "milio",
        "miss fortune" to "miss_fortune",
        "missfortune" to "miss_fortune",
        "mordekaiser" to "mordekaiser",
        "morgana" to "morgana",
        "nami" to "nami",
        "nasus" to "nasus",
        "nautilus" to "nautilus",
        "nilah" to "nilah",
        "nocturne" to "nocturne",
        "ndcturne" to "nocturne", // Complete title: compressed O read as D; never substring/fuzzy matching.
        "nunu & willump" to "nunu_willump",
        "nunu y willump" to "nunu_willump",
        "nunu" to "nunu_willump",
        "nunu e willump" to "nunu_willump",
        "nunu willump" to "nunu_willump",
        "nunu and willump" to "nunu_willump",
        "nunuandwillump" to "nunu_willump",
        "olaf" to "olaf",
        "orianna" to "orianna",
        "ornn" to "ornn",
        "pantheon" to "pantheon",
        "poppy" to "poppy",
        "pyke" to "pyke",
        "qiyana" to "qiyana",
        "rakan" to "rakan",
        "rammus" to "rammus",
        "renata" to "renata_glasc",
        "renata glasc" to "renata_glasc",
        "renekton" to "renekton",
        "rek sai" to "reksai",
        "reksai" to "reksai",
        "rek'sai" to "reksai",
        "rengar" to "rengar",
        "riven" to "riven",
        "rumble" to "rumble",
        "samira" to "samira",
        "sejuani" to "sejuani",
        "senna" to "senna",
        "seraphine" to "seraphine",
        "sett" to "sett",
        "shaco" to "shaco",
        "shen" to "shen",
        "shyvana" to "shyvana",
        "singed" to "singed",
        "sion" to "sion",
        "sivir" to "sivir",
        "smolder" to "smolder",
        "sona" to "sona",
        "soraka" to "soraka",
        "swain" to "swain",
        "syndra" to "syndra",
        "tahm kench" to "tahm_kench",
        "tahm" to "tahm_kench",
        "taliyah" to "taliyah",
        "talon" to "talon",
        "taric" to "taric",
        "teemo" to "teemo",
        "thresh" to "thresh",
        "tristana" to "tristana",
        "trundle" to "trundle",
        "tryndamere" to "tryndamere",
        "twisted fate" to "twisted_fate",
        "twistedfate" to "twisted_fate",
        "twitch" to "twitch",
        "urgot" to "urgot",
        "urcot" to "urgot",
        "urgt" to "urgot",
        "urggot" to "urgot",
        "urgoth" to "urgot",
        "urg0t" to "urgot",
        "urgort" to "urgot",
        "varus" to "varus",
        "vayne" to "vayne",
        "veigar" to "veigar",
        "vel'koz" to "vel_koz",
        "velkoz" to "vel_koz",
        "vex" to "vex",
        "vi" to "vi",
        "viego" to "viego",
        "viktor" to "viktor",
        "vladimir" to "vladimir",
        "volibear" to "volibear",
        "volirear" to "volibear",
        "voliear" to "volibear",
        "voliber" to "volibear",
        "volibea" to "volibear",
        "volbear" to "volibear",
        "volibar" to "volibear",
        "volibean" to "volibear",
        "volib" to "volibear",
        "warwick" to "warwick",
        "wukong" to "wukong",
        "xayah" to "xayah",
        "xerath" to "xerath",
        "xin zhao" to "xin_zhao",
        "xinzhao" to "xin_zhao",
        "yasuo" to "yasuo",
        "yone" to "yone",
        "yorick" to "yorick",
        "yuumi" to "yuumi",
        "yunara" to "yunara",
        "zac" to "zac",
        "zed" to "zed",
        "zeri" to "zeri",
        "ziggs" to "ziggs",
        "zilean" to "zilean",
        "zoe" to "zoe",
        "zyra" to "zyra"
    )

    fun isKnownChampionKey(key: String): Boolean = KNOWN_CHAMPIONS_MAP.containsKey(key.lowercase(Locale.ROOT))

    fun normalize(input: String): String {
        return Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
            .replace("[^a-zA-Z0-9 ]".toRegex(), " ")
            .trim()
            .lowercase(Locale.ROOT)
            .replace("\\s+".toRegex(), " ")
    }

    private fun normalizeCompact(input: String): String {
        return Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
            .replace("[^a-zA-Z0-9]".toRegex(), "")
            .lowercase(Locale.ROOT)
    }

    // OCR óptico observado en capturas comprimidas de la ranura de Volibear.
    // Son lecturas de la línea completa del campeón, no abreviaturas ni
    // extracción de tokens desde un nombre de invocador.
    private val observedFullTitleAliases = mapOf(
        // On the 854x480 real capture the leading mastery emblem covers the
        // J stroke and ML Kit returns this complete title row as HIN. This is
        // accepted only by findChampionInNameBand, never inside a nickname.
        "hin" to "jhin",
        "olielar" to "volibear",
        "olieea" to "volibear",
        "oliela" to "volibear",
        "wourear" to "volibear"
    )

    // Encuentra el campeón correspondiente a una línea de texto OCR con validación anti-falsos positivos estricta
    /** Whole title only: never extract a champion token from a player's nickname. */
    fun findChampionInNameBand(text: String, allChampions: List<Champion>): Champion? {
        val title = text.replace(Regex("\\s*\\((?:tu|tú|you|você|voce)\\)\\s*$", RegexOption.IGNORE_CASE), "")
        val normalized = normalize(title).trim()
        val variants = linkedSetOf(normalized)
        val repeatedWords = normalized.split(Regex("\\s+")).filter(String::isNotBlank)
        if (repeatedWords.size >= 2 && repeatedWords.distinct().size == 1)
            variants.add(repeatedWords.first())
        // Optical 0/O confusion within a complete title; no edit distance,
        // missing-letter completion or champion token extraction from nicknames.
        if('0' in normalized) variants.add(normalized.replace('0','o'))
        val mastery = Regex("^(?:m\\d{1,2}|lvl?\\d{1,2}|(?:maestria|mastery|nivel|level)\\s*\\d{1,2}|i{1,3}|iv|vi{0,3}|ix|x|[wvykutxnhodcljfpsza0-9])\\s+")
        variants.add(normalized.replace(mastery, ""))
        variants.add(normalized.replace(Regex("^(?:m\\d{1,2}|lvl?\\d{1,2})"), ""))
        val compact = normalizeCompact(title)
        // A measured mastery glyph can be read as F immediately before the
        // complete two-letter title VI. Limit this exception to that exact
        // three-character reading; dropping arbitrary prefixes would accept
        // nicknames or Roman numerals as a selected champion.
        if (compact == "fvi") variants.add("vi")
        if (compact.length > 3 && compact.first() in "wvykutxnhodcljfpsza0123456789") variants.add(compact.drop(1))
        for (variant in variants) {
            val key = normalizeCompact(variant)
            val id = observedFullTitleAliases[key] ?: if (key in setOf("vl", "v1")) "vi" else
                KNOWN_CHAMPIONS_MAP[variant] ?: KNOWN_CHAMPIONS_MAP[key]
            allChampions.firstOrNull { champion ->
                (id != null && champion.id == id) || key == normalizeCompact(champion.name) || key == normalizeCompact(champion.id)
            }?.let { return it }
        }
        return null
    }

    fun findChampionInText(text: String, allChampions: List<Champion>): Champion? {
        val trimmed = text.trim()
        if (trimmed.isBlank() || trimmed.length < 2) return null

        // REGLA CRÍTICA: Si el texto contiene o representa una línea/rol (ej: "Calle Central", "Jungla", "Soporte", "Barón"),
        // bajo ninguna circunstancia debe interpretarse como un campeón.
        if (DraftValidationLayer.parseRoleFromText(trimmed) != null) {
            return null
        }

        // Si es ruido de interfaz o etiqueta genérica de jugador, descartar
        if (DraftValidationLayer.isNoiseText(trimmed)) {
            return null
        }

        val safeChamps = synchronized(WildRiftRepository) {
            ArrayList(allChampions)
        }

        // Si la línea contiene paréntesis (ej: "XCS Junior (Jarvan IV): ¡Combatamos!"), extraer el contenido de los paréntesis
        val parenthesisMatch = Regex("\\(([^)]+)\\)").find(trimmed)
        if (parenthesisMatch != null) {
            val insideText = parenthesisMatch.groupValues[1]
            val insideChamp = findChampionInText(insideText, safeChamps)
            if (insideChamp != null) return insideChamp
        }

        val stripped = DraftValidationLayer.stripLeadingMasteryOrRoleIcon(trimmed, safeChamps)
        val clean = normalize(trimmed)
        val cleanStripped = normalize(stripped)
        if (clean.isBlank() || UI_IGNORE_WORDS.contains(clean)) return null

        val compact = normalizeCompact(trimmed)
        val compactStripped = normalizeCompact(stripped)

        // OCR de nombres de dos letras puede confundir la "i" minúscula con "l" o "1".
        // El alias queda limitado a estas dos lecturas para no convertir ruido corto en campeón.
        if (compact == "vl" || compact == "v1" || compactStripped == "vl" || compactStripped == "v1") {
            val vi = safeChamps.find { it.id.equals("vi", ignoreCase = true) }
                ?: WildRiftRepository.getChampionById("vi")
            return vi
        }

        // 1. Coincidencia directa por mapa de nombres canónicos oficiales (Cadena completa o con icono limpio)
        for (c in listOf(cleanStripped, compactStripped, clean, compact)) {
            if (c.isNotBlank()) {
                KNOWN_CHAMPIONS_MAP[c]?.let { id ->
                    val found = safeChamps.find { it.id.equals(id, ignoreCase = true) }
                        ?: WildRiftRepository.getChampionById(id)
                    return found
                }
            }
        }

        // 2. Coincidencia exacta por lista de campeones en memoria (Cadena completa o con icono limpio)
        for (champ in safeChamps) {
            val champNorm = normalize(champ.name)
            val champCompact = normalizeCompact(champ.name)
            val champIdCompact = normalizeCompact(champ.id)

            if (cleanStripped == champNorm || compactStripped == champCompact || compactStripped == champIdCompact ||
                clean == champNorm || compact == champCompact || compact == champIdCompact) {
                return champ
            }
        }

        // 3. Coincidencia tras eliminar posibles prefijos de icono o números residuales iniciales
        // (ej: "1 DARIUS", "# SETT", "• AHRI", "1DARIUS", "- JINX", "» CAITLYN", "> WUKONG")
        val strippedLeading = trimmed.replace(Regex("^[\\W_0-9]+"), "").trim()
        val strippedClean = normalize(strippedLeading)
        if (strippedClean.isNotBlank() && strippedClean != clean) {
            KNOWN_CHAMPIONS_MAP[strippedClean]?.let { id ->
                val found = safeChamps.find { it.id.equals(id, ignoreCase = true) }
                if (found != null) return found
            }
            for (champ in safeChamps) {
                val champNorm = normalize(champ.name)
                if (strippedClean == champNorm || normalizeCompact(strippedClean) == normalizeCompact(champ.name)) {
                    return champ
                }
            }
        }

        // 3.1 Coincidencia desprendiendo prefijos de icono de 1 a 3 caracteres pegados al nombre
        // (ej: "vjinx" -> "jinx", "7jinx" -> "jinx", "m7jinx" -> "jinx", "yahri" -> "ahri", "wleesin" -> "leesin")
        for (candidateText in listOf(compactStripped, compact)) {
            for (pLen in 1..3) {
                if (candidateText.length > pLen + 2) {
                    val sub = candidateText.substring(pLen)
                    KNOWN_CHAMPIONS_MAP[sub]?.let { id ->
                        val found = safeChamps.find { it.id.equals(id, ignoreCase = true) }
                        if (found != null && !DraftValidationLayer.isLikelySummonerName(sub, championName = found.name)) return found
                    }
                    for (champ in safeChamps) {
                        if (sub == normalizeCompact(champ.name)) return champ
                    }
                }
            }
        }

        // 4. Coincidencia por tokens separados por espacio o símbolos (icono de elo/maestría antes del nombre del campeón)
        // Ejemplo: "V JINX", "LV7 JINX", "• JINX", "W JINX", "1 JINX", "M7 JINX", "> WUKONG", "» CAITLYN", "10 GALIO", "V VI"
        val tokensToScan = if (cleanStripped.isNotBlank() && cleanStripped != clean) {
            cleanStripped.split(" ").filter { it.isNotBlank() }
        } else {
            clean.split(" ").filter { it.isNotBlank() }
        }
        if (tokensToScan.isNotEmpty()) {
            // Revisamos cada token individualmente de derecha a izquierda (el nombre del campeón suele estar al final tras el icono)
            for (token in tokensToScan.reversed()) {
                if (token.length >= 2 && !UI_IGNORE_WORDS.contains(token)) {
                    KNOWN_CHAMPIONS_MAP[token]?.let { id ->
                        val found = safeChamps.find { it.id.equals(id, ignoreCase = true) }
                        if (found != null && !DraftValidationLayer.isLikelySummonerName(token, championName = found.name)) return found
                    }
                    for (champ in safeChamps) {
                        val champNorm = normalize(champ.name)
                        if (token == champNorm && !DraftValidationLayer.isLikelySummonerName(token, championName = champ.name)) {
                            return champ
                        }
                    }
                }
            }

            // Campeones de 2 palabras (ej: "DR MUNDO", "LEE SIN", "JARVAN IV", "MASTER YI", "AURELION SOL", "XIN ZHAO")
            for (i in 0 until tokensToScan.size - 1) {
                val pair = "${tokensToScan[i]} ${tokensToScan[i + 1]}"
                KNOWN_CHAMPIONS_MAP[pair]?.let { id ->
                    val found = safeChamps.find { it.id.equals(id, ignoreCase = true) }
                    if (found != null) return found
                }
            }
        }

        // 5. Coincidencia con prefijo o sufijo de maestría pegado sin espacio (ej: "vwukong", "1caitlyn", "oyuumi", "agalio", "vpantheon", "vjinx", "1jinx", "lv7jinx", "m7jinx", "viijinx", "wsett", "jinx7", "dariusm7")
        // Típico cuando el OCR concatena el icono de rango/elo/maestría con la primera letra o final del nombre del campeón
        for (candCompact in listOf(compactStripped, compact)) {
            if (candCompact.length in 3..25) {
                for (champ in safeChamps) {
                    val champCompact = normalizeCompact(champ.name)
                    val champIdCompact = normalizeCompact(champ.id)
                    for (target in listOf(champCompact, champIdCompact)) {
                        if (target.length >= 2 && candCompact.endsWith(target)) {
                            val prefixLen = candCompact.length - target.length
                            // Si el prefijo sobrante al inicio es de 1 a 6 caracteres (la insignia/icono/maestría)
                            if (prefixLen in 1..6) {
                                return champ
                            }
                        }
                        if (target.length >= 3 && candCompact.startsWith(target)) {
                            val suffixLen = candCompact.length - target.length
                            if (suffixLen in 1..5) {
                                val suffix = candCompact.substring(target.length)
                                if (suffix.all { it.isDigit() } || suffix.startsWith("m") || suffix.startsWith("lv") || suffix == "v" || suffix == "x") {
                                    return champ
                                }
                            }
                        }
                    }
                }
            }
        }

        return null
    }

    /**
     * Devuelve los candidatos más cercanos por distancia de edición (Levenshtein)
     * para diagnóstico y explicación de por qué falla la detección de un texto.
     */
    fun getClosestCandidates(query: String, maxResults: Int = 3): List<Pair<String, Int>> {
        val qNorm = normalizeCompact(query)
        if (qNorm.isBlank()) return emptyList()
        val allKeys = KNOWN_CHAMPIONS_MAP.keys.distinct()
        return allKeys.map { key ->
            val dist = levenshteinDistance(qNorm, normalizeCompact(key))
            Pair(key, dist)
        }.sortedBy { it.second }.take(maxResults)
    }

    private fun levenshteinDistance(s1: String, s2: String): Int {
        val dp = Array(s1.length + 1) { IntArray(s2.length + 1) }
        for (i in 0..s1.length) dp[i][0] = i
        for (j in 0..s2.length) dp[0][j] = j
        for (i in 1..s1.length) {
            for (j in 1..s2.length) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                dp[i][j] = minOf(
                    dp[i - 1][j] + 1,
                    dp[i][j - 1] + 1,
                    dp[i - 1][j - 1] + cost
                )
            }
        }
        return dp[s1.length][s2.length]
    }
}
