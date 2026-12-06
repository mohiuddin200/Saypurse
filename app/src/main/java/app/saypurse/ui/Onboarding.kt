package app.saypurse.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.EmojiFoodBeverage
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PedalBike
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.saypurse.core.checkGeminiKey
import app.saypurse.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * First launch, one idea per screen: what Saypurse does, the Owner's name, why it needs a key,
 * pasting the key, then a first thing to say. Only Gemini is asked for here; DeepSeek and the
 * Groq backup live in Settings.
 */
private enum class Step { WELCOME, NAME, WHY_KEY, PASTE, READY }

/** What checking the pasted key found. */
private sealed interface KeyState {
    data object Empty : KeyState
    data object Checking : KeyState
    data object Works : KeyState
    data class Problem(val message: String) : KeyState
}

/**
 * What a Gemini key from AI Studio looks like: the older AIza… form or the newer AQ.… form.
 * Only used to decide whether to offer a copied key; the real test is asking Google.
 */
private val GEMINI_KEY = Regex("^(AIza[0-9A-Za-z_-]{30,}|AQ\\.[0-9A-Za-z_.-]{20,})$")

@Composable
fun OnboardingScreen(settings: Settings, onRestore: () -> Unit, onRestoreDrive: () -> Unit, onDone: () -> Unit) {
    var step by rememberSaveable { mutableStateOf(Step.WELCOME) }
    var name by rememberSaveable { mutableStateOf(settings.ownerName) }
    var key by rememberSaveable { mutableStateOf(settings.geminiKey) }
    var keyState by remember { mutableStateOf<KeyState>(KeyState.Empty) }
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current

    fun check(k: String) {
        val trimmed = k.trim()
        key = trimmed
        if (trimmed.isEmpty()) { keyState = KeyState.Empty; return }
        if (trimmed.contains("://") || trimmed.contains(' ') || trimmed.length < 20) {
            keyState = KeyState.Problem(
                "That doesn't look like a key. On Google's page, tap Copy next to the key, not the page link.",
            )
            return
        }
        keyState = KeyState.Checking
        scope.launch {
            val problem = withContext(Dispatchers.IO) { checkGeminiKey(trimmed) }
            if (key != trimmed) return@launch // changed while we were checking
            keyState = when {
                problem == null -> KeyState.Works
                problem.startsWith("No connection") ->
                    KeyState.Problem("Couldn't reach Google. Check your internet and try again.")
                else -> KeyState.Problem("Google didn't accept this key. It may be incomplete. Copy it again and paste once more.")
            }
        }
    }

    // A key restored from an earlier, unfinished setup: check it once so Continue can light up.
    LaunchedEffect(Unit) { if (key.isNotBlank()) check(key) }

    fun openGoogle() {
        step = Step.PASTE
        runCatching { uri.openUri(KeyService.GEMINI.url) }
    }

    fun finish() {
        settings.ownerName = name
        settings.geminiKey = key
        onDone()
    }

    BackHandler(enabled = step != Step.WELCOME && step != Step.READY) {
        step = Step.entries[step.ordinal - 1]
    }

    SaypurseScreen {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            TopRow(step) { step = Step.entries[step.ordinal - 1] }
            AnimatedContent(
                targetState = step,
                modifier = Modifier.weight(1f),
                transitionSpec = {
                    val forward = targetState.ordinal > initialState.ordinal
                    (slideInHorizontally(tween(380)) { if (forward) it / 6 else -it / 6 } + fadeIn(tween(300)))
                        .togetherWith(slideOutHorizontally(tween(380)) { if (forward) -it / 6 else it / 6 } + fadeOut(tween(200)))
                },
                label = "onboarding",
            ) { s ->
                when (s) {
                    Step.WELCOME -> Welcome(onNext = { step = Step.NAME }, onRestore = onRestore, onRestoreDrive = onRestoreDrive)
                    Step.NAME -> NameStep(name, { name = it }, onNext = { step = Step.WHY_KEY })
                    Step.WHY_KEY -> WhyKey(onOpenGoogle = ::openGoogle, onHaveKey = { step = Step.PASTE })
                    Step.PASTE -> PasteKey(
                        key = key, state = keyState, onKey = ::check,
                        onClear = { key = ""; keyState = KeyState.Empty },
                        onReopen = ::openGoogle, onNext = { step = Step.READY },
                    )
                    Step.READY -> Ready(name, onStart = ::finish)
                }
            }
        }
    }
}

/** Back arrow and the progress pill over the middle three steps; empty on Welcome and Ready. */
@Composable
private fun TopRow(step: Step, onBack: () -> Unit) {
    val c = Saypurse.colors
    val middle = step != Step.WELCOME && step != Step.READY
    Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp)) {
            if (middle) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.muted)
                }
            }
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (middle) {
                val at = step.ordinal - 1 // 0..2
                repeat(3) { i ->
                    val w by animateDpAsState(if (i == at) 20.dp else 6.dp, label = "dot")
                    Box(
                        Modifier.padding(horizontal = 3.dp).height(6.dp).width(w).clip(CircleShape)
                            .background(if (i <= at) c.accent.copy(alpha = if (i == at) 1f else 0.5f) else c.border),
                    )
                }
            }
        }
        Spacer(Modifier.size(48.dp))
    }
}

/** The shared layout: content scrolls if it must, the actions stay pinned at the bottom. */
@Composable
private fun StepColumn(
    actions: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 16.dp), content = content)
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, content = actions)
    }
}

@Composable
private fun Title(text: String) {
    Text(text, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun Lead(text: String) = Lead(AnnotatedString(text))

@Composable
private fun Lead(text: AnnotatedString) {
    Text(text, color = Saypurse.colors.muted, fontSize = 16.sp, lineHeight = 24.sp)
}

@Composable
private fun NextButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    PrimaryButton(text, onClick, Modifier.fillMaxWidth(), enabled = enabled, uppercase = false)
}

@Composable
private fun LinkButton(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(text, color = Saypurse.colors.accentText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}

// ---------- 1. Welcome ----------

@Composable
private fun Welcome(onNext: () -> Unit, onRestore: () -> Unit, onRestoreDrive: () -> Unit) {
    StepColumn(actions = {
        NextButton("Get started", onClick = onNext)
        LinkButton("Moving from another phone? Restore from Google Drive", onRestoreDrive)
        LinkButton("Restore a backup file", onRestore)
    }) {
        BrandMark(tile = 44.dp, nameSize = 26)
        Spacer(Modifier.height(48.dp))
        Title("Talk to your money.")
        Lead("Say what you spent, lent or split, in Bangla or English. Saypurse writes it down for you.")
        Spacer(Modifier.height(28.dp))
        Demo()
    }
}

/** A tiny example that plays once: a spoken line becomes two Entries. */
@Composable
private fun Demo() {
    val c = Saypurse.colors
    var shown by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        delay(300); shown = 1
        delay(700); shown = 2
        delay(300); shown = 3
    }
    Column(Modifier.fillMaxWidth().heightIn(min = 190.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AnimatedVisibility(shown >= 1, Modifier.align(Alignment.End), enter = fadeIn() + slideInVertically { it / 3 }) {
            Row(
                Modifier.clip(RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp)).background(c.accentSoft)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Mic, null, tint = c.accentText, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("রিকশা ভাড়া ৬০ টাকা, চা ২০", fontSize = 15.sp, color = c.text)
            }
        }
        AnimatedVisibility(shown >= 2, enter = fadeIn() + slideInVertically { it / 3 }) {
            DemoEntry(Icons.Outlined.PedalBike, "Rickshaw", "Transport · today", 60)
        }
        AnimatedVisibility(shown >= 3, enter = fadeIn() + slideInVertically { it / 3 }) {
            DemoEntry(Icons.Outlined.EmojiFoodBeverage, "Tea", "Food · today", 20)
        }
    }
}

@Composable
private fun DemoEntry(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, amount: Long) {
    val c = Saypurse.colors
    SaypurseCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Tile(Tone.INFO, size = 36.dp, icon = icon)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(sub, color = c.muted, fontSize = 12.sp)
            }
            Text(taka(amount), fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

// ---------- 2. Name ----------

@Composable
private fun NameStep(name: String, onName: (String) -> Unit, onNext: () -> Unit) {
    val c = Saypurse.colors
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    StepColumn(actions = { NextButton("Next", enabled = name.isNotBlank(), onClick = onNext) }) {
        Title("What should we call you?")
        Lead("So “I paid Rafi 500” knows who “I” is.")
        Spacer(Modifier.height(28.dp))
        OutlinedTextField(
            value = name, onValueChange = onName,
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            placeholder = { Text("Your name", color = c.muted, fontSize = 18.sp) },
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 18.sp),
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { if (name.isNotBlank()) onNext() }),
            shape = RoundedCornerShape(16.dp),
            colors = fieldColors(),
        )
        Spacer(Modifier.height(8.dp))
        Text("Only used inside the app.", color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun fieldColors() = Saypurse.colors.let { c ->
    OutlinedTextFieldDefaults.colors(
        focusedContainerColor = c.surface, unfocusedContainerColor = c.surface,
        focusedBorderColor = c.accent, unfocusedBorderColor = c.border,
        cursorColor = c.accent, focusedTextColor = c.text, unfocusedTextColor = c.text,
    )
}

// ---------- 3. Why a key ----------

@Composable
private fun WhyKey(onOpenGoogle: () -> Unit, onHaveKey: () -> Unit) {
    val c = Saypurse.colors
    StepColumn(actions = {
        PrimaryButton(
            "Get my free key", onOpenGoogle, Modifier.fillMaxWidth(),
            icon = Icons.AutoMirrored.Filled.OpenInNew, uppercase = false,
        )
        LinkButton("I already have a key", onHaveKey)
    }) {
        KeyArt()
        Spacer(Modifier.height(22.dp))
        Title("One small thing: a free key from Google")
        Lead(
            buildAnnotatedString {
                append("Saypurse uses ")
                withStyle(SpanStyle(color = c.text, fontWeight = FontWeight.SemiBold)) { append("Google's AI") }
                append(" to understand your voice. A ")
                withStyle(SpanStyle(color = c.text, fontWeight = FontWeight.SemiBold)) { append("key") }
                append(" is like a password that lets the app use it. It's free and takes about a minute.")
            },
        )
        Spacer(Modifier.height(22.dp))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            HowStep(1) {
                Column {
                    Text("Tap the button below.", fontSize = 15.sp)
                    Text("Google opens. Sign in with your Gmail.", color = c.muted, fontSize = 14.sp)
                }
            }
            HowStep(2) { InlineChip("Tap", "Create API key", null) }
            HowStep(3) { InlineChip("Tap", "Copy", "and come back here.") }
        }
        Spacer(Modifier.height(22.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surface)
                .border(1.dp, c.border, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Icon(Icons.Outlined.Lock, null, tint = c.accentText, modifier = Modifier.size(18.dp).padding(top = 1.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                "Your money records stay on this phone. Only what you say is sent to Google to understand it.",
                color = c.muted, fontSize = 13.sp, lineHeight = 19.sp,
            )
        }
    }
}

/** The app, a key, Google's AI: what connects to what. */
@Composable
private fun KeyArt() {
    val c = Saypurse.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(c.accent), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(app.saypurse.R.drawable.ic_logo_mark), null, Modifier.size(52.dp),
            )
        }
        Dash()
        Box(Modifier.size(44.dp).clip(CircleShape).background(c.accentSoft), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Key, null, tint = c.accentText, modifier = Modifier.size(22.dp))
        }
        Dash()
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(c.surface).border(1.dp, c.border, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.AutoAwesome, null, tint = c.muted, modifier = Modifier.size(26.dp)) }
    }
}

@Composable
private fun Dash() {
    val c = Saypurse.colors
    Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) { Box(Modifier.size(4.dp, 2.dp).background(c.accent)) }
    }
}

@Composable
private fun HowStep(n: Int, content: @Composable () -> Unit) {
    val c = Saypurse.colors
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(c.accentSoft), contentAlignment = Alignment.Center) {
            Text("$n", color = c.accentText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Spacer(Modifier.width(14.dp))
        Box(Modifier.padding(top = 3.dp)) { content() }
    }
}

/** "Tap [Create API key]": the button's label drawn like a button, so it's easy to spot on Google's page. */
@Composable
private fun InlineChip(before: String, chip: String, after: String?) {
    val c = Saypurse.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(before, fontSize = 15.sp)
        Text(
            chip,
            Modifier.clip(RoundedCornerShape(6.dp)).background(c.surfaceHigh)
                .border(1.dp, c.border, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 1.dp),
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        )
        if (after != null) Text(after, fontSize = 15.sp)
    }
}

// ---------- 4. Paste ----------

@Composable
private fun PasteKey(
    key: String,
    state: KeyState,
    onKey: (String) -> Unit,
    onClear: () -> Unit,
    onReopen: () -> Unit,
    onNext: () -> Unit,
) {
    val c = Saypurse.colors
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var typed by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<String?>(null) }
    var dismissed by rememberSaveable { mutableStateOf<String?>(null) }
    var showOther by remember { mutableStateOf(false) }

    suspend fun readClip(): String? =
        clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.trim()

    // Coming back from Google: Android only lets an app read the clipboard while its window has
    // focus, so look when focus returns, and offer a key we find rather than using it silently.
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused, key) {
        if (focused && key.isEmpty()) {
            delay(250)
            val clip = runCatching { readClip() }.getOrNull()
            found = clip?.takeIf { GEMINI_KEY.matches(it) && it != dismissed }
        } else if (key.isNotEmpty()) found = null
    }

    Box(Modifier.fillMaxSize()) {
        StepColumn(actions = {
            NextButton("Continue", enabled = state == KeyState.Works, onClick = onNext)
            LinkButton("Open Google again ↗", onReopen)
            TextButton(onClick = { showOther = !showOther }, Modifier.fillMaxWidth()) {
                Text("Use a different AI instead", color = c.muted, fontSize = 13.sp)
            }
            AnimatedVisibility(showOther) {
                Text(
                    "DeepSeek (paid, no daily limit) and a backup for the mic can be added any time in Settings, after you start.",
                    color = c.muted, fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }) {
            Title("Paste your key")
            Lead("Copied it from Google? Tap Paste. We'll check that it works.")
            Spacer(Modifier.height(26.dp))

            val borderColor = when (state) {
                KeyState.Works -> c.accent
                is KeyState.Problem -> c.negative
                else -> c.border
            }
            Surface(
                Modifier.fillMaxWidth().animateContentSize(),
                shape = RoundedCornerShape(20.dp), color = c.surface, border = BorderStroke(1.5.dp, borderColor),
            ) {
                if (key.isEmpty()) {
                    Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp)).background(c.accentSoft)
                                .clickable { scope.launch { runCatching { readClip() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let(onKey) } },
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.ContentPaste, null, tint = c.accentText, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Paste", color = c.accentText, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        }
                        Text("or type it", color = c.muted, fontSize = 12.sp)
                        OutlinedTextField(
                            value = typed, onValueChange = { typed = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Your key", color = c.muted) },
                            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { if (typed.isNotBlank()) onKey(typed) }),
                            trailingIcon = if (typed.isNotBlank()) {
                                { TextButton(onClick = { onKey(typed) }) { Text("Check", color = c.accentText, fontWeight = FontWeight.SemiBold) } }
                            } else null,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = c.bg, unfocusedContainerColor = c.bg,
                                focusedBorderColor = c.accent, unfocusedBorderColor = c.border, cursorColor = c.accent,
                            ),
                        )
                    }
                } else {
                    Row(Modifier.padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (GEMINI_KEY.matches(key)) masked(key) else key, Modifier.weight(1f), fontFamily = FontFamily.Monospace, fontSize = 14.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(onClick = { typed = ""; onClear() }) { Text("Change", color = c.muted, fontSize = 13.sp) }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Box(Modifier.heightIn(min = 44.dp)) {
                when (state) {
                    KeyState.Empty -> Unit
                    KeyState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = c.accent, strokeWidth = 2.5.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Checking with Google…", color = c.muted, fontSize = 14.sp)
                    }
                    KeyState.Works -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Check, null, tint = c.accentText, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Key works", color = c.accentText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                    is KeyState.Problem -> Text(state.message, color = c.negative, fontSize = 14.sp, lineHeight = 20.sp)
                }
            }
        }

        // "Found a key you copied": slides down from the top when we spot one on the clipboard.
        AnimatedVisibility(
            found != null && key.isEmpty(),
            Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp),
            enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut(),
        ) {
            val f = found.orEmpty()
            Surface(
                Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = c.surfaceHigh,
                border = BorderStroke(1.dp, c.accent), shadowElevation = 8.dp,
            ) {
                Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.ContentPaste, null, tint = c.accentText, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Found a key you copied", fontSize = 14.sp)
                        Text(masked(f), color = c.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                    TextButton(onClick = { dismissed = f; found = null }) { Text("No", color = c.muted) }
                    TextButton(onClick = { found = null; onKey(f) }) {
                        Text("Use it", color = c.accentText, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

private fun masked(k: String): String = if (k.length > 16) k.take(6) + "••••••••" + k.takeLast(4) else k

// ---------- 5. Ready ----------

@Composable
private fun Ready(name: String, onStart: () -> Unit) {
    val c = Saypurse.colors
    StepColumn(actions = { NextButton("Start talking", onClick = onStart) }) {
        Spacer(Modifier.height(24.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(c.accentSoft), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, null, tint = c.accentText, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.height(14.dp))
            val first = name.trim().substringBefore(' ')
            Text(
                if (first.isNotEmpty()) "You're all set, $first" else "You're all set",
                fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "Tap the circle and say what happened. Try one of these:",
                color = c.muted, fontSize = 16.sp, lineHeight = 24.sp, textAlign = TextAlign.Center,
            )
            VoiceOrb(OrbMode.IDLE, level = { 0f }, size = 112.dp, onClick = onStart, modifier = Modifier.padding(vertical = 4.dp))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("“Lunch 250 taka”", "“Rafi ke 500 taka dilam”").forEach {
                    Text(
                        it,
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surface)
                            .border(1.dp, c.border, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 11.dp),
                        fontSize = 15.sp, textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
