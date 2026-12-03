package com.gymlog.app

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Per-exercise rest choice offered when sets are saved. */
data class RestTimerChoice(val minutes: Int, val enabled: Boolean)

internal const val REST_MIN_MINUTES = 1
internal const val REST_MAX_MINUTES = 15
internal const val REST_DEFAULT_MINUTES = 2

internal fun clampRestMinutes(minutes: Int): Int = minutes.coerceIn(REST_MIN_MINUTES, REST_MAX_MINUTES)

/** Remaining time as m:ss, rounded up so the display never shows 0:00 while still running. */
internal fun formatRestRemaining(remainingMillis: Long): String {
    val seconds = ((remainingMillis.coerceAtLeast(0L) + 999L) / 1_000L)
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

/** Active timers that have not ended yet, keyed by exercise id. */
internal fun activeRestTimers(ends: Map<Long, Long>, now: Long): Map<Long, Long> = ends.filterValues { it > now }

/**
 * Rest timers run through AlarmManager so they fire with the app closed or the screen off. When one ends,
 * [RestTimerReceiver] vibrates once lightly, wakes the screen and posts a notification; companion apps
 * such as Huawei Health forward that notification to a paired watch, which then vibrates too.
 */
object RestTimer {
    private const val PREFS = "rest_timer"
    const val CHANNEL_ID = "rest_timer_done"
    internal const val EXTRA_MACHINE_ID = "machine_id"
    internal const val EXTRA_NAME = "name"

    private val ends = MutableStateFlow<Map<Long, Long>>(emptyMap())
    private var loaded = false

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Running timers (exercise id to end time). Loaded from storage on first use, so it survives restarts. */
    fun ends(context: Context): StateFlow<Map<Long, Long>> {
        synchronized(this) {
            if (!loaded) {
                loaded = true
                val stored = prefs(context).all.mapNotNull { (key, value) ->
                    key.removePrefix("end_").takeIf { key.startsWith("end_") }?.toLongOrNull()?.let { id -> (value as? Long)?.let { id to it } }
                }.toMap()
                ends.value = activeRestTimers(stored, System.currentTimeMillis())
            }
        }
        return ends.asStateFlow()
    }

    fun choice(context: Context, machineId: Long): RestTimerChoice = prefs(context).let {
        RestTimerChoice(clampRestMinutes(it.getInt("minutes_$machineId", REST_DEFAULT_MINUTES)), it.getBoolean("enabled_$machineId", false))
    }

    fun saveChoice(context: Context, machineId: Long, choice: RestTimerChoice) {
        prefs(context).edit().putInt("minutes_$machineId", clampRestMinutes(choice.minutes))
            .putBoolean("enabled_$machineId", choice.enabled).apply()
    }

    fun start(context: Context, machineId: Long, name: String, minutes: Int) {
        ends(context)
        val endAt = System.currentTimeMillis() + clampRestMinutes(minutes) * 60_000L
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = alarmIntent(context, machineId, name)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, pending)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, pending)
        prefs(context).edit().putLong("end_$machineId", endAt).apply()
        ends.value = ends.value + (machineId to endAt)
    }

    fun cancel(context: Context, machineId: Long) {
        context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context, machineId, ""))
        clear(context, machineId)
    }

    internal fun clear(context: Context, machineId: Long) {
        ends(context)
        prefs(context).edit().remove("end_$machineId").apply()
        ends.value = ends.value - machineId
    }

    // One alarm per exercise: the request code is the exercise id, so restarting replaces the old alarm.
    private fun alarmIntent(context: Context, machineId: Long, name: String): PendingIntent = PendingIntent.getBroadcast(
        context, machineId.toInt(),
        Intent(context, RestTimerReceiver::class.java).putExtra(EXTRA_MACHINE_ID, machineId).putExtra(EXTRA_NAME, name),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun canNotify(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    internal fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        // High importance so the notification pops up and is forwarded to watches. The phone's own
        // vibration is the single light pulse from the receiver, so the channel itself stays silent.
        val channel = NotificationChannel(CHANNEL_ID, "Rest timer finished", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Shown when a rest timer ends. Enable GymLog in your watch app to feel it on the watch."
            setSound(null, null)
            enableVibration(false)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}

class RestTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val machineId = intent.getLongExtra(RestTimer.EXTRA_MACHINE_ID, -1L)
        val name = intent.getStringExtra(RestTimer.EXTRA_NAME).orEmpty().ifBlank { "Exercise" }
        if (machineId >= 0) RestTimer.clear(context, machineId)
        wakeScreen(context)
        vibrateLightly(context)
        notify(context, machineId, name)
    }

    @Suppress("DEPRECATION")
    private fun wakeScreen(context: Context) {
        val power = context.getSystemService(PowerManager::class.java)
        if (power.isInteractive) return
        // ACQUIRE_CAUSES_WAKEUP turns the screen on without needing a full-screen activity; the lock times
        // out on its own and the normal screen timeout takes over afterwards.
        power.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "GymLog:RestTimer")
            .acquire(5_000L)
    }

    private fun vibrateLightly(context: Context) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
        }
        if (!vibrator.hasVibrator()) return
        val amplitude = if (vibrator.hasAmplitudeControl()) 90 else VibrationEffect.DEFAULT_AMPLITUDE
        vibrator.vibrate(VibrationEffect.createOneShot(180L, amplitude))
    }

    private fun notify(context: Context, machineId: Long, name: String) {
        if (!RestTimer.canNotify(context)) return
        RestTimer.ensureChannel(context)
        val open = PendingIntent.getActivity(context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, RestTimer.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("Rest over")
            .setContentText("Next set: $name")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSilent(false)
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60_000L)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(("rest_" + machineId).hashCode(), notification)
        } catch (_: SecurityException) { }
    }
}
