package app.saypurse.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

enum class OrbMode { IDLE, LISTENING, THINKING }

private val OrbLight = Color(0xFF8BF2E1)
private val OrbDeep = Color(0xFF129C88)

/**
 * The big round mic. Idle it breathes and a soft shine turns across it, so it never looks dead;
 * listening it swells, glows and sends out rings, with bars that follow the voice ([level], 0..1);
 * thinking it shows three bouncing dots.
 */
@Composable
fun VoiceOrb(
    mode: OrbMode,
    level: () -> Float,
    size: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Saypurse.colors
    val listening = mode == OrbMode.LISTENING
    val t = rememberInfiniteTransition(label = "orb")
    val breathe by t.animateFloat(
        0f, 1f, infiniteRepeatable(tween(if (listening) 1100 else 3600), RepeatMode.Reverse), label = "breathe",
    )
    val spinSlow by t.animateFloat(0f, 360f, infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "spin")
    val spinFast by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "spinFast")
    val ripple by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "ripple")
    val swell by animateFloatAsState(
        when (mode) { OrbMode.LISTENING -> 1.1f; OrbMode.THINKING -> 1.02f; else -> 1f },
        spring(dampingRatio = 0.8f, stiffness = 200f), label = "swell",
    )
    val float = if (mode == OrbMode.IDLE) (breathe - 0.5f) * -8f else 0f
    val spin = if (mode == OrbMode.IDLE) spinSlow else spinFast

    // While listening, the whole orb follows the voice: it swells and glows as you talk.
    // The recorder reports a level per audio chunk (a step every 40-80 ms), so it is eased over time
    // here, the same at any frame rate: about 0.1 s to rise and 0.35 s to fall.
    var now by remember { mutableLongStateOf(0L) }
    var voice by remember { mutableFloatStateOf(0f) }
    if (listening) {
        LaunchedEffect(Unit) {
            var last = 0L
            while (true) withFrameMillis {
                val dt = if (last == 0L) 16f else (it - last).coerceIn(1L, 100L).toFloat()
                last = it
                now = it
                val target = level().coerceIn(0f, 1f)
                val tau = if (target > voice) 100f else 350f
                voice += (target - voice) * (1f - exp(-dt / tau))
            }
        }
    }
    val v = if (listening) voice else 0f

    Box(modifier.size(size * 1.7f), contentAlignment = Alignment.Center) {
        // Halo and rings, drawn behind the orb.
        Canvas(Modifier.fillMaxSize()) {
            val r = size.toPx() / 2 * swell
            val halo = r * (1.05f + 0.3f * breathe + 0.35f * v)
            val glow = if (listening) (0.55f + 0.45f * v) else 0.45f + 0.3f * breathe
            drawCircle(
                Brush.radialGradient(listOf(c.accent.copy(alpha = glow), c.accent.copy(alpha = 0f)), center, halo * 1.25f),
                radius = halo * 1.25f,
            )
            if (listening) {
                // Rings drift out at a steady pace and fade as they go; the voice only makes them brighter.
                repeat(3) { i ->
                    val p = (ripple + i / 3f) % 1f
                    val fade = (1 - p) * (1 - p)
                    drawCircle(
                        c.accent.copy(alpha = (0.45f + 0.4f * v) * fade), radius = r * (1 + 0.7f * p),
                        style = Stroke(width = 2.5f.dp.toPx()),
                    )
                }
                // A ring that hugs the orb and breathes out with each word.
                drawCircle(
                    c.accent.copy(alpha = 0.4f + 0.45f * v), radius = r * (1.05f + 0.15f * v),
                    style = Stroke(width = 3.dp.toPx()),
                )
            }
        }
        Box(
            Modifier
                .size(size)
                .graphicsLayer {
                    val grow = swell + 0.1f * v
                    scaleX = grow; scaleY = grow
                    translationY = float * density
                }
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(OrbLight, c.accent, OrbDeep), center = Offset.Unspecified))
                .drawWithContent {
                    drawContent()
                    // The turning shine.
                    rotate(spin) {
                        drawCircle(
                            Brush.sweepGradient(
                                0f to Color.Transparent, 0.55f to Color.Transparent, 0.7f to Color.White.copy(alpha = 0.28f),
                                0.85f to Color.Transparent, 1f to Color.Transparent,
                            ),
                            radius = this.size.minDimension,
                        )
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null,
                    role = Role.Button, onClickLabel = if (listening) "Stop" else "Speak", onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            when (mode) {
                OrbMode.IDLE -> Icon(Icons.Outlined.Mic, "Speak", tint = c.onAccent, modifier = Modifier.size(size * 0.34f))
                OrbMode.LISTENING -> Bars({ v }, { now }, size)
                OrbMode.THINKING -> Dots(size)
            }
        }
    }
}

/**
 * Seven bars that rise with the voice, tallest in the middle; a slow wave runs through them so they
 * stay alive, and each bar eases to its height so nothing jumps.
 */
@Composable
private fun Bars(voice: () -> Float, now: () -> Long, orb: Dp) {
    val c = Saypurse.colors
    val count = 7
    val heights = remember { FloatArray(count) }
    val last = remember { LongArray(1) } // plain, not state: it changes while drawing
    Canvas(Modifier.size(orb * 0.62f)) {
        val t = now()
        val v = voice()
        val dt = if (last[0] == 0L) 16f else (t - last[0]).coerceIn(0L, 100L).toFloat()
        last[0] = t
        val ease = 1f - exp(-dt / 90f)
        val gap = size.width / (count * 2 - 1)
        val w = gap
        for (i in 0 until count) {
            val mid = 1f - abs(i - 3) / 4.5f
            val wave = 0.5f + 0.5f * sin(t / 260f - i * 0.8f)
            val target = 0.14f + mid * (0.08f * wave + 0.8f * v * (0.6f + 0.4f * wave))
            heights[i] += (target - heights[i]) * ease
            val h = (size.height * heights[i]).coerceIn(w, size.height)
            drawRoundRect(
                c.onAccent,
                topLeft = Offset(i * 2 * gap, (size.height - h) / 2),
                size = androidx.compose.ui.geometry.Size(w, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2, w / 2),
            )
        }
    }
}

@Composable
private fun Dots(orb: Dp) {
    val c = Saypurse.colors
    val t = rememberInfiniteTransition(label = "dots")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "p")
    val scale = orb / 132.dp
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp * scale)) {
        repeat(3) { i ->
            val phase = ((p - i * 0.15f) % 1f + 1f) % 1f
            val lift = sin(phase * Math.PI).toFloat()
            Box(
                Modifier.offset(y = (-6 * lift).dp * scale).size(9.dp * scale)
                    .graphicsLayer { alpha = 0.5f + 0.5f * lift }
                    .clip(CircleShape).background(c.onAccent),
            )
        }
    }
}
