package com.example.ui.components

import androidx.compose.ui.graphics.Color

/** Presentation-only labels for notices already received in a user's inbox. */
enum class MessageTag(
    val id: String,
    val label: String,
    val emoji: String,
    val badgeBg: Color,
    val textColor: Color
) {
    SUPPORT("support", "Soporte", "🎧", Color(0xFF0EA5E9), Color.White),
    PATROCINADOR("patrocinador", "Patrocinador", "💼", Color(0xFFC89B3C), Color.Black),
    PAGO("pago", "Pago", "", Color(0xFF10B981), Color.White),
    AVISO("aviso", "Aviso", "📢", Color(0xFF3B82F6), Color.White),
    IMPORTANTE("importante", "Importante", "🚨", Color(0xFFEF4444), Color.White),
    MANTENIMIENTO("mantenimiento", "Mantenimiento", "🛠️", Color(0xFFF97316), Color.White),
    OFERTA("oferta", "Oferta", "💎", Color(0xFFEAB308), Color.Black),
    PRUEBA("prueba", "Prueba", "🧪", Color(0xFF06B6D4), Color.Black);

    companion object {
        fun fromId(id: String?): MessageTag {
            if (id.equals("payment", true) || id.equals("pagamento", true)) return PAGO
            if (id.equals("support", ignoreCase = true) || id.equals("soporte", ignoreCase = true)) return SUPPORT
            if (id.equals("patrocinador", ignoreCase = true) || id.equals("sponsor", ignoreCase = true) ||
                id.equals("publicidad", ignoreCase = true)) return PATROCINADOR
            return values().firstOrNull { it.id.equals(id, ignoreCase = true) } ?: AVISO
        }
    }
}
