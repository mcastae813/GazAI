package com.gazai.fuel.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.gazai.fuel.AppViewModel

@Composable
fun AddScreen(vm: AppViewModel, takePhoto: () -> Unit) {
    val vehicles by vm.vehicles.collectAsState()
    val s = vm.settings
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { vm.imageUri = uri; vm.analyze() }
    }
    val current = vm.currentVehicle()
    val editing = vm.editing
    val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    var writingNote by rememberSaveable { mutableStateOf(false) }

    if (!vm.vehiclesLoaded) return
    if (vehicles.isEmpty()) {
        Welcome(vm)
        return
    }

    // What came of saving or reading is said at the top, and Save is at the bottom.
    val scroll = rememberScrollState()
    LaunchedEffect(vm.message, vm.error) {
        if (vm.message != null || vm.error != null) scroll.animateScrollTo(0)
    }

    Page(scroll = scroll) {
        ScreenTitle(if (editing == null) "Fuel up" else "Edit fill-up")

        if (vehicles.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                vehicles.forEach { v -> Choice(v.name, current?.id == v.id) { vm.pickVehicle(v.id) } }
            }
        }

        vm.error?.let { Notice(it, error = true) }
        val added = vm.lastAdded
        if (added != null || vm.message != null) {
            Notice(vm.message ?: "Saved.") {
                if (added != null) {
                    if (added.odometerKm == null) {
                        var odo by remember(added.id) { mutableStateOf("") }
                        Text("Add the odometer to get ${s.efficiencyUnit} for this fill-up:", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Field(odo, { odo = it }, "Odometer (${s.distanceUnit})", Modifier.weight(1f), keyboard = decimal)
                            MainButton("Save", { vm.attachOdometerToLast(odo) }, enabled = odo.isNotBlank())
                        }
                    }
                    LinkButton("Undo this fill-up", { vm.undoLast() })
                }
            }
        }

        if (editing != null) {
            Panel(gap = 4.dp) {
                Text("From ${dayText(editing.dateMillis)}", style = MaterialTheme.typography.titleMedium)
                MutedText("Change the details below and tap Save changes.")
                LinkButton("Cancel edit", { vm.cancelEdit() })
            }
        } else {
            Panel {
                if (vm.busy) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 72.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                        Text(vm.status ?: "Reading the pump...", style = MaterialTheme.typography.titleMedium)
                    }
                    QuietButton("Stop reading", { vm.cancelAnalysis() }, Modifier.fillMaxWidth())
                } else {
                    MainButton(
                        "Take photo of the pump", takePhoto, Modifier.fillMaxWidth().heightIn(min = 72.dp), icon = GazIcons.Camera,
                    )
                    MutedText(
                        "Get the total cost and the ${if (s.imperial) "gallons" else "liters"} in the photo. " +
                            "GazAI reads them and adds the fill-up to ${current?.name ?: "your vehicle"}.",
                    )
                    FieldPair(
                        { m ->
                            QuietButton(
                                "Pick photo",
                                { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                m.fillMaxWidth(), icon = GazIcons.Picture,
                            )
                        },
                        { m -> QuietButton("Write note", { writingNote = !writingNote }, m.fillMaxWidth(), icon = GazIcons.Note) },
                    )
                }
                // Also open when another app shared a text, or a note is still waiting to be read.
                if (writingNote || vm.note.isNotEmpty()) {
                    Field(vm.note, { vm.note = it }, "Note", hint = "For example: 8.2 L for 15.40, 12340 km", minLines = 2)
                    MainButton("Read note with AI", { vm.analyze() }, Modifier.fillMaxWidth(), enabled = !vm.busy)
                }
            }
            if (s.apiKey.isBlank()) {
                Notice("Photos and notes need a free OpenRouter key. Without one you can still type the numbers in below.") {
                    LinkButton("Add the key in Settings", { vm.tab = 4 })
                }
            }
        }

        SectionTitle(
            if (editing == null) "Or type it in" else "Details",
            Modifier.padding(start = EDGE - PANEL_EDGE, top = 8.dp),
        )
        FieldPair(
            { m -> Field(vm.volume, { vm.volume = it }, "Fuel (${s.volumeUnit})", m, keyboard = decimal) },
            { m -> Field(vm.cost, { vm.cost = it }, "Total cost (${s.currency})", m, keyboard = decimal) },
        )
        Field(
            vm.odometer, { vm.odometer = it }, "Odometer (${s.distanceUnit})",
            hint = "Optional, needed for ${s.efficiencyUnit}", keyboard = decimal,
        )
        FieldPair(
            { m -> Field(vm.date, { vm.date = it }, "Date", m, hint = "YYYY-MM-DD") },
            { m -> Field(vm.station, { vm.station = it }, "Station", m, hint = "Optional") },
        )
        Box(Modifier.padding(horizontal = EDGE - PANEL_EDGE)) {
            SwitchLine("Filled the tank completely", vm.fullTank) { vm.fullTank = it }
        }
        // Disabled while the AI is reading, so a slow answer can't add a second copy of a hand-typed fill-up.
        MainButton(
            if (editing == null) "Save" else "Save changes", { vm.save() },
            Modifier.fillMaxWidth(), enabled = !vm.busy && !vm.saving,
        )
    }
}

/** First run: ask for the vehicle details and the OpenRouter key before anything else. */
@Composable
private fun Welcome(vm: AppViewModel) {
    var key by rememberSaveable { mutableStateOf(vm.settings.apiKey) }
    fun saveKey() = vm.updateSettings(vm.settings.copy(apiKey = key.trim()))
    Page {
        ScreenTitle("Welcome to GazAI")
        Text(
            "Tell me about your vehicle. You can add more (like your motorcycle) later in the Garage.",
            Modifier.padding(horizontal = EDGE - PANEL_EDGE),
        )
        Panel {
            SectionTitle("Free AI key")
            MutedText(
                "Create a free key at openrouter.ai/keys and paste it here so GazAI can read your pump photos. " +
                    "You can also do this later in Settings.",
            )
            Field(key, { key = it }, "OpenRouter API key", transformation = PasswordVisualTransformation())
            if (key.trim() != vm.settings.apiKey) {
                QuietButton("Save key", ::saveKey)
            } else if (key.isNotBlank()) {
                Text("Key saved.", color = MaterialTheme.colorScheme.primary)
            }
        }
        SectionTitle("Your vehicle", Modifier.padding(start = EDGE - PANEL_EDGE, top = 8.dp))
        // This screen goes away with the first vehicle, so a key that was typed but not saved is saved with it.
        VehicleForm(vm, null, onDone = { if (key.trim() != vm.settings.apiKey) saveKey() })
    }
}
