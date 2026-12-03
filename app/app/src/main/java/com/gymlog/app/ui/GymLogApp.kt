package com.gymlog.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gymlog.app.BuildConfig
import com.gymlog.app.data.BodyArea
import com.gymlog.app.data.FatigueBands
import com.gymlog.app.data.PriorDayFatigue
import com.gymlog.app.data.BackupSyncStatus
import com.gymlog.app.data.GymRepository
import com.gymlog.app.data.HistorySet
import com.gymlog.app.data.MachineSummary
import com.gymlog.app.data.ProgressionSettings
import com.gymlog.app.data.TrainingPlan
import kotlinx.coroutines.launch

private enum class Screen { OVERVIEW, BODY, STATS, ORDER, HISTORY, BACKUP, PLANS, DETAIL }
enum class ExerciseEditField { NAME, TITLE_NOTE, OVERVIEW_NOTE }

internal data class AppUiState(
    val machines: List<MachineSummary>,
    val history: List<HistorySet>,
    val areaColors: Map<BodyArea, Long>,
    val trainingPlans: List<TrainingPlan>,
    val activeTrainingPlanId: Long,
    val progressionSettings: ProgressionSettings,
    val hiddenMachineIds: Set<Long>,
    val automaticBackupEnabled: Boolean,
    val backupSyncStatus: BackupSyncStatus,
    val fatigueBands: FatigueBands = FatigueBands(),
    val priorDayFatigue: PriorDayFatigue = PriorDayFatigue(),
    val fatigueExercises: List<MachineSummary> = emptyList(),
)

internal fun GymRepository.loadUiState(): AppUiState {
    val machines = loadMachines()
    return AppUiState(
        machines = machines,
        history = machines.flatMap { summary ->
            summary.recentSets.map { set ->
                HistorySet(set.id, set.machineId, summary.machine.name, summary.machine.trackingMode, set.reps, set.weight, set.performedAt)
            }
        }.sortedWith(compareByDescending<HistorySet> { it.performedAt }.thenByDescending { it.id }),
        areaColors = loadAreaColors(),
        trainingPlans = loadTrainingPlans(),
        activeTrainingPlanId = activeTrainingPlanId(),
        progressionSettings = loadProgressionSettings(),
        hiddenMachineIds = machines.mapNotNullTo(mutableSetOf()) { it.machine.id.takeIf(::isMachineHidden) },
        automaticBackupEnabled = automaticBackupEnabled(),
        backupSyncStatus = backupSyncStatus(),
        fatigueBands = loadFatigueBands(),
        priorDayFatigue = loadPriorDayFatigue(),
        fatigueExercises = loadFatigueExercises(),
    )
}

internal fun GymRepository.loadUiStateResult(): Result<AppUiState> = try {
    Result.success(loadUiState())
} catch (exception: Exception) {
    Result.failure(exception)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GymLogApp(
    repository: GymRepository,
    externalDataVersion: Int,
    onExport: () -> Unit,
    onImport: ((BackupRestoreResult?) -> Unit) -> Unit,
    onSaveBodyEntry: (ManualBodyEntry, (String?) -> Unit) -> Unit,
    onExportPlan: () -> Unit,
    onImportPlan: () -> Unit,
    onAccentColorChanged: (Long) -> Unit,
    bodyData: BodyDataSnapshot,
    healthSyncStatus: String,
    healthSyncing: Boolean,
    onHealthSync: () -> Unit,
    onAutoHealthSync: () -> Unit,
    withings: WithingsControls? = null,
    restoredBackup: BackupRestoreResult? = null,
    onRestoredBackupShown: () -> Unit = {},
) {
    val viewModel: GymLogViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = GymLogViewModel.factory(repository))
    val loadState by viewModel.uiState.collectAsState()
    val uiStateResult = loadState.result ?: run {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Loading GymLog\u2026") }
        return
    }
    var screen by remember { mutableStateOf(Screen.OVERVIEW) }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var detailOrigin by remember { mutableStateOf(Screen.OVERVIEW) }
    var historyOrigin by remember { mutableStateOf(Screen.STATS) }
    var showAdd by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showAddBody by remember { mutableStateOf(false) }
    var confirmImport by remember { mutableStateOf(false) }
    var showProgressionSettings by remember { mutableStateOf(false) }
    var showAccentColor by remember { mutableStateOf(false) }
    var showPlanNotes by remember { mutableStateOf(false) }
    var showTrainingHeader by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    var showTrainingMetricHelp by remember { mutableStateOf(false) }
    var confirmDeleteLastTraining by remember { mutableStateOf(false) }
    var editingExerciseField by remember { mutableStateOf<ExerciseEditField?>(null) }
    var initialExternalVersionHandled by remember { mutableStateOf(false) }
    var showHiddenExercises by rememberSaveable { mutableStateOf(repository.showHiddenExercises()) }
    val overviewListState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun refresh() {
        viewModel.refresh()
    }
    fun mutate(action: () -> Unit) = viewModel.mutate(action)
    fun deleteWithUndo(message: String, action: () -> com.gymlog.app.data.DeletionJournal?) {
        scope.launch {
            val journal = viewModel.write(action) ?: return@launch
            refresh()
            snackbarHostState.currentSnackbarData?.dismiss()
            if (snackbarHostState.showSnackbar(message, "Undo", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                viewModel.write { repository.restoreDeletion(journal) }
                refresh()
            }
        }
    }
    fun offerRestoreUndo(restored: BackupRestoreResult) {
        scope.launch {
            refresh()
            snackbarHostState.currentSnackbarData?.dismiss()
            if (snackbarHostState.showSnackbar("Backup restored", "Undo", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                try {
                    restored.undo()
                    refresh()
                } catch (exception: kotlinx.coroutines.CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    snackbarHostState.showSnackbar("Could not undo restore: ${exception.message}")
                }
            }
        }
    }
    // A restore that finished after the activity was recreated has no callback; offer its Undo here.
    LaunchedEffect(restoredBackup) {
        restoredBackup?.let {
            onRestoredBackupShown()
            offerRestoreUndo(it)
        }
    }
    LaunchedEffect(externalDataVersion) {
        if (!initialExternalVersionHandled) {
            initialExternalVersionHandled = true
            return@LaunchedEffect
        }
        refresh()
    }

    val loadError = uiStateResult.exceptionOrNull()
    if (loadError != null) {
        DataRecoveryDialog(
            error = loadError,
            onRetry = ::refresh,
            onCreateFresh = viewModel::createFreshDatabase,
        )
        return
    }
    val uiState = uiStateResult.getOrThrow()
    var scrollToExerciseId by remember(uiState.activeTrainingPlanId) { mutableStateOf<Long?>(null) }
    val lastTraining = remember(uiState.history, uiState.activeTrainingPlanId) { repository.lastTrainingWindow() }
    val activePlan = uiState.trainingPlans.firstOrNull { it.id == uiState.activeTrainingPlanId }

    val selected = uiState.machines.firstOrNull { it.machine.id == selectedId }
    val areaFrequency = remember(uiState.machines) {
        uiState.machines.flatMap { it.areas }.groupBy { it.area }
            .mapValues { (_, values) -> values.sumOf { it.intensity } }
    }
    val areaUsage = remember(uiState.machines) {
        uiState.machines.flatMap { it.areas }.groupBy { it.area }
            .mapValues { (_, assignments) -> assignments.sumOf { it.intensity } }
    }
    LaunchedEffect(screen, selected) {
        if (screen == Screen.DETAIL && selected == null) screen = Screen.OVERVIEW
    }

    fun navigateBack() {
        when (screen) {
            Screen.HISTORY -> screen = historyOrigin
            Screen.DETAIL -> screen = detailOrigin
            Screen.PLANS, Screen.BACKUP, Screen.ORDER -> {
                screen = Screen.OVERVIEW
                showMenu = true
            }
            else -> screen = Screen.OVERVIEW
        }
        if (screen != Screen.DETAIL) selectedId = null
    }

    BackHandler(enabled = screen != Screen.OVERVIEW) {
        navigateBack()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (screen != Screen.OVERVIEW && screen != Screen.BODY) TopAppBar(
                title = {
                    if (screen == Screen.DETAIL && selected != null) {
                        Column {
                            Text(
                                selected.machine.name,
                                modifier = Modifier.clickable { editingExerciseField = ExerciseEditField.NAME },
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                selected.machine.titleNote.ifBlank { "Add a title note" },
                                modifier = Modifier.clickable { editingExerciseField = ExerciseEditField.TITLE_NOTE },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = if (selected.machine.titleNote.isBlank()) .7f else 1f),
                            )
                        }
                    } else Text(
                        when (screen) {
                            Screen.OVERVIEW -> ""
                            Screen.BODY -> ""
                            Screen.STATS -> "Stats"
                            Screen.ORDER -> "Exercise Order"
                            Screen.HISTORY -> "History"
                            Screen.BACKUP -> "Data & Backup"
                            Screen.PLANS -> "Training Plans"
                            Screen.DETAIL -> "Exercise"
                        },
                    )
                },
                navigationIcon = {
                    if (screen != Screen.OVERVIEW) TextButton(
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onPrimary),
                        onClick = ::navigateBack,
                    ) { Text("\u2039 Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        },
    ) { padding ->
        when (screen) {
            Screen.OVERVIEW -> OverviewScreen(
                machines = uiState.machines.filterNot { it.machine.id in uiState.hiddenMachineIds },
                hiddenMachines = uiState.machines.filter { it.machine.id in uiState.hiddenMachineIds },
                fatigueExercises = uiState.fatigueExercises,
                activePlanName = activePlan?.name ?: "Training plan",
                activePlanNotes = activePlan?.notes.orEmpty(),
                activePlanNotesPinned = activePlan?.notesPinned == true,
                modifier = Modifier.padding(padding),
                onMachine = {
                    detailOrigin = Screen.OVERVIEW
                    selectedId = it
                    screen = Screen.DETAIL
                },
                onAdd = { showAdd = true },
                onMenu = { showMenu = true },
                onStats = { screen = Screen.STATS },
                onBody = { screen = Screen.BODY },
                listState = overviewListState,
                scrollToExerciseId = scrollToExerciseId,
                onExerciseScrollHandled = { scrollToExerciseId = null },
                showHidden = showHiddenExercises,
                onShowHiddenChanged = {
                    showHiddenExercises = it
                    repository.setShowHiddenExercises(it)
                },
                onTrainingHeader = { showTrainingHeader = true },
                onEditPlanNotes = { showPlanNotes = true },
                areaFrequency = areaFrequency,
                onQuickSet = { machine, reps ->
                    scrollToExerciseId = machine.machine.id.takeIf { reps.any { it > 0 } }
                    mutate {
                        if (isDirectMetric(machine.machine.trackingMode)) {
                            reps.firstOrNull()?.let { repository.addTrainingMinutes(machine.machine.id, it) }
                        } else {
                            repository.addSets(machine.machine.id, reps, machine.machine.currentWeight)
                        }
                    }
                },
                onDeleteCurrentExerciseSets = { machine -> deleteWithUndo("Current ${machine.machine.name} entries deleted") { repository.deleteCurrentExerciseSetsWithJournal(machine.machine.id) } },
                onMetricChange = { machine, value -> mutate { repository.changeWeight(machine.machine.id, value) } },
                onMetricChangeForSession = { machine, value ->
                    mutate { repository.changeMetricForCurrentTrainingUnit(machine.machine.id, value) }
                },
                progressionSettings = uiState.progressionSettings,
                fatigueBands = uiState.fatigueBands,
                priorDayFatigue = uiState.priorDayFatigue,
            )
            Screen.BODY -> BodyOverviewScreen(
                snapshot = bodyData,
                onAddWeight = { showAddBody = true },
                syncStatus = healthSyncStatus,
                isSyncing = healthSyncing,
                modifier = Modifier.padding(padding),
                onSync = onHealthSync,
                onAutoSync = onAutoHealthSync,
                withings = withings,
                onGym = { screen = Screen.OVERVIEW },
            )
            Screen.HISTORY -> HistoryScreen(
                history = uiState.history,
                modifier = Modifier.padding(padding),
                onUpdateSet = { id, reps, weight -> mutate { repository.updateSet(id, reps, weight) } },
                onAddSet = { machineId, reps, weight, performedAt ->
                    mutate { repository.addHistoricalSet(machineId, reps, weight, performedAt) }
                },
                onDeleteSet = { id -> deleteWithUndo("Set deleted") { repository.deleteSetWithJournal(id) } },
                onDeleteExerciseDay = { machineId, start, end -> deleteWithUndo("Exercise entries deleted") { repository.deleteExerciseDayWithJournal(machineId, start, end) } },
                onDeleteTrainingDay = { start, end -> deleteWithUndo("Training day deleted") { repository.deleteTrainingDayWithJournal(start, end) } },
            )
            Screen.STATS -> StatsScreen(
                history = uiState.history,
                machines = uiState.machines,
                hiddenIds = uiState.hiddenMachineIds,
                progressionSettings = uiState.progressionSettings,
                bodyData = bodyData,
                modifier = Modifier.padding(padding),
                onHistory = { historyOrigin = Screen.STATS; screen = Screen.HISTORY },
                onMachine = { id ->
                    detailOrigin = Screen.STATS
                    selectedId = id
                    screen = Screen.DETAIL
                },
            )
            Screen.ORDER -> OrderScreen(
                machines = uiState.machines,
                fatigueExercises = uiState.fatigueExercises,
                fatigueBands = uiState.fatigueBands,
                progressionSettings = uiState.progressionSettings,
                onFatigueBands = { bands ->
                    repository.saveFatigueBands(bands)
                    viewModel.replace(Result.success(uiState.copy(fatigueBands = bands)))
                },
                priorDayFatigue = uiState.priorDayFatigue,
                onPriorDayFatigue = { prior ->
                    repository.savePriorDayFatigue(prior)
                    viewModel.replace(Result.success(uiState.copy(priorDayFatigue = prior)))
                },
                modifier = Modifier.padding(padding),
                onMove = { id, direction -> mutate { repository.moveMachineWithinOrderGroup(id, direction) } },
                onGroup = { id, group -> mutate { repository.setExerciseOrderGroup(id, group) } },
                onPriority = { id, delta -> mutate { repository.changeRankingPriority(id, delta) } },
            )
            Screen.PLANS -> TrainingPlansScreen(
                plans = uiState.trainingPlans,
                activePlanId = uiState.activeTrainingPlanId,
                modifier = Modifier.padding(padding),
                onOpen = {
                    mutate { repository.setActiveTrainingPlan(it) }
                    screen = Screen.OVERVIEW
                },
                onCreate = {
                    mutate { repository.createTrainingPlan(it) }
                    screen = Screen.OVERVIEW
                },
                onRename = { id, name -> mutate { repository.renameTrainingPlan(id, name) } },
                onDelete = { id -> deleteWithUndo("Training plan deleted") { repository.deleteTrainingPlanWithJournal(id) } },
                onDuplicate = { mutate { repository.duplicateTrainingPlan(it) } },
                onCreateDemo = {
                    mutate { repository.createDemoTrainingPlan() }
                    screen = Screen.OVERVIEW
                },
            )
            Screen.BACKUP -> BackupScreen(
                modifier = Modifier.padding(padding),
                automaticBackupEnabled = uiState.automaticBackupEnabled,
                syncStatus = uiState.backupSyncStatus,
                onAutomaticBackupChanged = {
                    repository.setAutomaticBackupEnabled(it)
                    refresh()
                },
                onExport = onExport,
                onImport = { confirmImport = true },
            )
            Screen.DETAIL -> selected?.let { summary ->
                DetailScreen(
                    summary = summary,
                    areaUsage = areaUsage,
                    areaColors = uiState.areaColors,
                    modifier = Modifier.padding(padding),
                    repository = repository,
                    onAreaColor = { area, color -> mutate { repository.setAreaColor(area, color) } },
                    onChanged = ::refresh,
                    write = ::mutate,
                    onTrainingLogged = { scrollToExerciseId = summary.machine.id },
                    onEditDetails = { editingExerciseField = it },
                    isHidden = summary.machine.id in uiState.hiddenMachineIds,
                    onDeleteSets = { sets -> deleteWithUndo("${sets.size} set${if (sets.size == 1) "" else "s"} deleted") { repository.deleteSetsWithJournal(sets.map { it.id }) } },
                    onDeleteExercise = { deleteWithUndo("${summary.machine.name} deleted") { repository.deleteMachineWithJournal(summary.machine.id) } },
                    onDeleted = {
                        refresh()
                        screen = detailOrigin
                        selectedId = null
                    },
                )
            }
        }
    }

    if (showAdd) AddMachineDialog(
        onDismiss = { showAdd = false },
        onAdd = { name, weight, trackingMode, note, areas ->
            showAdd = false
            viewModel.mutate({ repository.addMachine(name, weight, trackingMode, note, areas) }) { id ->
                selectedId = id
                screen = Screen.DETAIL
            }
        },
    )

    if (showMenu) AlertDialog(
        onDismissRequest = { showMenu = false },
        title = { Text("Menu") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Card(
                    Modifier.fillMaxWidth().clickable {
                        showMenu = false
                        showPlanNotes = true
                    },
                    colors = androidx.compose.material3.CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text("Training Plan Notes", style = MaterialTheme.typography.labelLarge)
                        Text(
                            activePlan?.notes?.ifBlank { "Tap to add a note." } ?: "No active training plan.",
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                TextButton(onClick = { showMenu = false; screen = Screen.PLANS }) { Text("Training Plans") }
                TextButton(onClick = { showMenu = false; screen = Screen.ORDER }) { Text("Exercise Order") }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { showMenu = false; showTrainingMetricHelp = true },
                        modifier = Modifier.weight(1f).semantics { contentDescription = "Explain volume and strength score" },
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) { Text("Use strength score instead of volume", style = MaterialTheme.typography.bodyMedium) }
                    Switch(checked = uiState.progressionSettings.useOneRepMax, onCheckedChange = { enabled ->
                        val updated = uiState.progressionSettings.copy(useOneRepMax = enabled)
                        repository.saveProgressionSettings(updated)
                        viewModel.replace(Result.success(uiState.copy(progressionSettings = updated)))
                    })
                }
                TextButton(onClick = { showMenu = false; showProgressionSettings = true }) { Text("Progress Warnings") }
                TextButton(onClick = { showMenu = false; screen = Screen.BACKUP }) { Text("Data, Backup & Sync") }
                TextButton(onClick = { showMenu = false; showAccentColor = true }) { Text("UI Color") }
                TextButton(onClick = { showMenu = false; showHelp = true }) { Text("Help & Explanations") }
                TextButton(onClick = { showMenu = false; confirmDeleteLastTraining = true }, enabled = lastTraining != null) {
                    Text("Delete Last Training", color = MaterialTheme.colorScheme.error)
                }
                androidx.compose.material3.HorizontalDivider()
                Text(
                    "Version ${BuildConfig.VERSION_NAME} \u00B7 Built ${BuildConfig.BUILD_TIME}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { showMenu = false }) { Text("Close") } },
    )

    if (showTrainingMetricHelp) TrainingMetricExplanationDialog {
        showTrainingMetricHelp = false
        showMenu = true
    }

    if (showHelp) HelpDialog(onClose = { showHelp = false; showMenu = true })

    if (confirmDeleteLastTraining) AlertDialog(
        onDismissRequest = { confirmDeleteLastTraining = false; showMenu = true },
        title = { Text("Delete Last Training?") },
        text = { Text("Delete all entries from the latest recorded training day in this plan (${lastTraining?.let { formatDateTime(it.startInclusive) } ?: "none"})? You can undo this afterwards.") },
        confirmButton = {
            Button(onClick = {
                deleteWithUndo("Last training deleted") { repository.deleteLastTrainingWithJournal(lastTraining) }
                confirmDeleteLastTraining = false
            }) { Text("Delete Training") }
        },
        dismissButton = { TextButton(onClick = { confirmDeleteLastTraining = false; showMenu = true }) { Text("Cancel") } },
    )

    if (showAddBody) AddBodyMeasurementDialog(onDismiss = { showAddBody = false }, onSave = onSaveBodyEntry)

    if (showPlanNotes && activePlan != null) TrainingPlanNotesDialog(
        notes = activePlan.notes,
        pinned = activePlan.notesPinned,
        onDismiss = { showPlanNotes = false; showMenu = true },
        onSave = { notes, pinned ->
            mutate { repository.saveTrainingPlanNotes(activePlan.id, notes, pinned) }
            showPlanNotes = false
            showMenu = true
        },
    )

    if (showTrainingHeader && activePlan != null) TrainingHeaderDialog(
        activePlan = activePlan,
        plans = uiState.trainingPlans,
        onCreate = { name ->
            mutate { repository.createTrainingPlan(name) }
            showTrainingHeader = false
        },
        onExport = onExportPlan, onImport = onImportPlan,
        onDismiss = { showTrainingHeader = false },
        onSave = { name, notes, pinned ->
            mutate {
                repository.renameTrainingPlan(activePlan.id, name)
                repository.saveTrainingPlanNotes(activePlan.id, notes, pinned)
            }
            showTrainingHeader = false
        },
        onSwitch = { planId ->
            mutate { repository.setActiveTrainingPlan(planId) }
            showTrainingHeader = false
        },
    )

    if (showProgressionSettings) ProgressionSettingsDialog(
        current = uiState.progressionSettings,
        onDismiss = { showProgressionSettings = false; showMenu = true },
        onSave = {
            repository.saveProgressionSettings(it)
            viewModel.replace(Result.success(uiState.copy(progressionSettings = it)))
            showProgressionSettings = false
            showMenu = true
        },
    )

    if (showAccentColor) AccentColorDialog(
        current = repository.accentColor(),
        onDismiss = { showAccentColor = false; showMenu = true },
        onSave = {
            onAccentColorChanged(it)
            showAccentColor = false
            showMenu = true
        },
    )

    editingExerciseField?.let { focus ->
        selected?.machine?.let { machine ->
            ExerciseDetailsDialog(
                machineName = machine.name,
                titleNote = machine.titleNote,
                overviewNote = machine.notes,
                initialFocus = focus,
                onDismiss = { editingExerciseField = null },
                onSave = { name, titleNote, overviewNote ->
                    mutate { repository.updateMachine(machine.id, name, titleNote, overviewNote, machine.pauseTime) }
                    editingExerciseField = null
                },
            )
        }
    }

    if (confirmImport) AlertDialog(
        onDismissRequest = { confirmImport = false },
        title = { Text("Restore Backup?") },
        text = { Text("Restoring replaces all current GymLog data. Export a backup first if you want to keep it.") },
        confirmButton = {
            Button(onClick = {
                confirmImport = false
                onImport { restored -> if (restored != null) offerRestoreUndo(restored) }
            }) { Text("Choose Backup") }
        },
        dismissButton = { TextButton(onClick = { confirmImport = false }) { Text("Cancel") } },
    )
}

internal fun formatDateTime(timestamp: Long): String = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")
    .format(java.time.Instant.ofEpochMilli(timestamp).atZone(java.time.ZoneId.systemDefault()))

