package com.gymlog.app.ui

import com.gymlog.app.data.ChartRange
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.FilterChip
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class CustomRangeMode { INTERVAL, DURATION }

@Composable
internal fun CustomBodyRangeDialog(
    maxTimestamp: Long,
    initialStart: Long,
    initialEnd: Long,
    onDismiss: () -> Unit,
    onSave: (Long, Long) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val dateFormatter = remember { DateTimeFormatter.ofPattern("dd-MM-yyyy") }
    var mode by remember { mutableStateOf(CustomRangeMode.INTERVAL) }
    var dateText by remember {
        mutableStateOf(Instant.ofEpochMilli(initialStart).atZone(zone).toLocalDate().format(dateFormatter))
    }
    var endDateText by remember {
        mutableStateOf(Instant.ofEpochMilli(initialEnd).atZone(zone).toLocalDate().format(dateFormatter))
    }
    var amountText by remember { mutableStateOf("2.5") }
    var durationUnit by remember { mutableStateOf("Weeks") }
    val intervalEnd = runCatching {
        LocalDate.parse(endDateText, dateFormatter).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
    }.getOrNull()?.coerceAtMost(maxTimestamp)
    val end = if (mode == CustomRangeMode.INTERVAL) intervalEnd else maxTimestamp
    val startFromDate = runCatching {
        LocalDate.parse(dateText, dateFormatter).atStartOfDay(zone).toInstant().toEpochMilli()
    }.getOrNull()
    val unitMillis = when (durationUnit) {
        "Days" -> DAY_MILLIS
        "Months" -> (30.44 * DAY_MILLIS).toLong()
        "Years" -> 365L * DAY_MILLIS
        else -> 7L * DAY_MILLIS
    }
    val startFromDuration = end?.let { endValue ->
        amountText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }?.let { endValue - (it * unitMillis).toLong() }
    }
    val start = if (mode == CustomRangeMode.INTERVAL) startFromDate else startFromDuration
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom graph range") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(CustomRangeMode.INTERVAL to "Interval", CustomRangeMode.DURATION to "Duration").forEach { (choice, label) ->
                        Text(label, Modifier.weight(1f).background(if (mode == choice) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(7.dp)).clickable { mode = choice }.padding(vertical = 7.dp), color = if (mode == choice) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (mode == CustomRangeMode.INTERVAL) {
                    OutlinedTextField(dateText, { dateText = it }, label = { Text("Start (DD-MM-YYYY)") }, singleLine = true)
                    OutlinedTextField(endDateText, { endDateText = it }, label = { Text("End (DD-MM-YYYY)") }, singleLine = true)
                } else {
                    OutlinedTextField(amountText, { amountText = it.filter { char -> char.isDigit() || char == '.' || char == ',' } }, label = { Text("Duration") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("Days", "Weeks", "Months", "Years").forEach { unit ->
                            Text(unit, Modifier.weight(1f).background(if (durationUnit == unit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(7.dp)).clickable { durationUnit = unit }.padding(vertical = 6.dp), color = if (durationUnit == unit) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { if (start != null && end != null) onSave(start, end) }, enabled = start != null && end != null && start < end) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SettingCheck(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun BodySettingsSection(
    title: String,
    description: String? = null,
    badge: String? = null,
    // With onToggle the section collapses to its header plus a one-line summary of the current choice,
    // so the long settings list can be scanned without scrolling through every control.
    summary: String? = null,
    expanded: Boolean = true,
    onToggle: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .45f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = .18f)),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                (if (onToggle != null) Modifier.fillMaxWidth().defaultMinSize(minHeight = 40.dp).clickable(onClick = onToggle) else Modifier.fillMaxWidth()),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    if (!expanded && summary != null) Text(summary, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                if (badge != null) Text(badge,
                    Modifier.background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                if (onToggle != null) Text(if (expanded) "\u25B4" else "\u25BE", style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (expanded) {
                description?.let { BodySettingsHint(it) }
                content()
            }
        }
    }
}

@Composable
private fun BodyVisibilityControl(label: String, key: String, value: Boolean, follows: Boolean,
    global: Boolean, settings: BodyChartSettings, onChange: (BodyChartSettings) -> Unit, onBoolean: (Boolean) -> Unit) {
    if (global) SettingCheck(label, value, onBoolean) else {
        Row(Modifier.fillMaxWidth().testTag("visibility_$key"), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            val selected = bodyVisibilityChoice(settings, key, follows, value)
            // One compact segmented control per line instead of three wide stacked buttons.
            Row(Modifier.width(168.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)).padding(2.dp)) {
                BodyVisibility.entries.forEach { choice ->
                    val title = when (choice) { BodyVisibility.FOLLOW_GLOBAL -> "Global"; BodyVisibility.SHOW -> "Show"; BodyVisibility.HIDE -> "Hide" }
                    Text(title, Modifier.weight(1f).background(if (selected == choice) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(6.dp))
                        .selectable(selected = selected == choice, role = Role.RadioButton, onClick = { onChange(settings.copy(visibility = settings.visibility + (key to choice))) }).padding(vertical = 7.dp),
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall,
                        color = if (selected == choice) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun BodySettingsHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun BodySettingsInheritance(checked: Boolean, onChange: (Boolean) -> Unit, label: String = "Use global settings") {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = .35f), RoundedCornerShape(10.dp))
        .padding(horizontal = 10.dp, vertical = 4.dp)) {
        SettingCheck(label, checked, onChange)
        BodySettingsHint(if (checked) "Follows future global changes" else "Custom for this plot")
    }
}

@Composable
private fun BodyReferenceGroup(title: String, color: Color, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(color.copy(alpha = .08f), RoundedCornerShape(12.dp)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(Modifier.size(8.dp).background(color, RoundedCornerShape(4.dp)))
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
        content()
    }
}

@Composable
private fun BodyReferenceToggles(
    low: Boolean, mean: Boolean, high: Boolean,
    onLow: (Boolean) -> Unit, onMean: (Boolean) -> Unit, onHigh: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(low, { onLow(!low) }, label = { Text("Low") }, modifier = Modifier.weight(1f))
        FilterChip(mean, { onMean(!mean) }, label = { Text("Mean") }, modifier = Modifier.weight(1f))
        FilterChip(high, { onHigh(!high) }, label = { Text("High") }, modifier = Modifier.weight(1f))
    }
}

@Composable
internal fun BodyChartSettingsDialog(
    metric: BodyMetric?,
    current: BodyChartSettings,
    onDismiss: () -> Unit,
    header: (@Composable () -> Unit)? = null,
    plotControls: (@Composable () -> Unit)? = null,
    inherited: BodyChartSettings = BodyChartSettings(),
    preview: (@Composable (BodyChartSettings) -> Unit)? = null,
    onSave: (BodyChartSettings) -> Unit,
) {
    var draft by remember { mutableStateOf(current) }
    var periodDays by remember { mutableStateOf(formatChartAxisValue(current.averagePeriodDays)) }
    var fractionPercent by remember { mutableStateOf(formatChartAxisValue(current.averageFractionPercent)) }
    var historyPercent by remember { mutableStateOf(formatChartAxisValue(current.historyPercentile)) }
    var custom by remember { mutableStateOf(false) }
    var customHighLow by remember { mutableStateOf(false) }
    var yMin by remember { mutableStateOf(current.yMin?.let(::formatChartAxisValue).orEmpty()) }
    var yMax by remember { mutableStateOf(current.yMax?.let(::formatChartAxisValue).orEmpty()) }
    val global = metric == null
    val effectiveDraft = if (global) draft else resolveBodySettings(draft, inherited)
    fun number(text: String) = text.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
    val validPeriod = number(periodDays)?.takeIf { it > 0 && it <= 36500 }
    val validFraction = number(fractionPercent)?.takeIf { it > 0 && it <= 100 }
    val validHistoryPercent = number(historyPercent)?.takeIf { it in 0.0..50.0 }
    val averagesValid = (!effectiveDraft.periodAveraging || validPeriod != null) && (!effectiveDraft.averaging || validFraction != null)
    val historyPercentValid = !(effectiveDraft.showHistoryHigh || effectiveDraft.showHistoryLow) || validHistoryPercent != null
    val targetsValid = global || draft.globalTarget || !draft.targetEnabled || draft.target != null
    fun axisValue(text: String) = text.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
    val minimum = axisValue(yMin)
    val maximum = axisValue(yMax)
    val boundsValid = (yMin.isBlank() || minimum != null) && (yMax.isBlank() || maximum != null && maximum > 0) &&
        (minimum == null || maximum == null || minimum < maximum)
    @Composable fun visibility(label: String, key: String, value: Boolean, follows: Boolean, change: (Boolean) -> Unit) {
        BodyVisibilityControl(label, key, value, follows, global, draft, { draft = it }, change)
    }
    fun source(followsGlobal: Boolean) = if (global) "Default" else if (followsGlobal) "Global" else "Custom"
    // Only the most-used section starts open; the others show a summary line until tapped.
    var expanded by remember { mutableStateOf(setOf("Time range")) }
    fun toggle(section: String): () -> Unit = { expanded = if (section in expanded) expanded - section else expanded + section }
    fun onOff(value: Boolean) = if (value) "on" else "off"
    val e = effectiveDraft
    val rangeSummary = if (e.interval == ChartRange.CUSTOM && e.customStart != null && e.customEnd != null)
        "${formatChartDate(e.customStart)} - ${formatChartDate(e.customEnd)}" else bodyPresetLabel(e.interval)
    val dataSummary = listOfNotNull("raw".takeIf { e.showRawData },
        "${formatChartAxisValue(validPeriod ?: e.averagePeriodDays)}-day avg".takeIf { e.periodAveraging },
        "${formatChartAxisValue(validFraction ?: e.averageFractionPercent)} % avg".takeIf { e.averaging }).joinToString(" · ").ifEmpty { "nothing shown" }
    val summaryCount = listOf(e.showIntervalCount, e.showTotalCount, e.showMean, e.showRange).count { it }
    val referenceCount = listOf(e.showAllTimeLow, e.showAllTimeMean, e.showAllTimeHigh, e.showHistoryLow, e.showHistoryMean, e.showHistoryHigh).count { it }
    val targetSummary = if (global) "Targets ${onOff(e.targetEnabled)}" else
        e.target?.takeIf { e.targetEnabled }?.let { "${formatBodyValue(it)}${e.acceptance?.let { a -> " ±${formatBodyValue(a)}" } ?: ""} ${metric!!.unit}" } ?: "No target"
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 12.dp).widthIn(max = 640.dp).fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(metric?.let { "${it.label} plot" } ?: "Global plot settings")
                BodySettingsHint(if (global) "Defaults for every plot that follows global settings" else "Each item can follow the global setting, or be shown or hidden for this plot only")
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Collapsed sections keep the list short enough that the preview stays in view while editing.
                if (preview != null) {
                    preview(draft.copy(averagePeriodDays = validPeriod ?: current.averagePeriodDays, averageFractionPercent = validFraction ?: current.averageFractionPercent, yMin = minimum, yMax = maximum))
                    BodySettingsHint("Tap a section to change it. The preview updates live; Save applies.")
                }
                if (header != null) BodySettingsSection("Health Connect") { header() }
                if (plotControls != null) BodySettingsSection("Plots") { plotControls() }
                BodySettingsSection("Time range", "Which measurements appear in the plot", source(draft.globalInterval),
                    rangeSummary, "Time range" in expanded, toggle("Time range")) {
                    if (!global) BodySettingsInheritance(draft.globalInterval, { draft = draft.copy(globalInterval = it) })
                    if (global || !draft.globalInterval) {
                        ChartRangeControls(draft.interval, draft.showFit,
                            { draft = draft.copy(interval = it) }, { custom = true }, {}, showTrendControl = false,
                            rangeLabel = ::bodyPresetLabel, showExtendedYearRanges = false)
                        if (draft.interval == ChartRange.CUSTOM && draft.customStart != null && draft.customEnd != null) {
                            BodySettingsHint("${formatChartDate(draft.customStart!!)} - ${formatChartDate(draft.customEnd!!)}")
                        }
                    }
                }
                BodySettingsSection("Data and moving averages", "Show raw data, either average, or overlay all three", source(draft.globalAveraging),
                    dataSummary, "Data" in expanded, toggle("Data")) {
                    if (!global) BodySettingsInheritance(draft.globalAveraging, { draft = draft.copy(globalAveraging = it) })
                    run {
                        visibility("Show full raw data", "showRawData", draft.showRawData, draft.globalAveraging) { draft = draft.copy(showRawData = it) }
                        visibility("Moving average: fixed period", "periodAveraging", draft.periodAveraging, draft.globalAveraging) { draft = draft.copy(periodAveraging = it) }
                        if ((global || !draft.globalAveraging) && effectiveDraft.periodAveraging) OutlinedTextField(periodDays, { periodDays = it }, modifier = Modifier.fillMaxWidth(),
                            label = { Text("Period in days (e.g. 7)") }, isError = validPeriod == null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                        visibility("Moving average: fraction of interval", "averaging", draft.averaging, draft.globalAveraging) { draft = draft.copy(averaging = it) }
                        if ((global || !draft.globalAveraging) && effectiveDraft.averaging) OutlinedTextField(fractionPercent, { fractionPercent = it }, modifier = Modifier.fillMaxWidth(),
                            label = { Text("Window as % of displayed interval (0-100)") }, isError = validFraction == null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                        BodySettingsHint("Each point averages measurements from the preceding window, including earlier data just outside the plot. Fits and reference lines always use raw measurements.")
                    }
                }
                BodySettingsSection("Trend fit", "Show the direction of change", source(draft.globalFit),
                    "Fit line ${onOff(e.showFit)}", "Fit" in expanded, toggle("Fit")) {
                    if (!global) BodySettingsInheritance(draft.globalFit, { draft = draft.copy(globalFit = it) })
                    visibility("Show fit", "showFit", draft.showFit, draft.globalFit) { draft = draft.copy(showFit = it) }
                }
                BodySettingsSection("Plot summary", "Values shown above the chart", source(draft.globalSummary),
                    "$summaryCount of 4 values shown", "Summary" in expanded, toggle("Summary")) {
                    if (!global) BodySettingsInheritance(draft.globalSummary, { draft = draft.copy(globalSummary = it) })
                    run {
                        visibility("Count in interval", "showIntervalCount", draft.showIntervalCount, draft.globalSummary) { draft = draft.copy(showIntervalCount = it) }
                        visibility("Total count", "showTotalCount", draft.showTotalCount, draft.globalSummary) { draft = draft.copy(showTotalCount = it) }
                        visibility("Interval mean", "showMean", draft.showMean, draft.globalSummary) { draft = draft.copy(showMean = it) }
                        visibility("Interval range", "showRange", draft.showRange, draft.globalSummary) { draft = draft.copy(showRange = it) }
                    }
                }
                if (!global) BodySettingsSection("Y axis (${metric!!.unit})", "Leave either limit blank for automatic scaling",
                    if (minimum != null || maximum != null) "Custom" else "Auto",
                    "${minimum?.let(::formatChartAxisValue) ?: "auto"} – ${maximum?.let(::formatChartAxisValue) ?: "auto"}", "Axis" in expanded, toggle("Axis")) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(yMin, { yMin = it }, modifier = Modifier.weight(1f), label = { Text("Minimum") },
                            isError = !boundsValid && yMin.isNotBlank(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                        OutlinedTextField(yMax, { yMax = it }, modifier = Modifier.weight(1f), label = { Text("Maximum") },
                            isError = !boundsValid && yMax.isNotBlank(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    }
                    if (!boundsValid) Text("Use nonnegative values; maximum must exceed minimum.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                BodySettingsSection("Reference lines", "Solid low/high lines and dashed means", source(draft.globalHighLow),
                    if (referenceCount == 0) "None shown" else "$referenceCount line${if (referenceCount == 1) "" else "s"} shown", "References" in expanded, toggle("References")) {
                    if (!global) BodySettingsInheritance(draft.globalHighLow, { draft = draft.copy(globalHighLow = it) })
                    run {
                        BodyReferenceGroup("All-time", Color(0xFFCE93D8)) {
                            BodySettingsHint("Every recorded measurement")
                            visibility("Low", "showAllTimeLow", draft.showAllTimeLow, draft.globalHighLow) { draft = draft.copy(showAllTimeLow = it) }
                            visibility("Mean", "showAllTimeMean", draft.showAllTimeMean, draft.globalHighLow) { draft = draft.copy(showAllTimeMean = it) }
                            visibility("High", "showAllTimeHigh", draft.showAllTimeHigh, draft.globalHighLow) { draft = draft.copy(showAllTimeHigh = it) }
                        }
                        BodyReferenceGroup("History window", Color(0xFFFF8A65)) {
                            visibility("Low", "showHistoryLow", draft.showHistoryLow, draft.globalHighLow) { draft = draft.copy(showHistoryLow = it) }
                            visibility("Mean", "showHistoryMean", draft.showHistoryMean, draft.globalHighLow) { draft = draft.copy(showHistoryMean = it) }
                            visibility("High", "showHistoryHigh", draft.showHistoryHigh, draft.globalHighLow) { draft = draft.copy(showHistoryHigh = it) }
                            if ((global || !draft.globalHighLow) && (effectiveDraft.showHistoryHigh || effectiveDraft.showHistoryLow)) {
                                OutlinedTextField(historyPercent, { historyPercent = it }, modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Low/high percentile cutoff % (0-50)") }, isError = validHistoryPercent == null,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                                BodySettingsHint("5 uses the 5th and 95th percentiles. 0 uses exact low/high values. All-time references always use exact records.")
                            }
                            if ((global || !draft.globalHighLow) && (effectiveDraft.showHistoryHigh || effectiveDraft.showHistoryLow || effectiveDraft.showHistoryMean)) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .2f))
                                SettingCheck("Follow plot interval", draft.highLowFollowPlot) { draft = draft.copy(highLowFollowPlot = it) }
                                if (!draft.highLowFollowPlot) {
                                    ChartRangeControls(draft.highLowRange, false,
                                        { draft = draft.copy(highLowRange = it) }, { customHighLow = true }, {}, showTrendControl = false,
                                        rangeLabel = ::bodyPresetLabel, showExtendedYearRanges = false)
                                    if (draft.highLowRange == ChartRange.CUSTOM && draft.highLowStart != null && draft.highLowEnd != null) {
                                        BodySettingsHint("${formatChartDate(draft.highLowStart!!)} - ${formatChartDate(draft.highLowEnd!!)}")
                                    }
                                }
                                BodySettingsHint(if (draft.highLowFollowPlot) "Uses the plot's exact interval, including Custom and All." else "Ends at the plot's end date. Custom uses your chosen dates.")
                            }
                        }
                    }
                }
                BodySettingsSection("Target", "Green target and acceptance band", source(draft.globalTarget),
                    targetSummary, "Target" in expanded, toggle("Target")) {
                    if (!global) BodySettingsInheritance(draft.globalTarget, { draft = draft.copy(globalTarget = it) }, "Use global visibility")
                    if (global) {
                        SettingCheck("Show targets", draft.targetEnabled) { draft = draft.copy(targetEnabled = it) }
                        BodySettingsHint("Controls visibility for plots that follow this setting. Target values remain specific to each plot.")
                    } else BodyTargetFields(metric!!, draft) { draft = it }
                    BodySettingsHint("The target band is always drawn where it fits the Y-axis. These switches decide which values the Y-axis stretches to include.")
                    visibility("Fit Y-axis to goal", "showGoal", draft.showGoal, draft.globalTarget) { draft = draft.copy(showGoal = it) }
                    run {
                        visibility("Fit Y-axis to goal - acceptance", "showTargetLower", draft.showTargetLower, draft.globalTarget) { draft = draft.copy(showTargetLower = it) }
                        visibility("Fit Y-axis to goal + acceptance", "showTargetUpper", draft.showTargetUpper, draft.globalTarget) { draft = draft.copy(showTargetUpper = it) }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = {
            onSave(draft.copy(averagePeriodDays = validPeriod ?: current.averagePeriodDays,
                averageFractionPercent = validFraction ?: current.averageFractionPercent,
                historyPercentile = validHistoryPercent ?: current.historyPercentile, yMin = minimum, yMax = maximum))
        }, enabled = boundsValid && targetsValid && averagesValid && historyPercentValid) { Text("Save") } },
        dismissButton = { Row {
            // Per-plot only: drop every override but keep this plot's own target values.
            if (!global) TextButton(onClick = {
                draft = BodyChartSettings(target = draft.target, acceptance = draft.acceptance, targetEnabled = draft.targetEnabled)
                yMin = ""; yMax = ""
            }) { Text("Reset") }
            TextButton(onClick = onDismiss) { Text("Cancel") }
        } },
    )
    if (customHighLow) CustomBodyRangeDialog(
        maxTimestamp = System.currentTimeMillis(),
        initialStart = draft.highLowStart ?: System.currentTimeMillis() - 61L * DAY_MILLIS,
        initialEnd = draft.highLowEnd ?: System.currentTimeMillis(),
        onDismiss = { customHighLow = false },
        onSave = { start, end ->
            draft = draft.copy(highLowRange = ChartRange.CUSTOM, highLowStart = start, highLowEnd = end)
            customHighLow = false
        },
    )
    if (custom) CustomBodyRangeDialog(
        maxTimestamp = System.currentTimeMillis(),
        initialStart = draft.customStart ?: System.currentTimeMillis() - 30L * DAY_MILLIS,
        initialEnd = draft.customEnd ?: System.currentTimeMillis(),
        onDismiss = { custom = false },
        onSave = { start, end -> draft = draft.copy(interval = ChartRange.CUSTOM, customStart = start, customEnd = end); custom = false },
    )
}

@Composable
private fun BodyTargetFields(metric: BodyMetric, current: BodyChartSettings, onChange: (BodyChartSettings) -> Unit) {
    var target by remember { mutableStateOf(current.target?.toString().orEmpty()) }
    var acceptance by remember { mutableStateOf(current.acceptance?.toString().orEmpty()) }

    OutlinedTextField(target, {
        target = it
        onChange(current.copy(targetEnabled = true, target = it.replace(',', '.').toDoubleOrNull()?.takeIf { value -> value.isFinite() && value >= 0 }))
    }, label = { Text("Target (${metric.unit})") },
        isError = !current.globalTarget && current.targetEnabled && current.target == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
    OutlinedTextField(acceptance, {
        acceptance = it
        onChange(current.copy(acceptance = it.replace(',', '.').toDoubleOrNull()?.takeIf { value -> value.isFinite() && value >= 0 }))
    }, label = { Text("Acceptance \u00b1 (${metric.unit})") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
}

