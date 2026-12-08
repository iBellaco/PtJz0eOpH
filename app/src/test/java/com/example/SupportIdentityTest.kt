package com.example

import com.example.data.SupportIdentity
import com.example.data.SupportConversationPolicy
import com.example.data.SupportMessageEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class SupportIdentityTest {
    @Test fun `email is never used as a displayed support identity`() {
        assertEquals("Invocador", SupportIdentity.displayName("player@example.com", "USER"))
        assertEquals("Equipo Coach", SupportIdentity.displayName("moderator@example.com", "SUPPORT"))
    }

    @Test fun `registered username wins over fallback values`() {
        assertEquals("CoachMaya", SupportIdentity.displayName("CoachMaya", "SUPPORT", "Equipo Coach"))
        assertEquals("CoachMaya", SupportIdentity.firstValid("staff@example.com", "CoachMaya"))
    }

    @Test fun `legacy name and email label displays only the name`() {
        assertEquals("Diego", SupportIdentity.displayName("Diego <diego@example.com>", "SUPPORT"))
    }
    @Test fun `email candidate does not hide a later real username`() {
        assertEquals("barbachavezdiego", SupportIdentity.firstValid("barbachavezdiego@gmail.com", "barbachavezdiego"))
    }

    @Test fun `staff reply chooses registered username instead of generic label or email`() {
        assertEquals(
            "SolrakDiaz",
            SupportIdentity.chooseStaffDisplayName(
                profileNames = listOf("solrakdiaz@example.com", "Equipo Coach"),
                requestedName = "Soporte Coach",
                authDisplayName = "SolrakDiaz",
                role = "ADMIN"
            )
        )
    }

    @Test fun `support wire message exposes username and never staff email`() {
        val encoded = SupportConversationPolicy.encode(
            SupportMessageEntry(
                senderName = "SolrakDiaz",
                senderRole = "SUPPORT",
                senderEmail = "private@example.com",
                text = "Respuesta de prueba"
            ),
            senderUid = "staff-uid"
        )
        assertEquals("SolrakDiaz", encoded["senderName"])
        assertEquals("", encoded["senderEmail"])
    }

}
