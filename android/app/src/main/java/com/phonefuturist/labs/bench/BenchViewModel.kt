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
    data class Running(val stage: Stage, val progress: Float) : BenchState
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
            val outcome = ResultPoster(getApplication()).post(result)
            _posts.value = _posts.value + (result.timestamp to PostState.Done(outcome))
        }
    }

    private val dao = BenchDb.get(app).runs()
    private val _state = MutableStateFlow<BenchState>(BenchState.Ready)
    val state: StateFlow<BenchState> = _state.asStateFlow()
    val history: StateFlow<List<BenchResult>> =
        dao.all().map { runs -> runs.map { it.result } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            _state.value = BenchState.Running(Stage.SingleCore, 0f)
            val flight = com.phonefuturist.labs.flight.FlightRecorder.start(getApplication<Application>(), "PF Bench")
            try {
                val result = withContext(Dispatchers.Default) {
                    val scope = this
                    BenchRunner(getApplication()).run(
                        onStage = { s, p ->
                            flight.mark(s.label); _state.value = BenchState.Running(s, p)
                            com.phonefuturist.labs.run.LiveRun.update(getApplication(), "PF Bench", s.label, (s.ordinal + p) / Stage.entries.size, "Bench")
                        },
                        cancelled = { !scope.isActive },
                    )
                }
                dao.insert(BenchRun.of(result))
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

    fun cancel() { job?.cancel(); _state.value = BenchState.Ready }
    fun show(result: BenchResult) { if (job?.isActive != true) _state.value = BenchState.Done(result) }
    fun reset() { if (job?.isActive != true) _state.value = BenchState.Ready }
}
