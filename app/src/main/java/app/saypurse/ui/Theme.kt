package app.saypurse.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Saypurse's own colours: a near-black (or near-white) ground, raised cards, one teal accent. */
@Immutable
data class SaypurseColors(
    val dark: Boolean,
    val bg: Color,
    /** Cards, fields, the totals strip. */
    val surface: Color,
    /** Bottom sheets, dialogs, pressed states. */
    val surfaceHigh: Color,
    val border: Color,
    val text: Color,
    /** Secondary lines: dates, labels, hints. */
    val muted: Color,
    /** Fill for buttons, the mic, the brand tile. */
    val accent: Color,
    /** Text and icons drawn on [accent]. */
    val onAccent: Color,
    /** Accent used as text on [bg]/[surface]: links, the active tab. */
    val accentText: Color,
    /** Tinted fill: the Owner's bubbles, selected pills. */
    val accentSoft: Color,
    val onAccentSoft: Color,
    /** Money coming to the Owner. */
    val positive: Color,
    val positiveSoft: Color,
    /** Money the Owner owes. */
    val negative: Color,
    val negativeSoft: Color,
    /** Expense tiles. */
    val info: Color,
    val infoSoft: Color,
    val neutralSoft: Color,
)

val DarkSaypurse = SaypurseColors(
    dark = true,
    bg = Color(0xFF0B0C0E),
    surface = Color(0xFF15171A),
    surfaceHigh = Color(0xFF1C1F23),
    border = Color(0xFF24282D),
    text = Color(0xFFECEEF0),
    muted = Color(0xFFA3AAB2),
    accent = Color(0xFF33D1B8),
    onAccent = Color(0xFF062923),
    accentText = Color(0xFF33D1B8),
    accentSoft = Color(0xFF133A35),
    onAccentSoft = Color(0xFFE6FBF7),
    positive = Color(0xFF4ADE9B),
    positiveSoft = Color(0xFF16302A),
    negative = Color(0xFFFF8A80),
    negativeSoft = Color(0xFF3A1D1D),
    info = Color(0xFF7CC4F5),
    infoSoft = Color(0xFF1E2A33),
    neutralSoft = Color(0xFF22262B),
)

val LightSaypurse = SaypurseColors(
    dark = false,
    bg = Color(0xFFF4F5F6),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFFFFFFF),
    border = Color(0xFFE2E5E8),
    text = Color(0xFF121416),
    muted = Color(0xFF5B636C),
    accent = Color(0xFF33D1B8),
    onAccent = Color(0xFF062923),
    accentText = Color(0xFF0B7F6F),
    accentSoft = Color(0xFFD9F4EF),
    onAccentSoft = Color(0xFF0A3B34),
    positive = Color(0xFF137A3E),
    positiveSoft = Color(0xFFE2F4E8),
    negative = Color(0xFFC0392B),
    negativeSoft = Color(0xFFFCE7E5),
    info = Color(0xFF1F6FB2),
    infoSoft = Color(0xFFE3EEF8),
    neutralSoft = Color(0xFFEEF0F2),
)

private val LocalSaypurse = staticCompositionLocalOf { DarkSaypurse }

object Saypurse {
    val colors: SaypurseColors @Composable get() = LocalSaypurse.current
}

private fun scheme(k: SaypurseColors) = (if (k.dark) darkColorScheme() else lightColorScheme()).copy(
    primary = k.accent,
    onPrimary = k.onAccent,
    primaryContainer = k.accentSoft,
    onPrimaryContainer = k.onAccentSoft,
    secondary = k.accentText,
    onSecondary = k.onAccent,
    secondaryContainer = k.accentSoft,
    onSecondaryContainer = k.onAccentSoft,
    tertiary = k.info,
    tertiaryContainer = k.infoSoft,
    background = k.bg,
    onBackground = k.text,
    surface = k.bg,
    onSurface = k.text,
    surfaceVariant = k.surface,
    onSurfaceVariant = k.muted,
    surfaceContainerLowest = k.bg,
    surfaceContainerLow = k.surface,
    surfaceContainer = k.surface,
    surfaceContainerHigh = k.surfaceHigh,
    surfaceContainerHighest = k.surfaceHigh,
    outline = k.border,
    outlineVariant = k.border,
    error = k.negative,
    errorContainer = k.negativeSoft,
)

private val SaypurseShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/** Teal on near-black, or the matching light version, following the phone's light/dark setting. */
@Composable
fun SaypurseTheme(content: @Composable () -> Unit) {
    val k = if (isSystemInDarkTheme()) DarkSaypurse else LightSaypurse
    CompositionLocalProvider(LocalSaypurse provides k) {
        MaterialTheme(colorScheme = scheme(k), shapes = SaypurseShapes, content = content)
    }
}
