package com.example

import com.example.data.authoritativePendingRequests
import com.example.data.pendingSponsorIdsFromServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SponsorPendingStateTest {
    @Test fun cachedRowsNeverAppearAsPending() {
        val rows = listOf(mapOf<String, Any>("status" to "PENDING"))
        assertTrue(authoritativePendingRequests(fromCache = true, hasError = false, rows).isEmpty())
    }

    @Test fun serverRowsKeepOnlyActiveStatuses() {
        val rows = listOf(
            mapOf<String, Any>("status" to "PENDING"),
            mapOf<String, Any>("status" to "PROCESSING"),
            mapOf<String, Any>("status" to "COMPLETED")
        )
        assertEquals(2, authoritativePendingRequests(false, false, rows).size)
    }

    @Test fun resolvedRowsAreNotPresentedAsPending() {
        val approved = mapOf<String, Any>("isApproved" to true)
        val pending = mapOf<String, Any>("status" to "PROCESSING")
        assertEquals(setOf("pending"), pendingSponsorIdsFromServer(
            fromCache = false,
            hasError = false,
            ads = listOf("approved" to approved),
            commands = listOf("pending" to pending + ("payload" to mapOf("action" to "SPONSOR")))
        ))
    }
}
