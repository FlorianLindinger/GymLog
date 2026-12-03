package com.gymlog.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// org.json needs the Android runtime, which Robolectric provides.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class WithingsTest {
    @Test
    fun measuresAreScaledMappedAndMusclePercentDerived() {
        val json = """{"status":0,"body":{"updatetime":1700000500,"more":0,"offset":0,"measuregrps":[
            {"grpid":1,"date":1700000000,"category":1,"measures":[
              {"value":80500,"type":1,"unit":-3},{"value":215,"type":6,"unit":-1},
              {"value":1731,"type":8,"unit":-2},{"value":6040,"type":76,"unit":-2}]}]}}"""
        val result = parseWithingsMeasures(json)
        val byMetric = result.measurements.associate { it.metric to it.value }
        assertEquals(80.5, byMetric.getValue(BodyMetric.WEIGHT), 1e-9)
        assertEquals(21.5, byMetric.getValue(BodyMetric.FAT_PERCENTAGE), 1e-9)
        assertEquals(17.31, byMetric.getValue(BodyMetric.FAT_MASS), 1e-9)
        assertEquals(60.4, byMetric.getValue(BodyMetric.MUSCLE_MASS), 1e-9)
        assertEquals(60.4 / 80.5 * 100, byMetric.getValue(BodyMetric.MUSCLE_PERCENTAGE), 1e-9)
        assertTrue(result.measurements.all { it.measuredAt == 1_700_000_000_000L && it.source == WITHINGS_SOURCE })
        assertEquals(1_700_000_500L, result.updateTime)
        assertNull(result.nextOffset)
    }

    @Test
    fun paginationAndErrorsAreReported() {
        assertEquals(42, parseWithingsMeasures("""{"status":0,"body":{"more":1,"offset":42,"measuregrps":[]}}""").nextOffset)
        assertThrows(WithingsAuthException::class.java) { parseWithingsMeasures("""{"status":401,"body":{}}""") }
        assertThrows(WithingsAuthException::class.java) { parseWithingsTokens("""{"status":503,"error":"Invalid code"}""") }
        val tokens = parseWithingsTokens("""{"status":0,"body":{"access_token":"a","refresh_token":"r","expires_in":10800}}""")
        assertEquals(WithingsTokens("a", "r", 10_800L), tokens)
    }

    @Test
    fun withingsReplacesTheSameWeighInFromHealthConnectButKeepsOthersAndManualEntries() {
        val t = 1_700_000_000_000L
        val withings = listOf(BodyMeasurement(BodyMetric.WEIGHT, 80.5, t, WITHINGS_SOURCE))
        val snapshot = BodyDataSnapshot(listOf(
            BodyMeasurement(BodyMetric.WEIGHT, 80.5, t + 60_000L, "com.withings.wiscale2"),
            BodyMeasurement(BodyMetric.WEIGHT, 81.0, t + 86_400_000L, "com.withings.wiscale2"),
            BodyMeasurement(BodyMetric.FAT_PERCENTAGE, 21.0, t + 60_000L, "com.withings.wiscale2"),
            BodyMeasurement(BodyMetric.WEIGHT, 80.0, t + 30_000L, "com.gymlog.app"),
            BodyMeasurement(BodyMetric.WEIGHT, 79.0, t - 86_400_000L, WITHINGS_SOURCE),
        ))
        val merged = mergeWithingsMeasurements(snapshot, withings, keepSources = setOf("com.gymlog.app")).measurements
        assertEquals(listOf(t, t + 30_000L, t + 60_000L, t + 86_400_000L), merged.map { it.measuredAt })
        assertEquals(1, merged.count { it.source == WITHINGS_SOURCE })
        assertTrue(merged.any { it.metric == BodyMetric.FAT_PERCENTAGE })
        assertTrue(merged.any { it.source == "com.gymlog.app" })
    }

    @Test
    fun loginUrlCarriesClientStateScopeAndRedirect() {
        val url = WithingsApi.authorizeUrl("client 1", "s-1")
        assertTrue(url.startsWith("https://account.withings.com/oauth2_user/authorize2?"))
        assertTrue("client_id=client+1" in url && "state=s-1" in url && "scope=user.metrics" in url)
        assertTrue("redirect_uri=https%3A%2F%2Fgymlog.local%2Fwithings" in url)
    }
}
