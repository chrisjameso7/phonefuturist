package com.phonefuturist.labs.bench

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * PF Bench Full: heavier, real-world style tests. Physics and text/data run in the C++ engine
 * with checksums; the photo test decodes, edits and re-encodes 12 MP photos shipped in the
 * app's data pack (Play Asset Delivery, install-time).
 *
 * Scores: 2000 = the reference machine (a desktop-class core). Provisional until calibrated on
 * reference phones; not comparable with PF Bench (native-2) scores.
 */
object FullScoring {
    const val VERSION = "pf-bench-full-1"
    private val referenceMs = mapOf("physics" to 367.0, "text" to 212.0, "photo" to 820.0)
    fun score(test: String, msPerUnit: Double): Int = (2000.0 * referenceMs.getValue(test) / msPerUnit).roundToInt()
    fun geomean(xs: List<Int>): Int = if (xs.isEmpty()) 0 else exp(xs.sumOf { ln(it.toDouble()) } / xs.size).roundToInt()
}

data class PhotoCredit(val file: String, val title: String, val author: String, val licence: String, val licenceUrl: String, val source: String)

data class PhotoSet(val id: String, val credits: List<PhotoCredit>)

data class FullTestScore(val id: String, val label: String, val single: Int, val multi: Int, val detail: String)

data class FullResult(
    val version: String,
    val singleCore: Int,
    val multiCore: Int,
    val tests: List<FullTestScore>,
    val threads: Int,
    val photoWorkers: Int,
    val photoSetId: String?,
    val photosMissing: Boolean,
    val durationS: Int,
    val warnings: List<String>,
    val timestamp: Long = System.currentTimeMillis(),
    val charging: Boolean = false,
) {
    fun single(id: String) = tests.firstOrNull { it.id == id }?.single
}

sealed interface FullState {
    data object Idle : FullState
    data class Running(val stage: String, val progress: Float) : FullState
    data class Done(val result: FullResult) : FullState
    data class Failed(val message: String) : FullState
}

class FullBenchRunner(private val context: Context) {

    /** The photo set from the data pack, or null when the pack isn't installed (debug builds). */
    fun photoSet(): PhotoSet? = runCatching {
        val json = JSONObject(context.assets.open("pfbench/credits.json").bufferedReader().readText())
        val arr = json.getJSONArray("photos")
        PhotoSet(json.getString("setId"), (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            PhotoCredit(o.getString("file"), o.getString("title"), o.getString("author"), o.getString("licence"), o.optString("licenceUrl"), o.getString("source"))
        })
    }.getOrNull()

    private fun readPhoto(file: String): ByteArray = context.assets.open("pfbench/photos/$file").use { it.readBytes() }

    /** One photo: decode, edit in the engine, encode the half-size result. Returns ms, or -1 on failure. */
    private fun processPhoto(bytes: ByteArray): Double {
        val t0 = System.nanoTime()
        val opts = BitmapFactory.Options().apply { inMutable = true; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return -1.0
        val dst = Bitmap.createBitmap(src.width / 2, src.height / 2, Bitmap.Config.ARGB_8888)
        try {
            if (NativeEngine.photoEdit(src, dst) == 0) return -1.0
            val out = ByteArrayOutputStream(2_000_000)
            if (!dst.compress(Bitmap.CompressFormat.JPEG, 85, out)) return -1.0
        } finally {
            src.recycle(); dst.recycle()
        }
        return (System.nanoTime() - t0) / 1e6
    }

    /** Parallel photo workers that fit in free memory (each needs about 70 MB for a 12 MP photo). */
    private fun photoWorkers(cores: Int): Int {
        val am = context.getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val fit = ((mem.availMem - mem.threshold) / (150L * 1024 * 1024)).toInt()
        return fit.coerceIn(1, cores)
    }

    fun run(warnings: List<String>, onStage: (String, Float) -> Unit, cancelled: () -> Boolean): FullResult {
        fun check() { if (cancelled()) throw InterruptedException() }
        val t0 = System.currentTimeMillis()
        val cores = Runtime.getRuntime().availableProcessors()
        val photos = photoSet()
        val tests = mutableListOf<FullTestScore>()

        onStage("Warming up", 0.02f)
        if (NativeEngine.fullSingle(0) < 0) error("The physics test failed its checksum, so this run can't be trusted.")
        check()

        val engineTests = listOf(Triple(0, "physics", "Game physics"), Triple(1, "text", "Text and data"))
        engineTests.forEachIndexed { i, (index, id, label) ->
            onStage("$label · one core", 0.05f + i * 0.2f)
            val runs = (1..2).map { NativeEngine.fullSingle(index).also { check() } }
            if (runs.any { it < 0 }) error("The ${label.lowercase()} test failed its checksum, so this run can't be trusted.")
            val single = FullScoring.score(id, runs.average())
            onStage("$label · all $cores cores", 0.15f + i * 0.2f)
            val wall = NativeEngine.fullParallel(index, cores)
            check()
            if (wall < 0) error("The ${label.lowercase()} test failed its checksum on several cores.")
            val multi = FullScoring.score(id, wall / cores)
            tests += FullTestScore(id, label, single, multi, "${"%.0f".format(runs.average())} ms one core · ${"%.0f".format(wall)} ms for $cores copies")
        }

        var workers = 0
        if (photos != null) {
            val files = photos.credits.map { it.file }
            val singleSet = files.take(8)
            var singleMs = 0.0
            singleSet.forEachIndexed { i, f ->
                onStage("Photo editing · one core (${i + 1}/${singleSet.size})", 0.45f + 0.25f * i / singleSet.size)
                val ms = processPhoto(readPhoto(f))
                if (ms < 0) error("A photo couldn't be decoded or edited.")
                singleMs += ms
                check()
            }
            val single = FullScoring.score("photo", singleMs / singleSet.size)

            workers = photoWorkers(cores)
            onStage("Photo editing · $workers at once", 0.72f)
            val pool = Executors.newFixedThreadPool(workers)
            val failed = AtomicBoolean(false)
            val done = AtomicInteger(0)
            val start = System.nanoTime()
            files.forEach { f ->
                pool.execute {
                    if (failed.get() || cancelled()) return@execute
                    if (processPhoto(readPhoto(f)) < 0) failed.set(true)
                    onStage("Photo editing · $workers at once (${done.incrementAndGet()}/${files.size})", 0.72f + 0.26f * done.get() / files.size)
                }
            }
            pool.shutdown()
            pool.awaitTermination(30, TimeUnit.MINUTES)
            check()
            if (failed.get()) error("A photo couldn't be decoded or edited.")
            val wallMs = (System.nanoTime() - start) / 1e6
            val multi = FullScoring.score("photo", wallMs / files.size)
            tests += FullTestScore("photo", "Photo editing", single, multi,
                "${"%.0f".format(singleMs / singleSet.size)} ms per 12 MP photo · ${files.size} photos in ${"%.1f".format(wallMs / 1000)} s")
        }
        onStage("Done", 1f)
        return FullResult(
            version = FullScoring.VERSION,
            singleCore = FullScoring.geomean(tests.map { it.single }),
            multiCore = FullScoring.geomean(tests.map { it.multi }),
            tests = tests,
            threads = cores,
            photoWorkers = workers,
            photoSetId = photos?.id,
            photosMissing = photos == null,
            durationS = ((System.currentTimeMillis() - t0) / 1000).toInt(),
            warnings = warnings,
            charging = BenchRunner(context).charging(),
        )
    }
}

class FullBenchViewModel(app: Application) : AndroidViewModel(app) {
    private val runner = FullBenchRunner(app)
    private val warn = BenchRunner(app)
    private val _state = MutableStateFlow<FullState>(FullState.Idle)
    val state: StateFlow<FullState> = _state
    val photos: PhotoSet? = runner.photoSet()
    private var job: Job? = null
    @Volatile private var cancel = false

    fun warnings(): List<String> = warn.warnings()

    fun start() {
        if (_state.value is FullState.Running) return
        cancel = false
        _state.value = FullState.Running("Starting", 0f)
        job = viewModelScope.launch {
            val flight = com.phonefuturist.labs.flight.FlightRecorder.start(getApplication<Application>(), "PF Bench Full")
            _state.value = try {
                val r = withContext(Dispatchers.Default) {
                    runner.run(warn.warnings(), onStage = { s, p -> flight.mark(s); _state.value = FullState.Running(s, p) }, cancelled = { cancel })
                }
                com.phonefuturist.labs.fingerprint.LabStore.saveFull(getApplication<Application>(), com.phonefuturist.labs.fingerprint.LabStore.Full(r.singleCore, r.multiCore, r.timestamp))
                FullState.Done(r)
            } catch (e: InterruptedException) {
                FullState.Idle
            } catch (e: Throwable) {
                FullState.Failed(e.message ?: "The test stopped unexpectedly.")
            } finally {
                flight.stop()
            }
        }
    }

    fun stop() { cancel = true }
    fun reset() { if (_state.value !is FullState.Running) { _state.value = FullState.Idle; _post.value = PostState.Idle } }

    private val poster = ResultPoster(app)
    private val _post = MutableStateFlow<PostState>(PostState.Idle)
    val post: StateFlow<PostState> = _post

    /** Posts the result to the PF Bench Full board (photo test needed for it to count). */
    fun postResult(r: FullResult) {
        if (_post.value == PostState.Posting) return
        _post.value = PostState.Posting
        viewModelScope.launch {
            val outcome = poster.postTest(
                "full", FullScoring.VERSION, r.timestamp,
                listOf("multiCore" to r.multiCore, "singleCore" to r.singleCore, "physics" to r.single("physics"), "text" to r.single("text"), "photo" to r.single("photo")),
                complete = !r.photosMissing, charging = r.charging,
            )
            _post.value = PostState.Done(outcome)
        }
    }
}
