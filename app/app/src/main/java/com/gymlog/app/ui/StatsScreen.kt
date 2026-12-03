package com.gymlog.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gymlog.app.data.ChartRange
import com.gymlog.app.data.CcPeriod
import com.gymlog.app.data.DashboardExercise
import com.gymlog.app.data.DashboardPeriod
import com.gymlog.app.data.DashboardTraining
import com.gymlog.app.data.GymClock
import com.gymlog.app.data.HistorySet
import com.gymlog.app.data.MachineSummary
import com.gymlog.app.data.ProgressionSettings
import com.gymlog.app.data.TrackingMode
import com.gymlog.app.data.buildCcStats
import com.gymlog.app.data.buildStatsDashboard
import com.gymlog.app.data.weightIncreases
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToLong

/** Strength cards reuse the fixed CC periods; pick the one closest to the selected range. */
internal fun ccPeriodFor(days: Long): CcPeriod = when {
    days <= 28 -> CcPeriod.FOUR_WEEKS
    days <= 84 -> CcPeriod.TWELVE_WEEKS
    days <= 182 -> CcPeriod.HALF_YEAR
    else -> CcPeriod.YEAR
}

/** Days between consecutive training dates (rest gaps), oldest first. */
internal fun trainingGaps(dates: List<LocalDate>): List<Long> =
    dates.distinct().sorted().zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b) }

/** Weekly gym hours with a two-week trailing average, one point per Monday. */
internal fun weeklyHoursMovingAverage(trainings: List<DashboardTraining>, zone: ZoneId): List<TimeValue> {
    val byWeek = trainings.groupBy { it.date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
        .mapValues { (_, days) -> days.sumOf { it.recordedMinutes ?: 0.0 } / 60.0 }
    val first = byWeek.keys.minOrNull() ?: return emptyList()
    val last = byWeek.keys.max()
    val weeks = generateSequence(first) { it.plusWeeks(1) }.takeWhile { !it.isAfter(last) }.toList()
    return weeks.mapIndexed { index, week ->
        val window = weeks.subList(maxOf(0, index - 1), index + 1)
        TimeValue(week.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(), window.sumOf { byWeek[it] ?: 0.0 } / window.size)
    }
}

/**
 * All statistics on one page. Every card and number carries a fixed number (#1, #2, ...) so individual
 * items can be named when deciding what to keep or change. Duplicates from the former Stats, WIP stats and
 * CC Stats pages were merged into one version each.
 */
@Composable
internal fun StatsScreen(
    history: List<HistorySet>,
    machines: List<MachineSummary>,
    hiddenIds: Set<Long>,
    progressionSettings: ProgressionSettings,
    bodyData: BodyDataSnapshot,
    onHistory: () -> Unit,
    onMachine: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("stats_dashboard_settings", 0) }
    var range by remember { mutableStateOf(ChartRange.fromStorage(preferences.getString("range", "3M"))) }
    var customStart by remember { mutableStateOf(preferences.getLong("start", 0).takeIf { it > 0 }) }
    var customEnd by remember { mutableStateOf(preferences.getLong("end", 0).takeIf { it > 0 }) }
    var includeHidden by remember { mutableStateOf(preferences.getBoolean("include_hidden", true)) }
    var weeklyGoal by remember { mutableStateOf(preferences.getInt("weekly_goal", 3).coerceIn(1, 7)) }
    var showCustom by remember { mutableStateOf(false) }
    var showGoal by remember { mutableStateOf(false) }
    var showMethods by remember { mutableStateOf(false) }
    var showMetricHelp by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf<Pair<String, String>?>(null) }
    var selectedDay by remember { mutableStateOf<DashboardTraining?>(null) }
    var chart by rememberSaveable { mutableStateOf("Sessions") }
    var ranking by rememberSaveable { mutableStateOf("Progress") }
    var query by rememberSaveable { mutableStateOf("") }
    var expandedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var allRecords by rememberSaveable { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val clock = GymClock(zoneId = zone)
    val today = trainingDate(clock.now(), zone)
    val filteredMachines = remember(machines, includeHidden, hiddenIds) {
        machines.filter { includeHidden || it.machine.id !in hiddenIds }
    }
    val period = remember(range, customStart, customEnd, filteredMachines, today, zone) {
        val first = when (range) {
            ChartRange.ALL -> filteredMachines.flatMap { it.recentSets }.minOfOrNull { trainingDate(it.performedAt, zone) } ?: today
            ChartRange.CUSTOM -> customStart?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: today.minusDays(29)
            else -> today.minusDays(((chartWindowDuration(range) ?: 30L * 86_400_000) / 86_400_000).coerceAtLeast(1) - 1)
        }.coerceAtMost(today)
        val last = if (range == ChartRange.CUSTOM) customEnd?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }?.coerceIn(first, today) ?: today else today
        DashboardPeriod(first, last)
    }
    val snapshot = remember(filteredMachines, period, progressionSettings, today) {
        buildStatsDashboard(filteredMachines, period, progressionSettings, clock)
    }
    val ccPeriod = ccPeriodFor(period.days)
    val bodyWeight = remember(bodyData) {
        bodyData.measurements.filter { it.metric == BodyMetric.WEIGHT }.maxByOrNull { it.measuredAt }?.value
    }
    val cc = remember(filteredMachines, ccPeriod, bodyWeight) { buildCcStats(filteredMachines, ccPeriod, clock, bodyWeight) }
    val window = remember(period, zone) { ChartWindow(null,
        startMillis = dashboardTimestamp(period.first, zone, 6),
        endMillis = dashboardTimestamp(period.last.plusDays(1), zone, 6) - 1,
        key = period,
    ) }
    val periodStart = dashboardTimestamp(period.first, zone, 6)
    val periodEnd = dashboardTimestamp(period.last.plusDays(1), zone, 6) - 1
    val periodWeeks = (period.days / 7.0).coerceAtLeast(1.0)
    val current = snapshot.current
    val previous = snapshot.previous
    val weightMachines = remember(filteredMachines) { filteredMachines.filter { it.machine.trackingMode == TrackingMode.WEIGHT } }
    val allIncreases = remember(weightMachines) { weightMachines.flatMap { it.weightIncreases() } }
    val increases = remember(allIncreases, periodStart, periodEnd) { allIncreases.filter { it.changedAt in periodStart..periodEnd } }
    val ranked = remember(snapshot.exercises, ranking, query) {
        val matches = snapshot.exercises.filter { it.summary.machine.name.contains(query, ignoreCase = true) }
        when (ranking) {
            "Warnings" -> matches.filter { it.warning != null }.sortedBy { it.summary.machine.name }
            "Frequency" -> matches.sortedWith(compareBy<DashboardExercise> { it.days.size }.thenByDescending { it.daysSinceLast ?: Long.MAX_VALUE })
            "Name" -> matches.filter { it.days.isNotEmpty() }.sortedBy { it.summary.machine.name.lowercase(Locale.ROOT) }
            else -> matches.filter { it.days.isNotEmpty() }.sortedByDescending { it.changePercent ?: Double.NEGATIVE_INFINITY }
        }
    }
    val visibleIds = filteredMachines.map { it.machine.id }.toSet()
    val allTrainingDates = remember(history, visibleIds) {
        history.filter { it.machineId in visibleIds }.map { trainingDate(it.performedAt, zone) }.distinct().sorted()
    }
    val periodGaps = remember(current) { trainingGaps(current.trainings.map { it.date }) }
    fun ask(title: String, text: String): () -> Unit = { help = title to text }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChartRangeControls(range, false, {
                        range = it; preferences.edit().putString("range", it.storageValue).apply()
                    }, { showCustom = true }, {}, showTrendControl = false)
                    Text("${dashboardDate(period.first)} - ${dashboardDate(period.last)} · compared with the ${period.days} days before",
                        style = MaterialTheme.typography.labelSmall)
                    if (hiddenIds.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Include hidden exercises", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Switch(includeHidden, { includeHidden = it; preferences.edit().putBoolean("include_hidden", it).apply() })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = onHistory, Modifier.weight(1f)) { Text("Calendar & History") }
                        TextButton(onClick = { showMethods = true }) { Text("How measured") }
                    }
                }
            }
        }
        if (current.sessions == 0) item {
            Text("No training in this range. Choose a longer interval; comparisons and untrained exercises still appear below.",
                style = MaterialTheme.typography.bodySmall)
        }

        statsHeader("Training volume & frequency")
        tileRow(
            Triple(1, current.sessions.toString(), "Trainings") to dashboardComparison(current.sessions.toDouble(), previous.sessions.toDouble()),
            Triple(2, dashboardNumber(current.sessions / periodWeeks), "Trainings / week") to "Goal $weeklyGoal",
        )
        tileRow(
            Triple(3, "${cc.currentStreakWeeks} wk", "Week streak") to "Longest ${cc.longestStreakWeeks} wk",
            Triple(4, current.exercises.toString(), "Exercises trained") to dashboardComparison(current.exercises.toDouble(), previous.exercises.toDouble()),
        )
        tileRow(
            Triple(5, current.weightSets.toString(), "Weight sets") to dashboardComparison(current.weightSets.toDouble(), previous.weightSets.toDouble()),
            Triple(6, current.reps.toString(), "Weight reps") to dashboardComparison(current.reps.toDouble(), previous.reps.toDouble()),
        )
        tileRow(
            Triple(7, "${dashboardNumber(current.volume / 1000)} t", "Weight × reps") to dashboardComparison(current.volume / 1000, previous.volume / 1000, "t"),
            Triple(8, "${dashboardNumber(current.cardioMinutes)}m", "Cardio minutes") to dashboardComparison(current.cardioMinutes, previous.cardioMinutes, "m"),
        )

        statsHeader("Training time")
        tileRow(
            Triple(9, "${dashboardNumber(current.recordedMinutes / 60)}h", "Total training time") to dashboardComparison(current.recordedMinutes / 60, previous.recordedMinutes / 60, "h"),
            Triple(10, current.averageMinutes?.let { "${dashboardNumber(it)}m" } ?: "--", "Average duration") to "${current.knownDurationCount} with known span",
        )
        tileRow(
            Triple(11, current.trainings.mapNotNull { it.recordedMinutes }.maxOrNull()?.let { formatHoursMinutes(it.toLong()) } ?: "--", "Longest training") to "In this range",
            Triple(12, allTrainingDates.lastOrNull()?.let { "${ChronoUnit.DAYS.between(it, today)} d" } ?: "--", "Since last training") to
                (periodGaps.maxOrNull()?.let { "Longest break ${it} d" } ?: "No breaks yet"),
        )
        tileRow(
            Triple(13, periodGaps.takeIf { it.isNotEmpty() }?.let { "${dashboardNumber(it.average())} d" } ?: "--", "Avg. days between trainings") to "In this range",
            Triple(14, cc.averageSets?.let(::dashboardNumber) ?: "--", "Sets / training") to "Exercises / training ${cc.averageExercises?.let(::dashboardNumber) ?: "--"} (last ${ccPeriod.weeks} wk)",
        )
        item {
            StatsSection(15, "Gym hours per week (2-week average)", ask("Gym hours per week",
                "Recorded training time per Monday-Sunday week, averaged with the previous week to smooth out single heavy or light weeks.")) {
                DashboardPlot(remember(current, zone) { weeklyHoursMovingAverage(current.trainings, zone) }, window)
            }
        }
        item {
            StatsSection(16, "Training start time", ask("Training start time",
                "When each training's first entry was logged: morning before 12:00, afternoon 12:00-17:00, evening after 17:00.")) {
                val starts = current.trainings.map { day -> Instant.ofEpochMilli(day.entries.minOf { it.performedAt }).atZone(zone).hour }
                val buckets = listOf("Morning" to starts.count { it < 12 }, "Afternoon" to starts.count { it in 12..16 }, "Evening" to starts.count { it >= 17 })
                val max = (buckets.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
                buckets.forEach { (label, count) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(label, Modifier.weight(.8f), style = MaterialTheme.typography.bodySmall)
                        DashboardBar(count.toFloat() / max, MaterialTheme.colorScheme.primary, Modifier.weight(1.5f))
                        Text(count.toString(), Modifier.weight(.3f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        statsHeader("Consistency")
        item {
            StatsSection(17, "Weekly goal") {
                val fullWeeks = snapshot.weeks.filter { it.complete }
                val met = fullWeeks.count { it.sessions >= weeklyGoal }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Goal: $weeklyGoal trainings / week", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { showGoal = true }) { Text("Change") }
                }
                Text(if (fullWeeks.isEmpty()) "No complete calendar weeks in this range yet." else
                    "Goal met in $met of ${fullWeeks.size} complete weeks (${dashboardNumber(100.0 * met / fullWeeks.size)}%).")
                snapshot.weeks.takeLast(8).forEach { week ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(week.date.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)), Modifier.weight(.8f), style = MaterialTheme.typography.bodySmall)
                        DashboardBar(week.sessions.toFloat() / weeklyGoal, MaterialTheme.colorScheme.primary, Modifier.weight(1.5f))
                        Text("${week.sessions}/$weeklyGoal" + if (!week.complete) " *" else "", Modifier.weight(.6f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text("* Partial or ongoing weeks are shown but excluded from goal success.", style = MaterialTheme.typography.labelSmall)
            }
        }
        item {
            StatsSection(18, "Weekday pattern (last ${ccPeriod.weeks} wk)") { WeekdayBars(cc.weekdayCounts) }
        }
        item {
            StatsSection(19, "Training calendar") { DashboardCalendar(snapshot, onDay = { selectedDay = it }) }
        }
        item {
            StatsSection(20, "Training trends") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Sessions", "Volume", "Time", "Cardio").forEach { choice ->
                        FilterChip(chart == choice, { chart = choice }, label = { Text(choice) })
                    }
                }
                val points = when (chart) {
                    "Volume" -> current.trainings.map { TimeValue(dashboardTimestamp(it.date, zone), it.weightVolume) }
                    "Time" -> current.trainings.mapNotNull { day -> day.recordedMinutes?.let { TimeValue(dashboardTimestamp(day.date, zone), it) } }
                    "Cardio" -> current.trainings.map { TimeValue(dashboardTimestamp(it.date, zone), it.cardioMinutes) }
                    else -> snapshot.weeks.map { TimeValue(dashboardTimestamp(it.date.coerceIn(period.first, period.last), zone), it.sessions.toDouble()) }
                }
                Text(when (chart) {
                    "Volume" -> "Total kg × reps per training day; a workload measure, separate from strength score."
                    "Time" -> "Minutes between first and last recorded entry. Unknown durations are omitted."
                    "Cardio" -> "Recorded minutes in level, watts and duration exercises."
                    else -> "Training days per Monday-Sunday week. Boundary weeks may be partial."
                }, style = MaterialTheme.typography.bodySmall)
                DashboardPlot(points, window)
            }
        }

        statsHeader("Progress")
        tileRow(
            Triple(21, snapshot.medianStrengthChange?.let { "${dashboardSigned(it)}%" } ?: "--", "Median strength change") to
                "${snapshot.exercises.count { it.mode == TrackingMode.WEIGHT && it.changePercent != null }} comparable exercises",
            Triple(22, snapshot.records.size.toString(), "New exercise bests") to "Against earlier history",
        )
        tileRow(
            Triple(23, increases.size.toString(), "Weight increases") to "${increases.map { it.machineId }.distinct().size} exercises progressed",
            Triple(24, String.format(Locale.US, "%.2f", increases.size / periodWeeks), "Increases / week") to
                "${String.format(Locale.US, "%.2f", if (current.sessions == 0) 0.0 else increases.size.toDouble() / current.sessions)} per training",
        )
        item {
            val currentMonth = YearMonth.now(zone)
            val byMonth = allIncreases.groupingBy { YearMonth.from(Instant.ofEpochMilli(it.changedAt).atZone(zone)) }.eachCount()
            val months = byMonth.keys.minOrNull()?.let { oldest ->
                generateSequence(oldest) { it.plusMonths(1) }.takeWhile { !it.isAfter(currentMonth) }.toList()
            } ?: emptyList()
            val points = months.map { month ->
                val date = if (month == currentMonth) LocalDate.now(zone) else month.atEndOfMonth()
                TimeValue(date.atStartOfDay(zone).toInstant().toEpochMilli(), (byMonth[month] ?: 0).toDouble())
            }
            StatsSection(25, "Weight increases by month") { DashboardPlot(points, window) }
        }
        item {
            StatsSection(26, "Weight increase frequency by exercise") {
                if (weightMachines.isEmpty()) Text("No weight-tracked exercises yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                weightMachines.map { it to it.weightIncreases().count { inc -> inc.changedAt in periodStart..periodEnd } }
                    .sortedByDescending { it.second }.forEach { (summary, count) ->
                        Row(Modifier.fillMaxWidth()) {
                            Text(summary.machine.name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Text("$count · ${String.format(Locale.US, "%.2f", count / periodWeeks)}/week",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
            }
        }
        item {
            StatsSection(27, "Personal records") {
                if (snapshot.records.isEmpty()) Text("No new bests against earlier history in this range. First-ever entries establish a baseline.",
                    style = MaterialTheme.typography.bodySmall)
                else {
                    (if (allRecords) snapshot.records else snapshot.records.take(6)).forEach { exercise ->
                        Row(Modifier.fillMaxWidth().clickable { onMachine(exercise.summary.machine.id) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(exercise.summary.machine.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text("${exercise.label} ${dashboardNumber(exercise.best!!)} ${exercise.unit}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (snapshot.records.size > 6) TextButton(onClick = { allRecords = !allRecords }) { Text(if (allRecords) "Show fewer" else "Show all records") }
                }
            }
        }
        item {
            StatsSection(28, "Strength momentum & next PR (last ${ccPeriod.weeks} wk)", ask("Strength momentum",
                "For each weight exercise, a straight line is fitted through its daily strength score (average estimated 1RM) and expressed as change per 30 days. Above +1 %/month counts as rising, below -1 % as falling. Exercises with under two weeks of history are marked new. 'Next PR' is the smallest load on a 2.5 kg step that beats your best estimate at the reps you used last time.")) {
                if (cc.lifts.isEmpty()) Text("No weight exercises in this period.", style = MaterialTheme.typography.bodySmall)
                MomentumSummary(cc.lifts)
                cc.lifts.forEach { LiftRow(it, onMachine) }
            }
        }
        if (cc.bodyWeight != null && cc.lifts.isNotEmpty()) item {
            StatsSection(29, "Relative strength", ask("Relative strength",
                "Your strongest current lifts (latest strength score) divided by your latest body weight. Machine numbers are not comparable across brands.")) {
                Text("Body weight ${dashboardNumber(cc.bodyWeight)} kg", style = MaterialTheme.typography.bodySmall)
                cc.lifts.sortedByDescending { it.latest }.take(5).forEach { lift ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(lift.name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Text("${String.format(Locale.US, "%.2f", lift.latest / cc.bodyWeight)} × BW", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item {
            StatsSection(30, "Neglected exercises", ask("Neglected exercises",
                "Exercises in this plan that have gone longest without a recorded entry, counted to today. Tap one to open it.")) {
                val neglected = snapshot.exercises.filter { it.daysSinceLast != null }.sortedByDescending { it.daysSinceLast }.take(5)
                if (neglected.isEmpty()) Text("No recorded exercises yet.", style = MaterialTheme.typography.bodySmall)
                neglected.forEach { exercise ->
                    Row(Modifier.fillMaxWidth().clickable { onMachine(exercise.summary.machine.id) }.padding(vertical = 2.dp)) {
                        Text(exercise.summary.machine.name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Text("${exercise.daysSinceLast} d ago", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            StatsSection(31, "Exercise explorer") {
                Text("Strength uses all-set strength score, watts and levels use estimated intensity for a 10-minute effort, and duration uses total recorded minutes per day. Tap an exercise to expand its chart.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(query, { query = it }, label = { Text("Find an exercise") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Progress", "Warnings", "Frequency", "Name").forEach { choice ->
                        FilterChip(ranking == choice, { ranking = choice }, label = { Text(choice) })
                    }
                }
                if (ranking == "Warnings") Text("Now: saved warning rules use all available history and today's date, independently of the displayed range.", style = MaterialTheme.typography.labelSmall)
                if (ranking == "Frequency") Text("Least trained in this range first. Last-trained age refers to today.", style = MaterialTheme.typography.labelSmall)
            }
        }
        if (ranked.isEmpty()) item { Text("No matching exercises.", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(ranked, key = { "exercise-${it.summary.machine.id}" }) { exercise ->
            DashboardExerciseCard(exercise, exercise.summary.machine.id == expandedId, window, zone,
                onExpand = { expandedId = if (expandedId == exercise.summary.machine.id) null else exercise.summary.machine.id },
                onOpen = { onMachine(exercise.summary.machine.id) }, onMetricHelp = { showMetricHelp = true })
        }

        statsHeader("Balance & data")
        item {
            StatsSection(32, "Muscle balance (last 4 weeks)", ask("Muscle balance",
                "Weighted sets per week for each body region over the last 28 days: each set counts with the exercise's region intensity (High 1, Medium 0.5, Low 0.25). Around 10 or more weighted sets per region and week is a common hypertrophy guideline. Regions untrained for 10 days or more are highlighted. The bar below splits training into push, pull, legs and core.")) {
                RegionBars(cc)
                SplitBar(cc)
            }
        }
        item {
            StatsSection(33, "Rep ranges (last ${ccPeriod.weeks} wk)", ask("Rep ranges",
                "Weight sets by reps: 1-5 heavy, 6-12 moderate, 13+ light.")) { RepMix(cc) }
        }
        item {
            StatsSection(34, "Data context") {
                Text("${snapshot.missingProfiles} trained exercises have no body-region profile.", style = MaterialTheme.typography.bodySmall)
                Text("${snapshot.higherRepSets} weight sets have more than 10 reps; the strength score is a comparison heuristic, not measured maximum strength.", style = MaterialTheme.typography.bodySmall)
                Text("${current.sessions - current.knownDurationCount} trainings have no measurable span between entries. They count as trainings; duration averages exclude them.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (showCustom) CustomBodyRangeDialog(
        maxTimestamp = clock.now(), initialStart = dashboardTimestamp(period.first, zone, 0), initialEnd = dashboardTimestamp(period.last, zone, 0),
        onDismiss = { showCustom = false }, onSave = { first, last ->
            customStart = first; customEnd = last; range = ChartRange.CUSTOM
            preferences.edit().putString("range", "CUSTOM").putLong("start", first).putLong("end", last).apply()
            showCustom = false
        })
    if (showGoal) DashboardGoalDialog(weeklyGoal, { showGoal = false }) {
        weeklyGoal = it; preferences.edit().putInt("weekly_goal", it).apply(); showGoal = false
    }
    if (showMetricHelp) TrainingMetricExplanationDialog { showMetricHelp = false }
    selectedDay?.let { day -> DashboardDayDialog(day, { selectedDay = null }) { id -> selectedDay = null; onMachine(id) } }
    help?.let { (title, text) ->
        AlertDialog(onDismissRequest = { help = null }, title = { Text(title) }, text = { Text(text) },
            confirmButton = { TextButton(onClick = { help = null }) { Text("Close") } })
    }
    if (showMethods) AlertDialog(
        onDismissRequest = { showMethods = false }, title = { Text("How Stats are measured") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Training days run from 06:00 to 05:59. The comparison period has the same number of days and ends just before the selected range. Future entries are excluded. All data belongs to the active plan; hidden exercises follow the switch above.")
            Text("Trainings count distinct training days. Sets, reps and volume include weight exercises only; cardio minutes are recorded duration in other modes. Training time is first-to-last-entry time, so it omits time before the first entry and is unknown when timestamps do not differ.")
            Text("Strength change uses the all-set strength score per exercise; the summary is the median change of comparable weight exercises. Personal records compare the period's best with all earlier history.")
            Text("Cards marked 'last N wk' (streak, weekday pattern, momentum, rep ranges, sets per training) use the 4, 12, 26 or 52 weeks closest to the selected range. Muscle balance always uses the last 4 weeks.")
            Text("Weekly goals count complete Monday-Sunday weeks only. The calendar shows the last 12 weeks of the selected range.")
        } }, confirmButton = { TextButton(onClick = { showMethods = false }) { Text("Close") } })
}

private fun LazyListScope.statsHeader(title: String) {
    item { Text(title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
}

/** Two numbered tiles side by side: (number, value, label) to comparison text. */
private fun LazyListScope.tileRow(vararg tiles: Pair<Triple<Int, String, String>, String>) {
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tiles.forEach { (tile, comparison) -> StatsTile(tile.first, tile.second, tile.third, comparison, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun StatsNumber(number: Int) {
    Text("#$number", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun StatsTile(number: Int, value: String, label: String, comparison: String, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            StatsNumber(number)
            AutoFitText(value, MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), Modifier.fillMaxWidth(), MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(comparison, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StatsSection(number: Int, title: String, onHelp: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatsNumber(number)
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (onHelp != null) Box(
                    Modifier.size(20.dp).border(1.dp, MaterialTheme.colorScheme.onSurfaceVariant, CircleShape).clickable(onClick = onHelp),
                    contentAlignment = Alignment.Center,
                ) { Text("?", style = MaterialTheme.typography.labelSmall) }
            }
            content()
        }
    }
}

internal fun trainingHoursPerTraining(
    history: List<HistorySet>,
    firstDate: LocalDate,
    lastDate: LocalDate,
    zone: ZoneId = ZoneId.systemDefault(),
): List<TimeValue> = history.groupBy { trainingDate(it.performedAt, zone) }
    .toSortedMap()
    .filterKeys { !it.isBefore(firstDate) && !it.isAfter(lastDate) }
    .map { (_, sets) ->
        val start = sets.minOf { it.performedAt }
        val end = sets.maxOf { it.performedAt }
        TimeValue(end, Duration.ofMillis(end - start).toMinutes() / 60.0)
    }
