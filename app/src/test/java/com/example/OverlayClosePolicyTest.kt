package com.example

import com.example.service.OverlayClosePolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayClosePolicyTest {
    @Test
    fun `close remains available before target window has a measured size`() {
        assertTrue(
            OverlayClosePolicy.isOverCloseTarget(
                bubbleLeft = 500,
                bubbleTop = 850,
                bubbleWidth = 46,
                bubbleHeight = 46,
                screenWidth = 1080,
                screenHeight = 960,
                density = 1f
            )
        )
    }

    @Test
    fun `close does not trigger in the middle of the screen`() {
        assertFalse(
            OverlayClosePolicy.isOverCloseTarget(
                bubbleLeft = 500,
                bubbleTop = 300,
                bubbleWidth = 46,
                bubbleHeight = 46,
                screenWidth = 1080,
                screenHeight = 960,
                density = 1f
            )
        )
    }

    @Test
    fun `measured target wins when the target is laid out`() {
        assertTrue(
            OverlayClosePolicy.isOverCloseTarget(
                bubbleLeft = 390,
                bubbleTop = 500,
                bubbleWidth = 46,
                bubbleHeight = 46,
                screenWidth = 1080,
                screenHeight = 960,
                density = 1f,
                measuredTargetLeft = 380,
                measuredTargetTop = 490,
                measuredTargetWidth = 80,
                measuredTargetHeight = 80
            )
        )
    }
}
