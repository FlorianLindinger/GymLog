package com.gymlog.app.ui

import com.gymlog.app.data.ChartRange
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal data class TimeValue(val timestamp: Long, val value: Double)

internal enum class PlotAxis { LEFT, RIGHT, INDEPENDENT }

internal data class TimeSeries(
    val points: List<TimeValue>,
    val color: Color,
    val axis: PlotAxis = PlotAxis.LEFT,
    val strokeWidth: Float = 3.5f,
    val pointRadius: Float = 4.5f,
    val dashed: Boolean = false,
    val showPoints: Boolean = true,
)

internal data class TimeBand(
    val center: Double, val tolerance: Double, val color: Color, val dashed: Boolean = false,
    val showLower: Boolean = true, val showUpper: Boolean = true, val showBoundaries: Boolean = false,
    val showCenter: Boolean = true,
    // Which drawn values may extend the automatic Y range. A drawn value that is excluded here is still
    // painted when it falls inside the range set by the data and other values, and clipped otherwise.
    val axisLower: Boolean = showLower, val axisCenter: Boolean = showCenter, val axisUpper: Boolean = showUpper,
) {
    fun axisValues(): List<Double> = buildList {
        if (showLower && axisLower) add(center - tolerance)
        if (showCenter && axisCenter) add(center)
        if (showUpper && axisUpper) add(center + tolerance)
    }
}

internal data class ChartWindow(
    val durationMillis: Long?,
    val endMillis: Long? = null,
    val startMillis: Long? = null,
    val key: Any,
)

internal data class VisibleTimeRange(val start: Long, val end: Long) {
    val duration: Long get() = (end - start).coerceAtLeast(1L)
}

internal fun calculateVisibleTimeRange(dataStart: Long, dataEnd: Long, window: ChartWindow): VisibleTimeRange {
    if (window.startMillis != null && window.endMillis != null) {
        return VisibleTimeRange(
            minOf(window.startMillis, window.endMillis - 1L),
            maxOf(window.startMillis + 1L, window.endMillis),
        )
    }
    if (window.durationMillis == null) return VisibleTimeRange(dataStart, maxOf(dataStart + 1L, dataEnd))
    val end = window.endMillis ?: dataEnd
    return VisibleTimeRange(end - window.durationMillis.coerceAtLeast(1L), end)
}

/** Clip line segments at both edges, including a segment whose two recorded points are outside. */
internal fun pointsInWindow(points: List<TimeValue>, range: VisibleTimeRange): List<TimeValue> {
    val visible = points.filter { it.timestamp in range.start..range.end }
    val previous = points.lastOrNull { it.timestamp < range.start }
    val next = points.firstOrNull { it.timestamp > range.end }
    fun boundary(time: Long, before: TimeValue, after: TimeValue): TimeValue {
        val fraction = (time - before.timestamp).toDouble() / (after.timestamp - before.timestamp)
        return TimeValue(time, before.value + (after.value - before.value) * fraction)
    }
    return buildList {
        val first = visible.firstOrNull() ?: next
        if (previous != null && first != null && first.timestamp > range.start)
            add(boundary(range.start, previous, first))
        addAll(visible)
        val last = visible.lastOrNull() ?: previous
        if (next != null && last != null && last.timestamp < range.end)
            add(boundary(range.end, last, next))
    }
}

internal fun trendTimeSeries(
    points: List<TimeValue>,
    color: Color,
    axis: PlotAxis,
    window: ChartWindow? = null,
): TimeSeries {
    val sorted = points.sortedBy(TimeValue::timestamp)
    val range = window?.let {
        sorted.firstOrNull()?.let { first -> calculateVisibleTimeRange(first.timestamp, sorted.last().timestamp, it) }
    }
    val fittedPoints = range?.let { selected -> sorted.filter { it.timestamp in selected.start..selected.end } } ?: sorted
    if (fittedPoints.size < 2) return TimeSeries(emptyList(), color, axis, showPoints = false)
    val origin = fittedPoints.first().timestamp
    val x = fittedPoints.map { (it.timestamp - origin) / DAY_MILLIS_SHARED.toDouble() }
    val meanX = x.average()
    val meanY = fittedPoints.map(TimeValue::value).average()
    val denominator = x.sumOf { value -> (value - meanX) * (value - meanX) }
    if (denominator == 0.0) return TimeSeries(emptyList(), color, axis, showPoints = false)
    val slope = fittedPoints.indices.sumOf { index ->
        (x[index] - meanX) * (fittedPoints[index].value - meanY)
    } / denominator
    val intercept = meanY - slope * meanX
    val lineTimes = range?.let { listOf(it.start, it.end) }
        ?: listOf(fittedPoints.first().timestamp, fittedPoints.last().timestamp)
    return TimeSeries(
        points = lineTimes.map { timestamp ->
            TimeValue(timestamp, intercept + slope * (timestamp - origin) / DAY_MILLIS_SHARED.toDouble())
        },
        color = color.copy(alpha = 0.62f),
        axis = axis,
        strokeWidth = 2.5f,
        dashed = true,
        showPoints = false,
    )
}

internal fun chartWindowDuration(window: ChartRange): Long? {
    val days = when (window) {
        ChartRange.ONE_WEEK -> 7L
        ChartRange.TWO_WEEKS -> 14L
        ChartRange.THREE_WEEKS -> 21L
        ChartRange.ONE_MONTH -> 30L
        ChartRange.TWO_MONTHS -> 61L
        ChartRange.THREE_MONTHS -> 91L
        ChartRange.FOUR_MONTHS -> 122L
        ChartRange.SIX_MONTHS -> 183L
        ChartRange.ONE_YEAR -> 365L
        ChartRange.TWO_YEARS -> 730L
        ChartRange.THREE_YEARS -> 1_095L
        ChartRange.FIVE_YEARS -> 1_825L
        ChartRange.ALL, ChartRange.CUSTOM -> return null
    }
    return days * DAY_MILLIS_SHARED
}

@Composable
internal fun ChartRangeControls(
    selectedWindow: ChartRange,
    showTrend: Boolean,
    onWindowSelected: (ChartRange) -> Unit,
    onCustomSelected: () -> Unit,
    onTrendSelected: () -> Unit,
    modifier: Modifier = Modifier,
    trendLabel: String = "Trend",
    showTrendControl: Boolean = true,
    rangeLabel: (ChartRange) -> String = { it.storageValue },
    showExtendedYearRanges: Boolean = true,
) {
    val rows = listOf(
        listOf(ChartRange.ONE_WEEK, ChartRange.TWO_WEEKS, ChartRange.THREE_WEEKS, ChartRange.ONE_MONTH, ChartRange.TWO_MONTHS, ChartRange.THREE_MONTHS, ChartRange.FOUR_MONTHS),
        buildList<ChartRange?> {
            addAll(listOf(ChartRange.SIX_MONTHS, ChartRange.ONE_YEAR, ChartRange.TWO_YEARS))
            if (showExtendedYearRanges) {
                add(ChartRange.THREE_YEARS)
                if (!showTrendControl) add(ChartRange.FIVE_YEARS)
            }
            addAll(listOf(ChartRange.ALL, ChartRange.CUSTOM))
            if (showTrendControl) add(null)
        },
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { range ->
                    val selected = if (range == null) showTrend else selectedWindow == range
                    val label = when (range) {
                        ChartRange.ALL -> "All"
                        ChartRange.CUSTOM -> "Custom"
                        null -> trendLabel
                        else -> rangeLabel(range)
                    }
                    if (range == null && !showTrendControl) Spacer(Modifier.weight(1f)) else Text(
                        text = label,
                        modifier = Modifier.weight(1f)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                                RoundedCornerShape(7.dp),
                            )
                            .clickable {
                                when (range) {
                                    ChartRange.CUSTOM -> onCustomSelected()
                                    null -> onTrendSelected()
                                    else -> onWindowSelected(range)
                                }
                            }
                            .padding(vertical = 6.dp),
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        softWrap = false,
                        style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartAxisLabels(
    range: AxisRange,
    color: Color,
    width: Dp,
    height: Dp,
    endAligned: Boolean,
) {
    Box(
        Modifier.width(width).height(height),
    ) {
        range.ticks.forEach { tick ->
            Text(formatChartAxisValue(tick), color = color, maxLines = 1, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.fillMaxWidth().layout { measurable, constraints ->
                    val label = measurable.measure(constraints.copy(minHeight = 0))
                    layout(label.width, constraints.maxHeight) {
                        val y = CHART_INSET + (range.max - tick) / range.span * (constraints.maxHeight - CHART_INSET * 2) - label.height / 2f
                        label.placeRelative(0, y.roundToInt())
                    }
                },
                textAlign = if (endAligned) TextAlign.End else TextAlign.Start)
        }
    }
}

@Composable
private fun ChartDateLabels(start: Long, end: Long, width: Dp) {
    Box(Modifier.width(width).height(20.dp)) {
        Text(formatChartDate(start), Modifier.align(Alignment.TopStart), maxLines = 1, style = MaterialTheme.typography.labelSmall)
        Text(formatChartDate(start + (end - start) / 2L), Modifier.align(Alignment.TopCenter), maxLines = 1, style = MaterialTheme.typography.labelSmall)
        Text(formatChartDate(end), Modifier.align(Alignment.TopEnd), maxLines = 1, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun BodyDateLabels(labels: List<TimeAxisLabel>, range: VisibleTimeRange, width: Dp) {
    Box(Modifier.width(width).height(20.dp)) {
        labels.forEach { label ->
            Text(label.text, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.layout { measurable, constraints ->
                    val text = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    layout(constraints.maxWidth, text.height) {
                        val x = (label.timestamp - range.start).toDouble() / range.duration * constraints.maxWidth - text.width / 2.0
                        text.placeRelative(x.roundToInt().coerceIn(0, (constraints.maxWidth - text.width).coerceAtLeast(0)), 0)
                    }
                })
        }
    }
}

private const val CHART_INSET = 6f

/** A recorded point a tap can select: which series it belongs to and where it is drawn. */
internal data class ChartPointPosition(val seriesIndex: Int, val point: TimeValue, val position: Offset)

/** Nearest drawn point within [maxDistance] pixels of [tap], or null so the tap can fall through. */
internal fun nearestChartPoint(tap: Offset, candidates: List<ChartPointPosition>, maxDistance: Float): ChartPointPosition? =
    candidates.minByOrNull { (it.position - tap).getDistanceSquared() }
        ?.takeIf { (it.position - tap).getDistance() <= maxDistance }
private const val DAY_MILLIS_SHARED = 24L * 60L * 60L * 1000L

@Composable
internal fun TimeWindowChart(
    series: List<TimeSeries>,
    window: ChartWindow,
    modifier: Modifier = Modifier,
    bands: List<TimeBand> = emptyList(),
    leftColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    rightColor: Color? = null,
    height: Dp = 132.dp,
    compactYAxis: Boolean = false,
    yMin: Double? = null,
    yMax: Double? = null,
    bodyCalendarLabels: Boolean = false,
    mirrorLeftTicksOnRight: Boolean = false,
    matchWeightSteps: Boolean = false,
) {
    val sortedSeries = remember(series) { series.map { item -> item.copy(points = item.points.sortedBy(TimeValue::timestamp)) } }
    val allPoints = remember(sortedSeries) { sortedSeries.flatMap(TimeSeries::points) }
    if (allPoints.isEmpty() && bands.isEmpty()) return
    val dataStart = allPoints.minOfOrNull(TimeValue::timestamp) ?: window.startMillis ?: window.endMillis ?: 0L
    val dataEnd = allPoints.maxOfOrNull(TimeValue::timestamp) ?: window.endMillis ?: dataStart + 1L
    val visibleRange = calculateVisibleTimeRange(dataStart, dataEnd, window)
    val visibleStart = visibleRange.start
    val visibleEnd = visibleRange.end
    val ordinaryTicks = remember(visibleRange, bodyCalendarLabels) { if (bodyCalendarLabels) emptyList() else calendarTimeTicks(visibleRange) }
    val visibleSeries = remember(sortedSeries, visibleRange) { sortedSeries.map { it.copy(points = pointsInWindow(it.points, visibleRange)) } }
    val recordedPoints = remember(sortedSeries, visibleRange) { sortedSeries.map { item -> item.points.filter { it.timestamp in visibleRange.start..visibleRange.end } } }
    fun visibleValues(axis: PlotAxis) = visibleSeries.filter { it.axis == axis }
        .flatMap { it.points }
        .map(TimeValue::value)
    val bandValues = remember(bands) { bands.flatMap { it.axisValues() } }
    val leftRange = remember(visibleSeries, bandValues, compactYAxis, yMin, yMax) { chartAxisRange(visibleValues(PlotAxis.LEFT) + bandValues, compactYAxis, yMin, yMax) }
    val rightRange = remember(visibleSeries, sortedSeries, matchWeightSteps) {
        val values = visibleValues(PlotAxis.RIGHT)
        if (matchWeightSteps) weightChartAxisRange(values,
            sortedSeries.filter { it.axis == PlotAxis.RIGHT && it.showPoints }.flatMap { it.points }.map { it.value })
        else chartAxisRange(values)
    }
    val independentRange = remember(visibleSeries) { chartAxisRange(visibleValues(PlotAxis.INDEPENDENT)) }
    val leftMinor = remember(leftRange) { minorChartTicks(leftRange) }
    val rightMinor = remember(rightRange) { minorChartTicks(rightRange) }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(9f, 7f)) }
    val hasRightAxis = rightColor != null && sortedSeries.any { it.axis == PlotAxis.RIGHT }
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.72f)
    val xAxisColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.95f)
    val leftAxisColor = leftColor.copy(alpha = 0.95f)
    val rightAxisColor = (rightColor ?: xAxisColor).copy(alpha = 0.95f)
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val axisLabelStyle = MaterialTheme.typography.labelSmall
    val compactLabelWidth = remember(leftRange, textMeasurer, density, axisLabelStyle) {
        with(density) {
            leftRange.ticks.maxOf { textMeasurer.measure(formatChartAxisValue(it), axisLabelStyle,
                softWrap = false, maxLines = 1).size.width }.toDp() + 2.dp
        }
    }

    // Selected point (series index, timestamp); cleared when the visible data changes.
    var selected by remember(visibleSeries, visibleRange) { mutableStateOf<Pair<Int, Long>?>(null) }
    val tapRadius = with(density) { 28.dp.toPx() }
    val tooltipBackground = MaterialTheme.colorScheme.inverseSurface
    val tooltipText = MaterialTheme.colorScheme.inverseOnSurface

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val labelWidth = if (compactYAxis) compactLabelWidth else 34.dp
        val labelGap = if (compactYAxis) 1.dp else 3.dp
        val tickWidth = if (compactYAxis) 4.dp else 6.dp
        val rightLabelWidth = if (hasRightAxis) 34.dp else if (mirrorLeftTicksOnRight) labelWidth else 0.dp
        val rightLabelGap = if (hasRightAxis || mirrorLeftTicksOnRight) labelGap else 0.dp
        val rightTickWidth = if (hasRightAxis || mirrorLeftTicksOnRight) tickWidth else 0.dp
        val plotWidth = (
            maxWidth - labelWidth - labelGap - tickWidth - rightTickWidth - rightLabelGap - rightLabelWidth
        ).coerceAtLeast(1.dp)
        val fontScale = LocalDensity.current.fontScale
        val timeAxis = remember(visibleRange, plotWidth, fontScale, bodyCalendarLabels) {
            if (bodyCalendarLabels) bodyTimeAxis(visibleRange, plotWidth.value, fontScale) else null
        }
        val calendarTicks = timeAxis?.ticks ?: ordinaryTicks
        Column {
            Row {
                ChartAxisLabels(leftRange, leftColor, labelWidth, height, true)
                Box(Modifier.width(labelGap))
                Canvas(Modifier.width(tickWidth).height(height)) {
                    leftMinor.forEach { tick ->
                        val y = CHART_INSET + ((leftRange.max - tick) / leftRange.span).toFloat() * (size.height - CHART_INSET * 2f)
                        drawLine(leftAxisColor.copy(alpha = .55f), Offset(size.width, y), Offset(size.width * .5f, y), strokeWidth = 1.6f)
                    }
                    leftRange.ticks.forEach { tick ->
                        val y = CHART_INSET + ((leftRange.max - tick) / leftRange.span).toFloat() * (size.height - CHART_INSET * 2f)
                        drawLine(leftAxisColor, Offset(size.width, y), Offset(0f, y), strokeWidth = 3.5f)
                    }
                }
                fun axisRangeOf(item: TimeSeries) = when (item.axis) {
                    PlotAxis.LEFT -> leftRange
                    PlotAxis.RIGHT -> rightRange
                    PlotAxis.INDEPENDENT -> independentRange
                }
                Box(Modifier.width(plotWidth).height(height).testTag("chart_plot").pointerInput(visibleSeries, recordedPoints, visibleRange, leftRange, rightRange, independentRange) {
                    // Only a tap close to a recorded point is consumed; any other tap reaches the parent,
                    // so cards that open settings or enlarge the chart keep working.
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                        if ((up.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                        val width = size.width.toFloat()
                        val plotHeight = size.height.toFloat()
                        val candidates = visibleSeries.flatMapIndexed { index, item ->
                            if (!item.showPoints) emptyList() else recordedPoints[index].map { point ->
                                val range = axisRangeOf(item)
                                ChartPointPosition(index, point, Offset(
                                    ((point.timestamp - visibleStart).toDouble() / visibleRange.duration * width).toFloat(),
                                    plotHeight - CHART_INSET - ((point.value - range.min) / range.span).toFloat() * (plotHeight - CHART_INSET * 2f)))
                            }
                        }
                        val hit = nearestChartPoint(up.position, candidates, tapRadius)
                        val key = hit?.let { it.seriesIndex to it.point.timestamp }
                        if (hit != null) {
                            up.consume()
                            selected = if (selected == key) null else key
                        } else selected = null
                    }
                }) {
                    Canvas(Modifier.fillMaxSize()) {
                        leftRange.ticks.forEach { tick ->
                            val y = CHART_INSET + ((leftRange.max - tick) / leftRange.span).toFloat() * (size.height - CHART_INSET * 2f)
                            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.2f)
                        }
                        calendarTicks.forEach { tick ->
                            val x = ((tick.timestamp - visibleStart).toDouble() / visibleRange.duration * size.width).toFloat()
                            drawLine(gridColor.copy(alpha = if (tick.major) 0.72f else if (timeAxis?.monthly == true) .45f else 0.28f), Offset(x, 0f), Offset(x, size.height), strokeWidth = if (tick.major) 2.2f else 1f)
                        }
                        drawRect(xAxisColor, style = Stroke(width = 2.6f))
                    }
                    Canvas(Modifier.fillMaxSize()) {
                        fun x(timestamp: Long) =
                            ((timestamp - visibleStart).toDouble() / visibleRange.duration * size.width).toFloat()
                        fun y(value: Double, range: AxisRange) = size.height - CHART_INSET -
                            ((value - range.min) / range.span).toFloat() * (size.height - CHART_INSET * 2f)
                        clipRect(top = CHART_INSET, bottom = size.height - CHART_INSET) {
                            bands.forEach { band ->
                                val top = y(band.center + if (band.showUpper) band.tolerance else 0.0, leftRange)
                                val bottom = y(band.center - if (band.showLower) band.tolerance else 0.0, leftRange)
                                if (band.tolerance > 0.0 && (band.showLower || band.showUpper)) drawRect(
                                    band.color.copy(alpha = 0.16f),
                                    Offset(0f, top),
                                    Size(size.width, (bottom - top).coerceAtLeast(1f)),
                                )
                                if (band.showCenter) drawLine(
                                    band.color,
                                    Offset(0f, y(band.center, leftRange)),
                                    Offset(size.width, y(band.center, leftRange)),
                                    strokeWidth = 3.2f,
                                    pathEffect = if (band.dashed) dashEffect else null,
                                )
                                if (band.showBoundaries && (band.tolerance > 0.0 || !band.showCenter)) {
                                    val limits = buildList {
                                        if (band.showLower) add(band.center - band.tolerance)
                                        if (band.showUpper) add(band.center + band.tolerance)
                                    }
                                    limits.forEach { limit ->
                                        drawLine(band.color, Offset(0f, y(limit, leftRange)), Offset(size.width, y(limit, leftRange)),
                                            strokeWidth = 2f, pathEffect = dashEffect)
                                    }
                                }
                            }
                            visibleSeries.forEachIndexed { index, item ->
                                val axisRange = when (item.axis) {
                                    PlotAxis.LEFT -> leftRange
                                    PlotAxis.RIGHT -> rightRange
                                    PlotAxis.INDEPENDENT -> independentRange
                                }
                                val visibleData = recordedPoints[index]
                                val points = item.points.map { Offset(x(it.timestamp), y(it.value, axisRange)) }
                                points.zipWithNext().forEach { (start, end) ->
                                    drawLine(
                                        item.color,
                                        start,
                                        end,
                                        strokeWidth = item.strokeWidth,
                                        cap = StrokeCap.Round,
                                        pathEffect = if (item.dashed) {
                                            dashEffect
                                        } else {
                                            null
                                        },
                                    )
                                }
                                if (item.showPoints) visibleData.forEach {
                                    drawCircle(item.color, item.pointRadius, Offset(x(it.timestamp), y(it.value, axisRange)))
                                }
                            }
                        }
                        selected?.let { (_, timestamp) ->
                            val guideX = x(timestamp)
                            drawLine(xAxisColor.copy(alpha = .6f), Offset(guideX, 0f), Offset(guideX, size.height), strokeWidth = 1.5f, pathEffect = dashEffect)
                            visibleSeries.forEachIndexed { index, item ->
                                if (!item.showPoints) return@forEachIndexed
                                recordedPoints[index].filter { it.timestamp == timestamp }.forEach { point ->
                                    val center = Offset(guideX, y(point.value, axisRangeOf(item)))
                                    drawCircle(item.color, item.pointRadius + 5f, center, style = Stroke(width = 3f))
                                }
                            }
                        }
                    }
                    selected?.let { (_, timestamp) ->
                        // Every point-series value recorded at the same moment, in its own series color.
                        val values = visibleSeries.mapIndexedNotNull { index, item ->
                            if (!item.showPoints) null else recordedPoints[index].firstOrNull { it.timestamp == timestamp }?.let { item.color to it.value }
                        }
                        val onLeftHalf = (timestamp - visibleStart).toDouble() / visibleRange.duration < 0.5
                        Column(
                            Modifier.align(if (onLeftHalf) Alignment.TopEnd else Alignment.TopStart).padding(4.dp).widthIn(max = 180.dp)
                                .background(tooltipBackground.copy(alpha = .92f), RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 4.dp),
                        ) {
                            Text(formatChartPointTime(timestamp), style = MaterialTheme.typography.labelSmall, color = tooltipText)
                            values.forEach { (color, value) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.width(8.dp).height(8.dp).background(color, RoundedCornerShape(4.dp)))
                                    Text(" ${formatChartAxisValue(value)}", style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold, color = tooltipText)
                                }
                            }
                        }
                    }
                }
                if (hasRightAxis || mirrorLeftTicksOnRight) {
                    val tickRange = if (hasRightAxis) rightRange else leftRange
                    val minorTicks = if (hasRightAxis) rightMinor else leftMinor
                    val tickColor = if (hasRightAxis) rightAxisColor else leftAxisColor
                    Canvas(Modifier.width(rightTickWidth).height(height)) {
                        minorTicks.forEach { tick ->
                            val y = CHART_INSET + ((tickRange.max - tick) / tickRange.span).toFloat() * (size.height - CHART_INSET * 2f)
                            drawLine(tickColor.copy(alpha = .55f), Offset(0f, y), Offset(size.width * .5f, y), strokeWidth = 1.6f)
                        }
                        tickRange.ticks.forEach { tick ->
                            val y = CHART_INSET + ((tickRange.max - tick) / tickRange.span).toFloat() * (size.height - CHART_INSET * 2f)
                            drawLine(tickColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 3.5f)
                        }
                    }
                }
                if (hasRightAxis || mirrorLeftTicksOnRight) {
                    Box(Modifier.width(rightLabelGap))
                    ChartAxisLabels(if (hasRightAxis) rightRange else leftRange,
                        if (hasRightAxis) rightColor!! else leftColor, rightLabelWidth, height, false)
                }
            }
            Row {
                Box(Modifier.width(labelWidth + labelGap + tickWidth))
                Column {
                    Canvas(Modifier.width(plotWidth).height(8.dp)) {
                        calendarTicks.forEach { tick ->
                            val x = ((tick.timestamp - visibleStart).toDouble() / visibleRange.duration * size.width).toFloat()
                            drawLine(xAxisColor, Offset(x, 0f), Offset(x, if (tick.major) size.height else size.height * 0.5f),
                                strokeWidth = if (tick.major) 3.2f else 1.8f)
                        }
                    }
                    if (timeAxis != null) BodyDateLabels(timeAxis.labels, visibleRange, plotWidth)
                    else ChartDateLabels(visibleStart, visibleEnd, plotWidth)
                }
            }
        }
    }
}

/** Date of a tapped point, with the time of day unless it is a whole-day point (local midnight). */
internal fun formatChartPointTime(timestamp: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
    val local = java.time.Instant.ofEpochMilli(timestamp).atZone(zone)
    val pattern = if (local.toLocalTime() == java.time.LocalTime.MIDNIGHT) "EEE d MMM yyyy" else "EEE d MMM yyyy, HH:mm"
    return local.format(java.time.format.DateTimeFormatter.ofPattern(pattern, java.util.Locale.ENGLISH))
}
