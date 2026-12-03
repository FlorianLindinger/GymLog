package com.gymlog.app.ui

import com.gymlog.app.data.ChartRange
import androidx.compose.ui.graphics.Color

internal enum class BodyVisibility { FOLLOW_GLOBAL, SHOW, HIDE }

internal data class BodyChartSettings(
    val visibility: Map<String, BodyVisibility> = emptyMap(),
    val showGoal: Boolean = true,
    val target: Double? = null,
    val acceptance: Double? = null,
    val targetEnabled: Boolean = false,
    val showTargetLower: Boolean = true,
    val showTargetUpper: Boolean = true,
    val showFit: Boolean = true,
    val averaging: Boolean = false,
    val bins: Int = 20,
    val showRawData: Boolean = true,
    val periodAveraging: Boolean = false,
    val averagePeriodDays: Double = 7.0,
    val averageFractionPercent: Double = 5.0,
    val historyPercentile: Double = 5.0,
    val interval: ChartRange = ChartRange.SIX_MONTHS,
    val customStart: Long? = null,
    val customEnd: Long? = null,
    val globalInterval: Boolean = true,
    val globalFit: Boolean = true,
    val globalAveraging: Boolean = true,
    val globalTarget: Boolean = true,
    val showAllTimeHigh: Boolean = false,
    val showAllTimeLow: Boolean = false,
    val showAllTimeMean: Boolean = false,
    val showHistoryHigh: Boolean = false,
    val showHistoryLow: Boolean = false,
    val showHistoryMean: Boolean = false,
    val highLowFollowPlot: Boolean = false,
    val highLowRange: ChartRange = ChartRange.TWO_MONTHS,
    val highLowStart: Long? = null,
    val highLowEnd: Long? = null,
    val yMin: Double? = null,
    val yMax: Double? = null,
    val showIntervalCount: Boolean = true,
    val showTotalCount: Boolean = true,
    val showMean: Boolean = true,
    val showRange: Boolean = true,
    val globalSummary: Boolean = true,
    val globalHighLow: Boolean = true,
)

internal val bodyVisibilityKeys = listOf("showFit", "showRawData", "periodAveraging", "averaging", "showIntervalCount", "showTotalCount", "showMean", "showRange", "showAllTimeHigh", "showAllTimeLow", "showAllTimeMean", "showHistoryHigh", "showHistoryLow", "showHistoryMean", "showGoal", "showTargetLower", "showTargetUpper")

internal fun bodyVisibilityChoice(settings: BodyChartSettings, key: String, follows: Boolean, localValue: Boolean): BodyVisibility =
    settings.visibility[key] ?: if (follows) BodyVisibility.FOLLOW_GLOBAL else if (localValue) BodyVisibility.SHOW else BodyVisibility.HIDE

private fun bodyVisible(local: BodyChartSettings, key: String, follows: Boolean, localValue: Boolean, globalValue: Boolean): Boolean =
    when (bodyVisibilityChoice(local, key, follows, localValue)) {
        BodyVisibility.FOLLOW_GLOBAL -> globalValue
        BodyVisibility.SHOW -> true
        BodyVisibility.HIDE -> false
    }

private fun bodyTargetVisible(local: BodyChartSettings, global: BodyChartSettings, key: String, localValue: Boolean, globalValue: Boolean): Boolean {
    // Retain legacy flags when there are no individual overrides. Once a target option
    // is overridden, Follow global also respects the global target enable switch.
    val individual = listOf("showGoal", "showTargetLower", "showTargetUpper").any { it in local.visibility }
    return bodyVisible(local, key, local.globalTarget,
        localValue && (!individual || local.targetEnabled), globalValue && (!individual || global.targetEnabled))
}

internal fun readBodySettings(prefs: android.content.SharedPreferences, prefix: String): BodyChartSettings = BodyChartSettings(
    visibility = bodyVisibilityKeys.mapNotNull { key ->
        prefs.getString("${prefix}visibility_$key", null)?.let { saved ->
            runCatching { BodyVisibility.valueOf(saved) }.getOrNull()?.let { key to it }
        }
    }.toMap(),
    showGoal = prefs.getBoolean("${prefix}show_goal", true),
    target = prefs.getString("${prefix}target", null)?.toDoubleOrNull(),
    acceptance = prefs.getString("${prefix}acceptance", null)?.toDoubleOrNull(),
    targetEnabled = prefs.getBoolean("${prefix}target_enabled", prefs.contains("${prefix}target")),
    showTargetLower = prefs.getBoolean("${prefix}target_lower", true),
    showTargetUpper = prefs.getBoolean("${prefix}target_upper", true),
    showFit = prefs.getBoolean("${prefix}fit", true),
    averaging = prefs.getBoolean("${prefix}averaging", false),
    bins = prefs.getInt("${prefix}bins", 20).coerceIn(1, 1000),
    showRawData = prefs.getBoolean("${prefix}show_raw_data", !prefs.getBoolean("${prefix}averaging", false)),
    periodAveraging = prefs.getBoolean("${prefix}period_averaging", false),
    averagePeriodDays = prefs.getString("${prefix}average_period_days", null)?.toDoubleOrNull()
        ?.takeIf { it.isFinite() && it > 0 && it <= 36500 } ?: 7.0,
    averageFractionPercent = prefs.getString("${prefix}average_fraction_percent", null)?.toDoubleOrNull()
        ?.takeIf { it.isFinite() && it > 0 && it <= 100 } ?: (100.0 / prefs.getInt("${prefix}bins", 20).coerceIn(1, 1000)),
    historyPercentile = prefs.getString("${prefix}history_percentile", null)?.toDoubleOrNull()
        ?.takeIf { it.isFinite() && it in 0.0..50.0 } ?: 5.0,
    interval = ChartRange.fromStorage(prefs.getString("${prefix}interval", ChartRange.SIX_MONTHS.storageValue)),
    customStart = prefs.getLong("${prefix}start", 0).takeIf { it > 0 },
    customEnd = prefs.getLong("${prefix}end", 0).takeIf { it > 0 },
    showAllTimeHigh = prefs.getBoolean("${prefix}all_time_high", prefs.getBoolean("${prefix}all_time_high_low", false)),
    showAllTimeLow = prefs.getBoolean("${prefix}all_time_low", prefs.getBoolean("${prefix}all_time_high_low", false)),
    showAllTimeMean = prefs.getBoolean("${prefix}all_time_mean", false),
    showHistoryHigh = prefs.getBoolean("${prefix}history_high", prefs.getBoolean("${prefix}history_high_low", false)),
    showHistoryLow = prefs.getBoolean("${prefix}history_low", prefs.getBoolean("${prefix}history_high_low", false)),
    showHistoryMean = prefs.getBoolean("${prefix}history_mean", false),
    highLowFollowPlot = prefs.getBoolean("${prefix}high_low_follow_plot", false),
    highLowRange = ChartRange.fromStorage(prefs.getString("${prefix}high_low_range", ChartRange.TWO_MONTHS.storageValue)),
    highLowStart = prefs.getLong("${prefix}high_low_start", 0).takeIf { it > 0 },
    highLowEnd = prefs.getLong("${prefix}high_low_end", 0).takeIf { it > 0 },
    globalInterval = prefs.getBoolean("${prefix}global_interval", true),
    globalFit = prefs.getBoolean("${prefix}global_fit", true),
    globalAveraging = prefs.getBoolean("${prefix}global_averaging", true),
    yMin = prefs.getString("${prefix}y_min", null)?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 },
    yMax = prefs.getString("${prefix}y_max", null)?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 },
    // Keep previously configured per-plot targets during migration.
    globalTarget = prefs.getBoolean("${prefix}global_target", !prefs.contains("${prefix}target")),
    showIntervalCount = prefs.getBoolean("${prefix}show_interval_count", true),
    showTotalCount = prefs.getBoolean("${prefix}show_total_count", true),
    showMean = prefs.getBoolean("${prefix}show_mean", true),
    showRange = prefs.getBoolean("${prefix}show_range", true),
    globalSummary = prefs.getBoolean("${prefix}global_summary", true),
    globalHighLow = prefs.getBoolean("${prefix}global_high_low", !prefs.contains("${prefix}all_time_high_low") && !prefs.contains("${prefix}history_high_low")),
)

internal fun saveBodySettings(prefs: android.content.SharedPreferences, prefix: String, value: BodyChartSettings) {
    val visibilityEditor = prefs.edit()
    bodyVisibilityKeys.forEach { key -> visibilityEditor.putString("${prefix}visibility_$key", value.visibility[key]?.name) }
    visibilityEditor.putBoolean("${prefix}show_goal", value.showGoal).apply()
    prefs.edit().putString("${prefix}target", value.target?.toString())
        .putString("${prefix}acceptance", value.acceptance?.toString())
        .putBoolean("${prefix}target_enabled", value.targetEnabled)
        .putBoolean("${prefix}target_lower", value.showTargetLower)
        .putBoolean("${prefix}target_upper", value.showTargetUpper)
        .putString("${prefix}y_min", value.yMin?.toString()).putString("${prefix}y_max", value.yMax?.toString())
        .putBoolean("${prefix}fit", value.showFit).putBoolean("${prefix}averaging", value.averaging)
        .putInt("${prefix}bins", value.bins).putString("${prefix}interval", value.interval.storageValue)
        .putBoolean("${prefix}show_raw_data", value.showRawData).putBoolean("${prefix}period_averaging", value.periodAveraging)
        .putString("${prefix}average_period_days", value.averagePeriodDays.toString())
        .putString("${prefix}average_fraction_percent", value.averageFractionPercent.toString())
        .putString("${prefix}history_percentile", value.historyPercentile.toString())
        .putLong("${prefix}start", value.customStart ?: 0).putLong("${prefix}end", value.customEnd ?: 0)
        .putBoolean("${prefix}all_time_high", value.showAllTimeHigh).putBoolean("${prefix}all_time_low", value.showAllTimeLow)
        .putBoolean("${prefix}history_high", value.showHistoryHigh).putBoolean("${prefix}history_low", value.showHistoryLow)
        .putBoolean("${prefix}all_time_mean", value.showAllTimeMean).putBoolean("${prefix}history_mean", value.showHistoryMean)
        .putBoolean("${prefix}high_low_follow_plot", value.highLowFollowPlot)
        .putString("${prefix}high_low_range", value.highLowRange.storageValue)
        .putLong("${prefix}high_low_start", value.highLowStart ?: 0).putLong("${prefix}high_low_end", value.highLowEnd ?: 0)
        .putBoolean("${prefix}global_interval", value.globalInterval).putBoolean("${prefix}global_fit", value.globalFit)
        .putBoolean("${prefix}global_averaging", value.globalAveraging).putBoolean("${prefix}global_target", value.globalTarget)
        .putBoolean("${prefix}show_interval_count", value.showIntervalCount)
        .putBoolean("${prefix}show_total_count", value.showTotalCount)
        .putBoolean("${prefix}show_mean", value.showMean).putBoolean("${prefix}show_range", value.showRange)
        .putBoolean("${prefix}global_summary", value.globalSummary).putBoolean("${prefix}global_high_low", value.globalHighLow).apply()
}

internal fun resolveBodySettings(local: BodyChartSettings, global: BodyChartSettings): BodyChartSettings = local.copy(
    showFit = bodyVisible(local, "showFit", local.globalFit, local.showFit, global.showFit),
    averaging = bodyVisible(local, "averaging", local.globalAveraging, local.averaging, global.averaging),
    bins = if (local.globalAveraging) global.bins else local.bins,
    showRawData = bodyVisible(local, "showRawData", local.globalAveraging, local.showRawData, global.showRawData),
    periodAveraging = bodyVisible(local, "periodAveraging", local.globalAveraging, local.periodAveraging, global.periodAveraging),
    averagePeriodDays = if (local.globalAveraging) global.averagePeriodDays else local.averagePeriodDays,
    averageFractionPercent = if (local.globalAveraging) global.averageFractionPercent else local.averageFractionPercent,
    historyPercentile = if (local.globalHighLow) global.historyPercentile else local.historyPercentile,
    showGoal = bodyTargetVisible(local, global, "showGoal", local.showGoal, global.showGoal),
    targetEnabled = (if (local.globalTarget) global.targetEnabled else local.targetEnabled) ||
        listOf("showGoal", "showTargetLower", "showTargetUpper").any { local.visibility[it] == BodyVisibility.SHOW },
    showTargetLower = bodyTargetVisible(local, global, "showTargetLower", local.showTargetLower, global.showTargetLower),
    showTargetUpper = bodyTargetVisible(local, global, "showTargetUpper", local.showTargetUpper, global.showTargetUpper),
    showIntervalCount = bodyVisible(local, "showIntervalCount", local.globalSummary, local.showIntervalCount, global.showIntervalCount),
    showTotalCount = bodyVisible(local, "showTotalCount", local.globalSummary, local.showTotalCount, global.showTotalCount),
    showMean = bodyVisible(local, "showMean", local.globalSummary, local.showMean, global.showMean),
    showRange = bodyVisible(local, "showRange", local.globalSummary, local.showRange, global.showRange),
    showAllTimeHigh = bodyVisible(local, "showAllTimeHigh", local.globalHighLow, local.showAllTimeHigh, global.showAllTimeHigh),
    showAllTimeLow = bodyVisible(local, "showAllTimeLow", local.globalHighLow, local.showAllTimeLow, global.showAllTimeLow),
    showAllTimeMean = bodyVisible(local, "showAllTimeMean", local.globalHighLow, local.showAllTimeMean, global.showAllTimeMean),
    showHistoryHigh = bodyVisible(local, "showHistoryHigh", local.globalHighLow, local.showHistoryHigh, global.showHistoryHigh),
    showHistoryLow = bodyVisible(local, "showHistoryLow", local.globalHighLow, local.showHistoryLow, global.showHistoryLow),
    showHistoryMean = bodyVisible(local, "showHistoryMean", local.globalHighLow, local.showHistoryMean, global.showHistoryMean),
    highLowFollowPlot = if (local.globalHighLow) global.highLowFollowPlot else local.highLowFollowPlot,
    highLowRange = if (local.globalHighLow) global.highLowRange else local.highLowRange,
    highLowStart = if (local.globalHighLow) global.highLowStart else local.highLowStart,
    highLowEnd = if (local.globalHighLow) global.highLowEnd else local.highLowEnd,
)

internal fun bodyTargetBand(settings: BodyChartSettings, color: Color): TimeBand? =
    // The whole target band is always drawn when targets are on; the goal/limit switches only decide
    // whether each value extends the automatic Y range.
    settings.target?.takeIf { settings.targetEnabled }?.let { target ->
        TimeBand(target, settings.acceptance ?: 0.0, color, showBoundaries = true,
            axisLower = settings.showTargetLower, axisCenter = settings.showGoal, axisUpper = settings.showTargetUpper)
    }

