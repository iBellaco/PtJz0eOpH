package com.example

import com.example.data.EconomyRequestPolicy
import org.junit.Assert.*
import org.junit.Test

class EconomyRequestPolicyTest {
    @Test fun premiumRetriesAcrossLanguagesAndRestartsUseOneIdentity() {
        val fields = mapOf("plan" to "MONTHLY", "currency" to "BLUE", "language" to "es")
        val key = EconomyRequestPolicy.purchaseKey("u", fields)
        assertEquals(key, EconomyRequestPolicy.purchaseKey("u", fields + ("language" to "pt")))
        assertNotEquals(key, EconomyRequestPolicy.purchaseKey("u", fields + ("currency" to "ORANGE")))
        val legacy = EconomyRequestPolicy.operationKey("u", "PURCHASE", fields)
        val disk = mutableMapOf(legacy to "original")
        fun restart() = com.example.data.PendingOperationIds({ disk[it] }, { k,v -> disk[k] = v; true }, { disk.remove(it); true })
        assertEquals("original", restart().reservePurchase(key, listOf(legacy), "retry"))
        assertEquals("original", restart().reservePurchase(key, listOf(legacy), "again"))
        assertTrue(restart().completeIfCurrent(key, "original"))
        assertEquals("new", restart().reservePurchase(key, listOf(legacy), "new"))
        assertFalse(restart().completeIfCurrent(key, "original"))
        assertEquals("new", disk[key])
    }

    @Test fun premiumPurchasesNeverUseTheTrustedFallbackQueue() {
        assertFalse(EconomyRequestPolicy.canQueue("PURCHASE", administrator = false))
        assertFalse(EconomyRequestPolicy.canQueue("PURCHASE", administrator = true))
        assertTrue(EconomyRequestPolicy.canQueue("SPONSOR", administrator = true))
        assertTrue(EconomyRequestPolicy.canQueue("SPONSOR", administrator = false))
        for (action in listOf("ADJUST", "ROLE", "PREMIUM_GRANT", "PREMIUM_REMOVE", "RESOLVE", "REDEEM", "CLEANUP")) {
            assertEquals(action !in setOf("CLEANUP", "REDEEM"), EconomyRequestPolicy.canQueue(action, administrator = true))
        }
    }
    @Test fun administratorsCanRetryPrivilegedQueueRowsWithoutRetryingSponsorSubmissions() {
        for (action in listOf("RESOLVE", "SPONSOR_RESOLVE", "ADJUST", "PREMIUM_GRANT", "PREMIUM_REMOVE", "ROLE")) {
            assertTrue(action, EconomyRequestPolicy.canRetryQueuedDirect(action, administrator = true))
            assertFalse(action, EconomyRequestPolicy.canRetryQueuedDirect(action, administrator = false))
        }
        assertFalse(EconomyRequestPolicy.canRetryQueuedDirect("SPONSOR", administrator = true))
    }
    @Test fun aQueuedPremiumPurchaseCanBeRetriedByTheBuyer() {
        assertTrue(EconomyRequestPolicy.canRetryQueuedDirect("PURCHASE", administrator = false))
    }
    @Test fun sponsorDecisionWaitsForTheCommittedResult() {
        assertTrue(EconomyRequestPolicy.shouldAwaitQueuedResult("SPONSOR_RESOLVE", requested = true))
        assertTrue(EconomyRequestPolicy.shouldAwaitQueuedResult("SPONSOR", requested = true))
        assertFalse(EconomyRequestPolicy.shouldAwaitQueuedResult("SPONSOR", requested = false))
    }
    @Test fun retriesReuseOnlyTheSameMeaning() {
        val existing = mapOf("id" to "old", "action" to "ROLE", "uid" to "a", "role" to "free")
        assertTrue(EconomyRequestPolicy.sameCommand(existing, existing + ("id" to "new")))
        assertFalse(EconomyRequestPolicy.sameCommand(existing, existing + ("role" to "premium")))
        assertFalse(EconomyRequestPolicy.sameCommand(existing, existing + ("uid" to "b")))
        assertFalse(EconomyRequestPolicy.sameCommand(existing, existing + ("action" to "PREMIUM_REMOVE")))
    }
    @Test fun numericSerializationAndMapOrderDoNotCauseASecondPayment() {
        val existing = mapOf("id" to "old", "action" to "SPONSOR", "notice" to mapOf("duration" to 2L, "title" to "Test"))
        assertTrue(EconomyRequestPolicy.sameCommand(existing, mapOf("action" to "SPONSOR", "id" to "new", "notice" to mapOf("title" to "Test", "duration" to 2))))
        assertFalse(EconomyRequestPolicy.sameCommand(existing, existing + ("notice" to mapOf("duration" to 3, "title" to "Test"))))
    }
    @Test fun retryIdentityCannotCollideThroughDelimitersInUserText() {
        assertNotEquals(EconomyRequestPolicy.operationKey("u", "ADJUST", mapOf("a" to "x, b=y")),
            EconomyRequestPolicy.operationKey("u", "ADJUST", mapOf("a" to "x", "b" to "y")))
        assertEquals(EconomyRequestPolicy.operationKey("u", "ADJUST", mapOf("a" to 1L, "b" to true)),
            EconomyRequestPolicy.operationKey("u", "ADJUST", mapOf("b" to true, "a" to 1.0)))
    }
}
