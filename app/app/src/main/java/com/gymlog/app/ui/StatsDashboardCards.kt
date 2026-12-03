package com.gymlog.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gymlog.app.data.DashboardExercise
import com.gymlog.app.data.DashboardTraining
import com.gymlog.app.data.StatsDashboardSnapshot
import com.gymlog.app.data.TrackingMode
import com.gymlog.app.data.dashboardPercentChange
import com.gymlog.app.data.sessionStrengthScore
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

@Composable
internal fun DashboardCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
internal fun DashboardBar(fraction: Float, color: Color, modifier: Modifier) {
    Box(modifier.height(7.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(7.dp).background(color, RoundedCornerShape(4.dp)))
    }
}

@Composable
internal fun DashboardPlot(points: List<TimeValue>, window: ChartWindow) {
    if (points.isEmpty()) Text("Not enough recorded data for this chart.", style = MaterialTheme.typography.bodySmall)
    else TimeWindowChart(listOf(TimeSeries(points, MaterialTheme.colorScheme.primary)), window,
        height = 150.dp, compactYAxis = true, bodyCalendarLabels = true)
}

@Composable
internal fun DashboardCalendar(snapshot: StatsDashboardSnapshot, onDay: (DashboardTraining) -> Unit) {
    val byDate = remember(snapshot.current) { snapshot.current.trainings.associateBy { it.date } }
    val first = maxOf(snapshot.period.first, snapshot.period.last.minusWeeks(11))
        .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val last = snapshot.period.last.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
    val days = generateSequence(first) { it.plusDays(1) }.takeWhile { it <= last }.toList()
    val maximum = byDate.values.maxOfOrNull { it.entries.size }?.coerceAtLeast(1) ?: 1
    DashboardCard("Training calendar") {
        Text("${dashboardDate(maxOf(first, snapshot.period.first))} - ${dashboardDate(snapshot.period.last)}. Tap a training day for details.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall) }
        }
        days.chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                week.forEach { date ->
                    val day = byDate[date]
                    val inPeriod = snapshot.period.contains(date)
                    val fill = if (!inPeriod) Color.Transparent else if (day == null) MaterialTheme.colorScheme.surfaceVariant else
                        MaterialTheme.colorScheme.primary.copy(alpha = .25f + .75f * day.entries.size / maximum)
                    Box(Modifier.weight(1f).height(30.dp).background(fill, RoundedCornerShape(5.dp))
                        .semantics { contentDescription = "${dashboardDate(date)}: ${day?.entries?.size ?: 0} entries" }
                        .clickable(enabled = day != null) { day?.let(onDay) }, contentAlignment = Alignment.Center) {
                        if (inPeriod) Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelSmall,
                            color = if (day != null && day.entries.size.toFloat() / maximum > .5f) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
        Text("Darker days have more logged entries, not necessarily higher intensity. The calendar shows up to the last 12 weeks of the range.", style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
internal fun DashboardExerciseCard(
    exercise: DashboardExercise, expanded: Boolean, window: ChartWindow, zone: ZoneId,
    onExpand: () -> Unit, onOpen: () -> Unit, onMetricHelp: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth().clickable(onClick = onExpand), verticalAlignment = Alignment.CenterVertically) {
                Text(exercise.summary.machine.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text(if (expanded) "Close" else "Explore", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            if (exercise.latest == null) Text("Not trained in this range.", style = MaterialTheme.typography.bodySmall)
            else {
                val baseline = exercise.baseline
                val change = if (exercise.mode == TrackingMode.STRENGTH) baseline?.let {
                    "${dashboardSigned(exercise.latest!! - it.metric)} level steps"
                } else exercise.changePercent?.let { "${dashboardSigned(it)}%" }
                Text("${exercise.label} ${dashboardNumber(exercise.latest!!)} ${exercise.unit}" + (change?.let { "  |  $it" } ?: "  |  No comparison yet"),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                if (baseline != null) Text("Baseline ${dashboardDate(baseline.date)}: ${dashboardNumber(baseline.metric)} ${exercise.unit}", style = MaterialTheme.typography.labelSmall)
            }
            Text("${exercise.days.size} trainings in range" + (exercise.averageGap?.let { " | every ${dashboardNumber(it)} days" } ?: "") +
                (exercise.daysSinceLast?.let { " | last $it days ago" } ?: " | never trained"), style = MaterialTheme.typography.labelSmall)
            exercise.warning?.let { Text("Now: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
            if (expanded) {
                if (exercise.mode == TrackingMode.WEIGHT) TextButton(onClick = onMetricHelp) { Text("Strength score: what does it mean?", style = MaterialTheme.typography.labelSmall) }
                DashboardPlot(exercise.days.map { TimeValue(dashboardTimestamp(it.date, zone), it.metric) }, window)
                if (exercise.mode == TrackingMode.WEIGHT) Text("Period workload: ${dashboardNumber(exercise.days.sumOf { it.volume } / 1000)} t (kg x reps)", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onOpen) { Text("Open exercise") }
            }
        }
    }
}

@Composable
internal fun DashboardGoalDialog(current: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var value by remember { mutableStateOf(current.toString()) }
    val parsed = value.toIntOrNull()?.takeIf { it in 1..7 }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Weekly training goal") },
        text = { OutlinedTextField(value, { value = it.filter(Char::isDigit) }, label = { Text("Training days per week (1-7)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, isError = parsed == null) },
        confirmButton = { Button(onClick = { parsed?.let(onSave) }, enabled = parsed != null) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
internal fun DashboardDayDialog(day: DashboardTraining, onDismiss: () -> Unit, onMachine: (Long) -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(dashboardDate(day.date)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${day.entries.size} entries | ${day.entries.map { it.machineId }.distinct().size} exercises")
            Text(day.recordedMinutes?.let { "Recorded span ${dashboardNumber(it)}m" } ?: "Recorded span unknown")
            day.entries.groupBy { it.machineId }.forEach { (id, entries) ->
                Column(Modifier.fillMaxWidth().clickable { onMachine(id) }.padding(vertical = 4.dp)) {
                    Text(entries.first().machineName, fontWeight = FontWeight.SemiBold)
                    val mode = entries.first().trackingMode
                    Text(if (mode == TrackingMode.WEIGHT) "${entries.size} sets | Strength score ${dashboardNumber(sessionStrengthScore(entries.map { com.gymlog.app.data.SetRecord(it.id, it.machineId, it.reps, it.weight, it.performedAt) }))} kg | ${dashboardNumber(entries.sumOf { it.volume })} kg x reps"
                    else "${dashboardNumber(entries.sumOf { it.weight })}m" + if (mode.usesResistanceLevel()) " | peak ${entries.maxOf { it.reps }} ${if (mode == TrackingMode.WATTS) "W" else "Lv."}" else "",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        } }, confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}

private fun TrackingMode.usesResistanceLevel(): Boolean = this == TrackingMode.STRENGTH || this == TrackingMode.WATTS
internal fun dashboardTimestamp(date: LocalDate, zone: ZoneId, hour: Int = 12): Long = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
internal fun dashboardDate(date: LocalDate): String = date.format(DateTimeFormatter.ofPattern("d MMM yy", Locale.ENGLISH))
internal fun dashboardNumber(value: Double): String = if (value % 1.0 == 0.0) value.toLong().toString() else String.format(Locale.US, "%.1f", value)
internal fun dashboardSigned(value: Double): String = (if (value > 0) "+" else "") + dashboardNumber(value)
internal fun dashboardComparison(current: Double, previous: Double, unit: String = ""): String {
    val difference = current - previous
    val percent = dashboardPercentChange(current, previous)
    return if (difference == 0.0) "Unchanged from previous period" else "${dashboardSigned(difference)}$unit" +
        (percent?.let { " (${dashboardSigned(it)}%)" } ?: " vs ${dashboardNumber(previous)}$unit previously")
}

