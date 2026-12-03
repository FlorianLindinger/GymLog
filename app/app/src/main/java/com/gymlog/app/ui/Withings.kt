package com.gymlog.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import com.gymlog.app.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import kotlin.math.pow

/**
 * Reads Body Smart (and other Withings scale) measurements straight from the Withings API, which is usually
 * minutes faster than Withings app -> Health Connect. Credentials come from the build (local.properties) or,
 * when not built in, from the values entered in Body settings, so every user can use their own API app.
 */
internal object WithingsApi {
    const val REDIRECT_URI = "https://gymlog.local/withings"
    private const val AUTHORIZE = "https://account.withings.com/oauth2_user/authorize2"
    private const val TOKEN = "https://wbsapi.withings.net/v2/oauth2"
    private const val MEASURE = "https://wbsapi.withings.net/measure"

    fun authorizeUrl(clientId: String, state: String): String = AUTHORIZE + "?" + form(
        "response_type" to "code", "client_id" to clientId, "scope" to "user.metrics",
        "redirect_uri" to REDIRECT_URI, "state" to state,
    )

    fun requestToken(clientId: String, secret: String, code: String): WithingsTokens = parseWithingsTokens(post(TOKEN, form(
        "action" to "requesttoken", "grant_type" to "authorization_code", "client_id" to clientId,
        "client_secret" to secret, "code" to code, "redirect_uri" to REDIRECT_URI)))

    fun refreshToken(clientId: String, secret: String, refreshToken: String): WithingsTokens = parseWithingsTokens(post(TOKEN, form(
        "action" to "requesttoken", "grant_type" to "refresh_token", "client_id" to clientId,
        "client_secret" to secret, "refresh_token" to refreshToken)))

    /** All measurement groups changed since [lastUpdateSeconds], following pagination. */
    fun measures(accessToken: String, lastUpdateSeconds: Long): WithingsMeasureResult {
        val all = mutableListOf<BodyMeasurement>()
        var offset: Int? = null
        var updateTime = lastUpdateSeconds
        do {
            val params = mutableListOf("action" to "getmeas", "meastypes" to "1,6,8,76", "category" to "1",
                "lastupdate" to lastUpdateSeconds.toString())
            offset?.let { params += "offset" to it.toString() }
            val page = parseWithingsMeasures(post(MEASURE, form(*params.toTypedArray()), accessToken))
            all += page.measurements
            updateTime = maxOf(updateTime, page.updateTime)
            offset = page.nextOffset
        } while (offset != null)
        return WithingsMeasureResult(all, updateTime, null)
    }

    private fun form(vararg pairs: Pair<String, String>): String =
        pairs.joinToString("&") { (k, v) -> URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8") }

    private fun post(url: String, body: String, bearer: String? = null): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            bearer?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            connection.outputStream.use { it.write(body.toByteArray()) }
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            return stream?.bufferedReader()?.use { it.readText() } ?: error("Withings returned HTTP ${connection.responseCode}")
        } finally {
            connection.disconnect()
        }
    }
}

internal data class WithingsTokens(val accessToken: String, val refreshToken: String, val expiresInSeconds: Long)
internal data class WithingsMeasureResult(val measurements: List<BodyMeasurement>, val updateTime: Long, val nextOffset: Int?)
internal class WithingsAuthException(message: String) : Exception(message)

internal const val WITHINGS_SOURCE = "withings"

internal fun parseWithingsTokens(json: String): WithingsTokens {
    val root = JSONObject(json)
    val status = root.optInt("status", -1)
    if (status != 0) throw WithingsAuthException("Withings login failed (status $status${root.optString("error").takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""})")
    val body = root.getJSONObject("body")
    return WithingsTokens(body.getString("access_token"), body.getString("refresh_token"), body.optLong("expires_in", 10_800L))
}

/**
 * Withings measure types: 1 weight (kg), 6 fat ratio (%), 8 fat mass (kg), 76 muscle mass (kg). Values are
 * value x 10^unit. Muscle percentage is derived when weight and muscle mass share a group.
 */
internal fun parseWithingsMeasures(json: String): WithingsMeasureResult {
    val root = JSONObject(json)
    val status = root.optInt("status", -1)
    if (status == 401) throw WithingsAuthException("Withings login expired")
    require(status == 0) { "Withings returned status $status" }
    val body = root.getJSONObject("body")
    val groups = body.optJSONArray("measuregrps") ?: JSONArray()
    val result = mutableListOf<BodyMeasurement>()
    for (i in 0 until groups.length()) {
        val group = groups.getJSONObject(i)
        val time = group.getLong("date") * 1000L
        val measures = group.getJSONArray("measures")
        val values = mutableMapOf<Int, Double>()
        for (j in 0 until measures.length()) {
            val m = measures.getJSONObject(j)
            values[m.getInt("type")] = m.getLong("value") * 10.0.pow(m.getInt("unit"))
        }
        values[1]?.let { result += BodyMeasurement(BodyMetric.WEIGHT, it, time, WITHINGS_SOURCE) }
        values[6]?.let { result += BodyMeasurement(BodyMetric.FAT_PERCENTAGE, it, time, WITHINGS_SOURCE) }
        values[8]?.let { result += BodyMeasurement(BodyMetric.FAT_MASS, it, time, WITHINGS_SOURCE) }
        values[76]?.let { muscle ->
            result += BodyMeasurement(BodyMetric.MUSCLE_MASS, muscle, time, WITHINGS_SOURCE)
            values[1]?.takeIf { it > 0 }?.let { result += BodyMeasurement(BodyMetric.MUSCLE_PERCENTAGE, muscle / it * 100.0, time, WITHINGS_SOURCE) }
        }
    }
    val more = body.optInt("more", 0) != 0 || body.optBoolean("more", false)
    return WithingsMeasureResult(result, body.optLong("updatetime", 0L), if (more) body.optInt("offset") else null)
}

/**
 * Adds Withings measurements to a snapshot. A measurement from another source (e.g. the Withings app via
 * Health Connect) of the same metric within [toleranceMillis] is the same weigh-in and is dropped.
 */
internal fun mergeWithingsMeasurements(
    snapshot: BodyDataSnapshot,
    withings: List<BodyMeasurement>,
    keepSources: Set<String> = emptySet(),
    toleranceMillis: Long = 5 * 60_000L,
): BodyDataSnapshot {
    val byMetric = withings.groupBy { it.metric }.mapValues { (_, list) -> list.map { it.measuredAt }.sorted() }
    val others = snapshot.measurements.filter { other ->
        other.source != WITHINGS_SOURCE && (other.source in keepSources || byMetric[other.metric]?.let { times ->
            nearestBodyMeasurementIndex(times, other.measuredAt, toleranceMillis) == null
        } ?: true)
    }
    return snapshot.copy(measurements = (others + withings).sortedBy { it.measuredAt })
}

/** Device-local login and cached measurements; the file is excluded from Android backups. */
internal class WithingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("withings", Context.MODE_PRIVATE)

    val clientId: String get() = BuildConfig.WITHINGS_CLIENT_ID.ifBlank { prefs.getString("client_id", "").orEmpty() }
    val clientSecret: String get() = BuildConfig.WITHINGS_CLIENT_SECRET.ifBlank { prefs.getString("client_secret", "").orEmpty() }
    val builtIn: Boolean get() = BuildConfig.WITHINGS_CLIENT_ID.isNotBlank() && BuildConfig.WITHINGS_CLIENT_SECRET.isNotBlank()
    val configured: Boolean get() = clientId.isNotBlank() && clientSecret.isNotBlank()
    val connected: Boolean get() = prefs.getString("refresh_token", null) != null
    val lastSyncAt: Long? get() = prefs.getLong("last_sync_at", 0L).takeIf { it > 0 }

    fun saveCredentials(id: String, secret: String) {
        prefs.edit().putString("client_id", id.trim()).putString("client_secret", secret.trim()).apply()
    }

    /** New random state for one login attempt, checked when Withings redirects back. */
    fun newState(): String = UUID.randomUUID().toString().also { prefs.edit().putString("state", it).apply() }
    fun stateMatches(state: String?): Boolean = state != null && state == prefs.getString("state", null)

    fun saveTokens(tokens: WithingsTokens, now: Long = System.currentTimeMillis()) {
        prefs.edit().putString("access_token", tokens.accessToken).putString("refresh_token", tokens.refreshToken)
            .putLong("expires_at", now + tokens.expiresInSeconds * 1000L - 60_000L).remove("state").apply()
    }

    fun disconnect() {
        prefs.edit().remove("access_token").remove("refresh_token").remove("expires_at").remove("last_update")
            .remove("measurements").remove("last_sync_at").apply()
    }

    fun cached(): List<BodyMeasurement> {
        val rows = JSONArray(prefs.getString("measurements", "[]"))
        return (0 until rows.length()).map { rows.getJSONObject(it) }.mapNotNull { row ->
            runCatching { BodyMetric.valueOf(row.getString("m")) }.getOrNull()?.let {
                BodyMeasurement(it, row.getDouble("v"), row.getLong("t"), WITHINGS_SOURCE)
            }
        }
    }

    /** Fetch new measurements (refreshing the login when needed) and return the full cached list. */
    fun sync(now: Long = System.currentTimeMillis()): List<BodyMeasurement> {
        check(configured && connected) { "Withings is not connected" }
        fun token(forceRefresh: Boolean): String {
            val access = prefs.getString("access_token", null)
            if (!forceRefresh && access != null && now < prefs.getLong("expires_at", 0L)) return access
            val refreshed = WithingsApi.refreshToken(clientId, clientSecret, prefs.getString("refresh_token", null)!!)
            saveTokens(refreshed, now)
            return refreshed.accessToken
        }
        val lastUpdate = prefs.getLong("last_update", 0L)
        val result = try { WithingsApi.measures(token(false), lastUpdate) }
            catch (_: WithingsAuthException) { WithingsApi.measures(token(true), lastUpdate) }
        // New or edited groups replace cached values with the same metric and time.
        val merged = (cached() + result.measurements).associateBy { it.metric to it.measuredAt }.values.sortedBy { it.measuredAt }
        val rows = JSONArray().apply { merged.forEach { put(JSONObject().put("m", it.metric.name).put("v", it.value).put("t", it.measuredAt)) } }
        prefs.edit().putString("measurements", rows.toString())
            .putLong("last_update", maxOf(lastUpdate, result.updateTime)).putLong("last_sync_at", now).apply()
        return merged
    }
}

/**
 * Withings sign-in inside the app. The redirect to [WithingsApi.REDIRECT_URI] never loads: it is caught here
 * and its code handed to [onCode]. Use the Withings e-mail login (Google sign-in is blocked in web views).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun WithingsLoginDialog(url: String, onCode: (code: String, state: String?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.fillMaxWidth(),
        title = { Text("Connect Withings") },
        text = {
            AndroidView(modifier = Modifier.fillMaxWidth().height(520.dp), factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val target = request.url
                            if (!target.toString().startsWith(WithingsApi.REDIRECT_URI)) return false
                            val code = target.getQueryParameter("code")
                            if (code != null) onCode(code, target.getQueryParameter("state")) else onDismiss()
                            return true
                        }
                    }
                    loadUrl(url)
                }
            })
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Everything the Body screen needs to show and drive the Withings connection. */
data class WithingsControls(
    val configured: Boolean,
    val builtIn: Boolean,
    val connected: Boolean,
    val status: String,
    val loginUrl: () -> String,
    val onCode: (code: String, state: String?) -> Unit,
    val onSaveCredentials: (id: String, secret: String) -> Unit,
    val onDisconnect: () -> Unit,
)
