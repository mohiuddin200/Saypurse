package app.saypurse.ui

import android.Manifest
import android.app.TimePickerDialog
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Widgets
import app.saypurse.data.Reminders
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import app.saypurse.capture.SaypurseWidget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.saypurse.data.Settings
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settings: Settings,
    lastBackup: String,
    onBackupNow: () -> Unit,
    onRestore: () -> Unit,
    onClearConversation: () -> Unit,
    onDeleteAll: () -> Unit,
    onBack: () -> Unit,
) {
    val c = Saypurse.colors
    var name by remember { mutableStateOf(settings.ownerName) }
    var deepseek by remember { mutableStateOf(settings.deepseekKey) }
    var gemini by remember { mutableStateOf(settings.geminiKey) }
    var groq by remember { mutableStateOf(settings.groqKey) }
    var lock by remember { mutableStateOf(settings.appLock) }
    var widgetTotals by remember { mutableStateOf(settings.widgetTotals) }
    val context = LocalContext.current
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var confirmClearChat by remember { mutableStateOf(false) }
    var reminderOn by remember { mutableStateOf(settings.reminderOn) }
    var reminderMinute by remember { mutableStateOf(settings.reminderMinute) }
    var notifyBlocked by remember { mutableStateOf(false) }

    fun setReminder(on: Boolean) {
        reminderOn = on
        settings.reminderOn = on
        Reminders.reschedule(context, settings)
    }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notifyBlocked = !granted
        setReminder(granted)
    }
    fun turnReminder(on: Boolean) {
        notifyBlocked = false
        if (on && Build.VERSION.SDK_INT >= 33 && !Reminders.canNotify(context)) {
            askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            setReminder(on)
            if (on && !Reminders.canNotify(context)) notifyBlocked = true
        }
    }
    fun pickReminderTime() {
        TimePickerDialog(
            context, { _, h, m ->
                reminderMinute = h * 60 + m
                settings.reminderMinute = reminderMinute
                Reminders.reschedule(context, settings)
            },
            reminderMinute / 60, reminderMinute % 60, DateFormat.is24HourFormat(context),
        ).show()
    }

    fun refreshWidget() {
        (context.applicationContext as app.saypurse.SaypurseApp).scope.launch { SaypurseWidget.refresh(context) }
    }

    // Each change is written as it happens, so leaving Settings any way (system back, home,
    // closing the app) keeps it. save() stays for the Save button and the back arrow.
    fun save() {
        settings.ownerName = name
        settings.deepseekKey = deepseek
        settings.geminiKey = gemini
        settings.groqKey = groq
        settings.appLock = lock
        settings.widgetTotals = widgetTotals
        settings.reminderOn = reminderOn
        refreshWidget()
    }

    SaypurseScreen {
        SaypurseTopBar(title = "Settings", onBack = { save(); onBack() })
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SaypurseField(name, { name = it; settings.ownerName = it }, label = "Your name")

            ToggleCard(
                Icons.Outlined.Lock, "Lock Saypurse",
                "Fingerprint or PIN to open Saypurse. The widget and tile still work without it, but can only add.",
                lock, { lock = it; settings.appLock = it; refreshWidget() },
            )
            ToggleCard(
                Icons.Outlined.Widgets, "Show this month on the widget",
                if (lock) "Hidden while Saypurse is locked. Turn off Lock Saypurse to show your spending " +
                    "and latest Entries on the home-screen widget."
                else "The large home-screen widget shows what you spent this month and your latest Entries. " +
                    "Anyone who sees your home or lock screen sees it too.",
                widgetTotals && !lock, { widgetTotals = it; settings.widgetTotals = it; refreshWidget() },
                enabled = !lock,
            )

            ToggleCard(
                Icons.Outlined.NotificationsNone, "Gentle reminder",
                when {
                    notifyBlocked -> "Notifications are off for Saypurse. Turn them on in Android settings to get the reminder."
                    reminderOn -> "One reminder at the time below, only on days you haven't told Saypurse anything. " +
                        "It never shows amounts."
                    else -> "One reminder in the evening, only on days you haven't told Saypurse anything."
                },
                reminderOn, { turnReminder(it) },
            )
            if (reminderOn) {
                SaypurseCard(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Remind me at", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        TextButton(onClick = { pickReminderTime() }) {
                            Text(
                                LocalTime.of(reminderMinute / 60, reminderMinute % 60)
                                    .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)),
                                color = c.accentText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            Section("AI keys") {
                Text(
                    if (deepseek.isBlank()) "Free mode: Gemini hears and understands you, up to its daily limit. " +
                        "Add a DeepSeek key to remove the limit; it costs very little."
                    else "DeepSeek understands what you say; Gemini (or Groq) hears your voice.",
                    color = c.muted, fontSize = 14.sp, lineHeight = 20.sp,
                )
                KeyCard(KeyService.GEMINI, "Hears your voice. Without DeepSeek, it understands you too. Free, with a daily limit.", gemini, { gemini = it; settings.geminiKey = it })
                KeyCard(KeyService.DEEPSEEK, "Understands what you say, with no daily limit. Costs very little.", deepseek, { deepseek = it; settings.deepseekKey = it })
                KeyCard(KeyService.GROQ, "Optional. A free backup for the mic when Gemini is busy.", groq, { groq = it; settings.groqKey = it })
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel("Backup")
                SaypurseCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Last backup: $lastBackup", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "Saypurse saves a backup to Downloads/Saypurse every week. Keep a copy somewhere else too, " +
                                "like Google Drive: if the phone is lost, that copy is all there is. Backups hold your entries, " +
                                "people and lists, not your API keys.",
                            color = c.muted, fontSize = 13.sp, lineHeight = 18.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SecondaryButton(
                                "Back up now", onBackupNow, Modifier.weight(1f), height = 46.dp,
                                color = c.accentText, container = c.accentSoft, borderColor = c.accentSoft,
                            )
                            SecondaryButton("Restore…", onRestore, Modifier.weight(1f), height = 46.dp)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel("Start over")
                SaypurseCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Clears the conversation. Your entries, people and trips stay.",
                            color = c.muted, fontSize = 13.sp, lineHeight = 18.sp,
                        )
                        SecondaryButton("Clear conversation", { confirmClearChat = true }, Modifier.fillMaxWidth(), height = 46.dp)
                    }
                }
                SaypurseCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Deletes every entry, person, trip and the whole conversation from this phone. " +
                                "Your name, API keys and backup files stay.",
                            color = c.muted, fontSize = 13.sp, lineHeight = 18.sp,
                        )
                        SecondaryButton(
                            "Delete all data", { confirmDeleteAll = true }, Modifier.fillMaxWidth(), height = 46.dp,
                            color = c.negative, container = c.negativeSoft, borderColor = c.negativeSoft,
                        )
                    }
                }
            }
        }
        BottomAction {
            PrimaryButton("Save", { save(); onBack() }, Modifier.fillMaxWidth())
        }
    }

    if (confirmClearChat) {
        AlertDialog(
            onDismissRequest = { confirmClearChat = false },
            title = { Text("Clear the conversation?") },
            text = {
                Text(
                    "Every message goes, along with any draft you haven't saved yet. " +
                        "Your entries, people and trips stay. This can't be undone.",
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmClearChat = false; save(); onClearConversation() }) {
                    Text("Clear", color = c.negative, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = { TextButton(onClick = { confirmClearChat = false }) { Text("Cancel", color = c.muted) } },
        )
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text("Delete all data?") },
            text = {
                Text(
                    "Every entry, person, trip and the whole conversation will be deleted from this phone. " +
                        "This can't be undone. If you might want it back, tap Back up now first.",
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDeleteAll = false; save(); onDeleteAll() }) {
                    Text("Delete everything", color = c.negative, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text("Cancel", color = c.muted) } },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        FieldLabel(title)
        content()
    }
}

@Composable
private fun ToggleCard(
    icon: ImageVector, title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true,
) {
    val c = Saypurse.colors
    SaypurseCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Tile(Tone.ACCENT, size = 40.dp, icon = icon)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(body, color = c.muted, fontSize = 13.sp, lineHeight = 18.sp)
            }
            Switch(
                checked = checked, onCheckedChange = onChange, enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = c.accent, checkedThumbColor = c.onAccent,
                    uncheckedTrackColor = c.surfaceHigh, uncheckedBorderColor = c.border, uncheckedThumbColor = c.muted,
                ),
            )
        }
    }
}
