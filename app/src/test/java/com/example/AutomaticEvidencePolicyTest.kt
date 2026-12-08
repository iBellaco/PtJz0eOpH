package com.example

import com.example.data.AutomaticEvidencePolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticEvidencePolicyTest {
    @Test fun `solo un draft completo habilita la evidencia`() {
        assertTrue(AutomaticEvidencePolicy.shouldSendDraftEvidence(completeDraft = true, alreadySent = false))
        assertFalse(AutomaticEvidencePolicy.shouldSendDraftEvidence(completeDraft = false, alreadySent = false))
        assertFalse(AutomaticEvidencePolicy.shouldSendDraftEvidence(completeDraft = true, alreadySent = true))
    }

    @Test fun `diagnostico automatico requiere dos minutos de Auto Scan y Premium`() {
        assertTrue(AutomaticEvidencePolicy.shouldSendDiagnostic(true, autoScanEnabled = true, alreadySent = false))
        assertFalse(AutomaticEvidencePolicy.shouldSendDiagnostic(false, autoScanEnabled = true, alreadySent = false))
        assertFalse(AutomaticEvidencePolicy.shouldSendDiagnostic(true, autoScanEnabled = false, alreadySent = false))
        assertFalse(AutomaticEvidencePolicy.shouldSendDiagnostic(true, autoScanEnabled = true, alreadySent = true))
    }

    @Test fun `el diagnóstico conserva el retraso de dos minutos`() {
        assertTrue(AutomaticEvidencePolicy.DIAGNOSTIC_DELAY_MS == 120_000L)
    }
}
