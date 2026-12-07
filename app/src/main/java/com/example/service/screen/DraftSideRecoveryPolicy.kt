package com.example.service.screen

import com.example.model.Champion

/**
 * A one-sided OCR result is useful evidence, but never a finished draft.
 * Keep the automatic scan alive until at least one allied title is confirmed.
 */
internal object DraftSideRecoveryPolicy {
    fun needsAllyRecovery(allies: Collection<Champion>, enemies: Collection<Champion>): Boolean =
        enemies.isNotEmpty() && allies.isEmpty()
}
