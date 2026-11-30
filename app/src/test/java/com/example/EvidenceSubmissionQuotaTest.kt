package com.example

import com.example.data.EvidenceSubmissionQuota
import org.junit.Assert.assertEquals
import org.junit.Test

class EvidenceSubmissionQuotaTest {
    @Test fun missingOrInvalidConfigurationDefaultsToOneDailySend() {
        assertEquals(1, EvidenceSubmissionQuota.normalizeLimit(null))
        assertEquals(1, EvidenceSubmissionQuota.normalizeLimit("not-a-number"))
        assertEquals(1, EvidenceSubmissionQuota.normalizeLimit(0))
    }

    @Test fun administratorConfigurationIsBoundedButCanIncreaseTheLimit() {
        assertEquals(3, EvidenceSubmissionQuota.normalizeLimit(3))
        assertEquals(EvidenceSubmissionQuota.MAX_CONFIGURABLE_DAILY_LIMIT,
            EvidenceSubmissionQuota.normalizeLimit(999))
    }

    @Test fun managementUsageShowsOnlyTodayAndKeepsTheConfiguredLimit() {
        val today = "2026-11-30"
        val usage = EvidenceSubmissionQuota.usage(
            channel = EvidenceSubmissionQuota.Channel.COORDINATES,
            values = mapOf(
                "coordinateEvidenceDailyLimit" to 3,
                "coordinateEvidenceQuotaDate" to today,
                "coordinateEvidenceQuotaTokens" to listOf("first", "second")
            ),
            day = today
        )

        assertEquals(2, usage.used)
        assertEquals(3, usage.limit)
        assertEquals(1, usage.remaining)

        val staleUsage = EvidenceSubmissionQuota.usage(
            channel = EvidenceSubmissionQuota.Channel.DIAGNOSTIC,
            values = mapOf(
                "diagnosticEvidenceDailyLimit" to 4,
                "diagnosticEvidenceQuotaDate" to "2026-11-29",
                "diagnosticEvidenceQuotaTokens" to listOf("earlier")
            ),
            day = today
        )
        assertEquals(0, staleUsage.used)
        assertEquals(4, staleUsage.limit)
    }

    @Test fun managedUsageCanResetOrReserveTodaySlots() {
        val today = "2026-11-30"
        val payload = EvidenceSubmissionQuota.managedUsagePayload(
            channel = EvidenceSubmissionQuota.Channel.DIAGNOSTIC,
            used = 3,
            day = today
        )

        assertEquals(today, payload["diagnosticEvidenceQuotaDate"])
        val tokens = payload["diagnosticEvidenceQuotaTokens"] as List<*>
        assertEquals(3, tokens.size)
        assertEquals(3, tokens.distinct().size)

        val reset = EvidenceSubmissionQuota.managedUsagePayload(
            channel = EvidenceSubmissionQuota.Channel.COORDINATES,
            used = 0,
            day = today
        )
        assertEquals(emptyList<String>(), reset["coordinateEvidenceQuotaTokens"])
    }
}
