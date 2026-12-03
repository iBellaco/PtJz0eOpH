package com.example.data

import com.example.util.AppLanguage
import java.text.Normalizer
import java.util.Locale

/** Detects the message language locally without sending message text elsewhere. */
object SupportLanguageDetector {
    private val portuguese = setOf("nao", "voce", "voces", "obrigado", "obrigada", "preciso", "ajuda", "quando", "porque", "tambem", "mensagem", "aplicativo", "assinatura", "erro", "tela", "olá", "ola")
    private val spanish = setOf("no", "usted", "ustedes", "gracias", "necesito", "ayuda", "cuando", "porque", "tambien", "mensaje", "aplicacion", "suscripcion", "error", "pantalla", "hola")
    private val english = setOf("the", "and", "thanks", "thank", "please", "help", "need", "when", "because", "message", "app", "error", "screen", "hello")
    private val french = setOf("bonjour", "merci", "vous", "avec", "besoin", "aide", "quand", "pourquoi", "message", "erreur", "ecran")
    private val german = setOf("hallo", "danke", "bitte", "hilfe", "brauche", "wenn", "warum", "nachricht", "fehler", "bildschirm")
    private val italian = setOf("ciao", "grazie", "per favore", "aiuto", "bisogno", "quando", "perche", "messaggio", "errore", "schermo")

    fun detect(title: String, message: String, fallback: String = AppLanguage.current.value): String {
        val source = "$title $message"
        when {
            Regex("[\\u4e00-\\u9fff]").containsMatchIn(source) -> return "zh"
            Regex("[ぁ-ゟア-ヿ]").containsMatchIn(source) -> return "ja"
            Regex("[가-힣]").containsMatchIn(source) -> return "ko"
            Regex("[А-Яа-яЁё]").containsMatchIn(source) -> return "ru"
        }
        val normalized = Normalizer.normalize(source, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
        val words = Regex("[a-z]+", RegexOption.IGNORE_CASE).findAll(normalized).map { it.value }.toList()
        val scores = mapOf(
            "pt" to words.count { it in portuguese } + if (Regex("\\b(para|com|uma|meu|minha|isso|esta)\\b").containsMatchIn(normalized)) 1 else 0,
            "es" to words.count { it in spanish } + if (Regex("\\b(el|los|las|una|mi|esto|esta)\\b").containsMatchIn(normalized)) 1 else 0,
            "en" to words.count { it in english } + if (Regex("\\b(the|this|that|with|your|is|are)\\b").containsMatchIn(normalized)) 1 else 0,
            "fr" to words.count { it in french } + if (Regex("\\b(le|la|les|une|avec|pour|est)\\b").containsMatchIn(normalized)) 1 else 0,
            "de" to words.count { it in german } + if (Regex("\\b(der|die|das|ein|eine|mit|ist)\\b").containsMatchIn(normalized)) 1 else 0,
            "it" to words.count { it in italian } + if (Regex("\\b(il|lo|la|gli|una|con|per|e)\\b").containsMatchIn(normalized)) 1 else 0
        )
        val best = scores.maxByOrNull { it.value }
        return if (best != null && best.value > 0) best.key else normalizeCode(fallback).takeUnless { it == "unknown" } ?: "es"
    }

    fun flag(language: String): String = when (normalizeCode(language)) {
        "pt" -> "🇧🇷"
        "en" -> "🇺🇸"
        "fr" -> "🇫🇷"
        "de" -> "🇩🇪"
        "it" -> "🇮🇹"
        "zh" -> "🇨🇳"
        "ja" -> "🇯🇵"
        "ko" -> "🇰🇷"
        "ru" -> "🇷🇺"
        "es" -> "🇲🇽"
        else -> "🌐"
    }

    private fun normalizeCode(value: String?): String {
        val code = value.orEmpty().trim().lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
        return when (code) {
            "pt", "en", "fr", "de", "it", "zh", "ja", "ko", "ru", "es" -> code
            else -> "unknown"
        }
    }
}
