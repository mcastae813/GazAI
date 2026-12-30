package com.gazai.fuel.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.gazai.fuel.AppViewModel
import com.gazai.fuel.data.FuelEntry
import com.gazai.fuel.data.MaintenanceRecord
import com.gazai.fuel.data.Settings
import com.gazai.fuel.data.Vehicle
import com.gazai.fuel.data.consumptionByEntry
import com.gazai.fuel.data.summarize
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun LogScreen(vm: AppViewModel) {
    var showService by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ScreenTitle("Log", Modifier.padding(start = PANEL_EDGE, end = PANEL_EDGE, top = 8.dp))
        Row(
            Modifier.padding(horizontal = PANEL_EDGE, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Choice("Fuel", !showService) { showService = false }
            Choice("Service", showService) { showService = true }
        }
        if (showService) ServiceLog(vm) else FuelLog(vm)
    }
}

private val listPadding = PaddingValues(start = PANEL_EDGE, end = PANEL_EDGE, top = 4.dp, bottom = 28.dp)

/** A line of the log. Tapping it opens what can be done with it. */
@Composable
private fun LogCard(onClick: () -> Unit, title: String, amount: String?, lines: List<String>) {
    Surface(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
            .clickable(role = Role.Button, onClickLabel = "show what you can do with it", onClick = onClick),
        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    if (amount != null) Text(amount, style = MaterialTheme.typography.titleSmall)
                }
                lines.filter { it.isNotEmpty() }.forEach { MutedText(it) }
            }
            Icon(GazIcons.More, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FuelLog(vm: AppViewModel) {
    val vehicles by vm.vehicles.collectAsState()
    val entries by vm.entries.collectAsState()
    val s = vm.settings
    var actionsFor by remember { mutableStateOf<FuelEntry?>(null) }
    var confirmDelete by remember { mutableStateOf<FuelEntry?>(null) }
    fun nameOf(e: FuelEntry) = vehicles.firstOrNull { it.id == e.vehicleId }?.name ?: "?"

    confirmDelete?.let { e ->
        ConfirmDelete(
            "Delete this fill-up?",
            "${dayText(e.dateMillis)}, ${nameOf(e)}: ${s.volume(e.liters)} for ${s.money(e.totalCost)}. It can't be undone.",
            onConfirm = { vm.deleteEntry(e); confirmDelete = null }, onCancel = { confirmDelete = null },
        )
    }
    actionsFor?.let { e ->
        ActionSheet(onClose = { actionsFor = null }) {
            SheetTitle("${s.volume(e.liters)} for ${s.money(e.totalCost)}", "${dayText(e.dateMillis)}, ${nameOf(e)}")
            ActionLine(GazIcons.Edit, "Edit fill-up") { actionsFor = null; vm.startEdit(e) }
            ActionLine(GazIcons.Delete, "Delete", danger = true) { actionsFor = null; confirmDelete = e }
        }
    }

    if (!vm.vehiclesLoaded) return
    // consumption is per vehicle, so compute it per vehicle to avoid mixing odometers
    val perEntry = remember(vehicles, entries) {
        vehicles.flatMap { v -> consumptionByEntry(entries.filter { it.vehicleId == v.id }).toList() }.toMap()
    }
    val byMonth = remember(entries) { entries.groupBy { YearMonth.from(dayOf(it.dateMillis)) } }
    val month = remember { DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (vehicles.isEmpty()) {
            item {
                EmptyState(
                    GazIcons.Log, "Your log is empty", "Add your car and motorcycle in the Garage first.", "Go to the Garage",
                ) { vm.tab = 3 }
            }
            return@LazyColumn
        }

        items(vehicles, key = { "v${it.id}" }) { v -> VehicleSummary(v, entries.filter { it.vehicleId == v.id }, s) }

        item { LinkButton("Type in a fill-up", { vm.tab = 0 }, icon = GazIcons.Plus) }

        byMonth.forEach { (ym, list) ->
            item(key = "m$ym") {
                SectionTitle(
                    ym.format(month).replaceFirstChar { it.uppercase() },
                    Modifier.padding(start = EDGE - PANEL_EDGE, top = 8.dp),
                )
            }
            items(list, key = { "e${it.id}" }) { e ->
                LogCard(
                    onClick = { actionsFor = e }, title = dayText(e.dateMillis), amount = s.money(e.totalCost),
                    lines = listOf(
                        nameOf(e),
                        "${s.volume(e.liters)}, ${s.unitPrice(e.totalCost, e.liters)}" +
                            perEntry[e.id]?.let { ", ${s.efficiency(it)}" }.orEmpty(),
                        listOfNotNull(
                            e.odometerKm?.let { s.distance(it) },
                            e.station,
                            if (!e.fullTank) "partial fill" else null,
                            if (e.source == "ai") "read by AI" else null,
                        ).joinToString(", ").replaceFirstChar { it.uppercase() },
                    ),
                )
            }
        }
    }
}

/** What each vehicle came to so far, above the list of fill-ups. */
@Composable
private fun VehicleSummary(v: Vehicle, mine: List<FuelEntry>, s: Settings) {
    val sum = remember(mine) { summarize(mine) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = EDGE - PANEL_EDGE, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(v)
        Column(Modifier.weight(1f)) {
            Text(v.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (mine.isEmpty()) {
                MutedText("No fill-ups yet")
            } else {
                MutedText("${sum.avgLPer100?.let { s.efficiency(it) } ?: "No"} average, last price ${sum.lastPricePerLiter?.let { s.unitPrice(it, 1.0) } ?: "-"}")
                MutedText("${s.money(sum.totalCost)} for ${s.volume(sum.totalLiters)} in ${sum.fills} fill-ups")
            }
        }
    }
}

@Composable
private fun SheetTitle(title: String, text: String) {
    Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        MutedText(text)
    }
}

private val serviceTypes = listOf("Oil change", "Tires", "Brakes", "Chain", "Air filter", "Battery", "Inspection", "Other")

@Composable
private fun ServiceLog(vm: AppViewModel) {
    val vehicles by vm.vehicles.collectAsState()
    val records by vm.maintenance.collectAsState()
    val s = vm.settings
    var adding by remember { mutableStateOf(false) }
    var vehicleId by remember { mutableStateOf<Long?>(null) }
    var type by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    // The date the empty form was given, to tell a date nobody touched from one the user typed.
    var formDay by remember { mutableStateOf(date) }
    var odo by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var nextDue by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var actionsFor by remember { mutableStateOf<MaintenanceRecord?>(null) }
    var confirmDelete by remember { mutableStateOf<MaintenanceRecord?>(null) }
    val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val target = vehicles.firstOrNull { it.id == vehicleId } ?: vm.defaultVehicle()
    fun nameOf(m: MaintenanceRecord) = vehicles.firstOrNull { it.id == m.vehicleId }?.name ?: "?"

    // The app came back to the front, maybe on a later day than this form was opened: move an untouched form
    // to today, like the Fuel up form (AppViewModel.refreshFormDate).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (date == formDay && listOf(type, odo, cost, nextDue, notes).all { it.isBlank() }) {
            formDay = LocalDate.now().toString()
            date = formDay
        }
    }

    confirmDelete?.let { m ->
        ConfirmDelete(
            "Delete this service record?", "${m.type} on ${nameOf(m)}. It can't be undone.",
            onConfirm = { vm.deleteMaintenance(m); confirmDelete = null }, onCancel = { confirmDelete = null },
        )
    }
    actionsFor?.let { m ->
        ActionSheet(onClose = { actionsFor = null }) {
            SheetTitle(m.type, "${dayText(m.dateMillis)}, ${nameOf(m)}")
            ActionLine(GazIcons.Delete, "Delete", danger = true) { actionsFor = null; confirmDelete = m }
        }
    }

    if (!vm.vehiclesLoaded) return
    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (vehicles.isEmpty()) {
            item {
                EmptyState(
                    GazIcons.Wrench, "No services yet", "Add a vehicle in the Garage first.", "Go to the Garage",
                ) { vm.tab = 3 }
            }
            return@LazyColumn
        }
        if (!adding) {
            if (records.isEmpty()) {
                item {
                    EmptyState(
                        GazIcons.Wrench, "No services yet",
                        "Note an oil change or new tires, and at how many ${s.distanceUnit} the next one is due. Stats then counts down to it.",
                        "Add a service",
                    ) { adding = true }
                }
            } else {
                item { QuietButton("Add a service", { adding = true }, Modifier.fillMaxWidth(), icon = GazIcons.Plus) }
            }
        } else {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle("Add a service", Modifier.padding(horizontal = EDGE - PANEL_EDGE))
                    if (vehicles.size > 1) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            vehicles.forEach { v -> Choice(v.name, target?.id == v.id) { vehicleId = v.id } }
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        serviceTypes.forEach { t -> Choice(t, type == t) { type = t } }
                    }
                    Panel(gap = 8.dp) {
                        Field(type, { type = it }, "What was done")
                        Field(date, { date = it }, "Date (YYYY-MM-DD)")
                        FieldPair(
                            { m -> Field(odo, { odo = it }, "Odometer (${s.distanceUnit})", m, hint = "Optional", keyboard = decimal) },
                            { m -> Field(cost, { cost = it }, "Cost (${s.currencyLabel})", m, hint = "Optional", keyboard = decimal) },
                        )
                        Field(
                            nextDue, { nextDue = it }, "Next due at (${s.distanceUnit})",
                            hint = "Optional, the odometer reading for the next one", keyboard = decimal,
                        )
                        Field(notes, { notes = it }, "Notes", hint = "Optional", minLines = 2)
                    }
                    err?.let { Notice(it, error = true) }
                    MainButton("Save service", {
                        val id = target?.id
                        err = if (id == null) "Pick a vehicle." else vm.addMaintenance(id, type, date, odo, cost, notes, nextDue)
                        if (err == null) {
                            adding = false; type = ""; odo = ""; cost = ""; notes = ""; nextDue = ""
                            date = LocalDate.now().toString()
                            formDay = date
                        }
                    }, Modifier.fillMaxWidth())
                    QuietButton("Cancel", { adding = false; err = null }, Modifier.fillMaxWidth())
                }
            }
        }
        items(records, key = { "m${it.id}" }) { m ->
            LogCard(
                onClick = { actionsFor = m }, title = m.type, amount = if (m.cost > 0) s.money(m.cost) else null,
                lines = listOf(
                    nameOf(m),
                    listOfNotNull(dayText(m.dateMillis), m.odometerKm?.let { s.distance(it) }).joinToString(", "),
                    m.nextDueKm?.let { "Next at ${s.distance(it)}" }.orEmpty(),
                    m.notes.orEmpty(),
                ),
            )
        }
    }
}
