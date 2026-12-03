package com.gymlog.app

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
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

/** Output types that count as headphones; the end-of-rest beep never plays on the phone speaker. */
internal val HEADPHONE_OUTPUTS: Set<Int> = buildSet {
    add(AudioDeviceInfo.TYPE_WIRED_HEADSET)
    add(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
    add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
    add(AudioDeviceInfo.TYPE_USB_HEADSET)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(AudioDeviceInfo.TYPE_BLE_HEADSET)
}

/**
 * Rest timers run through AlarmManager so they end on time with the app closed or the screen off. The app
 * shows the countdown while it runs; at the end [RestTimerReceiver] plays a short beep, but only when
 * headphones are connected. There is no notification, vibration or screen wake-up.
 */
object RestTimer {
    private const val PREFS = "rest_timer"
    internal const val EXTRA_MACHINE_ID = "machine_id"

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
                removeOldNotificationChannels(context)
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

    fun start(context: Context, machineId: Long, minutes: Int) {
        ends(context)
        val endAt = System.currentTimeMillis() + clampRestMinutes(minutes) * 60_000L
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = alarmIntent(context, machineId)
        // Alarm-clock alarms are the ones Android and phone makers delay least; the others were observed late.
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        if (exact) alarms.setAlarmClock(AlarmManager.AlarmClockInfo(endAt, openApp(context)), pending)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, pending)
        prefs(context).edit().putLong("end_$machineId", endAt).apply()
        ends.value = ends.value + (machineId to endAt)
    }

    fun cancel(context: Context, machineId: Long) {
        context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context, machineId))
        clear(context, machineId)
    }

    internal fun clear(context: Context, machineId: Long) {
        ends(context)
        prefs(context).edit().remove("end_$machineId").apply()
        ends.value = ends.value - machineId
    }

    // One alarm per exercise: the request code is the exercise id, so restarting replaces the old alarm.
    private fun alarmIntent(context: Context, machineId: Long): PendingIntent = PendingIntent.getBroadcast(
        context, machineId.toInt(),
        Intent(context, RestTimerReceiver::class.java).putExtra(EXTRA_MACHINE_ID, machineId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)

    fun headphonesConnected(context: Context): Boolean =
        context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in HEADPHONE_OUTPUTS }

    // Earlier versions posted a notification; remove their channels so nothing stale stays in system settings.
    private fun removeOldNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        listOf("rest_timer_done", "rest_timer_alert").forEach(manager::deleteNotificationChannel)
    }
}

class RestTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val machineId = intent.getLongExtra(RestTimer.EXTRA_MACHINE_ID, -1L)
        if (machineId >= 0) RestTimer.clear(context, machineId)
        if (!RestTimer.headphonesConnected(context)) return
        // A short beep on the media stream, which plays through the connected headphones.
        val tone = try { ToneGenerator(AudioManager.STREAM_MUSIC, 80) } catch (_: RuntimeException) { return }
        tone.startTone(ToneGenerator.TONE_PROP_ACK, 300)
        val pending = goAsync()
        Handler(Looper.getMainLooper()).postDelayed({ tone.release(); pending.finish() }, 600L)
    }
}
