package com.phonefuturist.labs.bench

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface BenchState {
    data object Ready : BenchState
    /** [scores] are the finished single-core and multi-core tests, shown while real work runs. */
    data class Running(val stage: Stage, val progress: Float, val step: String? = null, val scores: BenchResult? = null, val stopping: Boolean = false) : BenchState
    data class Done(val result: BenchResult) : BenchState
    data class Failed(val message: String) : BenchState
}

sealed interface PostState {
    data object Idle : PostState
    data object Posting : PostState
    data class Done(val outcome: ResultPoster.Outcome) : PostState
}

class BenchViewModel(app: Application) : AndroidViewModel(app) {
    private val _posts = MutableStateFlow<Map<Long, PostState>>(emptyMap())
    /** Posting status per result, keyed by the result's timestamp. */
    val posts: StateFlow<Map<Long, PostState>> = _posts.asStateFlow()

    fun post(result: BenchResult) {
        if (_posts.value[result.timestamp] == PostState.Posting) return
        _posts.value = _posts.value + (result.timestamp to PostState.Posting)
        viewModelScope.launch {
            val poster = ResultPoster(getApplication())
            var outcome = poster.post(result)
            // Real work has its own table on the server, so it goes up as a second post. Only its failure is worth a word.
            val real = result.real
            if (outcome is ResultPoster.Outcome.Posted && real != null && real.complete) {
                val second = poster.postTest(
                    "full", real.version, real.timestamp,
                    listOf(
                        "multiCore" to real.multiCore, "singleCore" to real.singleCore, "physics" to real.single("physics"), "text" to real.single("text"),
                        "photo" to real.single("photo"), "wiki" to real.single("wiki"), "document" to real.single("document"), "map" to real.single("map"), "gpu" to real.gpu,
                    ),
                    complete = true, charging = real.charging,
                )
                if (second is ResultPoster.Outcome.Refused) outcome = second
            }
            _posts.value = _posts.value + (result.timestamp to PostState.Done(outcome))
        }
    }

    private val dao = BenchDb.get(app).runs()
    private val _state = MutableStateFlow<BenchState>(BenchState.Ready)
    val state: StateFlow<BenchState> = _state.asStateFlow()
    val history: StateFlow<List<BenchResult>> =
        dao.all().map { runs -> runs.map { it.result } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var job: Job? = null
    @Volatile private var finishNow = false

    fun start() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            finishNow = false
            _state.value = BenchState.Running(Stage.SingleCore, 0f)
            val flight = com.phonefuturist.labs.flight.FlightRecorder.start(getApplication<Application>(), "PF Bench")
            try {
                val core = withContext(Dispatchers.Default) {
                    val scope = this
                    BenchRunner(getApplication()).run(
                        onStage = { s, p ->
                            flight.mark(s.label); _state.value = BenchState.Running(s, p)
                            com.phonefuturist.labs.run.LiveRun.update(getApplication(), "PF Bench", s.label, Stage.progress(s, p), "Bench")
                        },
                        cancelled = { !scope.isActive },
                    )
                }
                // Saved before real work starts, so these scores survive whatever happens next.
                dao.insert(BenchRun.of(core))
                val result = realWork(core) { flight.mark(it) }
                dao.update(result.timestamp, result.toJson())
                _state.value = BenchState.Done(result)
                com.phonefuturist.labs.run.LiveRun.end("%,d single-core · %,d multi-core".format(result.singleCore, result.multiCore))
                if (com.phonefuturist.labs.settings.AppSettings.autoPost) post(result)
            } catch (e: InvalidRunException) {
                _state.value = BenchState.Failed(e.message ?: "The run failed a check")
            } catch (e: InterruptedException) {
                _state.value = BenchState.Ready
            } catch (e: kotlinx.coroutines.CancellationException) {
                _state.value = BenchState.Ready
                throw e
            } catch (e: Throwable) {
                _state.value = BenchState.Failed("The run stopped: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                flight.stop()
                com.phonefuturist.labs.run.LiveRun.end()
            }
        }
    }

    /** Runs the real-work tests after the core ones. Stopping or failing here keeps [core]. */
    private suspend fun realWork(core: BenchResult, mark: (String) -> Unit): BenchResult = withContext(Dispatchers.Default) {
        val scope = this
        _state.value = BenchState.Running(Stage.RealWork, 0f, scores = core)
        try {
            val real = FullBenchRunner(getApplication()).run(
                onStage = { step, p ->
                    mark(step)
                    _state.value = BenchState.Running(Stage.RealWork, p, step, core, finishNow)
                    com.phonefuturist.labs.run.LiveRun.update(getApplication(), "PF Bench", step, Stage.progress(Stage.RealWork, p), "Bench")
                },
                cancelled = { finishNow || !scope.isActive },
            )
            core.copy(real = real.copy(timestamp = core.timestamp, charging = real.charging || core.charging))
        } catch (e: InterruptedException) {
            core.copy(realSkipped = "Stopped before real work finished.")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            core.copy(realSkipped = e.message ?: "The test stopped unexpectedly.")
        }
    }

    /** During real work this ends the run and keeps its scores; before that there is nothing to keep. */
    fun cancel() {
        val s = _state.value
        if (s is BenchState.Running && s.stage == Stage.RealWork) { finishNow = true; _state.value = s.copy(stopping = true) }
        else { job?.cancel(); _state.value = BenchState.Ready }
    }
    fun show(result: BenchResult) { if (job?.isActive != true) _state.value = BenchState.Done(result) }
    /** Removes one run from this phone. What was posted stays on the board. */
    fun delete(result: BenchResult) { viewModelScope.launch { dao.delete(result.timestamp) }; reset() }
    fun reset() { if (job?.isActive != true) _state.value = BenchState.Ready }
}
