package com.castrolabs.kbrl.app.simulator

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.simulation.FrequencyReport
import com.castrolabs.kbrl.simulation.MassAccumulator
import com.castrolabs.kbrl.simulation.MassConfig
import com.castrolabs.kbrl.simulation.MassSimulation
import com.castrolabs.kbrl.simulation.MassSummary
import com.castrolabs.kbrl.simulation.NextStep
import com.castrolabs.kbrl.simulation.PocketSampler
import com.castrolabs.kbrl.simulation.SessionRunner
import com.castrolabs.kbrl.simulation.SpinFrequencySimulation
import com.castrolabs.kbrl.simulation.SpinReport
import com.castrolabs.kbrl.simulation.Xoshiro256StarStar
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

enum class RunStatus { IDLE, RUNNING, PAUSED, DONE, CANCELLED, ERROR }

// ---------- Ruleta 2D ----------
data class LiveState(
    val rules: RouletteRules,
    val seed: Long,
    val history: List<Pocket> = emptyList(),
    val counts: Map<Pocket, Int> = emptyMap(),
    val lastPocket: Pocket? = null,
    val spinning: Boolean = false,
    val strategy: StrategyDefinition? = null,
    val next: NextStep? = null,
    val lastReport: SpinReport? = null,
    val bankroll: com.castrolabs.kbrl.math.Money? = null,
    /** Contador para que la interfaz anime cada giro aunque salga la misma casilla. */
    val spinId: Long = 0,
)

// ---------- Sesiones masivas ----------
data class MassState(
    val status: RunStatus = RunStatus.IDLE,
    val strategy: StrategyDefinition? = null,
    val sessions: Long = 1000,
    val spinCap: Long = 1000,
    val seed: Long = 20261223L,
    val done: Long = 0,
    val total: Long = 0,
    val spins: Long = 0,
    val elapsedMs: Long = 0,
    val summary: MassSummary? = null,
    val histogram: Pair<DoubleArray, LongArray>? = null,
    val rules: RouletteRules = RouletteRules.EUROPEAN,
    val error: String? = null,
) {
    val spinsPerSecond: Double get() = if (elapsedMs <= 0) 0.0 else spins * 1000.0 / elapsedMs
}

// ---------- Tiradas masivas ----------
data class FrequencyState(
    val status: RunStatus = RunStatus.IDLE,
    val spins: Long = 1_000_000,
    val seed: Long = 20261223L,
    val done: Long = 0,
    val elapsedMs: Long = 0,
    val report: FrequencyReport? = null,
    val rules: RouletteRules = RouletteRules.EUROPEAN,
    val error: String? = null,
)

class SimulatorViewModel(app: Application) : AndroidViewModel(app) {

    // ================= Ruleta 2D =================
    private val _live = MutableStateFlow(LiveState(RouletteRules.EUROPEAN, 20261223L))
    val live: StateFlow<LiveState> = _live.asStateFlow()
    private var liveSampler = PocketSampler(WheelProbabilities.balanced(RouletteRules.EUROPEAN.wheel), Xoshiro256StarStar(20261223L))
    private var liveSession: SessionRunner.LiveSession? = null

    fun configureLive(rules: RouletteRules, seed: Long, strategy: StrategyDefinition?) {
        val r = if (strategy != null && strategy.distributions.first().wheel != rules.wheel) RouletteRules.EUROPEAN else rules
        liveSampler = PocketSampler(WheelProbabilities.balanced(r.wheel), Xoshiro256StarStar(seed))
        liveSession = strategy?.let { SessionRunner(r, it, traceLimit = 0).start(reportRounds = true) }
        _live.value = LiveState(r, seed, strategy = strategy, next = liveSession?.next(), bankroll = liveSession?.bankroll)
    }

    /** Decide el resultado (generador o casilla manual). La apuesta ya está fijada en [LiveState.next]. */
    fun spin(manual: Pocket? = null) {
        val st = _live.value
        if (st.spinning || st.next is NextStep.Finished) return
        val pocket = manual ?: liveSampler.next()
        _live.update { it.copy(spinning = true, lastPocket = pocket, spinId = it.spinId + 1) }
    }

    /** Lo llama la interfaz cuando termina la animación (o de inmediato si está desactivada). */
    fun settle() {
        val st = _live.value
        val pocket = st.lastPocket ?: return
        if (!st.spinning) return
        val session = liveSession
        val report = session?.let { if (it.result == null) it.spin(pocket) else null }
        _live.update {
            it.copy(
                spinning = false,
                history = (listOf(pocket) + it.history).take(200),
                counts = it.counts + (pocket to ((it.counts[pocket] ?: 0) + 1)),
                lastReport = report ?: it.lastReport,
                next = session?.next(),
                bankroll = session?.bankroll,
            )
        }
    }

    fun stopLiveSession() {
        val s = liveSession ?: return
        if (s.betweenRounds) {
            val r = s.finish(com.castrolabs.kbrl.strategies.StopReason.MANUAL_STOP)
            _live.update { it.copy(next = NextStep.Finished(r)) }
        }
    }

    // ================= Sesiones masivas =================
    private val _mass = MutableStateFlow(MassState())
    val mass: StateFlow<MassState> = _mass.asStateFlow()
    private var massJob: Job? = null
    private var massSim: MassSimulation? = null
    private var massAcc: MassAccumulator? = null
    private var massNext = 0L
    private var massBlock = 1L

    fun setMass(f: (MassState) -> MassState) {
        if (_mass.value.status == RunStatus.RUNNING || _mass.value.status == RunStatus.PAUSED) return
        _mass.update { f(it).copy(status = if (it.status == RunStatus.DONE || it.status == RunStatus.CANCELLED) RunStatus.IDLE else it.status) }
    }

    fun startMass(rules: RouletteRules) {
        val st = _mass.value
        val strategy = st.strategy ?: return
        val r = if (strategy.distributions.first().wheel != rules.wheel) RouletteRules.EUROPEAN else rules
        val sim = try {
            MassSimulation(r, strategy, MassConfig(st.sessions, st.seed, st.spinCap))
        } catch (e: IllegalArgumentException) {
            _mass.update { it.copy(status = RunStatus.ERROR, error = e.message) }; return
        }
        massSim = sim
        massAcc = null
        massNext = 0
        // El tamaño de bloque depende solo de la configuración, no del dispositivo: resultados idénticos en cualquier equipo.
        massBlock = (st.sessions / 200).coerceIn(1, 1000)
        _mass.update { it.copy(status = RunStatus.RUNNING, done = 0, total = st.sessions, spins = 0, elapsedMs = 0, summary = null, histogram = null, rules = r, error = null) }
        resumeMass()
    }

    fun pauseMass() { if (_mass.value.status == RunStatus.RUNNING) _mass.update { it.copy(status = RunStatus.PAUSED) } }

    fun resumeMass() {
        val sim = massSim ?: return
        _mass.update { it.copy(status = RunStatus.RUNNING) }
        massJob?.cancel()
        massJob = viewModelScope.launch {
            val workers = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
            var lastTick = SystemClock.elapsedRealtime()
            try {
                while (massNext < sim.config.sessions && _mass.value.status == RunStatus.RUNNING) {
                    val starts = (0 until workers).map { massNext + it * massBlock }.filter { it < sim.config.sessions }
                    val blocks = withContext(Dispatchers.Default) {
                        starts.map { from ->
                            async {
                                val ctx = coroutineContext
                                sim.simulateBlock(from, minOf(sim.config.sessions, from + massBlock)) { !ctx.isActive }
                            }
                        }.awaitAll()
                    }
                    if (blocks.any { it == null }) return@launch
                    for (b in blocks) massAcc = massAcc?.merge(b!!) ?: b
                    massNext = minOf(sim.config.sessions, starts.last() + massBlock)
                    val now = SystemClock.elapsedRealtime()
                    val acc = massAcc!!
                    _mass.update { it.copy(done = acc.sessions, spins = acc.spins, elapsedMs = it.elapsedMs + (now - lastTick)) }
                    lastTick = now
                }
                val acc = massAcc
                if (massNext >= sim.config.sessions && acc != null) {
                    val summary = withContext(Dispatchers.Default) { MassSimulation.summarize(acc) to MassSimulation.histogram(acc) }
                    _mass.update { it.copy(status = RunStatus.DONE, summary = summary.first, histogram = summary.second) }
                }
            } catch (e: RuntimeException) {
                _mass.update { it.copy(status = RunStatus.ERROR, error = e.message) }
            }
        }
    }

    fun cancelMass() {
        massJob?.cancel()
        massSim = null
        massAcc = null
        _mass.update { it.copy(status = RunStatus.CANCELLED) }
    }

    // ================= Tiradas masivas =================
    private val _freq = MutableStateFlow(FrequencyState())
    val freq: StateFlow<FrequencyState> = _freq.asStateFlow()
    private var freqJob: Job? = null

    fun setFreq(f: (FrequencyState) -> FrequencyState) {
        if (_freq.value.status == RunStatus.RUNNING) return
        _freq.update(f)
    }

    fun startFrequency(rules: RouletteRules, layout: BetLayout) {
        val st = _freq.value
        if (st.spins !in 1..MassConfig.MAX_TOTAL_SPINS) { _freq.update { it.copy(status = RunStatus.ERROR, error = "Tiradas fuera de rango (1 a ${MassConfig.MAX_TOTAL_SPINS})") }; return }
        if (layout.isEmpty) { _freq.update { it.copy(status = RunStatus.ERROR, error = "El paño del editor está vacío") }; return }
        freqJob?.cancel()
        _freq.update { it.copy(status = RunStatus.RUNNING, done = 0, elapsedMs = 0, report = null, rules = rules, error = null) }
        freqJob = viewModelScope.launch {
            val t0 = SystemClock.elapsedRealtime()
            val sim = SpinFrequencySimulation(rules, layout, st.seed)
            val chunk = 1_000_000L
            while (sim.spins < st.spins) {
                val ok = withContext(Dispatchers.Default) {
                    val ctx = coroutineContext
                    sim.step(minOf(chunk, st.spins - sim.spins)) { !ctx.isActive }
                }
                if (!ok) return@launch
                _freq.update { it.copy(done = sim.spins, elapsedMs = SystemClock.elapsedRealtime() - t0) }
            }
            val report = withContext(Dispatchers.Default) { sim.report() }
            _freq.update { it.copy(status = RunStatus.DONE, report = report, elapsedMs = SystemClock.elapsedRealtime() - t0) }
        }
    }

    fun cancelFrequency() {
        freqJob?.cancel()
        _freq.update { it.copy(status = RunStatus.CANCELLED) }
    }
}
