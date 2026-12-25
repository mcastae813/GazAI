package com.gazai.fuel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.gazai.fuel.AppViewModel

@Composable
fun SettingsScreen(vm: AppViewModel) {
    var draft by remember { mutableStateOf(vm.settings) }
    var saved by remember { mutableStateOf(false) }
    fun edit(s: com.gazai.fuel.data.Settings) { draft = s; saved = false }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)

        Text("OpenRouter", style = MaterialTheme.typography.titleMedium)
        Text(
            "Create a free key at openrouter.ai/keys. GazAI only uses models whose price is 0 " +
                "(the \":free\" ones), picking one automatically and falling back if it is busy. If every model " +
                "fails, allow free model endpoints at openrouter.ai/settings/privacy.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            draft.apiKey, { edit(draft.copy(apiKey = it)) },
            label = { Text("API key") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            draft.textModel, { edit(draft.copy(textModel = it)) },
            label = { Text("Text model (blank = auto)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            draft.visionModel, { edit(draft.copy(visionModel = it)) },
            label = { Text("Photo model (blank = auto)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )

        Text("Preferences", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(checked = draft.imperial, onCheckedChange = { edit(draft.copy(imperial = it)) })
            Text("Imperial units (mi, US gallons)")
        }
        Text("Efficiency unit", style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("kml" to "km/L", "l100" to "L/100km", "mpg" to "mpg").forEach { (k, label) ->
                FilterChip(selected = draft.effUnit == k, onClick = { edit(draft.copy(effUnit = k)) }, label = { Text(label) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(checked = draft.openCameraOnStart, onCheckedChange = { edit(draft.copy(openCameraOnStart = it)) })
            Text("Open the camera when the app starts")
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(checked = draft.autoSave, onCheckedChange = { edit(draft.copy(autoSave = it)) })
            Text("Add entries automatically when AI finds fuel and cost")
        }
        OutlinedTextField(
            draft.currency, { edit(draft.copy(currency = it.take(4))) },
            label = { Text("Currency symbol") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )

        OutlinedButton(onClick = { vm.testAi(draft.apiKey, draft.textModel, draft.visionModel) }, enabled = !vm.aiTesting && draft.apiKey.isNotBlank()) {
            Text(if (vm.aiTesting) "Testing..." else "Test AI connection")
        }
        Text(
            "Reads a sample note and a sample pump photo, so it uses a few of your free daily requests.",
            style = MaterialTheme.typography.bodySmall,
        )
        vm.aiTestResult?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

        Button(onClick = { vm.updateSettings(draft); saved = true }) { Text("Save settings") }
        if (saved) Text("Saved.", color = MaterialTheme.colorScheme.primary)

        Text(
            "Tip: share a receipt photo or text from any app to GazAI and it fills in the form for you. " +
                "Shared items are never added automatically: check the details and tap Save.\n\n" +
                "Privacy: your fill-ups and vehicles are stored on this phone (and in your Android backup), but your key is left out of " +
                "Android's cloud backup. Each photo or note GazAI reads is sent to OpenRouter and on to a free model " +
                "provider, along with your vehicles' names, year, make and model (never the plate). Free " +
                "providers may log what they receive or train on it.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
