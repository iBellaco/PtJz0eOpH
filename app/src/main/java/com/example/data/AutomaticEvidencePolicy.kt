package com.example.data

/** Timing and entitlement rules for evidence collected without a Hub button. */
object AutomaticEvidencePolicy {
    const val DIAGNOSTIC_DELAY_MS = 120_000L

    /** Evidence is created only after the draft detector has a complete ten-pick frame. */
    fun shouldSendDraftEvidence(
        completeDraft: Boolean,
        alreadySent: Boolean
    ): Boolean = completeDraft && !alreadySent

    fun shouldSendDiagnostic(
        isPremium: Boolean,
        autoScanEnabled: Boolean,
        alreadySent: Boolean
    ): Boolean = isPremium && autoScanEnabled && !alreadySent
}
