package com.gymlog.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gymlog.app.REST_MAX_MINUTES
import com.gymlog.app.REST_MIN_MINUTES
import com.gymlog.app.RestTimer
import com.gymlog.app.clampRestMinutes
import com.gymlog.app.formatRestRemaining
import kotlinx.coroutines.delay
import androidx.lifecycle.compose.currentStateAsState

/**
 * Rest timer inside the set dialog, next to the wheels: choose minutes (remembered per exercise) and press
 * play (start). While it runs, the row shows the countdown and a stop button instead; it beeps at the end
 * only when headphones are connected.
 */
@Composable
internal fun RestTimerRow(machineId: Long) {
    val context = LocalContext.current
    var minutes by remember(machineId) { mutableIntStateOf(RestTimer.minutes(context, machineId)) }
    val ends by remember { RestTimer.ends(context) }.collectAsState()
    val endAt = ends[machineId]
    val remaining = endAt?.let { rememberRestRemaining(it) } ?: 0L
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (remaining > 0L) {
            Text("Rest ${formatRestRemaining(remaining)}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
            FilledTonalIconButton(onClick = { RestTimer.cancel(context, machineId) },
                modifier = Modifier.semantics { contentDescription = "Stop rest timer" }) { Text("■") }
        } else {
            Text("Rest", Modifier.padding(end = 2.dp), style = MaterialTheme.typography.labelLarge)
            TextButton(onClick = { minutes = clampRestMinutes(minutes - 1); RestTimer.saveMinutes(context, machineId, minutes) },
                enabled = minutes > REST_MIN_MINUTES) { Text("−") }
            Text("$minutes min", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = { minutes = clampRestMinutes(minutes + 1); RestTimer.saveMinutes(context, machineId, minutes) },
                enabled = minutes < REST_MAX_MINUTES) { Text("+") }
            Box(Modifier.weight(1f))
            FilledIconButton(onClick = { RestTimer.start(context, machineId, minutes) },
                modifier = Modifier.semantics { contentDescription = "Start rest timer" }) { Text("▶") }
        }
    }
}

/** Remaining milliseconds until [endAt], updated each second while the app is visible (0 once ended). */
@Composable
private fun rememberRestRemaining(endAt: Long): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Tick only while the app is visible; the alarm, not the countdown, alerts in the background.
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
    return (endAt - now).coerceAtLeast(0L)
}

/** Running countdown for one exercise; tap to cancel. Shows nothing when no timer runs. */
@Composable
internal fun RestTimerBadge(machineId: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val ends by remember { RestTimer.ends(context) }.collectAsState()
    val endAt = ends[machineId] ?: return
    val remaining = rememberRestRemaining(endAt)
    if (remaining <= 0L) return
    Text(
        "Rest ${formatRestRemaining(remaining)} ✕",
        modifier = modifier.clickable { RestTimer.cancel(context, machineId) }.padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.tertiary,
    )
}

/** The rest timer that ends first, keyed by exercise id; null when none runs. */
@Composable
internal fun nextRestTimer(): Pair<Long, Long>? {
    val context = LocalContext.current
    val ends by remember { RestTimer.ends(context) }.collectAsState()
    return ends.minByOrNull { it.value }?.toPair()
}

/** Banner version: large countdown with the exercise name; tap to cancel. */
@Composable
internal fun BannerRestTimer(machineId: Long, endAt: Long, name: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val remaining = rememberRestRemaining(endAt)
    if (remaining <= 0L) return
    androidx.compose.foundation.layout.Column(
        modifier.clickable { RestTimer.cancel(context, machineId) }.padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Rest ${formatRestRemaining(remaining)} ✕", style = MaterialTheme.typography.titleSmall,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
        Text(name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}
