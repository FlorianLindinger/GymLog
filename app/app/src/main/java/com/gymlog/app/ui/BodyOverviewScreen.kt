package com.gymlog.app.ui

import com.gymlog.app.data.ChartRange
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class BodyFit(
    val slopePerDay: Double,
    val fittedLast: Double,
)

@Composable
fun BodyOverviewScreen(
    snapshot: BodyDataSnapshot,
    onAddWeight: () -> Unit,
    syncStatus: String,
    isSyncing: Boolean,
    modifier: Modifier = Modifier,
    onSync: () -> Unit,
    onAutoSync: () -> Unit,
    onGym: () -> Unit,
    withings: WithingsControls? = null,
) {
    val lifecycleState by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val autoSync by rememberUpdatedState(onAutoSync)
    androidx.compose.runtime.LaunchedEffect(lifecycleState) {
        if (lifecycleState != androidx.lifecycle.Lifecycle.State.RESUMED) return@LaunchedEffect
        while (true) {
            autoSync()
            kotlinx.coroutines.delay(60_000L)
        }
    }
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("body_graph_settings", 0) }
    var plotLayout by remember {
        mutableStateOf(bodyPlotLayout(preferences.getString("plot_order", null),
            preferences.getStringSet("hidden_plots", emptySet()).orEmpty()))
    }
    var showPlotLayout by remember { mutableStateOf(false) }
    var window by remember { mutableStateOf(ChartRange.fromStorage(preferences.getString("window", ChartRange.SIX_MONTHS.storageValue))) }
    var showTrend by remember { mutableStateOf(preferences.getBoolean("show_trend", true)) }
    var globalSettings by remember { mutableStateOf(readBodySettings(preferences, "global_").copy(showFit = showTrend)) }
    var showGlobalSettings by remember { mutableStateOf(false) }
    var showCustomRange by remember { mutableStateOf(false) }
    var customStart by remember { mutableStateOf(preferences.getLong("custom_start", 0L).takeIf { it > 0L }) }
    var customEnd by remember { mutableStateOf(preferences.getLong("custom_end", 0L).takeIf { it > 0L }) }
    val settings = remember {
        mutableStateMapOf<BodyMetric, BodyChartSettings>().apply {
            defaultBodyPlotOrder.forEach { metric ->
                put(
                    metric,
                    readBodySettings(preferences, "${metric.name}_").let { local ->
                        // Keep local values; recover old per-metric global targets only when no local value exists.
                        if (!preferences.getBoolean("target_visibility_v2", false) && local.globalTarget) {
                            val oldTarget = readBodySettings(preferences, "global_${metric.name}_")
                            local.copy(target = local.target ?: oldTarget.target,
                                acceptance = if (local.target != null) local.acceptance else oldTarget.acceptance)
                        } else local
                    },
                )
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (!preferences.getBoolean("target_visibility_v2", false)) {
            globalSettings = globalSettings.copy(targetEnabled = globalSettings.targetEnabled || defaultBodyPlotOrder.any {
                readBodySettings(preferences, "global_${it.name}_").targetEnabled
            })
            saveBodySettings(preferences, "global_", globalSettings)
            settings.forEach { (metric, value) -> saveBodySettings(preferences, "${metric.name}_", value) }
            preferences.edit().putBoolean("target_visibility_v2", true).apply()
        }
    }
    val oldestMeasurement = remember(snapshot.measurements) { snapshot.measurements.minOfOrNull { it.measuredAt } }
    val measurementsByMetric = remember(snapshot.measurements) { snapshot.measurements.groupBy { it.metric } }
    val windowNow = remember(window, customStart, customEnd, snapshot.syncedAt) { System.currentTimeMillis() }
    val bodyChartWindow = ChartWindow(
        durationMillis = if (window == ChartRange.CUSTOM) {
            customStart?.let { start -> customEnd?.let { end -> (end - start).coerceAtLeast(1L) } }
        } else {
            chartWindowDuration(window)
        },
        endMillis = if (window == ChartRange.CUSTOM) customEnd else windowNow,
        startMillis = if (window == ChartRange.CUSTOM) customStart else null,
        key = "$window:$customStart:$customEnd",
    )

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(bottom = 64.dp),
            contentPadding = PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                ChartRangeControls(
                    selectedWindow = window,
                    showTrend = showTrend,
                    showTrendControl = false, rangeLabel = ::bodyPresetLabel, showExtendedYearRanges = false,
                    onWindowSelected = { preset ->
                        window = preset
                        preferences.edit().putString("window", preset.storageValue).apply()
                    },
                    onCustomSelected = { showCustomRange = true },
                    onTrendSelected = {},
                )
            }
            if (plotLayout.visibleOrder.isEmpty()) {
                item { Text("All body plots are hidden. Open Settings, then Order and hide plots to show them.",
                    Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            plotLayout.visibleOrder.forEach { metric ->
                item(metric.name) {
                    BodyMetricCard(
                        metric = metric,
                        values = measurementsByMetric[metric].orEmpty(),
                        settings = settings.getValue(metric),
                        globalSettings = globalSettings,
                        onSettings = {
                            settings[metric] = it
                            saveBodySettings(preferences, "${metric.name}_", it)
                        },
                        window = bodyChartWindow,
                        globalRange = window,
                    )
                }
            }
        }
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalButton(onClick = onGym, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Gym", maxLines = 1, softWrap = false) }
            FilledTonalButton(onClick = onAddWeight, modifier = Modifier.weight(1.4f), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Add weight", maxLines = 1, softWrap = false) }
            FilledTonalButton(onClick = { showGlobalSettings = true }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Settings", maxLines = 1, softWrap = false) }
        }
    }
    if (showGlobalSettings) BodyChartSettingsDialog(
        metric = null, current = globalSettings.copy(interval = window, customStart = customStart, customEnd = customEnd), onDismiss = { showGlobalSettings = false },
        plotControls = {
            FilledTonalButton(onClick = { showPlotLayout = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Order and hide plots")
            }
        },
        header = {
            Button(onClick = onSync, enabled = !isSyncing, modifier = Modifier.fillMaxWidth()) {
                if (isSyncing) CircularProgressIndicator(Modifier.size(20.dp).padding(end = 4.dp), strokeWidth = 2.dp)
                Text("Sync Health Connect")
            }
            Text(syncStatus, style = MaterialTheme.typography.bodySmall)
            Text(snapshot.syncedAt?.let { "Last sync ${formatBodySyncTime(it)}" } ?: "Not synced yet",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            withings?.let { WithingsSection(it) }
        },
        onSave = {
            globalSettings = it
            window = it.interval
            customStart = it.customStart
            customEnd = it.customEnd
            preferences.edit().putString("window", window.storageValue)
                .putLong("custom_start", customStart ?: 0).putLong("custom_end", customEnd ?: 0).apply()
            showTrend = it.showFit
            saveBodySettings(preferences, "global_", it)
            preferences.edit().putBoolean("show_trend", showTrend).apply()
            showGlobalSettings = false
        },
    )
    if (showPlotLayout) BodyPlotLayoutDialog(plotLayout, onDismiss = { showPlotLayout = false }) { layout ->
        plotLayout = layout
        preferences.edit().putString("plot_order", layout.order.joinToString(",") { it.name })
            .putStringSet("hidden_plots", layout.hidden.map { it.name }.toSet()).apply()
        showPlotLayout = false
    }
    if (showCustomRange) {
        val now = System.currentTimeMillis()
        CustomBodyRangeDialog(
            maxTimestamp = now,
            initialStart = customStart ?: bodyWindowStart(ChartRange.ONE_MONTH, now, oldestMeasurement),
            initialEnd = customEnd ?: now,
            onDismiss = { showCustomRange = false },
            onSave = { start, end ->
                customStart = start
                customEnd = end
                window = ChartRange.CUSTOM
                preferences.edit().putLong("custom_start", start).putLong("custom_end", end).putString("window", ChartRange.CUSTOM.storageValue).apply()
                showCustomRange = false
            },
        )
    }
}

@Composable
private fun BodyMetricCard(
    metric: BodyMetric,
    values: List<BodyMeasurement>,
    settings: BodyChartSettings,
    onSettings: (BodyChartSettings) -> Unit,
    window: ChartWindow,
    globalSettings: BodyChartSettings,
    globalRange: ChartRange,
) {
    var editing by remember { mutableStateOf(false) }
    val effective = resolveBodySettings(settings, globalSettings)
    val plotWindow = remember(settings.globalInterval, settings.interval, settings.customStart, settings.customEnd, window) {
        if (settings.globalInterval) window else ChartWindow(
            durationMillis = chartWindowDuration(settings.interval),
            startMillis = if (settings.interval == ChartRange.CUSTOM) settings.customStart else null,
            endMillis = if (settings.interval == ChartRange.CUSTOM) settings.customEnd else System.currentTimeMillis(),
            key = "${settings.interval}:${settings.customStart}:${settings.customEnd}",
        )
    }
    val sorted = remember(values) { values.sortedBy { it.measuredAt } }
    val intervalValues = remember(sorted, plotWindow) {
        if (sorted.isEmpty()) emptyList() else {
            val range = calculateVisibleTimeRange(sorted.first().measuredAt, sorted.last().measuredAt, plotWindow)
            sorted.filter { it.measuredAt in range.start..range.end }
        }
    }
    val fit = remember(intervalValues, effective.showFit, effective.targetEnabled, effective.target) {
        if (effective.showFit || effective.targetEnabled && effective.target != null) bodyLinearFit(intervalValues)
        else BodyFit(0.0, intervalValues.lastOrNull()?.value ?: 0.0)
    }
    val latest = sorted.lastOrNull()
    val extreme = remember(sorted, intervalValues) { latestBodyExtreme(sorted, intervalValues) }
    val targetEta = effective.target?.takeIf { effective.targetEnabled }?.let { target ->
        ((target - fit.fittedLast) / fit.slopePerDay).takeIf {
            intervalValues.size >= 2 && fit.slopePerDay != 0.0 && it >= 0.0
        }
    }
    // Fixed chart roles stay distinct even when the app accent color changes.
    val primary = Color(0xFF64B5F6)
    val fitColor = Color(0xFFFFD54F)
    val targetColor = Color(0xFF66BB6A)
    val raw = remember(sorted) { sorted.map { TimeValue(it.measuredAt, it.value) } }
    val visiblePlotRange = remember(raw, plotWindow) {
        if (raw.isEmpty()) null else calculateVisibleTimeRange(raw.first().timestamp, raw.last().timestamp, plotWindow)
    }
    val referenceRange = if (settings.globalInterval) globalRange else settings.interval
    val referenceLabel = bodyHistoryLabel(referenceRange)
    val highLow = remember(raw, effective, plotWindow, visiblePlotRange, referenceLabel) {
        bodyHighLowReferences(raw, effective,
            plotWindow.endMillis ?: sorted.lastOrNull()?.measuredAt ?: System.currentTimeMillis(),
            visiblePlotRange, referenceLabel)
    }
    val allTimeColor = Color(0xFFCE93D8)
    val historyColor = Color(0xFFFF8A65)
    val fitPoints = remember(intervalValues, fit, plotWindow, effective.showFit) {
        if (!effective.showFit || intervalValues.size < 2) emptyList() else {
            val range = calculateVisibleTimeRange(sorted.first().measuredAt, sorted.last().measuredAt, plotWindow)
            val lastTime = intervalValues.last().measuredAt
            listOf(range.start, range.end).map { time -> TimeValue(time, fit.fittedLast + fit.slopePerDay * (time - lastTime) / DAY_MILLIS.toDouble()) }
        }
    }
    Card(Modifier.fillMaxWidth().clickable { editing = true }) {
        Column(Modifier.padding(horizontal = 6.dp, vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        latest?.let { "${metric.label} (${formatBodyValue(it.value)} ${metric.unit})" } ?: "${metric.label} (${metric.unit})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    extreme?.let {
                        Text(it.label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                            color = if (it.allTime) Color(0xFFCE93D8) else Color(0xFFFF8A65))
                    }
                }
                if (effective.showFit && intervalValues.size >= 2) {
                    Text(
                        "Fit: ${String.format(Locale.US, "%+.2f", fit.slopePerDay * 30.44)} ${metric.unit}/mon.",
                        color = fitColor, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.End,
                        modifier = Modifier.width(132.dp),
                    )
                }
            }
            val summary = remember(intervalValues, sorted.size, effective, metric.unit) {
                bodyPlotSummary(intervalValues, sorted.size, effective, metric.unit)
            }
            if (summary.isNotEmpty()) Text(summary,
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (effective.targetEnabled && effective.target != null) {
                Text(
                    "Target: ${formatBodyValue(effective.target)}" +
                        (effective.acceptance?.let { "±${formatBodyValue(it)}" } ?: "") + " ${metric.unit}" +
                        (targetEta?.let { " · Est. ${formatBodyEta(it)}" } ?: ""),
                    color = targetColor,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            highLow.forEach { reference ->
                AutoFitText(bodyReferenceText(reference, metric.unit),
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (reference.allTime) allTimeColor else historyColor)
            }
            BodyGraph(
                sorted,
                if (effective.showFit) fitPoints else emptyList(),
                effective,
                primary,
                fitColor,
                targetColor,
                plotWindow,
                highLow.flatMap { reference -> reference.visibleLines.map { line ->
                    TimeBand(line.value, 0.0, if (reference.allTime) allTimeColor else historyColor, dashed = line.dashed)
                } },
            )
        }
    }
    if (editing) BodyChartSettingsDialog(metric, settings, { editing = false }, inherited = globalSettings,
        preview = { draft ->
            val resolved = resolveBodySettings(draft, globalSettings)
            val previewWindow = if (draft.globalInterval) window else ChartWindow(
                chartWindowDuration(draft.interval),
                if (draft.interval == ChartRange.CUSTOM) draft.customEnd else System.currentTimeMillis(),
                if (draft.interval == ChartRange.CUSTOM) draft.customStart else null,
                "preview:${draft.interval}:${draft.customStart}:${draft.customEnd}")
            val previewRange = if (raw.isEmpty()) null else calculateVisibleTimeRange(raw.first().timestamp, raw.last().timestamp, previewWindow)
            val previewValues = sorted.filter { previewRange != null && it.measuredAt in previewRange.start..previewRange.end }
            val previewFit = bodyLinearFit(previewValues)
            val previewFitPoints = if (resolved.showFit && previewValues.size >= 2 && previewRange != null)
                listOf(previewRange.start, previewRange.end).map { time -> TimeValue(time,
                    previewFit.fittedLast + previewFit.slopePerDay * (time - previewValues.last().measuredAt) / DAY_MILLIS.toDouble()) }
                else emptyList()
            val references = bodyHighLowReferences(raw, resolved, previewWindow.endMillis ?: System.currentTimeMillis(), previewRange,
                bodyHistoryLabel(if (draft.globalInterval) globalRange else draft.interval))
            BodyGraph(sorted, previewFitPoints, resolved, primary, fitColor, targetColor, previewWindow,
                references.flatMap { reference -> reference.visibleLines.map { line -> TimeBand(line.value, 0.0,
                    if (reference.allTime) allTimeColor else historyColor, dashed = line.dashed) } }, height = 220.dp)
        }) {
        onSettings(it)
        editing = false
    }
}

@Composable
private fun BodyGraph(
    values: List<BodyMeasurement>,
    fit: List<TimeValue>,
    settings: BodyChartSettings,
    dataColor: Color,
    fitColor: Color,
    targetColor: Color,
    window: ChartWindow,
    highLowBands: List<TimeBand>,
    height: Dp = 145.dp,
) {
    if (values.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
            Text("No measurements yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val raw = remember(values) { values.map { TimeValue(it.measuredAt, it.value) } }
    val range = calculateVisibleTimeRange(raw.first().timestamp, raw.last().timestamp, window)
    if (pointsInWindow(raw, range).isEmpty()) {
        Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
            Text("No measurements in this interval.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val periodAverage = remember(raw, range, settings.periodAveraging, settings.averagePeriodDays) {
        if (settings.periodAveraging) bodyMovingAverage(raw, range, (settings.averagePeriodDays * DAY_MILLIS).toLong(), includeBoundaryNeighbors = true) else emptyList()
    }
    val fractionAverage = remember(raw, range, settings.averaging, settings.averageFractionPercent) {
        if (settings.averaging) bodyMovingAverage(raw, range, (range.duration * settings.averageFractionPercent / 100).toLong(), includeBoundaryNeighbors = true) else emptyList()
    }
    val periodColor = Color(0xFFF5F5F5)
    val fractionColor = Color(0xFFF48FB1)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (settings.showRawData) Text("Raw data", Modifier.weight(1f), color = dataColor, style = MaterialTheme.typography.labelSmall)
        if (settings.periodAveraging) Text("Avg ${formatChartAxisValue(settings.averagePeriodDays)}d", Modifier.weight(1f), color = periodColor, style = MaterialTheme.typography.labelSmall)
        if (settings.averaging) Text("Avg ${formatChartAxisValue(settings.averageFractionPercent)}% of interval", Modifier.weight(1f), color = fractionColor, style = MaterialTheme.typography.labelSmall)
    }
    val series = remember(raw, settings.showRawData, periodAverage, fractionAverage, dataColor, fit, fitColor) {
        buildList {
            if (settings.showRawData) add(TimeSeries(raw, dataColor))
            if (periodAverage.isNotEmpty()) add(TimeSeries(periodAverage, periodColor, strokeWidth = 3f, showPoints = periodAverage.size == 1))
            if (fractionAverage.isNotEmpty()) add(TimeSeries(fractionAverage, fractionColor, strokeWidth = 3f, showPoints = fractionAverage.size == 1))
            if (fit.isNotEmpty()) {
                add(
                    TimeSeries(fit, fitColor, strokeWidth = 2.5f, dashed = true, showPoints = false),
                )
            }
        }
    }
    if (series.isEmpty() && highLowBands.isEmpty() && bodyTargetBand(settings, targetColor) == null) {
        Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
            Text("Data series are hidden. Tap the plot to show raw data or a moving average.", style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    TimeWindowChart(
        series = series,
        height = height,
        window = window.copy(startMillis = range.start, endMillis = range.end),
        bands = listOfNotNull(bodyTargetBand(settings, targetColor)) + highLowBands,
        compactYAxis = true,
        yMin = settings.yMin,
        yMax = settings.yMax,
        bodyCalendarLabels = true,
        mirrorLeftTicksOnRight = true,
    )
}

internal fun bodyPlotSummary(values: List<BodyMeasurement>, total: Int, settings: BodyChartSettings, unit: String): String =
    buildList {
        if (settings.showIntervalCount) add("${values.size} in interval")
        if (settings.showTotalCount) add("$total total")
        if (values.isNotEmpty()) {
            if (settings.showMean) add("Mean ${formatBodyValue(values.map { it.value }.average())} $unit")
            if (settings.showRange) add("${formatBodyValue(values.minOf { it.value })}\u2013${formatBodyValue(values.maxOf { it.value })} $unit")
        }
    }.joinToString(" \u00b7 ")

private fun bodyLinearFit(values: List<BodyMeasurement>): BodyFit {
    if (values.size < 2) return BodyFit(0.0, values.lastOrNull()?.value ?: 0.0)
    val origin = values.first().measuredAt
    val x = values.map { (it.measuredAt - origin) / DAY_MILLIS.toDouble() }
    val meanX = x.average()
    val meanY = values.map { it.value }.average()
    val denominator = x.sumOf { (it - meanX) * (it - meanX) }
    if (denominator == 0.0) return BodyFit(0.0, values.last().value)
    val slope = values.indices.sumOf { (x[it] - meanX) * (values[it].value - meanY) } / denominator
    val intercept = meanY - slope * meanX
    val fitted = x.map { intercept + slope * it }
    return BodyFit(slope, fitted.last())
}

internal fun formatBodyEta(days: Double): String {
    if (!days.isFinite()) return "\u2014"
    val totalDays = kotlin.math.ceil(days).toLong().coerceAtLeast(1)
    val months = ((totalDays + 0.5) / (365.25 / 12)).toLong()
    fun quantity(value: Long, unit: String) = "$value $unit${if (value == 1L) "" else "s"}"
    if (totalDays in 7L..70L) return quantity(totalDays / 7, "week")
    if (months >= 120) return quantity(months / 12, "year")
    if (totalDays > 365 && months >= 12) return listOf(quantity(months / 12, "year"),
        (months % 12).takeIf { it > 0 }?.let { quantity(it, "month") }).filterNotNull().joinToString(" ")
    if (months >= 1) {
        val weeks = ((totalDays - months * (365.25 / 12)) / 7).toLong().coerceAtLeast(0)
        return listOf("$months mon.", weeks.takeIf { it > 0 }?.let { quantity(it, "week") }).filterNotNull().joinToString(" ")
    }
    if (totalDays >= 7) return quantity(totalDays / 7, "week")
    return quantity(totalDays, "day")
}
private fun bodyWindowStart(window: ChartRange, newest: Long, oldest: Long?): Long =
    chartWindowDuration(window)?.let { newest - it } ?: (oldest ?: newest - DAY_MILLIS)

private fun formatBodySyncTime(timestamp: Long): String {
    val zone = ZoneId.systemDefault()
    val synced = Instant.ofEpochMilli(timestamp).atZone(zone)
    val today = LocalDate.now(zone)
    val dayLabel = when (synced.toLocalDate()) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> if (synced.toLocalDate().isAfter(today.minusDays(7))) {
            synced.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH))
        } else {
            synced.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
        }
    }
    return "$dayLabel, ${synced.format(DateTimeFormatter.ofPattern("HH:mm"))}"
}
internal fun formatBodyValue(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)

internal const val DAY_MILLIS = 24L * 60L * 60L * 1000L

/** Whether the newest measurement is a record; all-time wins over the shown range. */
internal enum class BodyExtreme(val label: String, val allTime: Boolean) {
    ALL_TIME_HIGH("▲ All-time high", true), ALL_TIME_LOW("▼ All-time low", true),
    WINDOW_HIGH("▲ High in shown range", false), WINDOW_LOW("▼ Low in shown range", false),
}

/** [all] sorted by time; [shown] the measurements inside the visible plot window. Ties count as a record. */
internal fun latestBodyExtreme(all: List<BodyMeasurement>, shown: List<BodyMeasurement>): BodyExtreme? {
    val latest = all.lastOrNull() ?: return null
    fun extreme(values: List<BodyMeasurement>, high: BodyExtreme, low: BodyExtreme): BodyExtreme? {
        val others = values.filter { it !== latest }
        if (others.isEmpty() || latest !in values) return null
        val isHigh = latest.value >= others.maxOf { it.value }
        val isLow = latest.value <= others.minOf { it.value }
        return when {
            isHigh && isLow -> null // all equal: nothing to report
            isHigh -> high
            isLow -> low
            else -> null
        }
    }
    return extreme(all, BodyExtreme.ALL_TIME_HIGH, BodyExtreme.ALL_TIME_LOW)
        ?: extreme(shown, BodyExtreme.WINDOW_HIGH, BodyExtreme.WINDOW_LOW)
}

/** Withings connection in Body settings: credentials (unless built in), connect/disconnect and status. */
@Composable
private fun WithingsSection(withings: WithingsControls) {
    var showLogin by remember { mutableStateOf(false) }
    var loginUrl by remember { mutableStateOf("") }
    var clientId by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    Text("Withings scale (direct, faster than Health Connect)", style = MaterialTheme.typography.titleSmall)
    when {
        !withings.configured -> {
            Text("Create a free app at developer.withings.com with callback URL ${WithingsApi.REDIRECT_URI}, then enter its Client ID and Secret.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(clientId, { clientId = it }, label = { Text("Client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(secret, { secret = it }, label = { Text("Client Secret") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(onClick = { withings.onSaveCredentials(clientId, secret) }, enabled = clientId.isNotBlank() && secret.isNotBlank(),
                modifier = Modifier.fillMaxWidth()) { Text("Save Withings app") }
        }
        withings.connected -> TextButton(onClick = withings.onDisconnect) { Text("Disconnect Withings") }
        else -> Button(onClick = { loginUrl = withings.loginUrl(); showLogin = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Connect Withings")
        }
    }
    if (withings.status.isNotBlank()) Text(withings.status, style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (showLogin) WithingsLoginDialog(loginUrl, onCode = { code, state -> showLogin = false; withings.onCode(code, state) },
        onDismiss = { showLogin = false })
}
