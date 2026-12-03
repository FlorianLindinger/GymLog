package com.gymlog.app.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.gymlog.app.data.FatigueBands
import com.gymlog.app.data.parseFatigueBands
import com.gymlog.app.data.PriorDayFatigue
import com.gymlog.app.data.parsePriorDayFatigue
import com.gymlog.app.data.BackupSyncStatus
import com.gymlog.app.data.rankOverviewMachines
import com.gymlog.app.data.recentTrainingExercises
import com.gymlog.app.data.ExerciseOrderGroup
import com.gymlog.app.data.MachineSummary
import com.gymlog.app.data.ProgressionSettings

@Composable
internal fun OrderScreen(
    machines: List<MachineSummary>,
    fatigueExercises: List<MachineSummary>,
    fatigueBands: FatigueBands,
    progressionSettings: ProgressionSettings,
    onFatigueBands: (FatigueBands) -> Unit,
    priorDayFatigue: PriorDayFatigue,
    onPriorDayFatigue: (PriorDayFatigue) -> Unit,
    modifier: Modifier = Modifier,
    onMove: (Long, Int) -> Unit,
    onGroup: (Long, ExerciseOrderGroup) -> Unit,
    onPriority: (Long, Int) -> Unit,
) {
    val now = System.currentTimeMillis()
    val clock = com.gymlog.app.data.GymClock()
    val cutoff = clock.trainingDayStart(now)
    // Ranking walks every exercise's history; recompute it only when its inputs change, not on every redraw.
    val ranked = remember(machines, fatigueExercises, fatigueBands, priorDayFatigue, progressionSettings, cutoff) {
        rankOverviewMachines(machines, cutoff, recentTrainingExercises(fatigueExercises, cutoff),
            zone = clock.zoneId, now = now,
            prior = com.gymlog.app.data.priorExerciseExposures(fatigueExercises, now, clock.zoneId, priorDayFatigue),
            progressionSettings = progressionSettings, fatigueBands = fatigueBands)
    }
    var showSortingHelp by rememberSaveable { mutableStateOf(false) }
    val groups = listOf(
        ExerciseOrderGroup.MANUAL_TOP to "Manual top",
        ExerciseOrderGroup.AUTOMATIC to "Auto sorted",
        ExerciseOrderGroup.MANUAL_BOTTOM to "Manual bottom",
    )
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item { FatigueBandSettings(fatigueBands, onFatigueBands) }
        item { PriorDayFatigueSettings(priorDayFatigue, onPriorDayFatigue) }
        item {
            // The full rules are long; keep them one tap away so the exercise list starts near the top.
            TextButton(onClick = { showSortingHelp = !showSortingHelp }) {
                Text(if (showSortingHelp) "Hide how sorting works ▴" else "How sorting works ▾")
            }
        }
        if (showSortingHelp) item {
            Text(
                "The current exercise stays first, then unfinished Manual top in your arrow order. Auto uses four configurable color bins, green, yellow, orange and red. All distinct exercises in this training contribute with decreasing influence (neutral regions: 100%, 50%, 25%, 12.5%, then a 10% floor). Planning factors keep biceps/triceps overlap slightly longer (1.1), quads/hamstrings slightly shorter (0.9), core/abs 20% slower to recover (factor 1.25), and other regions neutral (1.0). These are heuristics, not measured recovery times. Preset Core/abs percentages are 50% higher; saved profiles keep their editable percentages, without dividing by exercise count. By default yesterday adds 40% per exercise, two days ago 20%, and three days ago 10%; change these in Exercise Order (0 turns a day off). Contributions from exercises across all plans, including hidden exercises, accumulate once per training day without order weighting. The score uses the strongest intensity-weighted region, so adding regions cannot dilute an existing clash. Within each bin, higher Auto priority comes first (+ moves earlier, - moves later), then a small combined boost for one or two active warnings and fewer recent training days. The frequency boost is capped and disappears after three training days in the last two calendar months. Unknown overlap counts as zero. Unfinished Manual bottom keeps your arrow order, followed by completed exercises from first to last done.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        groups.forEach { (group, title) ->
            val entries = if (group == ExerciseOrderGroup.AUTOMATIC) {
                ranked.filter { it.machine.orderGroup == group }
            } else {
                machines.filter { it.machine.orderGroup == group }
                    .sortedWith(compareBy<MachineSummary> { it.machine.sortOrder }.thenBy { it.machine.id })
            }
            item(key = "header-$group") {
                Text("$title (${entries.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp, start = 2.dp))
            }
            itemsIndexed(entries, key = { _, item -> item.machine.id }) { index, item ->
                val machine = item.machine
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 6.dp, vertical = 3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(machine.name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            if (group != ExerciseOrderGroup.AUTOMATIC) {
                                TextButton(onClick = { onMove(machine.id, -1) }, enabled = index > 0, contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp)) { Text("\u25B2") }
                                TextButton(onClick = { onMove(machine.id, 1) }, enabled = index < entries.lastIndex, contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp)) { Text("\u25BC") }
                            } else {
                                Text("Auto priority ${if (machine.rankingPriority < 0) "+" else ""}${-machine.rankingPriority}", style = MaterialTheme.typography.labelSmall)
                                TextButton(onClick = { onPriority(machine.id, 1) }, contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp)) { Text("\u2212") }
                                TextButton(onClick = { onPriority(machine.id, -1) }, contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp)) { Text("+") }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            groups.forEach { (choice, choiceTitle) ->
                                Row(Modifier.weight(1f).clickable { onGroup(machine.id, choice) }, verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = group == choice, onClick = { onGroup(machine.id, choice) }, modifier = Modifier.size(30.dp))
                                    Text(choiceTitle.removePrefix("Manual ").replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BackupScreen(
    modifier: Modifier = Modifier,
    automaticBackupEnabled: Boolean,
    syncStatus: BackupSyncStatus,
    onAutomaticBackupChanged: (Boolean) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Backup & Sync", style = MaterialTheme.typography.headlineSmall)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    when {
                        !syncStatus.automaticBackupEnabled -> "Not synced"
                        syncStatus.lastBackupAt == null -> "Waiting for first Android backup"
                        syncStatus.hasChangesSinceBackup -> "Changes waiting for backup"
                        else -> "Backed up"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = when {
                        !syncStatus.automaticBackupEnabled -> MaterialTheme.colorScheme.error
                        syncStatus.hasChangesSinceBackup -> MaterialTheme.colorScheme.tertiary
                        else -> Color(0xFF66BB6A)
                    },
                )
                Text(
                    syncStatus.lastBackupAt?.let { "Last Android backup: ${formatDateTime(it)}" }
                        ?: "No completed Android backup has been recorded yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Android Automatic Backup", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (automaticBackupEnabled) "On \u00B7 included in future Android backups" else "Off \u00B7 future Android backups skip GymLog data",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(checked = automaticBackupEnabled, onCheckedChange = onAutomaticBackupChanged)
        }
        Text(
            "This is not live sync. Android does not let apps force a full cloud backup; it decides when one runs. You can open the system backup page to check that device backup is enabled.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        androidx.compose.material3.OutlinedButton(
            onClick = {
                // Android Settings registers this action with the com.android.settings prefix.
                runCatching { context.startActivity(Intent("com.android.settings.BACKUP_SETTINGS")) }
                    .recoverCatching {
                        context.startActivity(Intent(Settings.ACTION_SETTINGS))
                        android.widget.Toast.makeText(context, "Search for Backup in Android Settings.", android.widget.Toast.LENGTH_LONG).show()
                    }
                    .onFailure {
                        android.widget.Toast.makeText(context, "Could not open Android Settings. Open Settings and search for Backup.", android.widget.Toast.LENGTH_LONG).show()
                    }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Open Android Backup Settings") }
        Text("Manual File Backup", style = MaterialTheme.typography.titleMedium)
        Text("Export creates a readable JSON copy containing every plan, exercise, note, body area, metric change, and set. Choose Google Drive in the file picker if you want to move it between phones yourself.")
        Button(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text("Download Backup") }
        androidx.compose.material3.OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("Restore from Backup") }
        Text("Restoring a manual file replaces the data currently on this phone. Automatic Android backup is unaffected by manual export and restore.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun FatigueBandSettings(current: FatigueBands, onSave: (FatigueBands) -> Unit) {
    var yellow by remember(current) { mutableStateOf(current.yellowFrom.toString()) }
    var orange by remember(current) { mutableStateOf(current.orangeFrom.toString()) }
    var red by remember(current) { mutableStateOf(current.redFrom.toString()) }
    val draft = parseFatigueBands(yellow, orange, red)
    val preview = draft ?: current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Fatigue color boundaries", style = MaterialTheme.typography.titleSmall)
            Text("Each color starts at its percentage. Auto bias stays within a color group.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(Triple("Yellow (%)", yellow, { value: String -> yellow = value }),
                    Triple("Orange (%)", orange, { value: String -> orange = value }),
                    Triple("Red (%)", red, { value: String -> red = value })).forEach { (label, value, update) ->
                    OutlinedTextField(value, { update(it.filter(Char::isDigit)) }, Modifier.weight(1f),
                        label = { Text(label) }, singleLine = true, isError = draft == null,
                        keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
                }
            }
            if (draft == null) Text("Use increasing values from 1 to 100.", color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth()) {
                listOf("Green\n0-${preview.yellowFrom - 1}%" to 0,
                    "Yellow\n${preview.yellowFrom}-${preview.orangeFrom - 1}%" to preview.yellowFrom,
                    "Orange\n${preview.orangeFrom}-${preview.redFrom - 1}%" to preview.orangeFrom,
                    "Red\n${preview.redFrom}-100%" to preview.redFrom).forEach { (label, score) ->
                    Text(label, Modifier.weight(1f), color = overlapOutlineColor(score, preview),
                        style = MaterialTheme.typography.labelSmall)
                }
            }
            Row {
                TextButton(onClick = {
                    val defaults = FatigueBands()
                    yellow = defaults.yellowFrom.toString(); orange = defaults.orangeFrom.toString(); red = defaults.redFrom.toString()
                }) { Text("Default colors") }
                Button(onClick = { draft?.let(onSave) }, enabled = draft != null && draft != current) { Text("Save colors") }
            }
        }
    }
}

@Composable
internal fun PriorDayFatigueSettings(current: PriorDayFatigue, onSave: (PriorDayFatigue) -> Unit) {
    var yesterday by remember(current) { mutableStateOf(current.yesterday.toString()) }
    var twoDays by remember(current) { mutableStateOf(current.twoDaysAgo.toString()) }
    var threeDays by remember(current) { mutableStateOf(current.threeDaysAgo.toString()) }
    val draft = parsePriorDayFatigue(yesterday, twoDays, threeDays)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Fatigue from previous days", style = MaterialTheme.typography.titleSmall)
            Text("Each exercise from an earlier training day adds this share of a full exercise to its regions. 0 ignores that day.",
                style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(Triple("Yesterday (%)", yesterday, { value: String -> yesterday = value }),
                    Triple("2 days (%)", twoDays, { value: String -> twoDays = value }),
                    Triple("3 days (%)", threeDays, { value: String -> threeDays = value })).forEach { (label, value, update) ->
                    OutlinedTextField(value, { update(it.filter(Char::isDigit)) }, Modifier.weight(1f),
                        label = { Text(label) }, singleLine = true, isError = draft == null,
                        keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
                }
            }
            if (draft == null) Text("Use values from 0 to 100.", color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
            Row {
                TextButton(onClick = {
                    val defaults = PriorDayFatigue()
                    yesterday = defaults.yesterday.toString(); twoDays = defaults.twoDaysAgo.toString(); threeDays = defaults.threeDaysAgo.toString()
                }) { Text("Default days") }
                Button(onClick = { draft?.let(onSave) }, enabled = draft != null && draft != current) { Text("Save days") }
            }
        }
    }
}

