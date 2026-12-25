package com.phonefuturist.labs.bench

import android.content.Context
import android.util.Base64
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.IntegrityServiceException
import com.google.android.play.core.integrity.IntegrityTokenRequest
import com.phonefuturist.labs.account.AccountRepository
import com.phonefuturist.labs.device.DeviceReader
import com.phonefuturist.labs.shared.AppPost
import com.phonefuturist.labs.shared.BenchScoring
import com.phonefuturist.labs.shared.Reading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID
import kotlin.coroutines.resume

const val SITE = "https://phonefuturist.com"

/** Posts a result to the public leaderboard without an account, with a Play Integrity token when Play can give one. */
class ResultPoster(private val context: Context) {

    sealed interface Outcome {
        /** [playError]: Play's code when it gave no token, for telling one cause from another. */
        data class Posted(val counted: Boolean, val verified: Boolean, val reason: String? = null, val playError: Int? = null) : Outcome
        data class Refused(val message: String) : Outcome
    }

    /** A random id for this install, not tied to the hardware. Reinstalling makes a new one. */
    internal fun installId(): String {
        val prefs = context.getSharedPreferences("pf-labs", Context.MODE_PRIVATE)
        return prefs.getString("install_id", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("install_id", it).apply() }
    }

    internal fun nonce(canonical: String): String =
        Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray()), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    /** A Play token, or the code Play failed with ([NO_ANSWER] when it never replied). */
    internal data class PlayToken(val value: String?, val error: Int?)

    /** Asks Play for a token. Slow networks and a sleeping Play Store fail now and then, so those get two more tries. */
    internal suspend fun integrityToken(nonce: String): PlayToken {
        var last = PlayToken(null, NO_ANSWER)
        for (attempt in 0..2) {
            if (attempt > 0) kotlinx.coroutines.delay(2_000L * attempt)
            last = requestToken(nonce)
            if (last.value != null || last.error !in RETRY) break
        }
        return last
    }

    private suspend fun requestToken(nonce: String): PlayToken = withTimeoutOrNull(20_000) {
        suspendCancellableCoroutine { cont ->
            fun fail(e: Throwable) { if (cont.isActive) cont.resume(PlayToken(null, (e as? IntegrityServiceException)?.errorCode ?: UNKNOWN)) }
            runCatching {
                IntegrityManagerFactory.create(context)
                    .requestIntegrityToken(IntegrityTokenRequest.builder().setNonce(nonce).build())
                    .addOnSuccessListener { if (cont.isActive) cont.resume(PlayToken(it.token(), null)) }
                    .addOnFailureListener { fail(it) }
            }.onFailure { fail(it) }
        }
    } ?: PlayToken(null, NO_ANSWER)

    suspend fun post(r: BenchResult): Outcome {
        val id = installId()
        val token = integrityToken(nonce(AppPost.canonical(id, r.timestamp, r.overall, r.singleCore, r.multiCore, r.gpu, r.memory, r.storage)))
        val p = DeviceReader(context).profile()
        val body = JSONObject().apply {
            put("version", BenchScoring.version.id)
            put("installId", id)
            put("timestamp", r.timestamp)
            put("device", com.phonefuturist.labs.device.DeviceNames.label(context))
            put("modelCode", p.model)
            put("chip", (p.chip as? Reading.Available)?.value ?: JSONObject.NULL)
            put("formFactor", p.formFactor.name.lowercase())
            put("scores", JSONObject().apply {
                put("singleCore", r.singleCore); put("multiCore", r.multiCore); put("gpu", r.gpu ?: JSONObject.NULL)
                put("memory", r.memory); put("storage", r.storage ?: JSONObject.NULL); put("overall", r.overall)
            })
            put("coverage", r.coverage)
            put("charging", r.charging)
            put("startTempC", r.startTempC ?: JSONObject.NULL)
            put("integrityToken", token.value ?: JSONObject.NULL)
        }.toString()

        return send("/api/labs/app-results", body, "bench:${r.timestamp}", "bench", token.error)
    }

    /** Posts [body], retrying once if the connection drops, and remembers a successful post under [key]. */
    private suspend fun send(path: String, body: String, key: String, board: String, playError: Int?): Outcome {
        // The server ignores a second post to the same board within a minute, so a retry of an uncounted run waits that out.
        uncountedAt[board]?.let { at -> (61_000 - (android.os.SystemClock.elapsedRealtime() - at)).takeIf { it > 0 }?.let { kotlinx.coroutines.delay(it) } }
        val auth = AccountRepository.get(context).accessToken()
        return withContext(Dispatchers.IO) {
            var last: Outcome = Outcome.Refused("Couldn't reach PhoneFuturist. Check your connection.")
            for (attempt in 0..1) {
                val result = runCatching {
                    val conn = (URL("$SITE$path").openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"; connectTimeout = 15_000; readTimeout = 25_000; doOutput = true
                        setRequestProperty("content-type", "application/json")
                        auth?.let { setRequestProperty("authorization", "Bearer $it") }
                    }
                    conn.outputStream.use { it.write(body.toByteArray()) }
                    val code = conn.responseCode
                    val text = (if (code < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: "{}"
                    conn.disconnect()
                    val json = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
                    if (code in 200..299) Outcome.Posted(
                        json.optBoolean("counted", false), json.optString("integrity") == "verified",
                        json.optString("reason").takeIf { it.isNotEmpty() && !json.isNull("reason") }, playError,
                    ).also {
                        remember(key, it)
                        if (it.counted) uncountedAt.remove(board) else uncountedAt[board] = android.os.SystemClock.elapsedRealtime()
                    }
                    else if (code == 413) Outcome.Refused("This result is too large to post. Update PF Labs and try again.")
                    else if (code >= 500 && code != 503) Outcome.Refused("PhoneFuturist had a problem saving this. Try again in a minute.")
                    else Outcome.Refused(json.optString("error").ifEmpty { "The server said no ($code)." })
                }
                last = result.getOrElse { Outcome.Refused("Couldn't reach PhoneFuturist. Check your connection.") }
                if (result.isSuccess) break
                kotlinx.coroutines.delay(1500)
            }
            last
        }
    }

    private fun remember(key: String, o: Outcome.Posted) {
        context.getSharedPreferences("pf-posts", Context.MODE_PRIVATE).edit()
            .putString(key, JSONObject().put("counted", o.counted).put("verified", o.verified).put("reason", o.reason ?: JSONObject.NULL).put("playError", o.playError ?: JSONObject.NULL).toString()).apply()
    }

    companion object {
        private const val NO_ANSWER = -1000
        private const val UNKNOWN = -1001
        // Network error, Google server unavailable, transient and internal errors, and no reply at all.
        private val RETRY = setOf(-3, -12, -17, -100, NO_ANSWER)
        private val uncountedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

        /** A result this phone already posted, so the screen can say so after it's reopened. */
        fun saved(context: Context, key: String): Outcome.Posted? = runCatching {
            val j = JSONObject(context.getSharedPreferences("pf-posts", Context.MODE_PRIVATE).getString(key, null) ?: return null)
            Outcome.Posted(j.getBoolean("counted"), j.getBoolean("verified"), j.optString("reason").takeIf { it.isNotEmpty() && !j.isNull("reason") },
                if (j.isNull("playError")) null else j.getInt("playError"))
        }.getOrNull()
    }

    /** Posts PF Bench real work or a PF Volume result. [scores] are in the order the website hashes them. */
    suspend fun postTest(test: String, version: String, timestamp: Long, scores: List<Pair<String, Int?>>, complete: Boolean, charging: Boolean): Outcome {
        val id = installId()
        val canonical = (listOf(test, version, id, timestamp.toString()) + scores.map { it.second?.toString() ?: "" }).joinToString("|")
        val token = integrityToken(nonce(canonical))
        val p = DeviceReader(context).profile()
        val body = JSONObject().apply {
            put("test", test); put("version", version); put("installId", id); put("timestamp", timestamp)
            put("device", com.phonefuturist.labs.device.DeviceNames.label(context))
            put("modelCode", p.model)
            put("chip", (p.chip as? Reading.Available)?.value ?: JSONObject.NULL)
            put("formFactor", p.formFactor.name.lowercase())
            put("scores", JSONObject().apply { scores.forEach { (k, v) -> put(k, v ?: JSONObject.NULL) } })
            put("complete", complete); put("charging", charging)
            put("integrityToken", token.value ?: JSONObject.NULL)
        }.toString()
        return send("/api/labs/app-tests", body, "$test:$timestamp", test, token.error)
    }
}

/** A PF Volume or PF Camera board row: a = headline score, b = second score. */
data class TestBoardRow(val device: String, val modelCode: String?, val chip: String?, val runs: Int, val a: Int, val b: Int)

suspend fun fetchTestBoard(test: String, form: String): Result<List<TestBoardRow>> = withContext(Dispatchers.IO) {
    runCatching {
        val conn = URL("$SITE/api/labs/app-tests?test=$test&form=$form").openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000; conn.readTimeout = 20_000
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        val arr = JSONObject(text).getJSONArray("results")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            TestBoardRow(
                device = o.optString("device_label"),
                modelCode = if (o.isNull("model_code")) null else o.getString("model_code"),
                chip = if (o.isNull("chip")) null else o.getString("chip"),
                runs = o.optInt("runs"), a = o.optInt("score_a"), b = o.optInt("score_b"),
            )
        }
    }
}

data class BoardRow(val device: String, val modelCode: String?, val chip: String?, val runs: Int, val singleCore: Int, val multiCore: Int, val gpu: Int?, val memory: Int?, val storage: Int?, val overall: Int)

/** Medians per model from the public board. */
suspend fun fetchBoard(form: String): Result<List<BoardRow>> = withContext(Dispatchers.IO) {
    runCatching {
        val conn = URL("$SITE/api/labs/app-results?form=$form").openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000; conn.readTimeout = 20_000
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        val arr = JSONObject(text).getJSONArray("results")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            BoardRow(
                device = o.optString("device_label"),
                modelCode = if (o.isNull("model_code")) null else o.getString("model_code"),
                chip = if (o.isNull("chip")) null else o.getString("chip"),
                runs = o.optInt("runs"),
                singleCore = o.optInt("single_core"), multiCore = o.optInt("multi_core"),
                gpu = if (o.isNull("gpu")) null else o.getInt("gpu"),
                memory = if (o.isNull("memory")) null else o.getInt("memory"),
                storage = if (o.isNull("storage")) null else o.getInt("storage"),
                overall = o.optInt("overall"),
            )
        }
    }
}
