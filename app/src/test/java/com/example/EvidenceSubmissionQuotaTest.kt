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
}
