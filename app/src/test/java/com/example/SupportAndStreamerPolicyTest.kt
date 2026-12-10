package com.example

import com.example.data.*
import org.junit.Assert.*
import org.junit.Test

class SupportAndStreamerPolicyTest {
    @Test fun `user waits for a real staff answer and cannot reply after closure`() {
        val initial = SupportConversationPolicy.initial("wait", "Diego", "Consulta", 100)
        assertFalse(SupportConversationPolicy.canUserReply(initial, "PENDING"))
        val greeting = initial + SupportMessageEntry(senderRole = "SUPPORT", text = SupportConversationPolicy.SYSTEM_GREETING)
        assertFalse(SupportConversationPolicy.canUserReply(greeting, "READ"))
        val answered = initial + SupportMessageEntry(senderRole = "SUPPORT", text = "Estamos revisando el problema")
        assertTrue(SupportConversationPolicy.canUserReply(answered, "READ"))
        assertTrue(SupportConversationPolicy.canUserReply(answered + SupportMessageEntry(senderRole = "USER", text = "Gracias"), "PENDING"))
        listOf("SOLVED", "CLOSED", "CERRADO", "COMPLETED").forEach {
            assertFalse(SupportConversationPolicy.canUserReply(answered, it))
        }
    }
    @Test fun `internal requests and removed reports never become support tickets`() {
        assertFalse(SupportTicketPresentation.isUserTicket(mapOf("category" to "MODERATOR_REQUEST")))
        assertFalse(SupportTicketPresentation.isUserTicket(mapOf("deleted" to true)))
        assertTrue(SupportTicketPresentation.isUserTicket(mapOf("type" to "BUG", "status" to "CERRADO")))
        assertEquals("SOLVED", SupportTicketPresentation.status("CLOSED"))
    }
    @Test fun `legacy identity headers are removed without removing message content`() {
        assertEquals("Mi mensaje", SupportTicketPresentation.cleanBody("Correo de contacto: a@test.invalid\nUsuario: Diego\nCorreo de contacto: a@test.invalid\n\nMi mensaje"))
        assertEquals("Olá", SupportTicketPresentation.cleanBody("Usuário: Diego\r\n\r\nOlá"))
        assertEquals("Mensaje\nUsuario: texto del usuario", SupportTicketPresentation.cleanBody("Mensaje\nUsuario: texto del usuario"))
        assertEquals("", SupportTicketPresentation.cleanBody("Usuario: Diego"))
    }
    @Test fun `system acknowledges a ticket once and never as a staff reply`() {
        val initial = SupportConversationPolicy.initial("ticket", "Diego", "Mi mensaje", 100L)
        assertEquals(listOf("USER", "SYSTEM"), initial.map { it.senderRole })
        assertEquals("Mi mensaje", initial.first().text)
        assertEquals("ticket_system", initial.last().id)
        val repeated = initial + SupportMessageEntry(senderRole = "SUPPORT", text = "Respuesta uno") + SupportMessageEntry(senderRole = "SUPPORT", text = "Respuesta dos")
        assertEquals(1, repeated.count { it.senderRole == "SYSTEM" })
        assertEquals(2, repeated.count { it.senderRole == "SUPPORT" })
        assertEquals(repeated, SupportConversationPolicy.decode(repeated.map { SupportConversationPolicy.encode(it) }))
    }
    @Test fun `legacy answers survive creation of the shared history`() {
        val history = SupportConversationPolicy.initial("old", "Diego", "Consulta", 100, "Respuesta anterior", "Soporte", 200)
        assertEquals(3, history.size)
        assertEquals("Respuesta anterior", history.last().text)
        assertEquals("SUPPORT", history.last().senderRole)
        assertEquals("old_legacy_reply", history.last().id)
        val accumulated = SupportConversationPolicy.initial("old", "Diego", "Consulta", 100,
            SupportConversationPolicy.SYSTEM_GREETING + "\n\n---\n\nRespuesta uno\n\n---\n\nRespuesta dos")
        assertEquals(listOf("USER", "SYSTEM", "SUPPORT", "SUPPORT"), accumulated.map { it.senderRole })
        assertTrue(SupportConversationPolicy.canUserReply(accumulated, "READ"))
    }
    @Test fun `shared read flag takes precedence over stale device state`() {
        assertTrue(SupportConversationPolicy.userHasRead(mapOf("userRead" to true, "isRead" to false, "hasNewAdminReply" to false)))
        assertFalse(SupportConversationPolicy.userHasRead(mapOf("userRead" to false, "isRead" to true)))
        assertFalse(SupportConversationPolicy.userHasRead(mapOf("userRead" to true, "hasNewAdminReply" to true)))
    }
    @Test fun `moderators see support but only administrators see sponsors`() {
        listOf("PATROCINADOR", "patrocinio", "SPONSOR", "PUBLICIDAD").forEach { tag ->
            assertFalse(SupportConversationPolicy.canView("moderador", tag))
            assertTrue(SupportConversationPolicy.canView("admin", tag))
        }
        assertTrue(SupportConversationPolicy.canView("moderador", "SOPORTE"))
        assertFalse(SupportConversationPolicy.canView("free", "SOPORTE"))
        listOf("SOLVED", "SOLUCIONADO", "RESUELTO", "CLOSED").forEach { assertTrue(SupportConversationPolicy.isClosed(it)) }
        assertFalse(SupportConversationPolicy.isClosed("READ"))
    }
    @Test fun `processed support status cannot return to pending`() {
        assertTrue(SupportConversationPolicy.canStaffChangeStatus("PENDING", "SOLVED"))
        assertTrue(SupportConversationPolicy.canStaffChangeStatus("READ", "SOLVED"))
        assertFalse(SupportConversationPolicy.canStaffChangeStatus("READ", "PENDING"))
        assertFalse(SupportConversationPolicy.canStaffChangeStatus("SOLVED", "PENDING"))
        assertFalse(SupportConversationPolicy.canStaffChangeStatus("ACCEPTED", "PENDING"))
    }
    @Test fun `calibration reports are restricted to administrators`() {
        assertTrue(SupportConversationPolicy.isAdministratorOnly("COORDENADAS"))
        assertTrue(SupportConversationPolicy.isAdministratorOnly("CALIBRACION"))
        assertTrue(SupportConversationPolicy.isCoordinateReport(mapOf("tag" to "COORDENADAS")))
        assertTrue(SupportConversationPolicy.isCoordinateReport(mapOf("type" to "calibração")))
        assertFalse(SupportConversationPolicy.isCoordinateReport(mapOf("tag" to "SOPORTE")))
        assertFalse(SupportConversationPolicy.canView("moderador", "COORDENADAS"))
        assertTrue(SupportConversationPolicy.canView("admin", "COORDENADAS"))
    }
    @Test fun `streamer and premium reports are restricted to administrators`() {
        listOf("STREAMER", "PREMIUM").forEach { tag ->
            assertTrue(SupportConversationPolicy.isAdministratorOnly(tag))
            assertFalse(SupportConversationPolicy.canView("moderador", tag))
            assertTrue(SupportConversationPolicy.canView("admin", tag))
            assertEquals(tag, SupportConversationPolicy.ticketTag(mapOf("tag" to tag, "type" to "SOPORTE")))
            assertTrue(FeedbackRepository.isSupportMessage(mapOf("tag" to tag)))
        }
    }
    @Test fun `crash reports are restricted to administrators`() {
        assertTrue(SupportConversationPolicy.isAdministratorOnly("CRASHEO"))
        assertFalse(SupportConversationPolicy.canView("moderador", "CRASHEO"))
        assertTrue(SupportConversationPolicy.canView("admin", "CRASHEO"))
        assertEquals("CRASHEO", SupportConversationPolicy.ticketTag(mapOf("tag" to "CRASHEO")))
    }
    @Test fun `valid platform channels normalize to safe URLs`() {
        mapOf("https://www.tiktok.com/@coach.test/live" to "TikTok", "https://www.youtube.com/@coachcanal/live?utm_source=test" to "YouTube", "https://youtube.com/@canal%C3%A7%C3%A3o" to "YouTube",
            "https://youtube.com/channel/UC1234567890123456789012" to "YouTube", "https://m.twitch.tv/coach_test/" to "Twitch", "https://kick.com/coach-test" to "Kick").forEach { (url, platform) ->
            val parsed = StreamChannelUrl.parse(url)
            assertNotNull(url, parsed)
            assertEquals(platform, parsed!!.platform)
            assertFalse(parsed.url.contains('?'))
        }
    }
    @Test fun `invalid and nonchannel URLs are rejected`() {
        listOf("http://twitch.tv/coach", "https://twitch.tv.evil.com/coach", "https://twitch.tv@evil.com/coach", "https://evil.com/?url=https://kick.com/coach",
            "https://youtube.com/watch?v=123", "https://youtu.be/123", "https://tiktok.com/video/123", "https://twitch.tv/directory", "https://kick.com/categories",
            "https://kick.com/coach:123", "https://kick.com:443/coach", "https://kick.com/coach#fragment", "https://youtube.com/@coach%2Fwatch", "javascript:alert(1)").forEach { assertNull(it, StreamChannelUrl.parse(it)) }
    }
    @Test fun `fifth approval fills capacity and a sixth approval cannot publish`() {
        var entries = (1..4).map { mapOf<String, Any>("userId" to "u$it") }
        assertTrue(StreamerPublicationPolicy.canRequest(entries, "u5"))
        assertFalse(StreamerPublicationPolicy.canRequest(entries, "u1"))
        entries = StreamerPublicationPolicy.approve(entries, mapOf("userId" to "u5"))
        assertEquals(5, entries.size)
        assertFalse(StreamerPublicationPolicy.canRequest(entries, "u6"))
        try { StreamerPublicationPolicy.approve(entries, mapOf("userId" to "u6")); fail("Sixth publication accepted") } catch (_: IllegalStateException) { }
        assertTrue(StreamerPublicationPolicy.canRequest(entries.filterNot { it["userId"] == "u3" }, "u6"))
    }
}
