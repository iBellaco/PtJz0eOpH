package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.SeasonalEffect
import com.example.data.SeasonalEffectsManager
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

private const val FULL_TURN = (2 * Math.PI).toFloat()

private val confettiColors = listOf(Color(0xFFFFD166), Color(0xFF72E0E0), Color(0xFFFF8CB8), Color(0xFFB99CFF))

// Whole trips per animation period keep position and velocity continuous at the seam.
internal fun seasonalFall(phase: Float, seed: Float, trips: Int) = (seed + phase * trips) % 1f

/**
 * Decorative, input-transparent effects for the application activity. The
 * floating assistant renders through a separate surface and deliberately never
 * hosts this layer.
 */
@Composable
fun SeasonalEffectsLayer(modifier: Modifier = Modifier) {
    val config by SeasonalEffectsManager.config.collectAsStateWithLifecycle()
    var localDate by remember { mutableStateOf(SeasonalEffectsManager.localDate()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            localDate = SeasonalEffectsManager.localDate()
        }
    }
    val activeEffects = remember(config, localDate) { config.activeEffectsAt(localDate) }
    if (activeEffects.isEmpty()) return

    val transition = rememberInfiniteTransition(label = "seasonal_effects")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(60_000, easing = LinearEasing)),
        label = "seasonal_effects_progress"
    )

    Box(modifier = modifier.testTag("seasonal_effect_layer")) {
        if (SeasonalEffect.CHRISTMAS in activeEffects) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("seasonal_christmas_effect")
            ) {
                val phase = progress
                val margin = 10.dp.toPx()
                repeat(40) { index ->
                    val drift = seasonalFall(phase, index * 0.173f, 2 + index % 4)
                    val x = ((index * 0.371f % 1f) + sin(phase * 4 * FULL_TURN + index) * 0.025f) * size.width
                    val y = drift * (size.height + 2 * margin) - margin
                    val radius = (1.1f + (index % 4) * 0.48f).dp.toPx()
                    val tint = if (index % 5 == 0) Color(0xFFFFD166) else Color.White
                    drawCircle(tint.copy(alpha = 0.44f + (index % 3) * 0.10f), radius, Offset(x, y))
                    if (index % 6 == 0) {
                        drawLine(
                            tint.copy(alpha = 0.55f),
                            Offset(x - radius * 2, y), Offset(x + radius * 2, y), 1.dp.toPx()
                        )
                        drawLine(
                            tint.copy(alpha = 0.55f),
                            Offset(x, y - radius * 2), Offset(x, y + radius * 2), 1.dp.toPx()
                        )
                    }
                }
            }
        }
        if (SeasonalEffect.NEW_YEAR in activeEffects) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("seasonal_new_year_effect")
            ) {
                val phase = progress
                val margin = 12.dp.toPx()
                repeat(32) { index ->
                    val arc = seasonalFall(phase, index * 0.217f, 3 + index % 3)
                    val x = ((index * 0.269f % 1f) + sin(phase * 6 * FULL_TURN + index) * 0.045f) * size.width
                    val y = arc * (size.height + 2 * margin) - margin
                    val length = (3.5f + index % 4).dp.toPx()
                    val angle = phase * 12 * FULL_TURN + index * 0.9f
                    val color = confettiColors[index % confettiColors.size].copy(alpha = 0.66f)
                    drawLine(
                        color,
                        Offset(x, y),
                        Offset(x + cos(angle) * length, y + sin(angle) * length),
                        strokeWidth = 1.8.dp.toPx()
                    )
                }
            }
        }
    }
}
