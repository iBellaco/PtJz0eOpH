package com.example

import com.example.data.InboxPhoneNotificationPolicy
import com.example.data.InboxNotificationPolicy
import org.junit.Assert.*
import org.junit.Test

class InboxPhoneNotificationPolicyTest {
    private fun message(read: Boolean = false, body: String = "Uno", time: Long = 1L) =
        mapOf<String, Any>("id" to "one", "isRead" to read, "body" to body, "timestampMillis" to time)

    @Test fun mirroredInboxCopiesAlertOnceAndCurrentReadCopySuppressesOldUnreadCopy() {
        assertEquals(1, InboxPhoneNotificationPolicy.candidates(listOf(message(), message())).size)
        assertTrue(InboxPhoneNotificationPolicy.candidates(listOf(message(), message(read = true))).isEmpty())
    }

    @Test fun supportAnswersAlertButUserRequestsReadOrClosedTicketsDoNot() {
        fun candidates(data: Map<String, Any>) = InboxPhoneNotificationPolicy.candidates(listOf(InboxPhoneNotificationPolicy.supportMessage("ticket", data)))
        assertTrue(candidates(mapOf("isRead" to false, "conversation" to listOf(mapOf("senderRole" to "USER")))).isEmpty())
        val answer = mapOf<String, Any>("userRead" to false, "adminReply" to "Respuesta")
        assertEquals(1, candidates(answer).size)
        assertTrue(candidates(answer + ("userRead" to true)).isEmpty())
        assertTrue(candidates(answer + ("status" to "CLOSED")).isEmpty())
    }

    @Test fun changedReplyGetsANewRevisionButReadingNeverCreatesAnAlert() {
        val old = InboxPhoneNotificationPolicy.candidates(listOf(message())).values.single()
        val updated = InboxPhoneNotificationPolicy.candidates(listOf(message(body = "Dos", time = 2L))).values.single()
        assertNotEquals(old, updated)
        assertTrue(InboxPhoneNotificationPolicy.candidates(listOf(message(read = true))).isEmpty())
    }

    @Test fun deletedMessagesNeverAlertAndSupportMirrorUsesItsCanonicalConversation() {
        for (flag in listOf(mapOf("isDeleted" to true), mapOf("deleted" to true), mapOf("status" to "DELETED"))) {
            assertTrue(InboxPhoneNotificationPolicy.candidates(listOf(message() + flag)).isEmpty())
        }
        val support = message() + mapOf("reportId" to "conversation-one", "type" to "SUPPORT")
        assertEquals(setOf("support:conversation-one"), InboxPhoneNotificationPolicy.candidates(listOf(support, support + ("id" to "mirror"))).keys)
    }

    @Test fun administratorOnlyCrashReportsNeverReachTheUserInboxOrPhoneAlerts() {
        val crash = mapOf<String, Any>(
            "id" to "crash-one",
            "reportId" to "crash-one",
            "type" to "CRASHEO",
            "adminOnly" to true,
            "isRead" to false,
            "hasNewAdminReply" to true,
            "conversation" to listOf(mapOf("senderRole" to "ADMIN"))
        )
        assertTrue(InboxNotificationPolicy.unreadKeys(listOf(crash)).isEmpty())
        assertTrue(InboxPhoneNotificationPolicy.candidates(listOf(crash)).isEmpty())
    }
}
