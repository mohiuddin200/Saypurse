package app.kori.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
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
    val c = Kori.colors
    val listening = mode == OrbMode.LISTENING
    val t = rememberInfiniteTransition(label = "orb")
    val breathe by t.animateFloat(
        0f, 1f, infiniteRepeatable(tween(if (listening) 1100 else 3600), RepeatMode.Reverse), label = "breathe",
    )
    val spinSlow by t.animateFloat(0f, 360f, infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "spin")
    val spinFast by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "spinFast")
    val ripple by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "ripple")
    val swell by animateFloatAsState(
        when (mode) { OrbMode.LISTENING -> 1.1f; OrbMode.THINKING -> 1.02f; else -> 1f },
        spring(dampingRatio = 0.45f, stiffness = 300f), label = "swell",
    )
    val float = if (mode == OrbMode.IDLE) (breathe - 0.5f) * -8f else 0f
    val spin = if (mode == OrbMode.IDLE) spinSlow else spinFast

    Box(modifier.size(size * 1.7f), contentAlignment = Alignment.Center) {
        // Halo and rings, drawn behind the orb.
        Canvas(Modifier.fillMaxSize()) {
            val r = size.toPx() / 2 * swell
            val halo = r * (1.05f + 0.3f * breathe)
            val glow = if (listening) 0.85f else 0.45f + 0.3f * breathe
            drawCircle(
                Brush.radialGradient(listOf(c.accent.copy(alpha = glow), c.accent.copy(alpha = 0f)), center, halo * 1.25f),
                radius = halo * 1.25f,
            )
            if (listening) {
                repeat(3) { i ->
                    val p = (ripple + i / 3f) % 1f
                    drawCircle(
                        c.accent.copy(alpha = 0.7f * (1 - p)), radius = r * (1 + 0.75f * p),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }
        }
        Box(
            Modifier
                .size(size)
                .graphicsLayer { scaleX = swell; scaleY = swell; translationY = float * density }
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
                OrbMode.LISTENING -> Bars(level, size)
                OrbMode.THINKING -> Dots(size)
            }
        }
    }
}

/** Seven bars that follow the voice, tallest in the middle, with a little life of their own. */
@Composable
private fun Bars(level: () -> Float, orb: Dp) {
    val c = Kori.colors
    var now by remember { mutableLongStateOf(0L) }
    var smooth by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) withFrameMillis {
            now = it
            smooth += (level() - smooth) * 0.35f
        }
    }
    val scale = orb / 132.dp
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp * scale), verticalAlignment = Alignment.CenterVertically) {
        repeat(7) { i ->
            val mid = 1f - abs(i - 3) / 4f
            val wobble = 0.55f + 0.45f * sin(now / 110f + i * 1.3f)
            val h = 8f + (6f + 40f * smooth) * mid * wobble
            Box(
                Modifier.width(5.dp * scale).height(h.dp * scale)
                    .clip(RoundedCornerShape(3.dp)).background(c.onAccent),
            )
        }
    }
}

@Composable
private fun Dots(orb: Dp) {
    val c = Kori.colors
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
