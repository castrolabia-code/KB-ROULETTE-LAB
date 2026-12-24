package com.castrolabs.kbrl.app.comparator

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.castrolabs.kbrl.app.simulator.RunStatus
import com.castrolabs.kbrl.app.simulator.remainingMs
import com.castrolabs.kbrl.io.Experiments
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.simulation.ComparisonRow
import com.castrolabs.kbrl.simulation.MassAccumulator
import com.castrolabs.kbrl.simulation.StatsReports
import com.castrolabs.kbrl.simulation.StrategyComparison
import com.castrolabs.kbrl.strategies.StrategyDefinition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

data class ComparatorState(
    val selected: List<String> = DEFAULT_SELECTION,
    val sessions: Long = 500,
    val spinCap: Long = 1000,
    val seed: Long = 20261223L,
    val controlled: Boolean = true,
    val status: RunStatus = RunStatus.IDLE,
    val done: Long = 0,
    val total: Long = 0,
    val elapsedMs: Long = 0,
    val rows: List<ComparisonRow> = emptyList(),
    val controlledRun: Boolean = true,
    val sortId: String = "final_capital",
    val descending: Boolean = true,
    val filterId: String? = null,
    val filterMin: Double? = null,
    val filterMax: Double? = null,
    val error: String? = null,
    /** Comparación completada y su huella exacta (para guardarla en el historial o exportarla). */
    val comparison: StrategyComparison? = null,
    val originals: List<StrategyDefinition> = emptyList(),
    val fingerprint: String = "",
) {
    val remaining: Long? get() = remainingMs(done, total, elapsedMs)

    /** Filas filtradas y ordenadas por el indicador elegido (sin valor: al final). */
    val visibleRows: List<ComparisonRow> get() {
        val filtered = rows.filter { r ->
            val id = filterId ?: return@filter true
            val v = r.report[id]?.value?.sortKey ?: return@filter false
            (filterMin == null || v >= filterMin) && (filterMax == null || v <= filterMax)
        }
        val withKey = filtered.map { it to it.report[sortId]?.value?.sortKey }
        val (has, none) = withKey.partition { it.second != null }
        val sorted = has.sortedBy { it.second!! }.let { if (descending) it.reversed() else it }
        return (sorted + none).map { it.first }
    }

    companion object {
        /** Diez estrategias por defecto, todas sobre apuestas sencillas o docenas para comparar progresiones. */
        val DEFAULT_SELECTION: List<String> = listOf(
            "p01-plana", "p02-martingala", "p03-gran-martingala", "p05-martingala-inversa", "p06-dalembert",
            "p08-fibonacci", "p09-labouchere", "p11-paroli", "p12-oscars-grind", "p16-geometrica",
        )
    }
}

class ComparatorViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(ComparatorState())
    val state: StateFlow<ComparatorState> = _state.asStateFlow()
    private var job: Job? = null

    fun update(f: (ComparatorState) -> ComparatorState) {
        if (_state.value.status == RunStatus.RUNNING) return
        _state.update(f)
    }

    /** Orden y filtro se pueden cambiar en cualquier momento: no recalculan nada. */
    fun view(f: (ComparatorState) -> ComparatorState) = _state.update(f)

    fun toggle(id: String) = update { s ->
        when {
            id in s.selected -> s.copy(selected = s.selected - id)
            s.selected.size >= StrategyComparison.MAX -> s
            else -> s.copy(selected = s.selected + id)
        }
    }

    fun run(rules: RouletteRules, all: List<StrategyDefinition>) {
        val st = _state.value
        val strategies = st.selected.mapNotNull { id -> all.firstOrNull { it.id == id } }
        val r = if (strategies.all { it.distributions.all { d -> d.wheel == rules.wheel } }) rules else RouletteRules.EUROPEAN
        val comparison = try {
            StrategyComparison(r, strategies, st.sessions, st.seed, st.spinCap, st.controlled)
        } catch (e: IllegalArgumentException) {
            _state.update { it.copy(status = RunStatus.ERROR, error = e.message) }; return
        }
        val total = st.sessions * strategies.size
        _state.update { it.copy(status = RunStatus.RUNNING, done = 0, total = total, elapsedMs = 0, rows = emptyList(), error = null) }
        job?.cancel()
        job = viewModelScope.launch {
            val t0 = SystemClock.elapsedRealtime()
            val done = AtomicLong()
            val block = (st.sessions / 20).coerceIn(1, 500)
            try {
                val ticker = launch {
                    while (isActive) {
                        kotlinx.coroutines.delay(200)
                        _state.update { it.copy(done = done.get(), elapsedMs = SystemClock.elapsedRealtime() - t0) }
                    }
                }
                val accs = withContext(Dispatchers.Default) {
                    comparison.simulations.map { sim ->
                        async {
                            val ctx = coroutineContext
                            var acc: MassAccumulator? = null
                            var from = 0L
                            while (from < sim.config.sessions) {
                                val until = minOf(sim.config.sessions, from + block)
                                val b = sim.simulateBlock(from, until) { !ctx.isActive } ?: return@async null
                                acc = acc?.merge(b) ?: b
                                done.addAndGet(until - from)
                                from = until
                            }
                            acc
                        }
                    }.awaitAll()
                }
                ticker.cancel()
                if (accs.any { it == null }) return@launch
                val rows = withContext(Dispatchers.Default) {
                    comparison.simulations.zip(accs).map { (sim, acc) -> ComparisonRow(sim.strategy, StatsReports.mass(sim, acc!!)) }
                }
                val fp = accs.joinToString("|") { Experiments.fingerprint(it!!) }
                _state.update { it.copy(status = RunStatus.DONE, rows = rows, done = total, controlledRun = st.controlled, elapsedMs = SystemClock.elapsedRealtime() - t0,
                    comparison = comparison, originals = strategies, fingerprint = fp) }
            } catch (e: RuntimeException) {
                _state.update { it.copy(status = RunStatus.ERROR, error = e.message) }
            }
        }
    }

    fun cancel() {
        job?.cancel()
        _state.update { it.copy(status = RunStatus.CANCELLED) }
    }
}
