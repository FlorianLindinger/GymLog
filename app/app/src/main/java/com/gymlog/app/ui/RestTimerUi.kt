package com.gymlog.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gymlog.app.REST_MAX_MINUTES
import com.gymlog.app.REST_MIN_MINUTES
import com.gymlog.app.RestTimer
import com.gymlog.app.RestTimerChoice
import com.gymlog.app.formatRestRemaining
import kotlinx.coroutines.delay
import androidx.lifecycle.compose.currentStateAsState

/** Offer row inside the set dialog: on/off plus whole minutes, remembered per exercise by the caller. */
@Composable
internal fun RestTimerRow(choice: RestTimerChoice, onChange: (RestTimerChoice) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Switch(choice.enabled, { onChange(choice.copy(enabled = it)) })
        Text("Rest timer", Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.labelLarge)
        TextButton(onClick = { onChange(choice.copy(minutes = choice.minutes - 1, enabled = true)) },
            enabled = choice.minutes > REST_MIN_MINUTES) { Text("−") }
        Text("${choice.minutes} min", style = MaterialTheme.typography.labelLarge,
            color = if (choice.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { onChange(choice.copy(minutes = choice.minutes + 1, enabled = true)) },
            enabled = choice.minutes < REST_MAX_MINUTES) { Text("+") }
    }
}

/**
 * Returns the remembered choice for an exercise and a saver that stores it and, when enabled, starts the
 * timer. The first start asks for notification permission (needed for the watch); the timer runs either way.
 */
@Composable
internal fun rememberRestTimer(machineId: Long, name: String): Pair<RestTimerChoice, (RestTimerChoice) -> Unit> {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val choice = remember(machineId) { RestTimer.choice(context, machineId) }
    return choice to { updated ->
        RestTimer.saveChoice(context, machineId, updated)
        if (updated.enabled) {
            if (!RestTimer.canNotify(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            RestTimer.start(context, machineId, name, updated.minutes)
        }
    }
}

/** Running countdown for one exercise; tap to cancel. Shows nothing when no timer runs. */
@Composable
internal fun RestTimerBadge(machineId: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val ends by remember { RestTimer.ends(context) }.collectAsState()
    val endAt = ends[machineId] ?: return
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Tick only while the app is visible; the alarm, not this badge, alerts in the background.
    val lifecycleState by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val visible = lifecycleState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
    LaunchedEffect(endAt, visible) {
        now = System.currentTimeMillis()
        while (visible) {
            now = System.currentTimeMillis()
            if (now >= endAt) break
            delay(1_000L - (endAt - now) % 1_000L)
        }
    }
    if (now >= endAt) return
    Text(
        "Rest ${formatRestRemaining(endAt - now)} ✕",
        modifier = modifier.clickable { RestTimer.cancel(context, machineId) }.padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.tertiary,
    )
}
