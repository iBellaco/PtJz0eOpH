package com.example.service

import com.example.model.LaneRole
import com.example.service.screen.DraftScanResult
import com.example.service.screen.TenthPickHudPolicy

internal fun OverlayState.syncScannedAllies(result: DraftScanResult): Int {
    val locked = manualLockedAllySlots.filterValues { it }.keys
    // The slot-local mapping is the source of truth. The role map can contain
    // a stale entry from an earlier frame when a player's lane title changed
    // into a champion name; never let that stale entry hide the current slot.
    val byRole = mutableMapOf<LaneRole, com.example.model.Champion>()
    for ((slot, role) in result.allyRolesBySlot) {
        result.alliesBySlot[slot]?.let { byRole.putIfAbsent(role, it) }
    }
    // A role map is derived data and can lag one OCR frame behind the physical
    // slot map. Never use it to relocate a champion whose screen slot was
    // already observed but whose lane title is pending in this frame.
    val slotLocalIds = result.alliesBySlot.values.map { it.id }.toSet()
    for ((role, champion) in result.alliesByRole) {
        if (champion.id !in slotLocalIds) byRole.putIfAbsent(role, champion)
    }
    val pending = result.alliesBySlot.filterKeys { it !in result.allyRolesBySlot }
        .values.distinctBy { it.id }
    val pendingIds = pending.map { it.id }.toSet()
    // A partial frame can see the champion title but miss its lane title. Keep
    // an existing HUD row in that case; moving it to `pending` made confirmed
    // ADC selections disappear or appear in Jungle between valid captures.
    val current = allies.toList()
    val next = com.example.service.screen.AllyDraftReconciler.hudAllies(
        current, byRole, locked, result.allyRolesBySlot.values.toSet() + byRole.keys)
    val assignedIds = next.filterNotNull().map { it.id }.toSet()
    val detectedIds = assignedIds + pendingIds
    val changes = next.indices.count { allies[it]?.id != next[it]?.id }
    androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
        next.forEachIndexed { index, champion -> allies[index] = champion }
        for (index in enemies.indices) {
            if (manualLockedEnemySlots[index] != true && enemies[index]?.id in detectedIds)
                enemies[index] = null
        }
        val visibleIds = next.filterNotNull().map { it.id }.toSet()
        val retainedPending = unassignedAllies.filter { it.id !in visibleIds }
        unassignedAllies.clear()
        unassignedAllies.addAll((retainedPending + pending)
            .distinctBy { it.id }
            .filterNot { it.id in assignedIds || it.id in visibleIds })
    }
    return changes
}

internal fun OverlayState.syncScannedEnemies(result: DraftScanResult): Int {
    val roles = com.example.service.screen.AllyDraftReconciler.roles
    val next = com.example.service.screen.EnemyDraftReconciler.hudEnemies(
        enemies.toList(), result.enemiesByRole, confirmedAllies, manualLockedEnemySlots.filterValues { it }.keys)
    val changes = next.indices.count { enemies[it]?.id != next[it]?.id }
    androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
        next.forEachIndexed { index, champion ->
            enemies[index] = champion
            if (champion == null) enemyConfidences.remove(roles[index])
            else if (manualLockedEnemySlots[index] != true)
                enemyConfidences[roles[index]] = result.enemyConfidencesByRole[roles[index]] ?: 85
        }
    }
    return changes
}

/** Apply the final confirmed portrait to the same state displayed by the overlay. */
internal fun OverlayState.applyConfirmedLastPick(result: DraftScanResult) {
    // Once the tenth pick closed this scan, late classifier reports belong to
    // the completed frame sequence and must not replace the saved champion.
    if (completedDraftLocked) return
    val champion = result.lastPickChampion ?: return
    val previousId = trackedLastPick?.takeIf { it.first == result.tenthPickIsAlly }?.second
    var applied = false
    val roles = listOf(LaneRole.TOP, LaneRole.JUNGLE, LaneRole.MID, LaneRole.ADC, LaneRole.SUPPORT)
    when (result.tenthPickIsAlly) {
        true -> {
            // La detección del retrato puede ser válida aunque el OCR no haya
            // asociado una línea al slot. En ese caso, conserva los nueve picks
            // y coloca el último únicamente en el hueco aliado libre.
            val expected = result.tenthPickSlotIndex?.let { result.allyRolesBySlot[it] }
                ?.let(roles::indexOf)?.takeIf { it >= 0 }
            TenthPickHudPolicy.targetIndex(result.isLastPickConfirmed, champion,
                allies.toList(), enemies.toList(), manualLockedAllySlots.filterValues { it }.keys,
                expected, previousId, unassignedOwn = unassignedAllies)
                ?.let { allies[it] = champion; applied = true }
        }
        false -> TenthPickHudPolicy.targetIndex(result.isLastPickConfirmed, champion,
            enemies.toList(), allies.toList(), manualLockedEnemySlots.filterValues { it }.keys,
            replaceChampionId = previousId, unassignedOther = unassignedAllies
        )?.let { index ->
            enemies[index] = champion
            applied = true
            enemyConfidences[roles[index]] = com.example.service.screen.EnemyRoleInference.confidence(champion, roles[index])
        }
        null -> Unit
    }
    val ownTeam = if (result.tenthPickIsAlly == true) allies else enemies
    val scannedTarget = if (result.tenthPickIsAlly == true) result.alliesBySlot[result.tenthPickSlotIndex]
        else result.enemiesBySlot[result.tenthPickSlotIndex]
    if (result.isLastPickConfirmed && result.tenthPickIsAlly != null &&
        (applied || previousId == champion.id || scannedTarget?.id == champion.id) &&
        ownTeam.any { it?.id == champion.id }) {
        trackedLastPick = result.tenthPickIsAlly to champion.id
        if (result.tenthPickIsAlly == false) {
            // The last portrait can change the optimal roles of all five enemies.
            // A portrait confirms identity, never 100% certainty of an enemy lane.
            val policy = com.example.service.screen.EnemyRoleInference
            val locked = manualLockedEnemySlots.filterValues { it }.keys.mapNotNull { index ->
                enemies.getOrNull(index)?.let { roles[index] to it }
            }.toMap()
            val estimated = policy.resolve(enemies.filterNotNull(), locked)
            androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                roles.forEachIndexed { index, role ->
                    enemies[index] = estimated[role]
                    estimated[role]?.let { enemyConfidences[role] = policy.confidence(it, role) }
                }
            }
        }
        // Keep this preview replaceable until the selection screen disappears.
    }
}

/** A different visible portrait invalidates the earlier tenth-pick preview. */
internal fun OverlayState.clearChangedLastPick(isAlly: Boolean, candidateId: String) {
    val previous = trackedLastPick?.takeIf { it.first == isAlly && it.second != candidateId } ?: return
    if (completedDraftLocked) return
    com.example.service.screen.DraftVisionScanner.invalidateVisualTenthPick(isAlly, previous.second)
    val team = if (isAlly) allies else enemies
    val locks = if (isAlly) manualLockedAllySlots else manualLockedEnemySlots
    androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
        for (index in team.indices) {
            if (team[index]?.id == previous.second && locks[index] != true) team[index] = null
        }
        unassignedAllies.removeAll { isAlly && it.id == previous.second }
        trackedLastPick = null
    }
}
