package com.castrolabs.kbrl.app.simulator

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.castrolabs.kbrl.app.stats.MassResult
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.ExactAnalyzer
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.PocketRow
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.simulation.FrequencyReport
import com.castrolabs.kbrl.simulation.MassAccumulator
import com.castrolabs.kbrl.simulation.MassConfig
import com.castrolabs.kbrl.simulation.MassSimulation
import com.castrolabs.kbrl.simulation.NextStep
import com.castrolabs.kbrl.simulation.PocketSampler
import com.castrolabs.kbrl.simulation.RandomSpinSource
import com.castrolabs.kbrl.simulation.SessionAnalysis
import com.castrolabs.kbrl.simulation.SessionRunner
import com.castrolabs.kbrl.simulation.SessionTracker
import com.castrolabs.kbrl.simulation.SpinFrequencySimulation
import com.castrolabs.kbrl.simulation.SpinReport
import com.castrolabs.kbrl.simulation.StatsReport
import com.castrolabs.kbrl.simulation.StatsReports
import com.castrolabs.kbrl.simulation.Xoshiro256StarStar
import com.castrolabs.kbrl.strategies.StopReason
import com.castrolabs.kbrl.strategies.StrategyDefinition
import com.castrolabs.kbrl.strategies.progression.ProgressionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class RunStatus { IDLE, RUNNING, PAUSED, DONE, CANCELLED, ERROR }

/** Tiempo restante estimado por extrapolación lineal (null si aún no hay datos). */
fun remainingMs(done: Long, total: Long, elapsedMs: Long): Long? =
    if (done <= 0 || elapsedMs <= 0 || done >= total) null else (elapsedMs.toDouble() * (total - done) / done).toLong()

// ---------- Ruleta 2D ----------
data class LiveState(
    val rules: RouletteRules,
    val seed: Long,
    val history: List<Pocket> = emptyList(),
    val lastPocket: Pocket? = null,
    val spinning: Boolean = false,
    val auto: Boolean = false,
    /** El modo automático se pausó (el botón ofrece «Continuar»). */
    val autoPaused: Boolean = false,
    val strategy: StrategyDefinition? = null,
    val next: NextStep? = null,
    val lastReport: SpinReport? = null,
    val bankroll: Money? = null,
    val progression: ProgressionState? = null,
    /** Apuesta jugada en la última tirada (para el paño) y su análisis por número (ganadoras resaltadas). */
    val playedLayout: BetLayout? = null,
    val playedRows: Map<Pocket, PocketRow>? = null,
    val report: StatsReport? = null,
    val analysis: SessionAnalysis? = null,
    /** Contador para que la interfaz anime cada giro aunque salga la misma casilla. */
    val spinId: Long = 0,
)

// ---------- Sesión detallada ----------
data class DetailState(
    val status: RunStatus = RunStatus.IDLE,
    val strategy: StrategyDefinition? = null,
    val seed: Long = 20261223L,
    val spinCap: Long = 2000,
    val analysis: SessionAnalysis? = null,
    val report: StatsReport? = null,
    val error: String? = null,
    /** Estrategia original, semilla y tope de la última sesión completada. */
    val runStrategy: StrategyDefinition? = null,
    val runSeed: Long = 0,
    val runCap: Long = 0,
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
    val result: MassResult? = null,
    val rules: RouletteRules = RouletteRules.EUROPEAN,
    val error: String? = null,
    /** Estrategia original (sin el tope aplicado) de la ejecución en curso o terminada. */
    val runStrategy: StrategyDefinition? = null,
) {
    val spinsPerSecond: Double get() = if (elapsedMs <= 0) 0.0 else spins * 1000.0 / elapsedMs
    val remaining: Long? get() = remainingMs(done, total, elapsedMs)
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
    /** Distribución y parámetros de la última ejecución completada (para guardarla o exportarla). */
    val runLayout: BetLayout? = null,
    val runSeed: Long = 0,
    val runSpins: Long = 0,
) {
    val remaining: Long? get() = remainingMs(done, spins, elapsedMs)
}

class SimulatorViewModel(app: Application) : AndroidViewModel(app) {

    private fun compatible(rules: RouletteRules, strategy: StrategyDefinition?): RouletteRules =
        if (strategy != null && strategy.distributions.first().wheel != rules.wheel) RouletteRules.EUROPEAN else rules

    // ================= Ruleta 2D =================
    private val _live = MutableStateFlow(LiveState(RouletteRules.EUROPEAN, 20261223L))
    val live: StateFlow<LiveState> = _live.asStateFlow()
    private var liveSampler = PocketSampler(WheelProbabilities.balanced(RouletteRules.EUROPEAN.wheel), Xoshiro256StarStar(20261223L))
    private var liveSession: SessionRunner.LiveSession? = null
    private var liveTracker: SessionTracker? = null
    private var autoJob: Job? = null

    fun configureLive(rules: RouletteRules, seed: Long, strategy: StrategyDefinition?) {
        autoJob?.cancel()
        val r = compatible(rules, strategy)
        liveSampler = PocketSampler(WheelProbabilities.balanced(r.wheel), Xoshiro256StarStar(seed))
        liveSession = strategy?.let { SessionRunner(r, it, traceLimit = 0).start(reportRounds = true) }
        liveTracker = strategy?.let { SessionTracker(it.session.initialBankroll) }
        _live.value = LiveState(r, seed, strategy = strategy, next = liveSession?.next(), bankroll = liveSession?.bankroll,
            progression = liveSession?.progressionState).withReport()
    }

    private fun LiveState.withReport(): LiveState {
        val s = liveSession ?: return this
        val t = liveTracker ?: return this
        val strategy = strategy ?: return this
        val finished = s.result
        val analysis = SessionAnalysis(rules, strategy, finished ?: s.snapshot(), t, finished = finished != null)
        return copy(analysis = analysis, report = StatsReports.session(analysis))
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
        val played = (st.next as? NextStep.Bet)?.layout
        val report = session?.let { if (it.result == null) it.spin(pocket) else null }
        report?.completedRound?.let { liveTracker?.onRound(it) }
        val next = session?.next()
        if (next is NextStep.Finished) liveTracker?.close()
        _live.update {
            it.copy(
                spinning = false,
                history = (listOf(pocket) + it.history).take(200),
                lastReport = report ?: it.lastReport,
                next = next,
                bankroll = session?.bankroll,
                progression = session?.progressionState,
                playedLayout = played ?: it.playedLayout,
                playedRows = played?.let { l -> ExactAnalyzer(it.rules).analyze(l).rows.associateBy { r -> r.pocket } } ?: it.playedRows,
                auto = it.auto && next !is NextStep.Finished,
            ).withReport()
        }
        if (_live.value.auto) {
            autoJob?.cancel()
            autoJob = viewModelScope.launch { delay(AUTO_PAUSE_MS); if (_live.value.auto) spin() }
        }
    }

    fun startAuto() {
        if (_live.value.next is NextStep.Finished) return
        _live.update { it.copy(auto = true, autoPaused = false) }
        if (!_live.value.spinning) spin()
    }

    fun pauseAuto() {
        autoJob?.cancel()
        _live.update { it.copy(auto = false, autoPaused = true) }
    }

    /** Finaliza la sesión. Si queda una ronda con fichas en prisión, se informa el importe retenido. */
    fun stopLiveSession() {
        autoJob?.cancel()
        val s = liveSession ?: return
        if (_live.value.spinning) return
        val r = s.finish(StopReason.MANUAL_STOP)
        liveTracker?.close()
        _live.update { it.copy(next = NextStep.Finished(r), auto = false, autoPaused = false, bankroll = s.bankroll).withReport() }
    }

    // ================= Sesión detallada =================
    private val _detail = MutableStateFlow(DetailState())
    val detail: StateFlow<DetailState> = _detail.asStateFlow()
    private var detailJob: Job? = null

    fun setDetail(f: (DetailState) -> DetailState) {
        if (_detail.value.status == RunStatus.RUNNING) return
        _detail.update(f)
    }

    fun runDetail(rules: RouletteRules) {
        val st = _detail.value
        val strategy = st.strategy ?: return
        if (st.spinCap !in 1..MAX_DETAIL_SPINS) { _detail.update { it.copy(status = RunStatus.ERROR, error = "Tiradas fuera de rango (1 a $MAX_DETAIL_SPINS)") }; return }
        val r = compatible(rules, strategy)
        val s = strategy.copy(session = strategy.session.copy(maxSpins = minOf(strategy.session.maxSpins ?: Long.MAX_VALUE, st.spinCap)))
        detailJob?.cancel()
        _detail.update { it.copy(status = RunStatus.RUNNING, error = null) }
        detailJob = viewModelScope.launch {
            try {
                val a = withContext(Dispatchers.Default) {
                    val ctx = coroutineContext
                    SessionAnalysis.run(r, s, RandomSpinSource(PocketSampler(WheelProbabilities.balanced(r.wheel), Xoshiro256StarStar(st.seed)))) { !ctx.isActive }
                } ?: return@launch
                _detail.update { it.copy(status = RunStatus.DONE, analysis = a, report = StatsReports.session(a), runStrategy = strategy, runSeed = st.seed, runCap = st.spinCap) }
            } catch (e: RuntimeException) {
                _detail.update { it.copy(status = RunStatus.ERROR, error = e.message) }
            }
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
        val r = compatible(rules, strategy)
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
        _mass.update { it.copy(status = RunStatus.RUNNING, done = 0, total = st.sessions, spins = 0, elapsedMs = 0, result = null, rules = r, error = null, runStrategy = strategy) }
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
                    val result = withContext(Dispatchers.Default) { MassResult(sim, acc, StatsReports.mass(sim, acc)) }
                    _mass.update { it.copy(status = RunStatus.DONE, result = result) }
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
            _freq.update { it.copy(status = RunStatus.DONE, report = report, elapsedMs = SystemClock.elapsedRealtime() - t0, runLayout = layout, runSeed = st.seed, runSpins = st.spins) }
        }
    }

    fun cancelFrequency() {
        freqJob?.cancel()
        _freq.update { it.copy(status = RunStatus.CANCELLED) }
    }

    companion object {
        const val AUTO_PAUSE_MS = 350L
        const val MAX_DETAIL_SPINS = 10_000_000L
    }
}
