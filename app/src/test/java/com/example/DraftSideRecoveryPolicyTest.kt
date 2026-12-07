package com.example

import com.example.model.Champion
import com.example.service.screen.DraftSideRecoveryPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftSideRecoveryPolicyTest {
    @Test fun rivalOnlyEvidenceKeepsAutomaticScanInRecovery() {
        assertTrue(DraftSideRecoveryPolicy.needsAllyRecovery(
            allies = emptyList(), enemies = listOf(Champion(id = "janna", name = "Janna"))
        ))
    }

    @Test fun recoveryEndsWhenAnyAllyIsConfirmedOrNoRivalExists() {
        assertFalse(DraftSideRecoveryPolicy.needsAllyRecovery(
            allies = listOf(Champion(id = "yone", name = "Yone")), enemies = listOf(Champion(id = "janna", name = "Janna"))
        ))
        assertFalse(DraftSideRecoveryPolicy.needsAllyRecovery(
            allies = emptyList(), enemies = emptyList()
        ))
    }
}
