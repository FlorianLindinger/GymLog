package com.gymlog.app.ui

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp

/** Collapsible help topics opened from the menu. */
@Composable
internal fun HelpDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Help & Explanations") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Topics start collapsed so the whole list fits on one screen; tap one to read it.
                var openTopics by remember { mutableStateOf(emptySet<String>()) }
                BodyHint("Tap a topic to expand it.")
                HelpTopic("Volume or strength score", "Volume or strength score" in openTopics, { openTopics = if ("Volume or strength score" in openTopics) openTopics - "Volume or strength score" else openTopics + "Volume or strength score" }) {
                    Text("Choose Use strength score instead of volume with the switch in Menu. Tap its outlined label for details. " + TRAINING_METRIC_EXPLANATION)
                }
                HelpTopic("Progress Warnings & Overrides", "Progress Warnings & Overrides" in openTopics, { openTopics = if ("Progress Warnings & Overrides" in openTopics) openTopics - "Progress Warnings & Overrides" else openTopics + "Progress Warnings & Overrides" }) {
                    Text("Warnings show days without a kg increase (default 60 days) and growth in all-set strength score. The trend fits a straight line through every training day within the last X days, including today (default 60 days), and reports its change from the first to the latest day, so a single unusual day does not decide the warning. The Menu metric switch only changes charts and entry summaries. Blank or 0 disables the corresponding warning; either a blank/0 window or minimum percentage disables the trend warning. At least 2 training days in that period are needed.")
                    Text("Every exercise has Progress Warnings in its details. Follow global warning settings uses future global changes. Turn it off for custom thresholds. Trend warnings always use the all-set strength score formula; there is no per-exercise metric setting. Blank custom fields disable warnings rather than inheriting global values. Warnings apply to weight exercises.")
                }
                HelpTopic("Exercise Ordering & Outlines", "Exercise Ordering & Outlines" in openTopics, { openTopics = if ("Exercise Ordering & Outlines" in openTopics) openTopics - "Exercise Ordering & Outlines" else openTopics + "Exercise Ordering & Outlines" }) {
                    Text("Open Exercise Order from Menu. The current exercise stays first with a blue outline. Auto groups unfinished exercises into four configurable color bins. All distinct exercises in this training contribute with decreasing influence (neutral regions: 100%, 50%, 25%, 12.5%, then a 10% floor). Planning factors keep biceps/triceps overlap slightly longer (1.1), quads/hamstrings slightly shorter (0.9), core/abs 20% slower to recover (factor 1.25), and other regions neutral (1.0). These are heuristics, not measured recovery times. Preset Core/abs percentages are 50% higher; saved profiles keep their editable percentages, without dividing by exercise count. By default yesterday adds 40% per exercise, two days ago 20%, and three days ago 10%; change these in Exercise Order (0 turns a day off). Contributions from exercises across all plans, including hidden exercises, accumulate once per training day without order weighting. The score uses the strongest intensity-weighted region, so adding regions cannot dilute an existing clash. Choose the green/yellow/orange/red boundaries in Exercise Order. Defaults switch at 25%, 50% and 75%; Auto priority and warning/frequency bias stay within those color groups. Completed exercises have no overlap outline. Missing profiles count as zero overlap, so green can also mean an unconfigured profile.")
                    Text("Within each overlap bin, higher Auto priority comes first (+ moves earlier, - moves later), then a small combined boost for one or two active warnings and fewer recent training days. The frequency boost is capped and disappears after three training days in the last two calendar months. Unfinished manual top and bottom use your arrow order; completed exercises follow from first to last done. Exercises across all plans, including hidden exercises, contribute recent training context.")
                }
                HelpTopic("Body Regions & Colors", "Body Regions & Colors" in openTopics, { openTopics = if ("Body Regions & Colors" in openTopics) openTopics - "Body Regions & Colors" else openTopics + "Body Regions & Colors" }) {
                    Text("Choose L (25%), M (50%), H (100%), or type a custom region percentage in exercise details. Zero removes the region. Marker widths follow the percentage. Preset Core/abs values are 50% higher; existing saved profiles are unchanged. English/German exercise suggestions provide editable starting profiles. These are planning estimates, not recovery measurements. The body-region guide's Show/Hide choice is remembered for every exercise, even when profile edits are cancelled.")
                }
                HelpTopic("Training Days & Time", "Training Days & Time" in openTopics, { openTopics = if ("Training Days & Time" in openTopics) openTopics - "Training Days & Time" else openTopics + "Training Days & Time" }) {
                    Text("A training day runs from 06:00 to 05:59 the next day. The overview timer estimates your training duration and becomes completed after 30 minutes without an entry when the estimated duration at the last entry is under one hour; otherwise after 10 minutes. Stats duration uses the first and last recorded entry; a single entry has 0 minutes between them. Overview history shows minutes without a suffix; Lv. means level, and W means watts.")
                }
                HelpTopic("Stats", "Stats" in openTopics, { openTopics = if ("Stats" in openTopics) openTopics - "Stats" else openTopics + "Stats" }) {
                    Text("Stats is one page with numbered cards (#1, #2, ...), so you can name single items. Everything follows the selected range and the hidden-exercise switch, compared with the equal period before. Cards marked last N wk use the closest 4, 12, 26 or 52 weeks; muscle balance always uses the last 4 weeks. Cards with a ? explain their calculation; How measured lists the general rules.")
                    Text("The strength explorer uses all-set strength score, while level and watts use estimated intensity for a 10-minute effort. The Riegel-style estimate is intensity x (minutes / 10)^0.06, taking the best entry. This is a fixed heuristic, not a fitted model; level comparisons assume a linear scale on the same machine. Level changes are estimated level steps, not percentages. Tap the exercise chart's metric legend for its mode-specific calculation and limitations. Level and watt charts show the estimated 10-minute measure on the left and recorded intensity on the right; minutes use an independent, unlabelled scale across the plot height with no trend fit. New settings default to Strength score; saved choices are preserved.")
                    Text("Weight-increase counters compare recorded training loads; editing the next weight alone does not count. A higher next-session weight hides the days-without-increase warning until you log it or revert it; the recorded-history counter and Strength score trend stay unchanged.")
                }
                HelpTopic("Body Plot Settings", "Body Plot Settings" in openTopics, { openTopics = if ("Body Plot Settings" in openTopics) openTopics - "Body Plot Settings" else openTopics + "Body Plot Settings" }) {
                    Text("Body Settings controls global plot defaults. Order and hide plots saves your plot order and visibility; reset restores Weight, Muscle Mass, Fat Mass, Fat %, then Muscle Mass %. Tap an individual plot for overrides; Follow global switches choose which settings inherit future global changes. Raw data and two trailing moving averages can be toggled independently: one uses a period in days, the other a percentage of the displayed interval. Both averages can be overlaid. Fits use original measurements. Blank Y-axis limits use automatic scaling. Targets and acceptance ranges belong to each plot; the global target switches control visibility. The goal and acceptance band are always drawn where they fit the Y-axis; Fit Y-axis to goal, goal - acceptance and goal + acceptance only decide whether the automatic Y-axis stretches to include each value.")
                }
                HelpTopic("Body Reference Lines", "Body Reference Lines" in openTopics, { openTopics = if ("Body Reference Lines" in openTopics) openTopics - "Body Reference Lines" else openTopics + "Body Reference Lines" }) {
                    Text("Blue marks raw data, white the fixed-period moving average, pink the interval-fraction moving average, yellow the fit, green the target, purple all-time low/mean/high and orange history references. Reference text names All-time or the history interval, such as 8wk history. Each reference has its own visibility switch; means are dashed. History low/high default to the 5th/95th percentiles; choose a cutoff from 0 to 50%. A nonzero cutoff appears in the labels; 0 uses exact low/high. All-time records remain exact. History can follow the plot interval or use a separate window. Means and fits always use raw measurements.")
                }
                HelpTopic("Health Connect", "Health Connect" in openTopics, { openTopics = if ("Health Connect" in openTopics) openTopics - "Health Connect" else openTopics + "Health Connect" }) {
                    Text("Sync Health Connect is at the top of Body Settings, with status and last sync time. Body syncs on entry, on returning to the foreground, and every minute while visible, using existing permissions. Its refresh timer stops when you leave Body or background the app. Outside Body, automatic refresh on resume reuses a successful sync for 15 minutes. The Settings button requests a fresh sync and can request permissions. Body data and plot settings are independent of training plans.")
                }
                HelpTopic("History, Hidden Exercises & Undo", "History, Hidden Exercises & Undo" in openTopics, { openTopics = if ("History, Hidden Exercises & Undo" in openTopics) openTopics - "History, Hidden Exercises & Undo" else openTopics + "History, Hidden Exercises & Undo" }) {
                    Text("Calendar & History lets you edit or delete individual entries, an exercise's day or a whole training day. Hiding an exercise retains its records; use Show hidden exercises to find it again. When an Undo message appears after a deletion, tap Undo while it is visible to restore the data.")
                }
                HelpTopic("Backups", "Backups" in openTopics, { openTopics = if ("Backups" in openTopics) openTopics - "Backups" else openTopics + "Backups" }) {
                    Text("Data, Backup & Sync provides JSON export and restore. Restoring replaces the current workout data. Backups preserve exercise warning overrides, trend visibility, rep-wheel layouts and the Volume/Strength score choice. Undo is offered only after a successful backup restore; cancelling the file picker leaves data unchanged. Export a backup before moving devices or replacing data.")
                }
                HelpTopic("Charts", "Charts" in openTopics, { openTopics = if ("Charts" in openTopics) openTopics - "Charts" else openTopics + "Charts" }) {
                    Text("Tap a point in any chart to see its date and exact value; when several series share that moment, each value is shown in its series color. Tap the point again to hide it. Taps away from points still open the plot settings or enlarge the chart as before.")
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

@Composable
private fun BodyHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** One collapsible help entry: a tappable header with a chevron, and its explanation when open. */
@Composable
private fun HelpTopic(title: String, expanded: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(if (expanded) "▴" else "▾", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (expanded) {
                content()
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

