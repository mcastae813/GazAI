package com.gazai.fuel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gazai.fuel.AppViewModel
import com.gazai.fuel.data.FuelEntry
import com.gazai.fuel.data.MaintenanceRecord
import com.gazai.fuel.data.Settings
import com.gazai.fuel.data.Vehicle
import com.gazai.fuel.data.dueItems
import com.gazai.fuel.data.efficiencySeries
import com.gazai.fuel.data.latestOdometer
import com.gazai.fuel.data.monthlySpend
import com.gazai.fuel.data.summarize
import com.gazai.fuel.data.usageStats
import com.gazai.fuel.fmt
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/** "5.2% better than your average" - lower consumption is better. */
@Composable
private fun Compare(label: String, current: Double, reference: Double?, strong: Boolean = false) {
    if (reference == null || reference <= 0) return
    val pct = (reference - current) / reference * 100.0
    val same = abs(pct) < 0.05
    val colors = MaterialTheme.colorScheme
    Text(
        if (same) "Same as $label" else "${fmtPct(abs(pct))} ${if (pct > 0) "better" else "worse"} than $label",
        color = if (!strong || same) colors.onSurfaceVariant else if (pct > 0) colors.primary else colors.error,
        style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
    )
}

private fun fmtPct(v: Double) = "${fmt(v, 1)}%"

fun dayOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

/** "22 Dec 2026" */
fun dayText(millis: Long): String = dayOf(millis).format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))

@Composable
fun DashboardScreen(vm: AppViewModel) {
    val vehicles by vm.vehicles.collectAsState()
    val allEntries by vm.entries.collectAsState()
    val allService by vm.maintenance.collectAsState()
    val s = vm.settings
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    var choosing by remember { mutableStateOf(false) }
    val v = vehicles.firstOrNull { it.id == selected } ?: vm.defaultVehicle()

    if (!vm.vehiclesLoaded) return
    if (v == null) {
        Page {
            ScreenTitle("Stats")
            EmptyState(
                GazIcons.Stats, "Nothing to count yet",
                "Add a vehicle first. Your efficiency, spending and upcoming services show up here.",
                "Go to the Garage",
            ) { vm.tab = 3 }
        }
        return
    }

    if (choosing) {
        ActionSheet(onClose = { choosing = false }) {
            vehicles.forEach { each ->
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { selected = each.id; choosing = false }
                        .padding(horizontal = 24.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Thumbnail(each)
                    Text(each.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (each.id == v.id) Icon(GazIcons.Check, contentDescription = "Showing now", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

    val entries = remember(allEntries, v.id) { allEntries.filter { it.vehicleId == v.id } }
    val service = remember(allService, v.id) { allService.filter { it.vehicleId == v.id } }
    val background = MaterialTheme.colorScheme.background
    val sheet = MaterialTheme.colorScheme.surface

    // The white sheet reaches the bottom bar however short it is, because the whole screen below the top part is white.
    Column(Modifier.fillMaxSize().background(sheet)) {
        Box(Modifier.fillMaxWidth().background(background).statusBarsPadding())
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().background(background).padding(horizontal = EDGE).padding(top = 8.dp, bottom = 16.dp)) {
                VehicleTitle(v, onChoose = if (vehicles.size > 1) ({ choosing = true }) else null)
                Efficiency(entries, s)
            }
            Box(Modifier.fillMaxWidth().height(22.dp).background(background)) {
                Box(Modifier.fillMaxSize().background(sheet, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)))
            }
            Column(
                Modifier.padding(horizontal = EDGE).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Spending(entries, s)
                Service(entries, service, s)
                if (entries.isNotEmpty()) Totals(entries, service, s)
            }
        }
    }
}

@Composable
private fun VehicleTitle(v: Vehicle, onChoose: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).then(
            if (onChoose == null) Modifier
            else Modifier.clickable(role = Role.Button, onClickLabel = "choose another vehicle", onClick = onChoose),
        ),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                vehicleTitle(v), Modifier.weight(1f, fill = false).semantics { heading() },
                maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.headlineMedium,
            )
            if (onChoose != null) Icon(GazIcons.Down, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Large letters need the room more.
        if (!largeText()) Thumbnail(v)
    }
}

@Composable
private fun ColumnScope.Efficiency(entries: List<FuelEntry>, s: Settings) {
    val series = remember(entries) { efficiencySeries(entries) }
    val last = series.lastOrNull()
    if (last == null) {
        Text(
            if (entries.isEmpty()) "No fill-ups yet" else "Not enough to measure yet",
            Modifier.padding(top = 18.dp), style = MaterialTheme.typography.titleLarge,
        )
        Text(
            "Fill the tank completely and save the odometer. Do it once more at the next fill-up, " +
                "and the ${s.efficiencyUnit} appears here.",
            Modifier.padding(top = 6.dp, bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val average = remember(entries) { summarize(entries).avgLPer100 }
    val unit = MaterialTheme.typography.titleLarge.toSpanStyle().copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)
    Text("Last fill-up", Modifier.padding(top = 14.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        buildAnnotatedString {
            append(fmt(s.effValue(last.lPer100), 1))
            withStyle(unit) { append(" ${s.efficiencyUnit}") }
        },
        style = MaterialTheme.typography.displayLarge,
    )
    Compare("your average", last.lPer100, average, strong = true)
    val previous = series.getOrNull(series.size - 2)
    previous?.let { Compare("the time before (${s.efficiency(it.lPer100)})", last.lPer100, it.lPer100) }
    if (previous != null) {
        val shown = series.takeLast(12).map { s.effValue(it.lPer100) }
        LineChart(
            shown,
            "${s.efficiencyUnit} over the last ${shown.size} measured fill-ups: from ${fmt(shown.first(), 1)} to ${fmt(shown.last(), 1)}",
            Modifier.padding(top = 10.dp),
        )
        fun value(lPer100: Double) = fmt(s.effValue(lPer100), 1)
        Figures(
            listOf(
                Figure(average?.let(::value) ?: "-", "average"),
                Figure(value(series.minOf { it.lPer100 }), "best"),
                Figure(value(series.maxOf { it.lPer100 }), "worst"),
            ),
            Modifier.padding(top = 14.dp),
        )
    }
}

@Composable
private fun Spending(entries: List<FuelEntry>, s: Settings) {
    val months = monthlySpend(entries, 6, YearMonth.now())
    val thisM = months.last().second
    val lastM = months[months.size - 2].second
    val change = if (lastM > 0) " (${if (thisM >= lastM) "+" else "-"}${fmtPct(abs(thisM - lastM) / lastM * 100)})" else ""
    val before = "${s.money(lastM)} last month$change"
    Column {
        Text(s.money(thisM), style = MaterialTheme.typography.headlineSmall)
        if (largeText()) {
            Text("spent this month", color = MaterialTheme.colorScheme.onSurfaceVariant)
            MutedText(before)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                Text("spent this month", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    before, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End,
                )
            }
        }
    }
    if (months.any { it.second > 0 }) {
        fun name(m: YearMonth) = m.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        BarChart(
            months.map { name(it.first) to it.second },
            "Spent per month: " + months.joinToString { "${name(it.first)} ${s.money(it.second)}" },
        )
    }
}

/** What is due next, then the last thing that was done. */
@Composable
private fun Service(entries: List<FuelEntry>, service: List<MaintenanceRecord>, s: Settings) {
    val last = service.maxByOrNull { it.dateMillis }
    val odo = latestOdometer(entries, service)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (last == null) {
            WrenchLine { Text("No service recorded yet. Add one in the Log.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            return@Column
        }
        dueItems(service, odo).take(3).forEach { d ->
            val over = d.remainingKm < 0
            WrenchLine(over) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(d.record.type) }
                        append(if (over) " overdue by ${s.distance(-d.remainingKm)}" else " in ${s.distance(d.remainingKm)}")
                    },
                    color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        val days = ChronoUnit.DAYS.between(dayOf(last.dateMillis), LocalDate.now())
        val ago = when {
            days < 0 -> ""
            days == 0L -> " (today)"
            days == 1L -> " (yesterday)"
            else -> " ($days days ago)"
        }
        val since = if (odo != null && last.odometerKm != null) ", ${s.distance(odo - last.odometerKm)} since" else ""
        MutedText("Last service: ${last.type}, ${dayText(last.dateMillis)}$ago$since")
    }
}

@Composable
private fun WrenchLine(over: Boolean = false, content: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            GazIcons.Wrench, contentDescription = null,
            tint = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
        content()
    }
}

@Composable
private fun Totals(entries: List<FuelEntry>, service: List<MaintenanceRecord>, s: Settings) {
    val sum = summarize(entries)
    val usage = usageStats(entries)
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    SectionTitle("Since you started")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FactLine("Spent on fuel", s.money(sum.totalCost))
        FactLine("Fuel", s.volume(sum.totalLiters))
        FactLine("Fill-ups", "${sum.fills}")
        sum.lastPricePerLiter?.let { FactLine("Last price", s.unitPrice(it, 1.0)) }
        usage.costPerKm?.let { FactLine("Fuel cost per ${if (s.imperial) "mile" else "km"}", s.costPerDistance(it)) }
        usage.distanceKm?.let { FactLine("Distance tracked", s.distance(it)) }
        latestOdometer(entries, service)?.let { FactLine("Odometer", s.distance(it)) }
    }
}
