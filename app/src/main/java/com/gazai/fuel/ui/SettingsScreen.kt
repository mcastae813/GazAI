package com.gazai.fuel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.gazai.fuel.AppViewModel
import com.gazai.fuel.data.Settings

@Composable
fun SettingsScreen(vm: AppViewModel) {
    var draft by remember { mutableStateOf(vm.settings) }
    var saved by remember { mutableStateOf(false) }
    var showLicence by remember { mutableStateOf(false) }
    fun edit(s: Settings) { draft = s; saved = false }

    var showCredits by rememberSaveable { mutableStateOf(false) }

    if (showLicence) FontLicence { showLicence = false }
    if (showCredits) PictureCredits { showCredits = false }

    Column(Modifier.fillMaxSize()) {
        Page(Modifier.weight(1f)) {
            ScreenTitle("Settings")

            Panel {
                SectionTitle("Reading photos and notes")
                MutedText(
                    "Create a free key at openrouter.ai/keys. GazAI only uses models whose price is 0 " +
                        "(the \":free\" ones), picking one automatically and falling back if it is busy. If every model " +
                        "fails, allow free model endpoints at openrouter.ai/settings/privacy.",
                )
                Field(
                    draft.apiKey, { edit(draft.copy(apiKey = it)) }, "OpenRouter API key",
                    transformation = PasswordVisualTransformation(),
                )
                Field(draft.textModel, { edit(draft.copy(textModel = it)) }, "Text model", hint = "Leave empty to pick one automatically")
                Field(draft.visionModel, { edit(draft.copy(visionModel = it)) }, "Photo model", hint = "Leave empty to pick one automatically")
                QuietButton(
                    if (vm.aiTesting) "Testing..." else "Test AI connection",
                    { vm.testAi(draft.apiKey, draft.textModel, draft.visionModel) },
                    Modifier.fillMaxWidth(), enabled = !vm.aiTesting && draft.apiKey.isNotBlank(),
                )
                MutedText("Reads a sample note and a sample pump photo, so it uses a few of your free daily requests.")
                vm.aiTestResult?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }

            Panel {
                SectionTitle("Units and money")
                SwitchLine("Imperial units (mi, US gallons)", draft.imperial) { edit(draft.copy(imperial = it)) }
                Column {
                    Text("Efficiency in")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("kml" to "km/L", "l100" to "L/100km", "mpg" to "mpg").forEach { (k, label) ->
                            Choice(label, draft.effUnit == k) { edit(draft.copy(effUnit = k)) }
                        }
                    }
                }
                Field(draft.currency, { edit(draft.copy(currency = it.take(4))) }, "Currency symbol")
            }

            Panel {
                SectionTitle("Adding fill-ups")
                SwitchLine("Open the camera when the app starts", draft.openCameraOnStart) { edit(draft.copy(openCameraOnStart = it)) }
                SwitchLine("Add entries automatically when AI finds fuel and cost", draft.autoSave) { edit(draft.copy(autoSave = it)) }
                MutedText(
                    "Tip: share a receipt photo or text from any app to GazAI and it fills in the form for you. " +
                        "Shared items are never added automatically: check the details and tap Save.",
                )
            }

            Panel {
                SectionTitle("Pictures of models")
                SwitchLine("Download pictures that aren't in the app", draft.downloadPictures) { edit(draft.copy(downloadPictures = it)) }
                MutedText(
                    "Common models have their picture in the app. The others come from Wikimedia Commons when they are on your " +
                        "screen, and stay on this phone. Switched off, you see a drawing instead.",
                )
            }

            Panel {
                SectionTitle("Privacy")
                MutedText(
                    "Your fill-ups and vehicles are stored on this phone (and in your Android backup), but your key is left out of " +
                        "Android's cloud backup. Each photo or note GazAI reads is sent to OpenRouter and on to a free model " +
                        "provider, along with your vehicles' names, year, make and model (never the plate). Free " +
                        "providers may log what they receive or train on it.\n\n" +
                        "The pictures you give your vehicles are never sent anywhere.\n\n" +
                        "When GazAI downloads a picture of a model, Wikimedia sees this phone's internet address and which " +
                        "picture it is. Nothing else about you or your vehicles is sent, and you can switch it off above.",
                )
            }

            Column {
                LinkButton("Picture credits", { showCredits = true })
                LinkButton("Letters: Albert Sans, SIL Open Font License", { showLicence = true })
            }
        }

        // Always in sight while there is something to save, instead of at the end of a long page.
        if (draft != vm.settings || saved) {
            Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = PANEL_EDGE, vertical = 10.dp)) {
                if (draft != vm.settings) {
                    MainButton("Save settings", { vm.updateSettings(draft); draft = vm.settings; saved = true }, Modifier.fillMaxWidth())
                } else {
                    Notice("Settings saved.")
                }
            }
        }
    }
}

@Composable
private fun FontLicence(onClose: () -> Unit) {
    val assets = LocalContext.current.assets
    val text = remember { assets.open("licenses/AlbertSans-OFL.txt").bufferedReader().use { it.readText() } }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Albert Sans", style = MaterialTheme.typography.headlineSmall) },
        text = { Text(text, Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.labelSmall) },
        confirmButton = { TextButton(onClose) { Text("Close") } },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}
