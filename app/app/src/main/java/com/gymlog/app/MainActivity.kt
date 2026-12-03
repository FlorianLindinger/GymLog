package com.gymlog.app

import android.os.Bundle
import android.os.SystemClock
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.gymlog.app.data.GymRepository
import com.gymlog.app.ui.GymLogApp
import com.gymlog.app.ui.BackupRestoreResult
import com.gymlog.app.ui.BodyDataSnapshot
import com.gymlog.app.ui.BodyMeasurement
import com.gymlog.app.ui.ManualBodyEntry
import com.gymlog.app.ui.ManualBodyStore
import com.gymlog.app.ui.BodyMetric
import com.gymlog.app.ui.HealthConnectGateway
import com.gymlog.app.ui.shouldAutoSyncBody
import com.gymlog.app.ui.WithingsApi
import com.gymlog.app.ui.WithingsControls
import com.gymlog.app.ui.WithingsStore
import com.gymlog.app.ui.mergeWithingsMeasurements
import com.gymlog.app.ui.theme.GymLogTheme
import java.time.LocalDate
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun demoBodyData(): BodyDataSnapshot {
    val now = System.currentTimeMillis()
    val week = 7L * 24L * 60L * 60L * 1000L
    val measurements = (0..11).flatMap { index ->
        val timestamp = now - (11L - index) * week
        val weight = 84.2 - index * 0.48 + if (index % 3 == 0) 0.25 else 0.0
        val fatPercent = 23.4 - index * 0.42
        val muscleMass = 64.5 + index * 0.12
        listOf(
            BodyMeasurement(BodyMetric.WEIGHT, weight, timestamp, "GymLog demo"),
            BodyMeasurement(BodyMetric.FAT_PERCENTAGE, fatPercent, timestamp, "GymLog demo"),
            BodyMeasurement(BodyMetric.FAT_MASS, weight * fatPercent / 100.0, timestamp, "GymLog demo"),
            BodyMeasurement(BodyMetric.MUSCLE_MASS, muscleMass, timestamp, "GymLog demo"),
            BodyMeasurement(BodyMetric.MUSCLE_PERCENTAGE, muscleMass / weight * 100.0, timestamp, "GymLog demo"),
        )
    }
    return BodyDataSnapshot(measurements, now)
}
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = GymRepository(this)
        setContent {
            var dataVersion by remember { mutableIntStateOf(0) }
            var accentColor by remember { mutableStateOf(repository.accentColor()) }
            val manualBodyStore = remember { ManualBodyStore(this) }
            val withingsStore = remember { WithingsStore(this) }
            var withingsCache by remember { mutableStateOf(withingsStore.cached()) }
            var withingsStatus by remember { mutableStateOf(withingsStore.lastSyncAt?.let { "Withings: ${withingsCache.count { m -> m.metric == BodyMetric.WEIGHT }} weigh-ins" } ?: "") }
            var withingsVersion by remember { mutableIntStateOf(0) }
            var withingsSyncing by remember { mutableStateOf(false) }
            // Health Connect, Withings and manual entries in one snapshot; manual entries are never deduplicated.
            fun combine(snapshot: BodyDataSnapshot) =
                manualBodyStore.merge(mergeWithingsMeasurements(snapshot, withingsCache, keepSources = setOf(packageName)))
            var bodyData by remember { mutableStateOf(if (BuildConfig.DEBUG && intent.getBooleanExtra("demo_body_data", false)) demoBodyData() else combine(BodyDataSnapshot())) }
            var healthSyncStatus by remember { mutableStateOf("Not synced yet.") }
            var healthSyncing by remember { mutableStateOf(false) }
            var checkingHealthPermissions by remember { mutableStateOf(false) }
            var lastHealthSyncElapsed by remember { mutableStateOf<Long?>(null) }
            val healthGateway = remember { HealthConnectGateway(this) }
            val scope = rememberCoroutineScope()
            // Automatic refreshes pass onlyIfChanged: a cheap change-log query replaces re-reading the full
            // body history every minute on the Body screen, which was the app's main battery cost.
            fun readHealthData(onlyIfChanged: Boolean = false) {
                if (healthSyncing) return
                healthSyncing = true
                scope.launch {
                    val previousStatus = healthSyncStatus
                    if (!onlyIfChanged) healthSyncStatus = "Syncing Health Connect…"
                    try {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                if (onlyIfChanged && !healthGateway.hasChangesSinceLastRead()) null
                                else healthGateway.readBodyData()
                            }
                        }
                            .onSuccess {
                                lastHealthSyncElapsed = SystemClock.elapsedRealtime()
                                if (it == null) healthSyncStatus = previousStatus
                                else {
                                    bodyData = combine(it)
                                    healthSyncStatus = "Synced ${it.measurements.size} measurements."
                                }
                            }
                            .onFailure { healthSyncStatus = "Health Connect sync failed: ${it.message}" }
                    } finally {
                        healthSyncing = false
                    }
                }
            }
            fun syncWithings() {
                if (withingsSyncing || !withingsStore.configured || !withingsStore.connected) return
                withingsSyncing = true
                scope.launch {
                    try {
                        runCatching { withContext(Dispatchers.IO) { withingsStore.sync() } }
                            .onSuccess { measurements ->
                                withingsCache = measurements
                                bodyData = combine(bodyData)
                                withingsStatus = "Withings: ${measurements.count { it.metric == BodyMetric.WEIGHT }} weigh-ins, synced just now"
                            }
                            .onFailure {
                                if (it is kotlinx.coroutines.CancellationException) throw it
                                withingsStatus = "Withings sync failed: ${it.message}"
                            }
                    } finally {
                        withingsSyncing = false
                    }
                }
            }
            fun autoSyncHealthData(force: Boolean = false) {
                if (healthSyncing || checkingHealthPermissions) return
                if (!force && !shouldAutoSyncBody(lastHealthSyncElapsed, SystemClock.elapsedRealtime())) return
                syncWithings()
                if (healthGateway.sdkStatus() != HealthConnectClient.SDK_AVAILABLE) return
                checkingHealthPermissions = true
                scope.launch {
                    try {
                        if (healthGateway.hasPermissions()) readHealthData(onlyIfChanged = true)
                    } catch (exception: kotlinx.coroutines.CancellationException) {
                        throw exception
                    } catch (exception: Exception) {
                        healthSyncStatus = "Health Connect sync failed: ${exception.message}"
                    } finally {
                        checkingHealthPermissions = false
                    }
                }
            }
            val healthPermissionLauncher = rememberLauncherForActivityResult(
                PermissionController.createRequestPermissionResultContract(),
            ) { granted ->
                if (granted.containsAll(HealthConnectGateway.permissions)) readHealthData()
                else healthSyncStatus = "Health Connect permission was not granted."
            }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                autoSyncHealthData()
            }
            val exportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/json"),
            ) { uri ->
                if (uri != null) scope.launch {
                    // Serializing every exercise and set can take long enough to stall the UI.
                    runCatching {
                        withContext(Dispatchers.IO) {
                            contentResolver.openOutputStream(uri)?.bufferedWriter().use { writer ->
                                requireNotNull(writer) { "Could not open the selected file" }
                                writer.write(repository.exportJson())
                            }
                        }
                    }.onSuccess {
                        Toast.makeText(this@MainActivity, "Backup saved", Toast.LENGTH_SHORT).show()
                    }.onFailure {
                        if (it is kotlinx.coroutines.CancellationException) throw it
                        Toast.makeText(this@MainActivity, "Export failed: ${it.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
            // The completion callback is lost if the activity is recreated while the picker is open
            // (rotation, or the system killing GymLog). The restore still runs; its Undo is then handed
            // to GymLogApp through this state instead.
            var pendingBackupImport by remember { mutableStateOf<((BackupRestoreResult?) -> Unit)?>(null) }
            var orphanedRestore by remember { mutableStateOf<BackupRestoreResult?>(null) }
            fun refreshRestoredData() {
                dataVersion++
                bodyData = manualBodyStore.merge(bodyData.copy(measurements = bodyData.measurements.filter { it.source != packageName }))
            }
            val importLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri ->
                val complete = pendingBackupImport
                pendingBackupImport = null
                if (uri == null) complete?.invoke(null)
                else scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            val json = contentResolver.openInputStream(uri)?.bufferedReader().use { reader ->
                                requireNotNull(reader) { "Could not open the selected file" }
                                reader.readText()
                            }
                            val snapshot = repository.exportJson()
                            repository.importJson(json)
                            snapshot
                        }
                    }.onSuccess { snapshot ->
                        refreshRestoredData()
                        val result = BackupRestoreResult {
                            withContext(Dispatchers.IO) { repository.importJson(snapshot, preserveIds = true) }
                            refreshRestoredData()
                        }
                        if (complete != null) complete(result) else orphanedRestore = result
                        Toast.makeText(this@MainActivity, "Backup restored", Toast.LENGTH_SHORT).show()
                    }.onFailure {
                        if (it is kotlinx.coroutines.CancellationException) throw it
                        complete?.invoke(null)
                        Toast.makeText(this@MainActivity, "Import failed: ${it.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }

            var pendingBodyWrite by remember { mutableStateOf<Pair<ManualBodyEntry, (String?) -> Unit>?>(null) }
            suspend fun saveBodyEntry(entry: ManualBodyEntry, complete: (String?) -> Unit) {
                runCatching {
                    withContext(Dispatchers.IO) {
                        if (entry.syncHealthConnect) healthGateway.writeBodyData(entry)
                        manualBodyStore.save(entry)
                    }
                    bodyData = manualBodyStore.merge(bodyData)
                    if (entry.syncHealthConnect) autoSyncHealthData(force = true)
                }.onSuccess { complete(null) }.onFailure { complete("Could not save: ${it.message}") }
            }
            val bodyWritePermissionLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
                pendingBodyWrite?.let { (entry, complete) ->
                    pendingBodyWrite = null
                    if (granted.containsAll(healthGateway.writePermissions(entry))) scope.launch { saveBodyEntry(entry, complete) }
                    else complete("Health Connect write permission was not granted. You can turn off sync to save in GymLog only.")
                }
            }
            // Only the plan ID is kept (and saved across recreation); the file text is built when writing.
            var pendingPlanExport by rememberSaveable { mutableStateOf<Long?>(null) }
            val exportPlanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                val planId = pendingPlanExport
                pendingPlanExport = null
                if (uri != null) scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            val text = repository.exportTrainingPlan(requireNotNull(planId) { "Select the plan and download it again" })
                            contentResolver.openOutputStream(uri)?.bufferedWriter().use { writer -> requireNotNull(writer).write(text) }
                        }
                    }.onSuccess { Toast.makeText(this@MainActivity, "Training plan saved", Toast.LENGTH_SHORT).show() }
                        .onFailure {
                            if (it is kotlinx.coroutines.CancellationException) throw it
                            Toast.makeText(this@MainActivity, "Plan export failed: ${it.message}", Toast.LENGTH_LONG).show()
                        }
                }
            }
            val importPlanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            val text = contentResolver.openInputStream(uri)?.bufferedReader().use { requireNotNull(it).readText() }
                            repository.importTrainingPlan(text)
                        }
                    }.onSuccess { dataVersion++; Toast.makeText(this@MainActivity, "Training plan added", Toast.LENGTH_SHORT).show() }
                        .onFailure {
                            if (it is kotlinx.coroutines.CancellationException) throw it
                            Toast.makeText(this@MainActivity, "Plan import failed: ${it.message}", Toast.LENGTH_LONG).show()
                        }
                }
            }
            GymLogTheme(accentColor) {
                GymLogApp(
                    repository = repository,
                    externalDataVersion = dataVersion,
                    onExport = { exportLauncher.launch("GymLog-${LocalDate.now()}.json") },
                    onImport = { complete ->
                        pendingBackupImport = complete
                        try {
                            importLauncher.launch(arrayOf("application/json", "text/plain"))
                        } catch (exception: Exception) {
                            pendingBackupImport = null
                            complete(null)
                            Toast.makeText(this, "Could not choose backup: ${exception.message}", Toast.LENGTH_LONG).show()
                        }
                    },
                    onSaveBodyEntry = { entry, complete ->
                        scope.launch {
                            if (!entry.syncHealthConnect) saveBodyEntry(entry, complete)
                            else if (healthGateway.sdkStatus() != HealthConnectClient.SDK_AVAILABLE) complete("Health Connect is unavailable. Turn off sync to save in GymLog only.")
                            else runCatching {
                                if (healthGateway.grantedPermissions().containsAll(healthGateway.writePermissions(entry))) saveBodyEntry(entry, complete)
                                else { pendingBodyWrite = entry to complete; bodyWritePermissionLauncher.launch(healthGateway.writePermissions(entry)) }
                            }.onFailure { complete("Could not request Health Connect access: ${it.message}") }
                        }
                    },
                    onExportPlan = {
                        pendingPlanExport = repository.activeTrainingPlanId()
                        exportPlanLauncher.launch("GymLog-plan-${LocalDate.now()}.json")
                    },
                    onImportPlan = { importPlanLauncher.launch(arrayOf("application/json", "text/plain")) },
                    onAccentColorChanged = {
                        repository.setAccentColor(it)
                        accentColor = it
                    },
                    restoredBackup = orphanedRestore,
                    onRestoredBackupShown = { orphanedRestore = null },
                    bodyData = bodyData,
                    healthSyncStatus = healthSyncStatus,
                    healthSyncing = healthSyncing,
                    onAutoHealthSync = { autoSyncHealthData(force = true) },
                    withings = WithingsControls(
                        configured = withingsStore.configured.also { withingsVersion },
                        builtIn = withingsStore.builtIn,
                        connected = withingsStore.connected.also { withingsVersion },
                        status = withingsStatus,
                        loginUrl = { WithingsApi.authorizeUrl(withingsStore.clientId, withingsStore.newState()) },
                        onCode = { code, state ->
                            if (!withingsStore.stateMatches(state)) withingsStatus = "Withings login rejected (state mismatch). Try again."
                            else scope.launch {
                                runCatching {
                                    withContext(Dispatchers.IO) { withingsStore.saveTokens(WithingsApi.requestToken(withingsStore.clientId, withingsStore.clientSecret, code)) }
                                }.onSuccess {
                                    withingsVersion++
                                    withingsStatus = "Withings connected. Syncing…"
                                    syncWithings()
                                }.onFailure {
                                    if (it is kotlinx.coroutines.CancellationException) throw it
                                    withingsStatus = "Withings login failed: ${it.message}"
                                }
                            }
                        },
                        onSaveCredentials = { id, secret -> withingsStore.saveCredentials(id, secret); withingsVersion++ },
                        onDisconnect = {
                            withingsStore.disconnect()
                            withingsCache = emptyList()
                            bodyData = combine(bodyData)
                            withingsStatus = "Withings disconnected."
                            withingsVersion++
                        },
                    ),
                    onHealthSync = {
                        syncWithings()
                        when (healthGateway.sdkStatus()) {
                            HealthConnectClient.SDK_AVAILABLE -> scope.launch {
                                // An uncaught Health Connect IPC failure here would crash the app; report it like automatic sync does.
                                try {
                                    if (healthGateway.hasPermissions()) readHealthData()
                                    else healthPermissionLauncher.launch(HealthConnectGateway.permissions)
                                } catch (exception: kotlinx.coroutines.CancellationException) {
                                    throw exception
                                } catch (exception: Exception) {
                                    healthSyncStatus = "Health Connect sync failed: ${exception.message}"
                                }
                            }
                            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
                                runCatching {
                                    startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("market://details?id=com.google.android.apps.healthdata"),
                                        ),
                                    )
                                }.onFailure {
                                    startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata"),
                                        ),
                                    )
                                }.also {
                                    healthSyncStatus = "Install or update Health Connect, then return and sync again."
                                }
                            else -> healthSyncStatus = "Health Connect is unavailable on this device."
                        }
                    },
                )
            }
        }
    }
}
