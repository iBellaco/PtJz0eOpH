package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.SeasonalEffect
import com.example.data.SeasonalEffectsManager
import com.example.data.SeasonalGreeting
import com.example.util.currentAppLanguage
import com.example.util.trStr
import kotlinx.coroutines.delay
import java.util.Calendar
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
    // This layer is hosted inside DraftingApp's language provider so the
    // language preview is reflected before the user confirms the selection.
    val language = currentAppLanguage()
    var localMoment by remember { mutableStateOf(SeasonalEffectsManager.localMoment()) }
    LaunchedEffect(Unit) {
        while (true) {
            val clock = Calendar.getInstance()
            localMoment = SeasonalEffectsManager.localMoment(clock)
            val elapsedInMinute = clock.get(Calendar.SECOND) * 1_000L + clock.get(Calendar.MILLISECOND)
            delay((60_000L - elapsedInMinute).coerceAtLeast(250L))
        }
    }
    val activeEffects = remember(config, localMoment) { config.activeEffectsAt(localMoment) }
    val activeGreetings = remember(config, localMoment) { config.activeGreetingsAt(localMoment) }
    if (activeEffects.isEmpty() && activeGreetings.isEmpty()) return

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
                modifier = Modifier.fillMaxSize().testTag("seasonal_christmas_effect")
            ) {
                val margin = 10.dp.toPx()
                repeat(40) { index ->
                    val drift = seasonalFall(progress, index * 0.173f, 2 + index % 4)
                    val x = ((index * 0.371f % 1f) + sin(progress * 4 * FULL_TURN + index) * 0.025f) * size.width
                    val y = drift * (size.height + 2 * margin) - margin
                    val radius = (1.1f + (index % 4) * 0.48f).dp.toPx()
                    val tint = if (index % 5 == 0) Color(0xFFFFD166) else Color.White
                    drawCircle(tint.copy(alpha = 0.44f + (index % 3) * 0.10f), radius, Offset(x, y))
                    if (index % 6 == 0) {
                        drawLine(tint.copy(alpha = 0.55f), Offset(x - radius * 2, y), Offset(x + radius * 2, y), 1.dp.toPx())
                        drawLine(tint.copy(alpha = 0.55f), Offset(x, y - radius * 2), Offset(x, y + radius * 2), 1.dp.toPx())
                    }
                }
            }
        }
        if (SeasonalEffect.NEW_YEAR in activeEffects) {
            Canvas(
                modifier = Modifier.fillMaxSize().testTag("seasonal_new_year_effect")
            ) {
                val margin = 12.dp.toPx()
                repeat(32) { index ->
                    val arc = seasonalFall(progress, index * 0.217f, 3 + index % 3)
                    val x = ((index * 0.269f % 1f) + sin(progress * 6 * FULL_TURN + index) * 0.045f) * size.width
                    val y = arc * (size.height + 2 * margin) - margin
                    val length = (3.5f + index % 4).dp.toPx()
                    val angle = progress * 12 * FULL_TURN + index * 0.9f
                    val color = confettiColors[index % confettiColors.size].copy(alpha = 0.66f)
                    drawLine(color, Offset(x, y), Offset(x + cos(angle) * length, y + sin(angle) * length), 1.8.dp.toPx())
                }
                repeat(4) { index ->
                    val center = Offset(size.width * (0.2f + index * 0.2f), size.height * (0.18f + (index % 2) * 0.12f))
                    val ray = (16 + index * 6).dp.toPx()
                    repeat(8) { spoke ->
                        val angle = progress * FULL_TURN + spoke * FULL_TURN / 8f
                        drawLine(confettiColors[index].copy(alpha = 0.42f), center,
                            Offset(center.x + cos(angle) * ray, center.y + sin(angle) * ray), 1.dp.toPx())
                    }
                }
            }
        }
        if (activeGreetings.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(top = 34.dp, start = 24.dp, end = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (SeasonalGreeting.CHRISTMAS in activeGreetings) {
                    SeasonalGreeting(
                        title = trStr(language, "¡Feliz Navidad!"),
                        subtitle = trStr(language, "Que la Grieta ilumine tus partidas."),
                        background = Color(0xFF0F5132).copy(alpha = 0.92f),
                        accent = Color(0xFFFFD166),
                        tag = "seasonal_christmas_greeting"
                    )
                }
                if (SeasonalGreeting.NEW_YEAR in activeGreetings) {
                    SeasonalGreeting(
                        title = trStr(language, "¡Feliz Año Nuevo!"),
                        subtitle = trStr(language, "Que tus próximos drafts comiencen con victoria."),
                        background = Color(0xFF342E78).copy(alpha = 0.92f),
                        accent = Color(0xFFFF8CB8),
                        tag = "seasonal_new_year_greeting"
                    )
                }
            }
        }
    }
}

@Composable
private fun SeasonalGreeting(
    title: String,
    subtitle: String,
    background: Color,
    accent: Color,
    tag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .background(background, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(title, color = accent, fontSize = 18.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
        Text(subtitle, color = Color.White, fontSize = 10.sp, textAlign = TextAlign.Center)
    }
}
