package app.kori.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kori.core.Kind
import app.kori.data.Settings

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: Settings,
    categories: List<String>,
    sources: List<String>,
    addLabel: (Kind, String) -> Unit,
    removeLabel: (Kind, String) -> Unit,
    /** How many Entries use a Category/Source, asked before deleting it. */
    labelUse: suspend (Kind, String) -> Int,
    lastBackup: String,
    onBackupNow: () -> Unit,
    onRestore: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var confirmRemove by remember { mutableStateOf<Triple<Kind, String, Int>?>(null) }
    fun askRemove(k: Kind, l: String) {
        scope.launch {
            val n = labelUse(k, l)
            if (n == 0) removeLabel(k, l) else confirmRemove = Triple(k, l, n)
        }
    }
    var name by remember { mutableStateOf(settings.ownerName) }
    var deepseek by remember { mutableStateOf(settings.deepseekKey) }
    var gemini by remember { mutableStateOf(settings.geminiKey) }
    var groq by remember { mutableStateOf(settings.groqKey) }
    var model by remember { mutableStateOf(settings.model) }
    var baseUrl by remember { mutableStateOf(settings.baseUrl) }
    var lock by remember { mutableStateOf(settings.appLock) }

    fun save() {
        settings.ownerName = name
        settings.deepseekKey = deepseek
        settings.geminiKey = gemini
        settings.groqKey = groq
        settings.model = model.ifBlank { "deepseek-chat" }
        settings.baseUrl = baseUrl.ifBlank { "https://api.deepseek.com" }
        settings.appLock = lock
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = { save(); onBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(name, { name = it }, label = { Text("Your name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Lock Kori", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Fingerprint or PIN to open Kori. The widget and tile still work without it, but can only add.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(checked = lock, onCheckedChange = { lock = it })
            }
            KeyField("DeepSeek API key", deepseek, "Understands what you say") { deepseek = it }
            KeyField("Gemini API key", gemini, "Hears your voice (first choice)") { gemini = it }
            KeyField("Groq API key", groq, "Hears your voice if Gemini is busy") { groq = it }
            OutlinedTextField(model, { model = it }, label = { Text("Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(baseUrl, { baseUrl = it }, label = { Text("API address") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            LabelEditor("Categories (for Expenses)", categories, { addLabel(Kind.EXPENSE, it) }, { askRemove(Kind.EXPENSE, it) })
            LabelEditor("Sources (for Income)", sources, { addLabel(Kind.INCOME, it) }, { askRemove(Kind.INCOME, it) })

            HorizontalDivider()
            Text("Backup", style = MaterialTheme.typography.titleMedium)
            Text(
                "Kori saves a backup to Downloads/Kori every week. Keep a copy somewhere else too, " +
                    "like Google Drive: if the phone is lost, that copy is all there is. Backups hold your entries, " +
                    "people and lists, not your API keys.",
                style = MaterialTheme.typography.bodySmall,
            )
            Text("Last backup: $lastBackup", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onBackupNow) { Text("Back up now") }
                OutlinedButton(onClick = onRestore) { Text("Restore…") }
            }
            HorizontalDivider()

            Button(onClick = { save(); onBack() }, modifier = Modifier.fillMaxWidth()) { Text("Save") }
        }
    }

    confirmRemove?.let { (k, l, n) ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Delete $l?") },
            text = { Text("$n ${if (n == 1) "entry uses" else "entries use"} $l. They will move to Other.") },
            confirmButton = { TextButton(onClick = { removeLabel(k, l); confirmRemove = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabelEditor(title: String, items: List<String>, add: (String) -> Unit, remove: (String) -> Unit) {
    var adding by remember { mutableStateOf("") }
    Text(title, style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { l ->
            InputChip(
                selected = false, onClick = {}, label = { Text(l) },
                trailingIcon = {
                    if (l != "Other") {
                        IconButton(onClick = { remove(l) }) { Icon(Icons.Default.Close, "Remove $l") }
                    }
                },
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(adding, { adding = it }, label = { Text("Add") }, singleLine = true, modifier = Modifier.weight(1f))
        TextButton(enabled = adding.isNotBlank(), onClick = { add(adding); adding = "" }) { Text("Add") }
    }
}
