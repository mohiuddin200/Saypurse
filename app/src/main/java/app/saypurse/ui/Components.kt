package app.saypurse.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import app.saypurse.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Luggage
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The Saypurse mark: the purse-wave logo on a teal tile, then the name. */
@Composable
fun BrandMark(tile: Dp = 34.dp, nameSize: Int = 24) {
    val c = Saypurse.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(tile).clip(RoundedCornerShape(tile * 0.3f)).background(c.accent),
            contentAlignment = Alignment.Center,
        ) {
            Image(painterResource(R.drawable.ic_logo_mark), contentDescription = null, modifier = Modifier.size(tile))
        }
        Text("Saypurse", color = c.accentText, fontWeight = FontWeight.Bold, fontSize = nameSize.sp, letterSpacing = (-0.3).sp)
    }
}

/** A 64dp header with a hairline under it. Pass [onBack] for a pushed screen, or [brand] for a tab. */
@Composable
fun SaypurseTopBar(
    title: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val c = Saypurse.colors
    Column(Modifier.fillMaxWidth().background(c.bg).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(start = if (onBack != null) 4.dp else 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.text) }
            }
            Box(Modifier.weight(1f)) {
                if (title == null) BrandMark()
                else Text(title, color = c.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            actions()
        }
        HorizontalDivider(color = c.border)
    }
}

@Composable
fun SettingsButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(Icons.Outlined.Settings, "Settings", tint = Saypurse.colors.text) }
}

/** A raised card: surface fill, hairline border, 16dp corners. [highlight] draws an accent border instead. */
@Composable
@OptIn(ExperimentalFoundationApi::class)
fun SaypurseCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    highlight: Boolean = false,
    color: Color = Saypurse.colors.surface,
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Saypurse.colors
    val border = BorderStroke(if (highlight) 1.5.dp else 1.dp, if (highlight) c.accent.copy(alpha = 0.7f) else c.border)
    if (onLongClick != null) {
        Surface(
            modifier = modifier.clip(shape).combinedClickable(onClick = { onClick?.invoke() }, onLongClick = onLongClick),
            shape = shape, color = color, border = border, contentColor = c.text,
        ) {
            Column(content = content)
        }
    } else if (onClick != null) {
        Surface(onClick = onClick, modifier = modifier, shape = shape, color = color, border = border, contentColor = c.text) {
            Column(content = content)
        }
    } else {
        Surface(modifier = modifier, shape = shape, color = color, border = border, contentColor = c.text) {
            Column(content = content)
        }
    }
}

enum class Tone { POSITIVE, NEGATIVE, NEUTRAL, ACCENT, INFO }

@Composable
fun toneColors(t: Tone): Pair<Color, Color> {
    val c = Saypurse.colors
    return when (t) {
        Tone.POSITIVE -> c.positiveSoft to c.positive
        Tone.NEGATIVE -> c.negativeSoft to c.negative
        Tone.NEUTRAL -> c.neutralSoft to c.muted
        Tone.ACCENT -> c.accentSoft to c.accentText
        Tone.INFO -> c.infoSoft to c.info
    }
}

/** The rounded-square tile at the start of a row: a person's initial or an icon. */
@Composable
fun Tile(tone: Tone, size: Dp = 46.dp, letter: String? = null, icon: ImageVector? = null) {
    val (bg, fg) = toneColors(tone)
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(size * 0.48f))
        else Text(letter.orEmpty(), color = fg, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.4f).sp)
    }
}

fun initial(name: String?): String = name?.trim()?.firstOrNull()?.uppercase() ?: "?"

/** Colour for a Person Balance: positive means they owe the Owner. */
@Composable
fun balanceColor(b: Long): Color = when {
    b > 0 -> Saypurse.colors.positive
    b < 0 -> Saypurse.colors.negative
    else -> Saypurse.colors.muted
}

fun balanceTone(b: Long): Tone = when {
    b > 0 -> Tone.POSITIVE
    b < 0 -> Tone.NEGATIVE
    else -> Tone.NEUTRAL
}

/** WALLET NAME * style label above a field or section. */
@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), modifier = modifier, color = Saypurse.colors.muted,
        fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.9.sp,
    )
}

/** A filled field on a surface, with an optional label above it. */
@Composable
fun SaypurseField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    help: String? = null,
    isError: Boolean = false,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    prefix: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = Saypurse.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (label != null) FieldLabel(label)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = placeholder?.let { { Text(it, color = c.muted) } },
            prefix = prefix?.let { { Text(it, color = c.muted) } },
            leadingIcon = leading,
            trailingIcon = trailing,
            isError = isError,
            singleLine = singleLine,
            maxLines = maxLines,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            visualTransformation = visualTransformation,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = c.surface,
                unfocusedContainerColor = c.surface,
                errorContainerColor = c.surface,
                focusedBorderColor = c.accent,
                unfocusedBorderColor = c.border,
                errorBorderColor = c.negative,
                cursorColor = c.accent,
                focusedTextColor = c.text,
                unfocusedTextColor = c.text,
            ),
        )
        if (help != null) Text(help, color = c.muted, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

/** The full-width teal button: ADD WALLET style. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    height: Dp = 56.dp,
    uppercase: Boolean = true,
) {
    val c = Saypurse.colors
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.height(height),
        shape = RoundedCornerShape(if (height >= 56.dp) 16.dp else 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = c.accent, contentColor = c.onAccent,
            disabledContainerColor = c.neutralSoft, disabledContentColor = c.muted,
        ),
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            if (uppercase) text.uppercase() else text,
            fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = if (uppercase) 0.6.sp else 0.sp,
        )
    }
}

/** A bordered, transparent button for the second choice next to a [PrimaryButton]. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 44.dp,
    color: Color = Saypurse.colors.text,
    container: Color = Color.Transparent,
    borderColor: Color = Saypurse.colors.border,
) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, modifier = modifier.height(height),
        shape = RoundedCornerShape(if (height >= 56.dp) 16.dp else 12.dp),
        border = BorderStroke(1.dp, borderColor),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = container, contentColor = color),
    ) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
}

/** A pill switch between a few choices ("Since settled" / "Full history"). */
@Composable
fun <T> PillSwitch(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val c = Saypurse.colors
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surface)
            .border(1.dp, c.border, RoundedCornerShape(14.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (on) c.accentSoft else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, color = if (on) c.accentText else c.muted, fontSize = 14.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1,
                )
            }
        }
    }
}

/** A rounded chip: category, date shortcut, "Same as Rafi". */
@Composable
fun SaypurseChip(text: String, selected: Boolean = false, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val c = Saypurse.colors
    Row(
        Modifier.height(36.dp).clip(RoundedCornerShape(18.dp))
            .background(if (selected) c.accentSoft else Color.Transparent)
            .border(1.dp, if (selected) c.accent else c.border, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = if (trailing != null) 4.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text, color = if (selected) c.accentText else c.text, fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
        trailing?.invoke()
    }
}

/** The pinned area under a pushed screen that holds its one main button. */
@Composable
fun BottomAction(content: @Composable ColumnScope.() -> Unit) {
    val c = Saypurse.colors
    Column(Modifier.fillMaxWidth().background(c.bg).navigationBarsPadding().imePadding()) {
        HorizontalDivider(color = c.border)
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp), content = content)
    }
}

enum class Tab { CHAT, MONTHS, TRIPS, PEOPLE }

/**
 * Chat and People with the tab bar under them. The bar steps aside while the keyboard is up,
 * so the Chat input sits right on the keyboard.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TabHost(tab: Tab, onTab: (Tab) -> Unit, content: @Composable () -> Unit) {
    val c = Saypurse.colors
    val showBar = !WindowInsets.isImeVisible
    Column(Modifier.fillMaxSize().background(c.bg)) {
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .then(if (showBar) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier),
        ) { content() }
        if (showBar) {
            Column(Modifier.fillMaxWidth().background(if (c.dark) Color(0xFF0E0F12) else c.surface).navigationBarsPadding()) {
                HorizontalDivider(color = c.border)
                Row(Modifier.fillMaxWidth().height(68.dp)) {
                    TabItem("Talk", Icons.Outlined.Mic, tab == Tab.CHAT) { onTab(Tab.CHAT) }
                    TabItem("Months", Icons.Outlined.CalendarMonth, tab == Tab.MONTHS) { onTab(Tab.MONTHS) }
                    TabItem("Trips", Icons.Outlined.Luggage, tab == Tab.TRIPS) { onTab(Tab.TRIPS) }
                    TabItem("People", Icons.Outlined.People, tab == Tab.PEOPLE) { onTab(Tab.PEOPLE) }
                }
            }
        }
    }
}

@Composable
private fun RowScope.TabItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val c = Saypurse.colors
    val color = if (selected) c.accentText else c.muted
    Box(
        Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                Modifier.align(Alignment.TopCenter).width(64.dp).height(3.dp)
                    .clip(RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp)).background(c.accentText),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, tint = color, modifier = Modifier.size(24.dp))
            Text(label, color = color, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
        }
    }
}

/** The ground every screen sits on: sets the background and the default text colour. */
@Composable
fun SaypurseScreen(content: @Composable ColumnScope.() -> Unit) {
    val c = Saypurse.colors
    Surface(Modifier.fillMaxSize(), color = c.bg, contentColor = c.text) {
        Column(Modifier.fillMaxSize(), content = content)
    }
}

/** A round icon tile used for empty and locked states. */
@Composable
fun BigIcon(icon: ImageVector, size: Dp = 72.dp) {
    val c = Saypurse.colors
    Box(Modifier.size(size).clip(CircleShape).background(c.accentSoft), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = c.accentText, modifier = Modifier.size(size * 0.45f))
    }
}
