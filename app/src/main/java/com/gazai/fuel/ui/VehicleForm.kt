package com.gazai.fuel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.gazai.fuel.AppViewModel
import com.gazai.fuel.data.Units
import com.gazai.fuel.data.Vehicle
import com.gazai.fuel.data.VehiclePhotos
import com.gazai.fuel.fmt

private val fuelTypes = listOf("Regular", "Premium", "Diesel", "Other")

/** Add ([existing] == null) or edit a vehicle's details and picture. */
@Composable
fun VehicleForm(vm: AppViewModel, existing: Vehicle?, onDone: () -> Unit, onCancel: (() -> Unit)? = null) {
    val s = vm.settings
    val id = existing?.id
    // Saveable: Android may recreate the screen (or restart GazAI) while the camera or the photo picker is open.
    var type by rememberSaveable(id) { mutableStateOf(existing?.type ?: "car") }
    var make by rememberSaveable(id) { mutableStateOf(existing?.make.orEmpty()) }
    var model by rememberSaveable(id) { mutableStateOf(existing?.model.orEmpty()) }
    var year by rememberSaveable(id) { mutableStateOf(existing?.year?.toString().orEmpty()) }
    var nickname by rememberSaveable(id) {
        // Only keep a custom name; an auto name (e.g. "2019 Honda Civic") is rebuilt from the details.
        mutableStateOf(existing?.let { e -> e.name.takeIf { it != e.describe() } }.orEmpty())
    }
    var plate by rememberSaveable(id) { mutableStateOf(existing?.plate.orEmpty()) }
    var fuel by rememberSaveable(id) { mutableStateOf(existing?.fuelType.orEmpty()) }
    var tank by rememberSaveable(id) {
        mutableStateOf(existing?.tankLiters?.let { fmt(if (s.imperial) it / Units.L_PER_GAL else it, 1) }.orEmpty())
    }
    var photo by rememberSaveable(id) { mutableStateOf(existing?.photoPath) }
    var catalogId by rememberSaveable(id) { mutableStateOf(existing?.catalogId) }
    var choosing by rememberSaveable(id) { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var photoErr by remember { mutableStateOf<String?>(null) }
    val words = KeyboardOptions(capitalization = KeyboardCapitalization.Words)

    val ctx = LocalContext.current
    val pickPicture = rememberPicturePicker(type, onError = { photoErr = it }) { new ->
        VehiclePhotos.discard(ctx, photo)
        photo = new
    }
    // Closed without saving (Cancel, back, or another tab): a new picture goes too. Not when Android is only
    // recreating the screen; then the form comes back with it.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val saved = remember { booleanArrayOf(false) }
    DisposableEffect(Unit) {
        onDispose {
            if (!saved[0] && lifecycle.currentState != Lifecycle.State.DESTROYED) VehiclePhotos.discard(ctx, photo)
        }
    }

    // Nothing was changed that says which model it is, so what was chosen before stays, whatever the list says now.
    val same = existing != null && catalogId == existing.catalogId && type == existing.type &&
        make.trim() == existing.make.orEmpty() && model.trim() == existing.model.orEmpty()
    val catalog = if (catalogId == null) null else rememberCatalog()
    val chosen = if (same) catalogId else remember(catalog, catalogId, type, make, model) { catalog?.linked(catalogId, type, make, model)?.id }

    if (choosing) {
        CatalogPicker(
            type, make, onClose = { choosing = false },
            onTypeIt = { newType, brand ->
                choosing = false
                type = newType
                if (brand != null && make != brand) {
                    make = brand
                    model = ""
                }
            },
        ) { m ->
            choosing = false
            type = m.type
            make = m.brand
            model = m.name
            catalogId = m.id
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FormPicture(rememberVehiclePicture(photo, chosen, large = true), photo != null, type) { pickPicture(photo) }
        photoErr?.let { Notice(it, error = true) }
        QuietButton("Choose it from the list", { choosing = true }, Modifier.fillMaxWidth(), icon = GazIcons.Search)
        MutedText("Or type it in below.", Modifier.padding(horizontal = EDGE - PANEL_EDGE))

        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("Car", type == "car") { type = "car" }
            Choice("Motorcycle", type == "motorcycle") { type = "motorcycle" }
        }
        Panel(gap = 8.dp) {
            Field(make, { make = it }, "Make, e.g. Honda", keyboard = words)
            Field(model, { model = it }, "Model, e.g. Civic or CB500F", keyboard = words)
            FieldPair(
                { m ->
                    Field(
                        year, { year = it.filter(Char::isDigit).take(4) }, "Year", m, hint = "Optional",
                        keyboard = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                },
                { m ->
                    Field(
                        tank, { tank = it }, "Tank (${s.volumeUnit})", m, hint = "Optional",
                        keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                },
            )
            Column {
                Text("Fuel")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    fuelTypes.forEach { f -> Choice(f, fuel == f) { fuel = if (fuel == f) "" else f } }
                }
        }
        Field(plate, { plate = it }, "Plate", hint = "Optional")
        Field(nickname, { nickname = it }, "Nickname", hint = "Optional, shown instead of the make and model", keyboard = words)
        }
        err?.let { Notice(it, error = true) }
        MainButton(if (existing == null) "Add vehicle" else "Save changes", {
            err = vm.saveVehicle(existing, type, make, model, year, nickname, plate, fuel, tank, photo, chosen)
            if (err == null) {
                saved[0] = true
                onDone()
            }
        }, Modifier.fillMaxWidth())
        if (onCancel != null) QuietButton("Cancel", onCancel, Modifier.fillMaxWidth())
    }
}

/** The picture at the top of the form. All of it can be tapped. */
@Composable
private fun FormPicture(shown: ShownPicture, own: Boolean, type: String, onClick: () -> Unit) = Column {
    Box(
        Modifier.widthIn(max = 460.dp).fillMaxWidth().clip(MaterialTheme.shapes.large)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (!own && shown.bitmap == null && !shown.loading) {
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    GazIcons.vehicle(type), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(width = 136.dp, height = 68.dp),
                )
                PictureLabel("Add a picture")
            }
        } else {
            VehiclePicture(shown, type, null, Modifier.fillMaxWidth().aspectRatio(CARD_ASPECT))
            PictureLabel(if (own) "Change picture" else "Add your own picture", Modifier.padding(12.dp))
        }
    }
    if (shown.model != null && shown.bitmap != null) PictureNote(shown.model, edge = EDGE - PANEL_EDGE)
}

/** A label on top of a picture, readable on any photo. */
@Composable
fun PictureLabel(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(MaterialTheme.shapes.medium).background(OnPicture).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(GazIcons.Camera, contentDescription = null, tint = Color.White)
        Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

/** The name was made from the year, make and model, not typed by the user. */
private fun Vehicle.hasAutoName() = name == describe() && (make != null || model != null)

/** The vehicle's name for headings. The year of an automatic name goes to the line below, see [vehicleLine]. */
fun vehicleTitle(v: Vehicle): String =
    if (v.hasAutoName()) listOfNotNull(v.make, v.model).joinToString(" ") else v.name

/** The short line below the name: "2021, regular, 38,420 km". */
fun vehicleLine(v: Vehicle, odometer: String?, withFuel: Boolean = true): String = listOfNotNull(
    if (v.hasAutoName()) v.year?.toString() else v.describe().takeIf { it.isNotBlank() && it != v.name },
    if (withFuel) v.fuelType?.lowercase() else null,
    odometer,
).joinToString(", ").replaceFirstChar { it.uppercase() }

/** All the details: "2019 Honda Civic, car, regular, 47 L tank, plate ABC-123". */
fun vehicleDetails(v: Vehicle, imperial: Boolean): String = listOfNotNull(
    v.describe().takeIf { it.isNotBlank() },
    if (v.type == "motorcycle") "motorcycle" else "car",
    v.fuelType?.lowercase(),
    v.tankLiters?.let { if (imperial) "${fmt(it / Units.L_PER_GAL, 1)} gal tank" else "${fmt(it, 0)} L tank" },
    v.plate?.let { "plate $it" },
).joinToString(", ").replaceFirstChar { it.uppercase() }
