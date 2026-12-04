package com.example

import com.example.data.AutomaticEvidencePolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticEvidencePolicyTest {
    @Test fun `cualquier baneo confirmado habilita la evidencia tras 51 segundos`() {
        assertTrue(AutomaticEvidencePolicy.shouldSendBanEvidence(true, 1, alreadySent = false))
        assertTrue(AutomaticEvidencePolicy.shouldSendBanEvidence(true, 10, alreadySent = false))
        assertFalse(AutomaticEvidencePolicy.shouldSendBanEvidence(true, 0, alreadySent = false))
        assertFalse(AutomaticEvidencePolicy.shouldSendBanEvidence(true, 1, alreadySent = true))
    }

    @Test fun `diagnostico automatico requiere tres minutos de Auto Scan y Premium`() {
        assertTrue(AutomaticEvidencePolicy.shouldSendDiagnostic(true, autoScanEnabled = true, alreadySent = false))
        assertFalse(AutomaticEvidencePolicy.shouldSendDiagnostic(false, autoScanEnabled = true, alreadySent = false))
        assertFalse(AutomaticEvidencePolicy.shouldSendDiagnostic(true, autoScanEnabled = false, alreadySent = false))
        assertFalse(AutomaticEvidencePolicy.shouldSendDiagnostic(true, autoScanEnabled = true, alreadySent = true))
    }

    @Test fun `los temporizadores conservan los valores solicitados`() {
        assertTrue(AutomaticEvidencePolicy.BAN_EVIDENCE_DELAY_MS == 51_000L)
        assertTrue(AutomaticEvidencePolicy.DIAGNOSTIC_DELAY_MS == 180_000L)
    }
}
