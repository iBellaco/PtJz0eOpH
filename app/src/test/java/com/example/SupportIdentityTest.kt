package com.example

import com.example.data.SupportIdentity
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

}
