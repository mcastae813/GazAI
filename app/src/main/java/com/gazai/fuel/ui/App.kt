package com.gazai.fuel.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.gazai.fuel.AppViewModel
import com.gazai.fuel.data.Settings
import com.gazai.fuel.data.Units
import com.gazai.fuel.fmt
import java.util.Locale

@Composable
fun App(vm: AppViewModel) {
    val vehicles by vm.vehicles.collectAsState()
    // Here and not in Fuel up, because the camera button in the bottom bar opens it from any screen.
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> vm.onPhotoTaken(ok) }
    val takePhoto = {
        try {
            camera.launch(vm.newCameraUri())
        } catch (e: Exception) {
            vm.error = "Could not open the camera app. Pick a photo or type the numbers instead."
        }
    }

    // Open the camera right away on app start, aimed at the default vehicle.
    LaunchedEffect(vehicles.size, vm.settings.apiKey) {
        if (vm.consumeAutoCamera()) takePhoto()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
        bottomBar = { BottomBar(vm.tab, onTab = { vm.tab = it }, onCamera = { if (vm.onCameraButton()) takePhoto() }) },
    ) { pad ->
        // Edge-to-edge: the window no longer shrinks for the keyboard, so pad for it here. Every screen keeps
        // clear of the status bar by itself, because the Garage draws its picture behind it.
        CompositionLocalProvider(LocalPictureDownloads provides vm.settings.downloadPictures) {
            Column(Modifier.padding(pad).consumeWindowInsets(pad).imePadding().fillMaxSize()) {
                when (vm.tab) {
                    0 -> AddScreen(vm, takePhoto)
                    1 -> DashboardScreen(vm)
                    2 -> LogScreen(vm)
                    3 -> VehiclesScreen(vm)
                    else -> SettingsScreen(vm)
                }
            }
        }
    }
}

@Composable
private fun BottomBar(tab: Int, onTab: (Int) -> Unit, onCamera: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    // The labels have a fixed place, so they grow with the system font only as far as they fit.
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))) {
        Box(Modifier.background(colors.surface).navigationBarsPadding().fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Row(
                Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .fillMaxWidth().height(70.dp).padding(horizontal = 6.dp).selectableGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BarItem(GazIcons.Stats, "Stats", tab == 1) { onTab(1) }
                BarItem(GazIcons.Log, "Log", tab == 2) { onTab(2) }
                Box(Modifier.width(76.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.offset(y = (-4).dp).size(60.dp)
                            .dropShadow(CircleShape, Shadow(radius = 16.dp, color = colors.primary.copy(alpha = 0.33f), offset = DpOffset(0.dp, 6.dp)))
                            .clip(CircleShape).background(colors.primary)
                            .clickable(role = Role.Button, onClickLabel = "take a photo of the pump", onClick = onCamera),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(GazIcons.Camera, contentDescription = "Fuel up", Modifier.size(28.dp), tint = colors.onPrimary)
                    }
                }
                BarItem(GazIcons.Garage, "Garage", tab == 3) { onTab(3) }
                BarItem(GazIcons.Settings, "Settings", tab == 4) { onTab(4) }
            }
        }
    }
}

@Composable
private fun RowScope.BarItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.weight(1f).height(64.dp).clip(MaterialTheme.shapes.medium)
            .selectable(selected, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = color)
        Text(
            label, Modifier.padding(top = 3.dp), color = color, maxLines = 1, softWrap = false,
            style = MaterialTheme.typography.labelSmall, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

// ---- display helpers ----
private fun grouped(d: Double, digits: Int) = String.format(Locale.US, "%,.${digits}f", d)

fun Settings.volume(liters: Double) =
    if (imperial) "${grouped(liters / Units.L_PER_GAL, 2)} gal" else "${grouped(liters, 2)} L"

fun Settings.distance(km: Double) =
    if (imperial) "${grouped(km / Units.KM_PER_MI, 0)} mi" else "${grouped(km, 0)} km"

val Settings.distanceUnit get() = if (imperial) "mi" else "km"

val Settings.volumeUnit get() = if (imperial) "gal" else "L"

/** The currency for a label in brackets; it may end in a space, as in "CRC ". */
val Settings.currencyLabel get() = currency.trim()

fun Settings.money(v: Double) = "$currency${grouped(v, 2)}"

/** Fuel cost per km or mile, with the third decimal that small amounts need. */
fun Settings.costPerDistance(perKm: Double) =
    "$currency${grouped(if (imperial) perKm * Units.KM_PER_MI else perKm, 3)}"

val Settings.efficiencyUnit get() = when (effUnit) {
    "mpg" -> "mpg"
    "l100" -> "L/100km"
    else -> "km/L"
}

fun Settings.efficiency(lPer100: Double) = "${fmt(effValue(lPer100), 1)} $efficiencyUnit"

fun Settings.unitPrice(totalCost: Double, liters: Double): String =
    if (liters <= 0) "-" else if (imperial) "$currency${grouped(totalCost / (liters / Units.L_PER_GAL), 2)}/gal"
    else "$currency${grouped(totalCost / liters, 2)}/L"

/** Efficiency as a plain number in the user's chosen unit. */
fun Settings.effValue(lPer100: Double): Double = when (effUnit) {
    "mpg" -> Units.MPG_FACTOR / lPer100
    "l100" -> lPer100
    else -> 100.0 / lPer100
}
