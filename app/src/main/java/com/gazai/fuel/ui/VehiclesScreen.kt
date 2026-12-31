package com.gazai.fuel.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.core.view.WindowCompat
import com.gazai.fuel.AppViewModel
import com.gazai.fuel.data.FuelEntry
import com.gazai.fuel.data.MaintenanceRecord
import com.gazai.fuel.data.PhotoFrame
import com.gazai.fuel.data.Settings
import com.gazai.fuel.data.Vehicle
import com.gazai.fuel.data.latestOdometer
import com.gazai.fuel.data.monthlySpend
import com.gazai.fuel.data.summarize
import com.gazai.fuel.data.usageStats
import java.time.YearMonth

/** The form is open for a vehicle that doesn't exist yet. */
private const val NEW_VEHICLE = 0L

/** What the Garage says about a vehicle, ready to show. A figure is null while there is too little data for it. */
private class VehicleFacts(v: Vehicle, allEntries: List<FuelEntry>, allService: List<MaintenanceRecord>, s: Settings) {
    private val entries = allEntries.filter { it.vehicleId == v.id }
    val average: String? = summarize(entries).avgLPer100?.let { s.efficiency(it) }
    val perDistance: String? = usageStats(entries).costPerKm?.let { s.costPerDistance(it) }
    val thisMonth: String = s.money(monthlySpend(entries, 1, YearMonth.now()).last().second)
    val odometer: String? = latestOdometer(entries, allService.filter { it.vehicleId == v.id })?.let { s.distance(it) }
}

@Composable
fun VehiclesScreen(vm: AppViewModel) {
    val vehicles by vm.vehicles.collectAsState()
    val entries by vm.entries.collectAsState()
    val service by vm.maintenance.collectAsState()
    val s = vm.settings
    // Saveable: Android may recreate the screen (or restart GazAI) while the camera or the photo picker is open.
    var formFor by rememberSaveable { mutableStateOf<Long?>(null) }
    var photoTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var actionsFor by remember { mutableStateOf<Long?>(null) }
    var confirmDelete by remember { mutableStateOf<Vehicle?>(null) }

    if (!vm.vehiclesLoaded) return

    formFor?.let { id ->
        val existing = vehicles.firstOrNull { it.id == id }
        if (id == NEW_VEHICLE || existing != null) {
            BackHandler { formFor = null }
            Page {
                BackTitle(if (existing == null) "Add a vehicle" else "Edit vehicle") { formFor = null }
                VehicleForm(vm, existing, onDone = { formFor = null }, onCancel = { formFor = null })
            }
            return
        }
    }

    val pickPicture = rememberPicturePicker(
        vehicles.firstOrNull { it.id == photoTargetId }?.type ?: "car",
        onError = { vm.photoError = it },
    ) { photo -> photoTargetId?.let { vm.setVehiclePhoto(it, photo) } }
    fun changePicture(v: Vehicle) {
        photoTargetId = v.id
        pickPicture(v.photoPath)
    }

    confirmDelete?.let { v ->
        val fills = entries.count { it.vehicleId == v.id }
        ConfirmDelete(
            "Delete ${v.name}?",
            "This also deletes its $fills fill-ups and all its service records. It can't be undone.",
            onConfirm = { vm.deleteVehicle(v); confirmDelete = null }, onCancel = { confirmDelete = null },
        )
    }

    val main = vm.defaultVehicle()
    if (main == null) {
        Page {
            ScreenTitle("Garage")
            EmptyState(
                GazIcons.Garage, "Your garage is empty",
                "Add your car or motorcycle, with a picture if you like. GazAI then works out what it uses and what it costs.",
                "Add a vehicle",
            ) { formFor = NEW_VEHICLE }
        }
        return
    }

    vehicles.firstOrNull { it.id == actionsFor }?.let { v ->
        VehicleActions(
            v, s, isDefault = v.id == main.id, onClose = { actionsFor = null },
            onEdit = { formFor = v.id }, onPicture = { changePicture(v) },
            onDefault = { vm.setDefault(v) }, onDelete = { confirmDelete = v },
        )
    }

    val scroll = rememberScrollState()
    var heroHeight by remember { mutableIntStateOf(0) }
    val statusBar = WindowInsets.statusBars.getTop(LocalDensity.current)
    val pastPicture by remember(statusBar) { derivedStateOf { heroHeight > 0 && scroll.value > heroHeight - statusBar } }
    val shown = rememberVehiclePicture(main.photoPath, main.catalogId, large = true)
    StatusBarOnPicture((main.photoPath != null || shown.bitmap != null) && !pastPicture)

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 28.dp)) {
            val facts = remember(main, entries, service, s) { VehicleFacts(main, entries, service, s) }
            Hero(
                main, shown, vehicleLine(main, facts.odometer), Modifier.onSizeChanged { heroHeight = it.height },
                onPicture = { changePicture(main) }, onMore = { actionsFor = main.id },
            )
            if (shown.model != null && shown.bitmap != null) PictureNote(shown.model)
            vm.photoError?.let {
                Box(Modifier.padding(start = PANEL_EDGE, end = PANEL_EDGE, top = 16.dp)) { Notice(it, error = true) }
            }
            Figures(
                listOf(
                    Figure(facts.average?.substringBefore(' ') ?: "-", "${s.efficiencyUnit} average"),
                    Figure(facts.perDistance ?: "-", "per ${if (s.imperial) "mile" else "km"}"),
                    Figure(facts.thisMonth, "this month"),
                ),
                Modifier.padding(horizontal = EDGE, vertical = 16.dp),
            )
            if (facts.average == null) {
                MutedText(
                    "The average appears after two full tanks saved with the odometer.",
                    Modifier.padding(start = EDGE, end = EDGE, bottom = 16.dp),
                )
            }
            Column(Modifier.padding(horizontal = PANEL_EDGE), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                vehicles.filter { it.id != main.id }.forEach { v ->
                    val f = remember(v, entries, service, s) { VehicleFacts(v, entries, service, s) }
                    SmallCard(v, f, onClick = { actionsFor = v.id })
                }
                LinkButton("Add a vehicle", { formFor = NEW_VEHICLE }, icon = GazIcons.Plus)
                if (vehicles.size > 1) {
                    MutedText(
                        "The large one is your default vehicle: the camera adds fill-ups to it.",
                        Modifier.padding(horizontal = EDGE - PANEL_EDGE),
                    )
                }
            }
        }
        if (pastPicture) {
            Box(
                Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(MaterialTheme.colorScheme.background),
            )
        }
    }
}

/** The default vehicle, filling the top of the screen up to and behind the status bar. */
@Composable
private fun Hero(v: Vehicle, shown: ShownPicture, line: String, modifier: Modifier, onPicture: () -> Unit, onMore: () -> Unit) {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val own = v.photoPath != null
    // Pictures of models are mostly wide; showing them wide keeps both ends of the car in sight.
    val aspect = if (own) remember(v.photoPath) { v.photoPath?.let { pictureAspect(it) }?.let { PhotoFrame.heroAspect(it) } }
    else shown.model?.pictureAspect?.coerceIn(0.97f, 1.5f)
    // Never so tall that the figures below fall off a phone held sideways.
    val height = with(density) { min(window.width.toDp() / (aspect ?: 1.2f), window.height.toDp() * 0.6f) }
    val hasPicture = if (own) aspect != null else shown.bitmap != null
    val onColor = if (hasPicture) Color.White else MaterialTheme.colorScheme.onSecondaryContainer

    Box(modifier.fillMaxWidth().heightIn(min = height)) {
        VehiclePicture(
            shown, v.type,
            if (!hasPicture) null else if (own) "Picture of ${v.name}" else "Picture of a ${shown.model?.title}",
            Modifier.matchParentSize(),
        )
        if (hasPicture) {
            Box(
                Modifier.fillMaxWidth().height(110.dp)
                    .background(Brush.verticalGradient(listOf(Color(0x730A1A14), Color(0x000A1A14)))),
            )
        }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .then(
                    // Behind the text itself, so the name stays readable on a white car or a bright sky.
                    if (!hasPicture) Modifier else Modifier.background(
                        Brush.verticalGradient(0f to Color(0x000A1A14), 0.45f to Color(0x990A1A14), 1f to Color(0xD90A1A14)),
                    ),
                )
                .statusBarsPadding().padding(start = EDGE, end = EDGE, top = 64.dp, bottom = 18.dp),
        ) {
            Text(
                vehicleTitle(v), Modifier.semantics { heading() }, color = onColor, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.headlineLarge,
            )
            if (line.isNotEmpty()) Text(line, Modifier.padding(top = 4.dp), color = onColor, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Row(
            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            // Says it in words while there is no picture; a round button is enough after that.
            if (hasPicture) PictureIcon(GazIcons.Picture, if (own) "Change picture" else "Add your own picture", true, onPicture)
            else MainButton("Add a picture", onPicture, icon = GazIcons.Camera)
            PictureIcon(GazIcons.More, "More for ${v.name}", hasPicture, onMore)
        }
    }
}

@Composable
private fun PictureIcon(icon: ImageVector, description: String, onPicture: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick, Modifier.size(48.dp),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (onPicture) OnPicture else MaterialTheme.colorScheme.surface,
            contentColor = if (onPicture) Color.White else MaterialTheme.colorScheme.onSurface,
        ),
    ) { Icon(icon, contentDescription = description) }
}

/** One of the other vehicles. Tapping anywhere opens what can be done with it. */
@Composable
private fun SmallCard(v: Vehicle, facts: VehicleFacts, onClick: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
            .clickable(role = Role.Button, onClickLabel = "show what you can do with it", onClick = onClick),
        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
    ) {
        Row(Modifier.height(IntrinsicSize.Min).heightIn(min = 114.dp)) {
            VehiclePicture(
                v.photoPath, v.type, null, Modifier.width(if (largeText()) 104.dp else 152.dp).fillMaxHeight(), catalogId = v.catalogId,
            )
            Column(
                Modifier.weight(1f).fillMaxHeight().padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        vehicleTitle(v), style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                    MutedText(vehicleLine(v, facts.odometer, withFuel = false))
                }
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        facts.average ?: "No average yet", Modifier.weight(1f),
                        style = if (facts.average != null) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
                    )
                    Icon(GazIcons.More, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun VehicleActions(
    v: Vehicle, s: Settings, isDefault: Boolean, onClose: () -> Unit,
    onEdit: () -> Unit, onPicture: () -> Unit, onDefault: () -> Unit, onDelete: () -> Unit,
) {
    fun then(action: () -> Unit): () -> Unit = { onClose(); action() }
    ActionSheet(onClose) {
        Row(
            Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Thumbnail(v)
            Column(Modifier.weight(1f)) {
                Text(vehicleTitle(v), style = MaterialTheme.typography.titleMedium)
                MutedText(vehicleDetails(v, s.imperial))
            }
        }
        ActionLine(GazIcons.Edit, "Edit details", onClick = then(onEdit))
        ActionLine(GazIcons.Picture, if (v.photoPath != null) "Change picture" else if (v.catalogId != null) "Add your own picture" else "Add a picture", onClick = then(onPicture))
        if (!isDefault) ActionLine(GazIcons.Star, "Make default", onClick = then(onDefault))
        ActionLine(GazIcons.Delete, "Delete", danger = true, onClick = then(onDelete))
    }
}

/** A small picture next to a vehicle's name. */
@Composable
fun Thumbnail(v: Vehicle, modifier: Modifier = Modifier) {
    VehiclePicture(
        v.photoPath, v.type, null, modifier.size(width = 58.dp, height = 43.dp).clip(MaterialTheme.shapes.extraSmall),
        catalogId = v.catalogId,
    )
}

/** White status bar icons while a picture is behind them; the usual ones again after that. */
@Composable
private fun StatusBarOnPicture(onPicture: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    val dark = isSystemInDarkTheme()
    DisposableEffect(onPicture, dark) {
        val bars = WindowCompat.getInsetsController(window, view)
        bars.isAppearanceLightStatusBars = !dark && !onPicture
        onDispose { bars.isAppearanceLightStatusBars = !dark }
    }
}
