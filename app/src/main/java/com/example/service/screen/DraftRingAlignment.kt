package com.example.service.screen

import android.graphics.Bitmap
import android.graphics.Rect
import kotlin.math.*

/** Fits visible portrait rings, rather than inferring game margins from the phone model. */
internal object DraftRingAlignment {
    /** Preserve an established grid; a clearly foreign horizontal preset still needs initial recovery. */
    internal fun alignRows(ys: List<Float>, height: Int, radius: Int, observations: List<Pair<Int, Int>>,
                           recoverForeignColumn: Boolean = false): List<Float> {
        if (observations.size < 2) return ys
        fun median(values: List<Float>): Float {
            val sorted = values.sorted()
            return (sorted[(sorted.size-1)/2] + sorted[sorted.size/2]) / 2f
        }
        val offsets = observations.map { (slot, y) -> y - ys[slot] * height }
        if (!recoverForeignColumn && observations.size < 3 && offsets.max() - offsets.min() > maxOf(3f, radius * .20f)) return ys
        val slopes = if (observations.size < 3 && !recoverForeignColumn) emptyList() else observations.flatMapIndexed { index, a ->
            observations.drop(index+1).mapNotNull { b ->
                val nominal = (ys[b.first] - ys[a.first]) * height
                if (abs(nominal) < 1f) null else ((b.second-a.second)/nominal).takeIf { it in .85f..1.15f }
            }
        }
        val scale = if (slopes.isEmpty()) 1f else median(slopes)
        val shift = median(observations.map { (slot,y) -> y - ys[slot]*height*scale })
        // Slot spacing belongs to the grid, not to the artwork in a single portrait.
        // Snapping individual rows back to a noisy rim undoes this robust fit.
        return ys.map { ((it*height*scale+shift)/height).coerceIn(0f,1f) }
    }

    // With the visor active the game can dim or recolor its rings. Use the
    // direction of the strongest RGB edge instead of requiring a team color.
    private fun prepareRingGradients(pixels: IntArray, width: Int, height: Int) {
        if (height < 3) {
            pixels.fill(0)
            return
        }
        val rows = Array(2) { IntArray(width) }
        for (y in 1 until height - 1) {
            val row = rows[y % 2]
            val offset = y * width
            for (x in 1 until width - 1) {
                val i = offset + x
                var best = 24 * 24
                var packed = 0
                for (shift in 0..16 step 8) {
                    val dx = ((pixels[i + 1] ushr shift) and 255) - ((pixels[i - 1] ushr shift) and 255)
                    val dy = ((pixels[i + width] ushr shift) and 255) - ((pixels[i - width] ushr shift) and 255)
                    val strength = dx * dx + dy * dy
                    if (strength > best) {
                        best = strength
                        packed = (dx shl 16) or (dy and 0xffff)
                    }
                }
                row[x] = packed
            }
            // The following derivative still needs this source row.
            rows[(y - 1) % 2].copyInto(pixels, offset - width)
        }
        rows[(height - 2) % 2].copyInto(pixels, (height - 2) * width)
        pixels.fill(0, (height - 1) * width, pixels.size)
    }

    fun align(bitmap: Bitmap, base: VisionCalibrationConfig, excluded: Rect?, ignoreDebugRings: Boolean = false,
              previous: VisionCalibrationConfig = base, onEnemyMeasured: (() -> Unit)? = null,
              bounds: Rect = DraftFrameGeometry.contentBounds(bitmap),
              alignEnemy: Boolean = true): VisionCalibrationConfig {
        if (bounds != Rect(0, 0, bitmap.width, bitmap.height)) {
            // Measure the game content before downsampling. On a square capture,
            // black bars otherwise consume most of the 720px processing budget
            // and expand the vertical search into the adjacent spell icons.
            fun mapSlots(config: VisionCalibrationConfig, toContent: Boolean): VisionCalibrationConfig {
                fun x(v: Float) = if (toContent) (v * bitmap.width - bounds.left) / bounds.width()
                    else (bounds.left + v * bounds.width()) / bitmap.width
                fun y(v: Float) = if (toContent) (v * bitmap.height - bounds.top) / bounds.height()
                    else (bounds.top + v * bounds.height()) / bitmap.height
                val scale = if (toContent) bitmap.height.toFloat() / bounds.height()
                    else bounds.height().toFloat() / bitmap.height
                return config.copy(
                    avatarDiameterRatio = config.avatarDiameterRatio * scale,
                    allyAvatarCenterX = x(config.allyAvatarCenterX), enemyAvatarCenterX = x(config.enemyAvatarCenterX),
                    allySlotXRatios = config.allySlotXRatios.map(::x), enemySlotXRatios = config.enemySlotXRatios.map(::x),
                    allySlotYRatios = config.allySlotYRatios.map(::y), enemySlotYRatios = config.enemySlotYRatios.map(::y),
                    allySlotDiameterRatios = config.allySlotDiameterRatios.map { it * scale },
                    enemySlotDiameterRatios = config.enemySlotDiameterRatios.map { it * scale })
            }
            val content = Bitmap.createBitmap(bitmap, bounds.left, bounds.top, bounds.width(), bounds.height())
            try {
                val mask = excluded?.let { Rect(it).takeIf { rect -> rect.intersect(bounds) }
                    ?.apply { offset(-bounds.left, -bounds.top) } }
                return mapSlots(align(content, mapSlots(base, true), mask, ignoreDebugRings,
                    mapSlots(previous, true), onEnemyMeasured, Rect(0, 0, content.width, content.height), alignEnemy), false)
            } finally { content.recycle() }
        }
        if (bitmap.width > 1280 || bitmap.height > 720) {
            val scale = minOf(1280f / bitmap.width, 720f / bitmap.height)
            val reduced = Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                (bitmap.height * scale).roundToInt().coerceAtLeast(1), true)
            try {
                val mask = excluded?.let { Rect(floor(it.left * scale).toInt(), floor(it.top * scale).toInt(),
                    ceil(it.right * scale).toInt(), ceil(it.bottom * scale).toInt()) }
                return align(reduced, base, mask, ignoreDebugRings, previous, onEnemyMeasured,
                    Rect(0, 0, reduced.width, reduced.height), alignEnemy)
            } finally { reduced.recycle() }
        }
        val w = bitmap.width; val h = bitmap.height
        // Some physical layouts expose a lane placeholder at one X and move a
        // selected allied portrait to the shared avatar column. Treat that as
        // a per-row two-state geometry instead of forcing all visible rings to
        // the median of one column.
        // Only measured physical profiles are allowed to use the two-state
        // allied geometry. Adaptive/edge-anchored layouts intentionally use
        // one inferred column and must keep their existing regression guard.
        val splitAllyGeometry = base.measuredBanGeometry && base.allySlotXRatios.any {
            abs(it - base.allyAvatarCenterX) >= .02f
        }
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        if (ignoreDebugRings) prepareRingGradients(pixels, w, h)
        data class ColumnFit(val xs: List<Float>, val ys: List<Float>, val diameterScale: Float,
                             val measuredSlots: Set<Int> = (0..4).toSet(), val coverage: Int = 0)
        fun fit(ally: Boolean, diameterScale: Float = 1f): ColumnFit? {
            val ys = if (ally) base.allySlotYRatios else base.enemySlotYRatios
            val fits = mutableListOf<Triple<Int, Pair<Int, Int>, Int>>()
            val radius = (h * base.getSlotDiameter(ally, 2) * diameterScale / 2).roundToInt().coerceAtLeast(8)
            val radialRange = maxOf(3, (radius * .12f).toInt())
            val edgeDistance = maxOf(4, (radius * .16f).toInt())
            fun colorDistance(a: Int, b: Int): Int =
                abs(((a shr 16) and 255)-((b shr 16) and 255)) +
                    abs(((a shr 8) and 255)-((b shr 8) and 255)) + abs((a and 255)-(b and 255))
            val samples = List(40) { angle ->
                val a = angle * 2 * Math.PI / 40
                (cos(a) * radius).roundToInt() to (sin(a) * radius).roundToInt()
            }
            val interiorOffsets=listOf(-.5f to 0f,.5f to 0f,0f to -.5f,0f to .5f,
                0f to 0f,-.35f to -.35f,.35f to .35f).map { (dx,dy) ->
                (radius*dx).toInt() to (radius*dy).toInt()
            }
            for (slot in 0..4) {
                val nominalY = (ys[slot] * h).toInt()
                val nominalX = w * (if(ally) base.getAllySlotX(slot) else base.getEnemySlotX(slot))
                val debugX = w * (if (ally) previous.getAllySlotX(slot) else previous.getEnemySlotX(slot))
                val debugY = h * (if (ally) previous.allySlotYRatios else previous.enemySlotYRatios)[slot]
                val debugRadius = h * previous.getSlotDiameter(ally, slot) / 2f
                val debugInnerSquared = (debugRadius - 3f).coerceAtLeast(0f).let { it * it }
                val debugOuterSquared = (debugRadius + 3f).let { it * it }
                val minX = (w * if (ally) .035 else .76).toInt()
                val maxX = (w * if (ally) .24 else .975).toInt()
                val minY = max(radius, nominalY - h / 25)
                val maxY = min(h - radius - 1, nominalY + h / 25)
                val minimumHits = when {
                    ignoreDebugRings -> 28
                    ally -> 20
                    else -> 16
                }
                fun evidence(cx: Int, cy: Int): Int {
                        if (excluded?.intersects(cx-radius, cy-radius, cx+radius, cy+radius) == true) return 0
                        // Color-only matches also need contrast inside the portrait.
                        if (!ignoreDebugRings) {
                            var low=255; var high=0
                            for ((dx,dy) in interiorOffsets) {
                                val color=pixels[(cy+dy).coerceIn(0,h-1)*w+(cx+dx).coerceIn(0,w-1)]
                                val brightness=(((color shr 16) and 255)+((color shr 8) and 255)+(color and 255))/3
                                low=min(low,brightness); high=max(high,brightness)
                            }
                            if(high-low<55) return 0
                        }
                        var hits = 0
                        var quality = 0
                        // Near the visor outline, demand an almost complete independent rim:
                        // short arcs on the portrait can otherwise displace a correct crop.
                        val overlapsOutline = ignoreDebugRings &&
                            hypot(cx - debugX, cy - debugY) < debugRadius * .5f
                        val requiredHits = if (overlapsOutline) 38 else minimumHits
                        for (index in samples.indices) {
                            if (hits + samples.size - index < requiredHits) return 0
                            val (dx, dy) = samples[index]
                            var bestRadialQuality = 0
                            for (dr in -radialRange..radialRange) {
                                val x = (cx + dx + dx * dr / radius).coerceIn(0,w-1)
                                val y = (cy + dy + dy * dr / radius).coerceIn(0,h-1)
                                // Do not use our own diagnostic outline as evidence of a game ring.
                                if (ignoreDebugRings) {
                                    val rx = x - debugX
                                    val ry = y - debugY
                                    val distanceSquared = rx * rx + ry * ry
                                    if (distanceSquared >= debugInnerSquared && distanceSquared <= debugOuterSquared) continue
                                    val gradient = pixels[y * w + x]
                                    val gx = gradient shr 16
                                    val gy = gradient.toShort().toInt()
                                    val radial = abs(gx * dx + gy * dy)
                                    val tangent = abs(gx * dy - gy * dx)
                                    if (radial > tangent * 3) {
                                        bestRadialQuality = max(bestRadialQuality, radialRange + 1 - abs(dr))
                                    }
                                    continue
                                }
                                val color = pixels[y*w+x]
                                val r = (color shr 16) and 255; val g = (color shr 8) and 255; val b = color and 255
                                val team = if (ally) b > 85 && g > 65 && b > r * 1.25 && g > r * 1.15
                                    else r > 100 && r > g * 1.45 && r > b * 1.15
                                // Selected allies can have a gold rim instead of
                                // cyan (the portrait visibility check accepts it
                                // too). Ignoring it favors smaller circles on
                                // spell artwork and leaves selected rows unlocated.
                                val selectedAlly = ally && r > 90 && g > 60 && b < g * .8f
                                if (!team && !selectedAlly) continue
                                val ox=(x+dx*edgeDistance/radius).coerceIn(0,w-1)
                                val oy=(y+dy*edgeDistance/radius).coerceIn(0,h-1)
                                val ix=(x-dx*edgeDistance/radius).coerceIn(0,w-1)
                                val iy=(y-dy*edgeDistance/radius).coerceIn(0,h-1)
                                // A colored patch is not a narrow circular rim. Both
                                // sides must differ, otherwise the blue game background wins.
                                if (colorDistance(color,pixels[oy*w+ox]) > 75 &&
                                    colorDistance(color,pixels[iy*w+ix]) > 45) {
                                    // A shifted circle can touch the same rim only at the
                                    // ends of the radial window. Prefer a centered rim,
                                    // not whichever portrait first reaches the hit count.
                                    bestRadialQuality = max(bestRadialQuality, radialRange + 1 - abs(dr))
                                }
                            }
                            if (bestRadialQuality > 0) hits++
                            quality += bestRadialQuality
                        }
                        // Keep coverage as a tie-breaker and as evidence for grid recovery.
                        return if (hits >= requiredHits) quality * 64 + hits else 0
                }
                var best = 0
                var center: Pair<Int, Int>? = null
                fun consider(cx: Int, cy: Int) {
                    val score = evidence(cx, cy)
                    val previous = center
                    val distance = hypot(cx-nominalX, (cy-nominalY).toFloat())
                    val previousDistance = previous?.let { hypot(it.first-nominalX, (it.second-nominalY).toFloat()) }
                    if (score > best || score > 0 && score == best &&
                        (previousDistance == null || distance < previousDistance)) {
                        best = score
                        center = cx to cy
                    }
                }
                for (cy in minY..maxY step 3) for (cx in minX..maxX step 3) consider(cx, cy)
                // Resolve the coarse 3px grid at capture resolution. This matters
                // when a letterboxed foldable reduces a portrait to a few dozen pixels.
                center?.let { coarse ->
                    for (cy in max(minY, coarse.second-3)..min(maxY, coarse.second+3))
                        for (cx in max(minX, coarse.first-3)..min(maxX, coarse.first+3)) consider(cx, cy)
                }
                center?.let { if (best > 0) fits += Triple(slot, it, best % 64) }
            }
            // Allied rows move independently when spells/portraits appear. Never
            // replace five different states with the median of one column.
            if (ally) {
                if (fits.isEmpty() || diameterScale != 1f && fits.size < 3) return null
                if (splitAllyGeometry) {
                    val measured = fits.associateBy { it.first }
                    val verticalEvidence = fits.filter { it.third >= 20 }
                    val alignedYs = if (verticalEvidence.size >= 2) {
                        alignRows(ys, h, radius,
                            verticalEvidence.map { it.first to it.second.second })
                    } else previous.allySlotYRatios
                    // Preserve the observed X for each row: selected rows use
                    // the global avatar column while empty rows keep their
                    // lane placeholder. Unseen rows retain their last state.
                    return ColumnFit(
                        List(5) { slot -> measured[slot]?.second?.first?.toFloat()?.div(w)
                            ?: previous.getAllySlotX(slot) },
                        List(5) { slot -> if (slot in measured) alignedYs[slot]
                            else previous.allySlotYRatios[slot] },
                        diameterScale, measured.keys, fits.sumOf { it.third })
                }
                // A coherent subset can stabilize weak partial rims, but it is
                // not evidence that every allied row belongs to that column.
                // Preserve independently observed, well-covered rings even when
                // only one row moves. Missing rows retain their last geometry.
                val medianX = fits.map { it.second.first }.sorted()[fits.size / 2]
                val consistent = fits.filter { abs(it.second.first - medianX) <= radius / 3 }
                if (consistent.size >= 2) {
                    val foreignColumn = consistent.count { (slot, center, coverage) ->
                        val nominalX = w * base.getAllySlotX(slot)
                        val displacement = abs(center.first - nominalX)
                        displacement > radius * 1.25f || coverage >= 28 && displacement > radius * .5f
                    } >= 2
                    // Agreement among visible rows does not locate hidden rows.
                    // Route both cases through the same per-slot fallback, and
                    // only mark observed slots as eligible for diameter updates.
                    val coherentColumn = consistent.size == fits.size
                    val measured = fits.filter { (slot, center, coverage) ->
                        abs(center.first - medianX) <= radius / 3 || coverage >= 32 ||
                            previous.getAllySlotX(slot) == base.getAllySlotX(slot)
                    }.associateBy { it.first }
                    // A preselection moves horizontally. Use all reliable rims to fit row spacing,
                    // including visible allies at a different X, and retain occluded rows.
                    val verticalEvidence = measured.values.filter { it in consistent || it.third >= 32 }
                    val alignedYs = alignRows(ys, h, radius,
                        verticalEvidence.map { it.first to it.second.second }, foreignColumn)
                    return ColumnFit(
                        List(5) { slot ->
                            val row = measured[slot]
                            when {
                                row == null -> previous.getAllySlotX(slot)
                                !coherentColumn && row.third >= 32 -> row.second.first.toFloat() / w
                                else -> medianX.toFloat() / w
                            }
                        },
                        List(5) { slot ->
                            if (slot in measured) alignedYs[slot] else previous.allySlotYRatios[slot]
                        }, diameterScale, measured.keys, coverage = measured.values.sumOf { it.third })
                }
                val measured = fits.associateBy { it.first }
                val verticalEvidence = fits.filter { it.third >= 32 }
                val alignedYs = if (verticalEvidence.size >= 2)
                    alignRows(ys, h, radius, verticalEvidence.map { it.first to it.second.second })
                else previous.allySlotYRatios
                return ColumnFit(
                    List(5) { slot -> measured[slot]?.second?.first?.toFloat()?.div(w)
                        ?: previous.getAllySlotX(slot) },
                    List(5) { slot -> if (slot in measured) alignedYs[slot] else previous.allySlotYRatios[slot] },
                    diameterScale, measured.keys,
                    fits.sumOf { it.third })
            }
            if (fits.size < 2) return null
            val medianX = fits.map { it.second.first }.sorted()[fits.size / 2]
            if (fits.count { abs(it.second.first - medianX) <= radius / 3 } < 2) return null

            // Keep each detected slot's Y instead of reusing another phone's row spacing.
            // This matters when the captured frame includes a different top inset or letterbox.
            val consistent = fits.filter { abs(it.second.first - medianX) <= radius / 3 }
            // Resizing crops needs stronger evidence than translating an existing grid.
            if (diameterScale != 1f && consistent.size < 3) return null
            // Robust row spacing from independent visible rings. One weak rim
            // on a face must not drag its row away from the rest of the column.
            // A preset from another layout can have both a different X and row spacing.
            // Once X agrees with the observed rings, sparse evidence must not stretch Y.
            val foreignColumn = consistent.count { (slot, center, coverage) ->
                val nominalX = w * if (ally) base.getAllySlotX(slot) else base.getEnemySlotX(slot)
                val displacement = abs(center.first - nominalX)
                // Sparse partial rims must not stretch a nearly correct grid. A
                // displacement larger than 1.25 radii, however, is unmistakably
                // another layout's preset and still needs its initial row recovery.
                displacement > radius * 1.25f || coverage >= 28 && displacement > radius * .5f
            } >= 2
            val alignedYs = alignRows(ys, h, radius, consistent.map { it.first to it.second.second }, foreignColumn)
            return ColumnFit(List(5) { medianX.toFloat() / w }, alignedYs, diameterScale)
        }
        // Some game layouts change HUD scale as well as capture dimensions. Only
        // try nearby physical sizes when the current size has no coherent column;
        // still require independent, consistent visible rings, never a phone preset.
        fun fitColumn(ally: Boolean): ColumnFit? {
            val nominal = fit(ally)
            if (!ally) return nominal ?: fit(false, .8f) ?: fit(false, 1.2f)
            // A small off-centre circle can match part of a larger rim. Independent
            // rows no longer have a column-consistency check to reject that fit.
            // Compare angular coverage at nearby sizes before accepting a weak fit.
            // Full coverage at the base size needs no extra searches.
            if (nominal?.coverage == 5 * 40) return nominal
            // A sub-sample gain after resampling is not evidence of a 20% size
            // change. Require four additional angular samples per observed ring
            // (10% of the 40-sample circumference) before replacing the base size.
            // Compare averages so an extra weak match cannot outweigh stronger
            // rings; missing rows still keep their own previous geometry.
            fun ColumnFit.meanCoverage() = coverage.toFloat() / measuredSlots.size
            val alternatives = listOfNotNull(fit(true, .8f), fit(true, 1.2f))
                .filter { nominal == null || it.meanCoverage() >= nominal.meanCoverage() + 4f }
            return alternatives.maxByOrNull { it.meanCoverage() } ?: nominal
        }
        val ally = fitColumn(true); val enemy = if (alignEnemy) fitColumn(false) else null
        if (enemy != null) onEnemyMeasured?.invoke()
        return base.copy(
            allyAvatarCenterX = if (splitAllyGeometry) base.allyAvatarCenterX
                else ally?.xs?.first() ?: previous.allyAvatarCenterX,
            allySlotXRatios = ally?.xs ?: previous.allySlotXRatios,
            allySlotYRatios = ally?.ys ?: previous.allySlotYRatios,
            allySlotDiameterRatios = ally?.let { fit -> base.allySlotDiameterRatios.mapIndexed { slot, diameter ->
                if (slot in fit.measuredSlots) diameter * fit.diameterScale else previous.getSlotDiameter(true, slot) } }
                ?: previous.allySlotDiameterRatios,
            enemyAvatarCenterX = enemy?.xs?.first() ?: previous.enemyAvatarCenterX,
            enemySlotXRatios = enemy?.xs ?: previous.enemySlotXRatios,
            enemySlotYRatios = enemy?.ys ?: previous.enemySlotYRatios,
            enemySlotDiameterRatios = enemy?.let { fit -> base.enemySlotDiameterRatios.map { it * fit.diameterScale } }
                ?: previous.enemySlotDiameterRatios
        )
    }
}
