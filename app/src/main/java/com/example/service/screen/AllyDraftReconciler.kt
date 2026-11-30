package com.example.service.screen

import com.example.model.Champion
import com.example.model.LaneRole

/** Keeps screen positions separate from the five role rows in the HUD. */
object AllyDraftReconciler {
    val roles = listOf(LaneRole.TOP, LaneRole.JUNGLE, LaneRole.MID, LaneRole.ADC, LaneRole.SUPPORT)
    private const val FULL_UNPICKED_READS_TO_CLEAR_CONFIRMED = 2

    /**
     * A title that returns to a lane can mean the player deliberately removed a
     * pre-lock pick, but it can also be a neighbouring OCR read.  A confirmed
     * ally therefore survives until two consecutive full, stable lane reads.
     * Fast passes are never deletion evidence.
     */
    fun nextConfirmedUnpickedEvidence(
        alreadyConfirmed: Boolean,
        freshChampionObserved: Boolean,
        stableLaneObserved: Boolean,
        exhaustiveRead: Boolean,
        previousEvidence: Int
    ): Int = when {
        !alreadyConfirmed || freshChampionObserved -> 0
        !exhaustiveRead -> previousEvidence
        !stableLaneObserved -> 0
        else -> (previousEvidence + 1).coerceAtMost(FULL_UNPICKED_READS_TO_CLEAR_CONFIRMED)
    }

    fun shouldClearConfirmedChampion(unpickedEvidence: Int): Boolean =
        unpickedEvidence >= FULL_UNPICKED_READS_TO_CLEAR_CONFIRMED

    fun rememberedRoles(
        visibleLanes: Map<Int, LaneRole>,
        previousLanes: Map<Int, LaneRole>,
        champions: Map<Int, Champion> = emptyMap(),
        previousChampions: Map<Int, Champion> = emptyMap()
    ): Map<Int, LaneRole> {
        // Conflicting OCR readings are ambiguous; never reserve one lane twice.
        val visible = visibleLanes.filterKeys { it in 0..4 }
        val counts = visible.values.groupingBy { it }.eachCount()
        val resolved = visible.filterValues { counts[it] == 1 }.toMutableMap()
        val proposals = mutableMapOf<Int, LaneRole>()
        for (slot in 0..4) {
            if (slot in visible) continue
            // A lane belongs to the player's slot, including when champions are
            // exchanged. Champion identity cannot move or replace that evidence.
            val role = previousLanes[slot]
            if (role != null && role !in visible.values) proposals[slot] = role
        }
        val rememberedCounts = proposals.values.groupingBy { it }.eachCount()
        resolved.putAll(proposals.filterValues { rememberedCounts[it] == 1 })
        return resolved.toMap()
    }

    fun observedRoles(visible: Map<Int, LaneRole>, previous: Map<Int, LaneRole>): Map<Int, LaneRole> {
        val known = rememberedRoles(visible, previous)
        // Four distinct observed lanes determine the remaining slot uniquely.
        return if (known.size == 4) known + ((0..4).single { it !in known } to roles.single { it !in known.values }) else known
    }

    /**
     * Keeps a selected ally attached to the lane observed in its own screen
     * row. Once a pick locks, its lane title becomes the champion name and a
     * partial later OCR read can otherwise borrow a neighbouring lane title.
     */
    fun observedRolesKeepingConfirmedSlots(
        visible: Map<Int, LaneRole>,
        previous: Map<Int, LaneRole>,
        confirmedSlots: Set<Int>
    ): Map<Int, LaneRole> {
        val validPrevious = previous.filterKeys { it in 0..4 }
        val frozenCandidates = validPrevious.filterKeys { it in confirmedSlots }
        val frozenCounts = frozenCandidates.values.groupingBy { it }.eachCount()
        val resolved = frozenCandidates
            .filterValues { frozenCounts[it] == 1 }
            .toMutableMap()
        val occupiedRoles = resolved.values.toMutableSet()

        // Fresh OCR may update only a row that has not been anchored by a
        // confirmed champion. Conflicting labels remain intentionally pending.
        val freshCandidates = visible
            .filter { (slot, role) ->
                slot in 0..4 && slot !in confirmedSlots && slot !in resolved && role !in occupiedRoles
            }
        val freshCounts = freshCandidates.values.groupingBy { it }.eachCount()
        val acceptedFreshSlots = mutableSetOf<Int>()
        freshCandidates.forEach { (slot, role) ->
            if (freshCounts[role] == 1 && occupiedRoles.add(role)) {
                resolved[slot] = role
                acceptedFreshSlots += slot
            }
        }

        // Pending rows may retain an earlier lane only when no current title
        // claims it successfully. They can still move before their champion is
        // locked, but a fresh title that collides with a frozen row is not
        // usable evidence and must not erase their remembered lane.
        val rememberedCandidates = validPrevious.filter { (slot, role) ->
            val freshWasAccepted = slot in acceptedFreshSlots
            slot !in resolved && slot !in confirmedSlots && role !in occupiedRoles && !freshWasAccepted
        }
        val rememberedCounts = rememberedCandidates.values.groupingBy { it }.eachCount()
        rememberedCandidates.forEach { (slot, role) ->
            if (rememberedCounts[role] == 1 && occupiedRoles.add(role)) resolved[slot] = role
        }

        return if (resolved.size == 4 && resolved.values.distinct().size == 4) {
            resolved + ((0..4).single { it !in resolved } to roles.single { it !in resolved.values })
        } else {
            resolved.toMap()
        }
    }

    /** Pin the local player's lane to that same screen slot and remove a stale duplicate. */
    fun pinUserSlotRole(
        rolesBySlot: Map<Int, LaneRole>,
        userSlot: Int?,
        userRole: LaneRole?
    ): Map<Int, LaneRole> {
        val slot = userSlot ?: return rolesBySlot
        val role = userRole ?: return rolesBySlot
        if (slot !in 0..4) return rolesBySlot
        return rolesBySlot
            .filterKeys { it in 0..4 && it != slot }
            .filterValues { it != role }
            .toMutableMap()
            .apply { this[slot] = role }
            .toMap()
    }

    fun resolveRoles(
        champions: Map<Int, Champion>,
        remembered: Map<Int, LaneRole>,
        previousAssignments: Map<Int, LaneRole> = emptyMap(),
        smiteSlots: Set<Int> = emptySet()
    ): Map<Int, LaneRole> {
        val fixed = rememberedRoles(remembered, emptyMap())
        val slots = (0..4).filterNot { it in fixed }
        val available = roles.filterNot { it in fixed.values }
        var best = fixed
        var bestScore = Int.MIN_VALUE
        fun visit(index: Int, remaining: List<LaneRole>, assignment: Map<Int, LaneRole>, score: Int) {
            if (index == slots.size) {
                if (score > bestScore) {
                    bestScore = score
                    best = assignment
                }
                return
            }
            val slot = slots[index]
            val champ = champions[slot]
            for (role in remaining) {
                val affinity = when {
                    champ == null -> 0
                    champ.primaryRole == role -> 100
                    role in champ.secondaryRoles -> 50
                    else -> 0
                }
                val smite = if (slot in smiteSlots && role == LaneRole.JUNGLE) 200 else 0
                val continuity = if (previousAssignments[slot] == role) 1 else 0
                visit(index + 1, remaining - role, assignment + (slot to role), score + affinity + smite + continuity)
            }
        }
        visit(0, available, fixed, 0)
        return best
    }

    fun hudAllies(
        current: List<Champion?>,
        scannedByRole: Map<LaneRole, Champion>,
        lockedIndices: Set<Int>,
        observedRoles: Set<LaneRole> = roles.toSet()
    ): List<Champion?> {
        val lockedIds = lockedIndices.mapNotNull { current.getOrNull(it)?.id }.toSet()
        val used = lockedIds.toMutableSet()
        return roles.mapIndexed { index, role ->
            if (index in lockedIndices) current.getOrNull(index)
            else if (role in observedRoles) scannedByRole[role]?.takeIf { used.add(it.id) }
            else current.getOrNull(index)?.takeIf { it.id !in scannedByRole.values.map { c -> c.id } && used.add(it.id) }
        }
    }
}
