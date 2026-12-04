package com.example.data

/** Timing and entitlement rules for evidence collected without a Hub button. */
object AutomaticEvidencePolicy {
    const val BAN_EVIDENCE_DELAY_MS = 51_000L
    const val DIAGNOSTIC_DELAY_MS = 180_000L

    fun shouldSendBanEvidence(
        isPremium: Boolean,
        confirmedBanCount: Int,
        alreadySent: Boolean
    ): Boolean = isPremium && confirmedBanCount > 0 && !alreadySent

    fun shouldSendDiagnostic(
        isPremium: Boolean,
        autoScanEnabled: Boolean,
        alreadySent: Boolean
    ): Boolean = isPremium && autoScanEnabled && !alreadySent
}
