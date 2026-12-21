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
    const val VERSION = "pf-bench-full-3"
    // Wikipedia and navigation: timed on the reference machine with the pinned data in android/benchdata.
    // Documents run in Android's text stack, so their reference is provisional until calibrated on phones.
    private val referenceMs = mapOf("physics" to 367.0, "text" to 212.0, "photo" to 820.0, "wiki" to 46.0, "document" to 450.0, "gpu" to 300.0, "map" to 400.0)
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
    val wikiMissing: Boolean = false,
    val mapMissing: Boolean = false,
    /** GPU photo score, kept out of the CPU single and multi-core scores. Null when skipped. */
    val gpu: Int? = null,
    val gpuRenderer: String? = null,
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

    data class WikiArticle(val title: String, val revision: Long, val url: String, val licence: String, val licenceUrl: String)
    data class WikiSet(val id: String, val checksum: Int, val articles: List<WikiArticle>)

    /** The Wikipedia text set from the data pack, or null without it (debug builds). */
    fun wikiSet(): WikiSet? = runCatching {
        val json = JSONObject(context.assets.open("pfbench/wiki/credits.json").bufferedReader().readText())
        val arr = json.getJSONArray("articles")
        WikiSet(json.getString("setId"), json.getLong("checksum").toInt(), (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            WikiArticle(o.getString("title"), o.getLong("revision"), o.getString("url"), o.getString("licence"), o.getString("licenceUrl"))
        })
    }.getOrNull()

    data class MapSet(val nodes: Int, val edges: Int, val checksum: Int, val attribution: String, val licence: String, val licenceUrl: String, val copyrightUrl: String)

    /** The Toronto road graph from the data pack, or null without it (debug builds). */
    fun mapSet(): MapSet? = runCatching {
        val o = JSONObject(context.assets.open("pfbench/map/credits.json").bufferedReader().readText())
        MapSet(o.getInt("nodes"), o.getInt("edges"), o.getLong("checksum").toInt(), o.getString("attribution"), o.getString("licence"), o.getString("licenceUrl"), o.getString("copyrightUrl"))
    }.getOrNull()

    private fun readCorpus(): ByteArray? = runCatching { context.assets.open("pfbench/wiki/corpus.txt").use { it.readBytes() } }.getOrNull()

    /** Articles for the document test: real ones from the corpus when present, else generated text. */
    private fun documents(corpus: ByteArray?, count: Int): List<Pair<String, String>> {
        if (corpus == null) return (1..count).map { DocumentTest.fallbackText(it) }
        val articles = String(corpus, Charsets.UTF_8).split('\u001e').filter { it.length > 20_000 }
        if (articles.isEmpty()) return (1..count).map { DocumentTest.fallbackText(it) }
        return (0 until count).map { i ->
            val a = articles[(i * 7) % articles.size]
            val title = a.substringBefore('\n')
            title to a.substringAfter('\n').trim().take(50_000)
        }
    }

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
        val cores = com.phonefuturist.labs.bench.CpuTopology.count()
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

        // Wikipedia search, in the C++ engine, over the text in the data pack.
        val wiki = wikiSet()
        val corpus = readCorpus()
        if (wiki != null && corpus != null) {
            val buf = java.nio.ByteBuffer.allocateDirect(corpus.size).put(corpus).also { it.flip() }
            onStage("Wikipedia search · one core", 0.36f)
            // A short test, so five runs and the median.
            val all = (1..5).map { NativeEngine.wikiSingle(buf, corpus.size, wiki.checksum).also { check() } }
            if (all.any { it < 0 }) error("The Wikipedia test failed its checksum, so this run can't be trusted.")
            val runs = listOf(all.sorted()[2])
            onStage("Wikipedia search · all $cores cores", 0.41f)
            val wall = NativeEngine.wikiParallel(buf, corpus.size, wiki.checksum, cores)
            check()
            if (wall < 0) error("The Wikipedia test failed its checksum on several cores.")
            tests += FullTestScore("wiki", "Wikipedia search", FullScoring.score("wiki", runs.average()), FullScoring.score("wiki", wall / cores),
                "${wiki.articles.size} articles, ${"%.1f".format(corpus.size / 1e6)} MB · ${"%.0f".format(runs.average())} ms one core")
        }

        // Navigation: routes across Toronto's road network, in the C++ engine.
        val map = mapSet()
        val graph = if (map != null) runCatching { context.assets.open("pfbench/map/toronto.graph").use { it.readBytes() } }.getOrNull() else null
        if (map != null && graph != null) {
            val buf = java.nio.ByteBuffer.allocateDirect(graph.size).order(java.nio.ByteOrder.LITTLE_ENDIAN).put(graph).also { it.flip() }
            onStage("Navigation · one core", 0.445f)
            val runs = (1..2).map { NativeEngine.mapSingle(buf, graph.size, map.checksum).also { check() } }
            if (runs.any { it < 0 }) error("The navigation test failed its checksum, so this run can't be trusted.")
            onStage("Navigation · all $cores cores", 0.47f)
            val wall = NativeEngine.mapParallel(buf, graph.size, map.checksum, cores)
            check()
            if (wall < 0) error("The navigation test failed its checksum on several cores.")
            tests += FullTestScore("map", "Navigation", FullScoring.score("map", runs.average()), FullScoring.score("map", wall / cores),
                "Toronto, ${"%,d".format(map.nodes)} junctions · ${"%.0f".format(runs.average())} ms one core")
        }

        // Documents: layout, hyphenation, page drawing and PDF export, in Android's own text stack.
        run {
            val regular = androidx.core.content.res.ResourcesCompat.getFont(context, com.phonefuturist.labs.R.font.inter_regular) ?: android.graphics.Typeface.DEFAULT
            val bold = androidx.core.content.res.ResourcesCompat.getFont(context, com.phonefuturist.labs.R.font.inter_bold) ?: android.graphics.Typeface.DEFAULT_BOLD
            val docs = documents(corpus, maxOf(cores, 3))
            var singleMs = 0.0
            docs.take(3).forEachIndexed { i, (title, body) ->
                onStage("Documents · one core (${i + 1}/3)", 0.5f + 0.02f * i)
                val ms = DocumentTest.run(title, body, regular, bold)
                if (ms < 0) error("A document page came out blank.")
                singleMs += ms
                check()
            }
            onStage("Documents · $cores at once", 0.56f)
            val pool = Executors.newFixedThreadPool(cores)
            val bad = AtomicBoolean(false)
            val start = System.nanoTime()
            docs.take(cores).forEach { (title, body) -> pool.execute { if (!cancelled() && DocumentTest.run(title, body, regular, bold) < 0) bad.set(true) } }
            pool.shutdown()
            pool.awaitTermination(10, TimeUnit.MINUTES)
            check()
            if (bad.get()) error("A document page came out blank.")
            val wallMs = (System.nanoTime() - start) / 1e6
            tests += FullTestScore("document", "Documents", FullScoring.score("document", singleMs / 3), FullScoring.score("document", wallMs / cores),
                "${DocumentTest.MAX_PAGES} A4 pages at 150 dpi + PDF · ${"%.0f".format(singleMs / 3)} ms one core")
        }

        var workers = 0
        if (photos != null) {
            val files = photos.credits.map { it.file }
            val singleSet = files.take(8)
            var singleMs = 0.0
            singleSet.forEachIndexed { i, f ->
                onStage("Photo editing · one core (${i + 1}/${singleSet.size})", 0.6f + 0.18f * i / singleSet.size)
                val ms = processPhoto(readPhoto(f))
                if (ms < 0) error("A photo couldn't be decoded or edited.")
                singleMs += ms
                check()
            }
            val single = FullScoring.score("photo", singleMs / singleSet.size)

            workers = photoWorkers(cores)
            onStage("Photo editing · $workers at once", 0.8f)
            val pool = Executors.newFixedThreadPool(workers)
            val failed = AtomicBoolean(false)
            val done = AtomicInteger(0)
            val start = System.nanoTime()
            files.forEach { f ->
                pool.execute {
                    if (failed.get() || cancelled()) return@execute
                    if (processPhoto(readPhoto(f)) < 0) failed.set(true)
                    onStage("Photo editing · $workers at once (${done.incrementAndGet()}/${files.size})", 0.8f + 0.18f * done.get() / files.size)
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

        // GPU photo editing: the same photos through a shader pipeline. Decoding stays outside the timing.
        var gpu: Int? = null
        var gpuRenderer: String? = null
        if (photos != null) {
            onStage("GPU photo editing", 0.985f)
            val gpuFiles = photos.credits.map { it.file }.take(8)
            val result = runCatching {
                GpuPhotoTest().use { g ->
                    gpuRenderer = g.renderer
                    val decode = { f: String -> readPhoto(f).let { BitmapFactory.decodeByteArray(it, 0, it.size) } ?: error("A photo couldn't be decoded.") }
                    val first = decode(gpuFiles.first())
                    if (maxOf(first.width, first.height) > g.maxTexture()) { first.recycle(); return@use null }
                    g.run(first).also { first.recycle() }  // warm-up: shader compile and allocation
                    var total = 0.0
                    gpuFiles.forEachIndexed { i, f ->
                        onStage("GPU photo editing (${i + 1}/${gpuFiles.size})", 0.985f + 0.014f * i / gpuFiles.size)
                        val bmp = decode(f)
                        val ms = g.run(bmp)
                        bmp.recycle()
                        if (ms < 0) error("The GPU photo result looked wrong, so the GPU score can't be trusted.")
                        total += ms
                        check()
                    }
                    total / gpuFiles.size
                }
            }
            result.exceptionOrNull()?.let { if (it is InterruptedException) throw it; if (it.message?.startsWith("The GPU") == true) throw it }
            result.getOrNull()?.let { ms ->
                gpu = FullScoring.score("gpu", ms)
                tests += FullTestScore("gpu", "GPU photo editing", gpu!!, gpu!!, "${"%.0f".format(ms)} ms per 12 MP photo · ${gpuRenderer ?: "GPU"}")
            }
        }
        onStage("Done", 1f)
        return FullResult(
            version = FullScoring.VERSION,
            singleCore = FullScoring.geomean(tests.filter { it.id != "gpu" }.map { it.single }),
            multiCore = FullScoring.geomean(tests.filter { it.id != "gpu" }.map { it.multi }),
            tests = tests,
            threads = cores,
            photoWorkers = workers,
            photoSetId = photos?.id,
            photosMissing = photos == null,
            wikiMissing = wiki == null || corpus == null,
            mapMissing = map == null || graph == null,
            gpu = gpu,
            gpuRenderer = gpuRenderer,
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
                    runner.run(warn.warnings(), onStage = { s, p ->
                        flight.mark(s); _state.value = FullState.Running(s, p)
                        com.phonefuturist.labs.run.LiveRun.update(getApplication(), "PF Bench Full", s, p, "Full")
                    }, cancelled = { cancel })
                }
                com.phonefuturist.labs.fingerprint.LabStore.saveFull(getApplication<Application>(), com.phonefuturist.labs.fingerprint.LabStore.Full(r.singleCore, r.multiCore, r.timestamp))
                com.phonefuturist.labs.run.LiveRun.end("%,d single-core · %,d multi-core".format(r.singleCore, r.multiCore))
                if (com.phonefuturist.labs.settings.AppSettings.autoPost) postResult(r)
                FullState.Done(r)
            } catch (e: InterruptedException) {
                FullState.Idle
            } catch (e: Throwable) {
                FullState.Failed(e.message ?: "The test stopped unexpectedly.")
            } finally {
                flight.stop()
                com.phonefuturist.labs.run.LiveRun.end()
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
                listOf(
                    "multiCore" to r.multiCore, "singleCore" to r.singleCore, "physics" to r.single("physics"), "text" to r.single("text"),
                    "photo" to r.single("photo"), "wiki" to r.single("wiki"), "document" to r.single("document"), "map" to r.single("map"), "gpu" to r.gpu,
                ),
                complete = !r.photosMissing && !r.wikiMissing && !r.mapMissing, charging = r.charging,
            )
            _post.value = PostState.Done(outcome)
        }
    }
}
