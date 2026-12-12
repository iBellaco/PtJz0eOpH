package com.example.data

import java.text.Normalizer
import java.util.Locale

/** Same restricted alphabet and reserved identities as the authoritative rules. */
object PublicNamePolicy {
    private val alphabet = Regex("^[A-Za-z0-9ÁÉÍÓÚÜÑáéíóúüñÀÂÃÊÔÕÇàâãêôõç_ -]{3,24}$")
    private val reserved = Regex("[aáàâã][ _-]*d[ _-]*m[ _-]*[ií][ _-]*n|m[ _-]*[oóôõ][ _-]*d[ _-]*[eéê][ _-]*r[ _-]*[aáàâã][ _-]*d|m[ _-]*[oóôõ][ _-]*d[ _-]*[eéê][ _-]*r[ _-]*[aáàâã][ _-]*t|s[ _-]*[oóôõ][ _-]*p[ _-]*[oóôõ][ _-]*r[ _-]*t[ _-]*[eéê]|s[ _-]*[uúü][ _-]*p[ _-]*p[ _-]*[oóôõ][ _-]*r[ _-]*t|s[ _-]*[uúü][ _-]*p[ _-]*[oóôõ][ _-]*r[ _-]*t[ _-]*[eéê]|[oóôõ][ _-]*f[ _-]*f[ _-]*[ií][ _-]*[cç][ _-]*[ií][ _-]*[aáàâã][ _-]*l|[oóôõ][ _-]*f[ _-]*[ií][ _-]*[cç][ _-]*[ií][ _-]*[aáàâã][ _-]*l|s[ _-]*[ií][ _-]*s[ _-]*t[ _-]*[eéê][ _-]*m[ _-]*[aáàâã]|s[ _-]*y[ _-]*s[ _-]*t[ _-]*[eéê][ _-]*m|s[ _-]*t[ _-]*[aáàâã][ _-]*f[ _-]*f|[eéê][ _-]*q[ _-]*[uúü][ _-]*[ií][ _-]*p[ _-]*[eéê]|[eéê][ _-]*q[ _-]*[uúü][ _-]*[ií][ _-]*p[ _-]*[oóôõ]")
    fun normalize(raw: String): String = Normalizer.normalize(raw.trim(), Normalizer.Form.NFC)
    fun accepts(raw: String): Boolean = alphabet.matches(raw) && raw.any { it.isLetterOrDigit() } && !reserved.containsMatchIn(raw.lowercase(Locale.ROOT))
    fun safe(raw: String?): String = raw?.let(::normalize)?.takeIf(::accepts) ?: "Invocador"
}
