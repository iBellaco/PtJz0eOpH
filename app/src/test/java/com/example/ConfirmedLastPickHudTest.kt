package com.example

import com.example.model.Champion
import com.example.model.LaneRole
import com.example.service.OverlayState
import com.example.service.screen.DraftScanResult
import com.example.service.syncScannedAllies
import com.example.service.syncScannedEnemies
import org.junit.Assert.assertEquals
import org.junit.Test

class ConfirmedLastPickHudTest {
    @Test fun slotLocalLaneEvidenceOverridesAStaleRoleMap() {
        val jhin = Champion(id = "jhin", name = "Jhin")
        val nocturne = Champion(id = "nocturne", name = "Nocturne")
        val state = OverlayState()
        val result = DraftScanResult(
            allies = listOf(jhin, nocturne),
            enemies = emptyList(),
            alliesBySlot = mapOf(0 to jhin, 3 to nocturne),
            // Simulate the stale map that previously put Jhin in Jungle.
            alliesByRole = mapOf(LaneRole.JUNGLE to jhin),
            allyRolesBySlot = mapOf(3 to LaneRole.JUNGLE),
            isSuccessful = true,
            statusMessage = ""
        )

        state.syncScannedAllies(result)

        assertEquals("nocturne", state.allies[1]?.id)
    }

    @Test fun partialFrameCannotRemoveAnAlreadyAssignedAdc() {
        val adc = Champion(id = "vi", name = "Vi")
        val state = OverlayState()
        state.syncScannedAllies(DraftScanResult(
            allies = listOf(adc), enemies = emptyList(),
            alliesBySlot = mapOf(3 to adc),
            alliesByRole = mapOf(LaneRole.ADC to adc),
            allyRolesBySlot = mapOf(3 to LaneRole.ADC),
            isSuccessful = true, statusMessage = ""
        ))

        // The following capture keeps Vi's title but has no stable lane text;
        // its derived map still carries an old Jungle guess.
        state.syncScannedAllies(DraftScanResult(
            allies = listOf(adc), enemies = emptyList(),
            alliesBySlot = mapOf(3 to adc),
            alliesByRole = mapOf(LaneRole.JUNGLE to adc),
            isSuccessful = true, statusMessage = ""
        ))

        assertEquals("vi", state.allies[3]?.id)
        assertEquals(null, state.allies[1])
        assertEquals(emptyList<String>(), state.unassignedAllies.map { it.id })
    }

    @Test fun alliedConfirmationRemovesTheSameChampionFromTheRivalHud() {
        val volibear = Champion(id = "volibear", name = "Volibear")
        val state = OverlayState()
        state.syncScannedEnemies(DraftScanResult(
            allies = emptyList(), enemies = listOf(volibear),
            enemiesByRole = mapOf(LaneRole.JUNGLE to volibear),
            isSuccessful = true, statusMessage = ""
        ))
        assertEquals("volibear", state.enemies[1]?.id)

        state.syncScannedAllies(DraftScanResult(
            allies = listOf(volibear), enemies = emptyList(),
            alliesBySlot = mapOf(1 to volibear),
            alliesByRole = mapOf(LaneRole.JUNGLE to volibear),
            allyRolesBySlot = mapOf(1 to LaneRole.JUNGLE),
            isSuccessful = true, statusMessage = ""
        ))
        state.syncScannedEnemies(DraftScanResult(
            allies = listOf(volibear), enemies = emptyList(),
            isSuccessful = true, statusMessage = ""
        ))

        assertEquals("volibear", state.allies[1]?.id)
        assertEquals(null, state.enemies[1])
    }
}
