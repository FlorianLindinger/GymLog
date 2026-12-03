package com.gymlog.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gymlog.app.data.BodyArea
import com.gymlog.app.data.CcLift
import com.gymlog.app.data.CcMomentum
import com.gymlog.app.data.CcStats
import java.time.format.DateTimeFormatter
import java.util.Locale

private val RISING = Color(0xFF43A047)
private val FALLING = Color(0xFFE53935)
private val FLAT = Color(0xFF9E9E9E)

@Composable
internal fun WeekdayBars(counts: List<Int>) {
    val max = (counts.maxOrNull() ?: 0).coerceAtLeast(1)
    Text("Training days", style = MaterialTheme.typography.labelLarge)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").forEachIndexed { index, day ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(40.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight(counts[index].toFloat() / max + 0.02f)
                        .background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(3.dp)))
                }
                Text(day, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
internal fun MomentumSummary(lifts: List<CcLift>) {
    if (lifts.isEmpty()) return
    val counts = CcMomentum.entries.associateWith { m -> lifts.count { it.momentum == m } }
    Text("${counts[CcMomentum.RISING]} rising · ${counts[CcMomentum.FLAT]} flat · ${counts[CcMomentum.FALLING]} falling · ${counts[CcMomentum.NEW]} new",
        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun LiftRow(lift: CcLift, onMachine: (Long) -> Unit) {
    val color = when (lift.momentum) {
        CcMomentum.RISING -> RISING
        CcMomentum.FALLING -> FALLING
        else -> FLAT
    }
    Column(Modifier.fillMaxWidth().clickable { onMachine(lift.machineId) }.padding(vertical = 2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(8.dp).height(8.dp).background(color, RoundedCornerShape(4.dp)))
            Text(" ${lift.name}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            Text(lift.monthlyTrendPercent?.let { "${if (it >= 0) "+" else ""}${number(it)} %/mo" } ?: "new",
                color = color, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
        Text("Now ${number(lift.latest)} kg · best ${number(lift.best)} kg (${if (lift.daysSinceBest == 0L) "today" else "${lift.daysSinceBest} d ago"}) · next PR ${number(lift.nextPrWeight)} kg × ${lift.typicalReps}",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun RegionBars(stats: CcStats) {
    if (stats.regions.isEmpty()) {
        Text("Add body regions to your exercises to see balance.", style = MaterialTheme.typography.bodySmall)
        return
    }
    val max = (stats.regions.maxOf { it.weeklySets }).coerceAtLeast(10.0)
    stats.regions.forEach { region ->
        val stale = (region.daysSinceTrained ?: Long.MAX_VALUE) >= 10
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(regionName(region.area), Modifier.width(92.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1,
                color = if (stale) FALLING else MaterialTheme.colorScheme.onSurface)
            Box(Modifier.weight(1f).height(8.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))) {
                Box(Modifier.fillMaxWidth((region.weeklySets / max).toFloat().coerceIn(0f, 1f)).height(8.dp)
                    .background(Color(region.area.color), RoundedCornerShape(4.dp)))
            }
            Text(" ${number(region.weeklySets)}/wk" + (region.daysSinceTrained?.takeIf { stale }?.let { " · ${it}d" } ?: ""),
                style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun SplitBar(stats: CcStats) {
    val split = stats.split
    if (split.total <= 0.0) return
    Text("Push / pull / legs / core (period)", style = MaterialTheme.typography.labelLarge)
    val parts = listOf(split.push to Color(0xFFE6194B), split.pull to Color(0xFF4363D8), split.legs to Color(0xFF3CB44B), split.core to Color(0xFFFFD700))
    Row(Modifier.fillMaxWidth().height(12.dp)) {
        parts.filter { it.first > 0 }.forEach { (value, color) ->
            Box(Modifier.weight((value / split.total).toFloat()).fillMaxHeight().background(color))
        }
    }
    Text(listOf("Push" to split.push, "Pull" to split.pull, "Legs" to split.legs, "Core" to split.core)
        .joinToString(" · ") { (name, value) -> "$name ${(100 * value / split.total).toInt()} %" },
        style = MaterialTheme.typography.labelSmall)
    if (split.pull > 0 && split.push > 0) {
        val ratio = split.push / split.pull
        Text("Push:pull ${String.format(Locale.US, "%.2f", ratio)}" +
            if (ratio > 1.25) " – consider more pulling" else if (ratio < 0.8) " – pulling dominates" else " – balanced",
            style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
internal fun RepMix(stats: CcStats) {
    val mix = stats.repMix
    if (mix.total == 0) return
    Text("Rep ranges", style = MaterialTheme.typography.labelLarge)
    listOf("1-5 heavy" to mix.heavy, "6-12 moderate" to mix.moderate, "13+ light" to mix.light).forEach { (label, count) ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.width(92.dp), style = MaterialTheme.typography.labelMedium)
            Box(Modifier.weight(1f).height(8.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))) {
                Box(Modifier.fillMaxWidth(count.toFloat() / mix.total).height(8.dp)
                    .background(MaterialTheme.colorScheme.tertiary, RoundedCornerShape(4.dp)))
            }
            Text(" ${100 * count / mix.total} %", style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun regionName(area: BodyArea): String = area.label.substringBefore(" / ")
private fun number(value: Double): String =
    if (kotlin.math.abs(value - Math.round(value)) < 0.05) Math.round(value).toString() else String.format(Locale.US, "%.1f", value)
private fun shortDate(date: java.time.LocalDate): String = date.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))

