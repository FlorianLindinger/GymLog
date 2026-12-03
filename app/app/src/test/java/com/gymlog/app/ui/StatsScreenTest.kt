package com.gymlog.app.ui

import com.gymlog.app.data.HistorySet
import com.gymlog.app.data.TrackingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsScreenTest {
    private val zone = ZoneOffset.UTC
    private val firstDate = LocalDate.of(2026, 1, 1)
    private val lastDate = LocalDate.of(2026, 1, 30)

    @Test
    fun hoursPerTrainingOmitsRestDaysAndCombinesAllExercises() {
        val points = trainingHoursPerTraining(
            listOf(
                set("2026-01-04T11:45:00Z"),
                set("2026-01-01T11:30:00Z", machineId = 2),
                set("2026-01-04T11:00:00Z"),
                set("2026-01-01T10:00:00Z"),
            ),
            firstDate, lastDate, zone,
        )

        assertEquals(listOf(1.5, 0.75), points.map(TimeValue::value))
        assertEquals(Instant.parse("2026-01-04T11:45:00Z").toEpochMilli(), points.last().timestamp)
    }

    @Test
    fun overnightSetsRemainOneTraining() {
        val points = trainingHoursPerTraining(
            listOf(set("2026-01-01T23:30:00Z"), set("2026-01-02T01:00:00Z")),
            firstDate, firstDate, zone,
        )

        assertEquals(listOf(1.5), points.map(TimeValue::value))
    }

    @Test
    fun sixOClockBoundaryStartsAnotherTraining() {
        val points = trainingHoursPerTraining(
            listOf(set("2026-01-02T05:30:00Z"), set("2026-01-02T06:30:00Z")),
            firstDate, lastDate, zone,
        )

        assertEquals(listOf(0.0, 0.0), points.map(TimeValue::value))
    }

    @Test
    fun selectedDatesExcludeOtherTrainingsButKeepSingleSetTraining() {
        val points = trainingHoursPerTraining(
            listOf(
                set("2025-12-31T10:00:00Z"),
                set("2026-01-01T10:00:00Z"),
                set("2026-01-30T10:00:00Z"),
                set("2026-01-30T11:00:00Z"),
                set("2026-01-31T10:00:00Z"),
            ),
            firstDate, lastDate, zone,
        )

        assertEquals(listOf(0.0, 1.0), points.map(TimeValue::value))
    }

    private fun set(time: String, machineId: Long = 1L) = HistorySet(
        id = 0L,
        machineId = machineId,
        machineName = "Exercise $machineId",
        trackingMode = TrackingMode.WEIGHT,
        reps = 10,
        weight = 20.0,
        performedAt = Instant.parse(time).toEpochMilli(),
    )

    @Test
    fun selectedRangeMapsToTheClosestFixedStrengthPeriod() {
        assertEquals(com.gymlog.app.data.CcPeriod.FOUR_WEEKS, ccPeriodFor(7))
        assertEquals(com.gymlog.app.data.CcPeriod.TWELVE_WEEKS, ccPeriodFor(90 - 6))
        assertEquals(com.gymlog.app.data.CcPeriod.HALF_YEAR, ccPeriodFor(182))
        assertEquals(com.gymlog.app.data.CcPeriod.YEAR, ccPeriodFor(5_000))
    }

    @Test
    fun gapsCountDaysBetweenDistinctTrainingDates() {
        val d = LocalDate.of(2026, 1, 1)
        assertEquals(listOf(2L, 5L), trainingGaps(listOf(d.plusDays(7), d, d.plusDays(2), d)))
        assertEquals(emptyList<Long>(), trainingGaps(listOf(d)))
    }

    @Test
    fun weeklyHoursAverageWithThePreviousWeekAndFillEmptyWeeks() {
        fun day(date: LocalDate, minutes: Long) = com.gymlog.app.data.DashboardTraining(date, listOf(
            set(date.atTime(10, 0).toInstant(zone).toString()),
            set(date.atTime(10, 0).plusMinutes(minutes).toInstant(zone).toString()),
        ))
        val monday = LocalDate.of(2026, 1, 5)
        val points = weeklyHoursMovingAverage(listOf(day(monday, 120), day(monday.plusWeeks(2), 60)), zone)
        // Week 1: 2 h; week 2 empty -> (2 + 0) / 2; week 3: (0 + 1) / 2.
        assertEquals(listOf(2.0, 1.0, 0.5), points.map(TimeValue::value))
    }
}
