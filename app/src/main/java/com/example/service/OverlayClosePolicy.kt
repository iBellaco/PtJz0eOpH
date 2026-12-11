package com.example.service

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Geometry used by the floating bubble's explicit close target.
 *
 * WindowManager may report a zero-sized target for the first frames after its
 * visibility changes. The fallback keeps the close gesture deterministic
 * instead of making it depend on an asynchronous layout pass.
 */
internal object OverlayClosePolicy {
    private const val TARGET_SIZE_DP = 54f
    private const val TARGET_BOTTOM_MARGIN_DP = 24f
    private const val CLOSE_RADIUS_DP = 72f
    private const val BOTTOM_BAND_DP = 96f

    fun isOverCloseTarget(
        bubbleLeft: Int,
        bubbleTop: Int,
        bubbleWidth: Int,
        bubbleHeight: Int,
        screenWidth: Int,
        screenHeight: Int,
        density: Float,
        measuredTargetLeft: Int? = null,
        measuredTargetTop: Int? = null,
        measuredTargetWidth: Int? = null,
        measuredTargetHeight: Int? = null
    ): Boolean {
        if (screenWidth <= 0 || screenHeight <= 0 || bubbleWidth <= 0 || bubbleHeight <= 0) {
            return false
        }

        val fallbackTargetSize = max(1, (TARGET_SIZE_DP * density).toInt())
        val hasMeasuredTarget = measuredTargetLeft != null && measuredTargetTop != null &&
            measuredTargetWidth != null && measuredTargetHeight != null &&
            measuredTargetWidth > 0 && measuredTargetHeight > 0
        val targetWidth = if (hasMeasuredTarget) measuredTargetWidth!! else fallbackTargetSize
        val targetHeight = if (hasMeasuredTarget) measuredTargetHeight!! else fallbackTargetSize
        val targetCenterX = if (hasMeasuredTarget) {
            measuredTargetLeft!! + targetWidth / 2f
        } else {
            screenWidth / 2f
        }
        val targetCenterY = if (hasMeasuredTarget) {
            measuredTargetTop!! + targetHeight / 2f
        } else {
            screenHeight - TARGET_BOTTOM_MARGIN_DP * density - targetHeight / 2f
        }

        val bubbleCenterX = bubbleLeft + bubbleWidth / 2f
        val bubbleCenterY = bubbleTop + bubbleHeight / 2f
        val closeRadius = CLOSE_RADIUS_DP * density
        val distance = hypot(bubbleCenterX - targetCenterX, bubbleCenterY - targetCenterY)
        if (distance <= closeRadius) return true

        // A final WindowManager update can arrive after ACTION_UP. Keep a
        // generous bottom band so a valid drop is not lost to that race.
        val bottomBand = BOTTOM_BAND_DP * density
        return bubbleTop + bubbleHeight >= screenHeight - bottomBand &&
            abs(bubbleCenterX - screenWidth / 2f) <= bottomBand
    }
}
