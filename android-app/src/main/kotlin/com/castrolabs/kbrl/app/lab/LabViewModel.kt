package com.castrolabs.kbrl.app.lab

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.castrolabs.kbrl.app.simulator.RunStatus
import com.castrolabs.kbrl.app.simulator.remainingMs
import com.castrolabs.kbrl.io.SpinSequenceParser
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelKind
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.simulation.MassAccumulator
import com.castrolabs.kbrl.simulation.StatsReport
import com.castrolabs.kbrl.simulation.StatsReports
import com.castrolabs.kbrl.simulation.research.Autocorrelation
import com.castrolabs.kbrl.simulation.research.BiasStudy
import com.castrolabs.kbrl.simulation.research.DataOrigin
import com.castrolabs.kbrl.simulation.research.DelayRow
import com.castrolabs.kbrl.simulation.research.DistributionComparison
import com.castrolabs.kbrl.simulation.research.FalseStrategyDetector
import com.castrolabs.kbrl.simulation.research.FalseStrategyVerdict
import com.castrolabs.kbrl.simulation.research.FrequencyTable
import com.castrolabs.kbrl.simulation.research.RunAnalysis
import com.castrolabs.kbrl.simulation.research.SensitivityAnalysis
import com.castrolabs.kbrl.simulation.research.SensitivityParameter
import com.castrolabs.kbrl.simulation.research.SequenceAnalysis
import com.castrolabs.kbrl.simulation.research.SpinDataset
import com.castrolabs.kbrl.simulation.research.StressConfig
import com.castrolabs.kbrl.simulation.research.StressOutcome
import com.castrolabs.kbrl.simulation.research.StressScenario
import com.castrolabs.kbrl.simulation.research.StressTest
import com.castrolabs.kbrl.simulation.research.TimeMachine
import com.castrolabs.kbrl.simulation.research.TimeMachineResult
import com.castrolabs.kbrl.simulation.research.TransitionMatrix
import com.castrolabs.kbrl.simulation.research.WheelCategories
import com.castrolabs.kbrl.simulation.research.WheelProfile
import com.castrolabs.kbrl.strategies.StrategyDefinition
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
import java.util.concurrent.atomic.AtomicLong

/** Todos los análisis de un conjunto, calculados una vez fuera del hilo principal. */
class AnalysisBundle(
    val dataset: DatasetInfo,
    val pockets: List<Pocket>,
    val analysis: SequenceAnalysis,
    val profileName: String,
    val pocketTable: FrequencyTable,
    val groupTables: List<FrequencyTable>,
    val pocketDelays: List<DelayRow>,
    val groupDelays: List<Pair<String, List<DelayRow>>>,
    val runs: List<RunAnalysis>,
    val transitions: List<TransitionMatrix>,
    val autocorrelations: List<Autocorrelation>,
    val warnings: List<String>,
)

class SensitivityRow(val value: Long, val report: StatsReport, val verdict: FalseStrategyVerdict)

data class LabState(
    val datasets: List<DatasetInfo> = emptyList(),
    val profiles: List<WheelProfile> = emptyList(),
    val selectedId: String? = null,
    val profileId: String? = null,
    val bundle: AnalysisBundle? = null,
    val analyzing: Boolean = false,
    val message: String? = null,
    // Sesgos
    val biasFraction: Double = 0.5,
    val biasCandidates: Int = 3,
    val bias: BiasStudy? = null,
    val segments: DistributionComparison? = null,
    // Máquina del tiempo
    val tmStrategy: StrategyDefinition? = null,
    val tmConsecutive: Boolean = false,
    val tmStatus: RunStatus = RunStatus.IDLE,
    val tm: TimeMachineResult? = null,
    val tmSelected: Int = 0,
    // Resistencia
    val stressStrategy: StrategyDefinition? = null,
    val scenario: StressScenario = StressScenario.WORST_ALWAYS,
    val stressLength: Int = 10,
    val stressStart: Int = 50,
    val stressCapitals: String = "100, 500, 1000",
    val stressMaxima: String = "sin límite, 100, 500",
    val stressStatus: RunStatus = RunStatus.IDLE,
    val stress: List<StressOutcome>? = null,
    // Sensibilidad
    val sensStrategy: StrategyDefinition? = null,
    val parameter: SensitivityParameter = SensitivityParameter.INITIAL_CAPITAL,
    val sensValues: String = "100, 250, 500, 1000, 2000",
    val sensSessions: Long = 500,
    val sensCap: Long = 1000,
    val sensSeed: Long = 20261224L,
    val sensStatus: RunStatus = RunStatus.IDLE,
    val sensDone: Long = 0,
    val sensTotal: Long = 0,
    val sensElapsedMs: Long = 0,
    val sensRows: List<SensitivityRow>? = null,
    val sensParameterRun: SensitivityParameter = SensitivityParameter.INITIAL_CAPITAL,
    val error: String? = null,
) {
    val sensRemaining: Long? get() = remainingMs(sensDone, sensTotal, sensElapsedMs)
    val selected: DatasetInfo? get() = datasets.firstOrNull { it.id == selectedId }
}

private fun money(t: String): Money? = runCatching { Money.parse(t.replace(',', '.')) }.getOrNull()

/** Separa listas: «;», espacios o «, » (coma seguida de espacio); «2,5» se conserva como decimal. */
fun splitList(text: String): List<String> = text.split(Regex("\\s*;\\s*|,\\s+|\\s+")).map { it.trim().trimEnd(',') }.filter { it.isNotEmpty() }

class LabViewModel(app: Application) : AndroidViewModel(app) {
    private val store = LabStore(app)
    private val _state = MutableStateFlow(LabState())
    val state: StateFlow<LabState> = _state.asStateFlow()
    private var analysisJob: Job? = null
    private var toolJob: Job? = null

    init { reload() }

    private fun reload() {
        viewModelScope.launch {
            val (d, p) = withContext(Dispatchers.IO) { store.datasets() to store.profiles() }
            _state.update { it.copy(datasets = d, profiles = p) }
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }
    fun update(f: (LabState) -> LabState) = _state.update(f)

    /** Perfiles disponibles para un cilindro: el equilibrado primero. */
    fun profilesFor(wheel: WheelKind): List<WheelProfile> = listOf(WheelProfile.balanced(wheel)) + _state.value.profiles.filter { it.wheel == wheel }

    private fun modelFor(wheel: WheelKind, profileId: String?): Pair<WheelProbabilities, String> {
        val p = profilesFor(wheel).firstOrNull { it.id == profileId } ?: WheelProfile.balanced(wheel)
        return p.model() to p.name
    }

    // ---------- Datos ----------

    /** Importa texto (TXT/CSV): solo 0, 00 y 1..36; los errores se informan con línea y columna. */
    fun importText(name: String, text: String, wheel: WheelKind, origin: DataOrigin) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) { SpinSequenceParser.parse(text, wheel) }
            if (result.pockets.isEmpty()) {
                _state.update { it.copy(message = "No se encontraron tiradas válidas" + issuesText(result.issues.size, result.issues.firstOrNull()?.let { i -> "línea ${i.line}, columna ${i.column}: «${i.token}» — ${i.message}" })) }
                return@launch
            }
            val d = SpinDataset("ds-${System.currentTimeMillis()}", name.ifBlank { "Datos ${_state.value.datasets.size + 1}" }, wheel, origin, result.pockets,
                if (result.issues.isEmpty()) "" else "${result.issues.size} valores rechazados al importar")
            save(d, "Importadas ${result.pockets.size} tiradas" + issuesText(result.issues.size, result.issues.firstOrNull()?.let { i -> "línea ${i.line}, columna ${i.column}: «${i.token}» — ${i.message}" }))
        }
    }

    private fun issuesText(n: Int, first: String?) = if (n == 0) "" else ". $n valores rechazados (primero: $first)"

    fun generate(name: String, wheel: WheelKind, spins: Int, seed: Long, profileId: String?) {
        viewModelScope.launch {
            try {
                val (model, pname) = modelFor(wheel, profileId)
                val d = withContext(Dispatchers.Default) { SpinDataset.simulated("sim-${System.currentTimeMillis()}", name.ifBlank { "Simulación $pname" }, model, spins, seed) }
                save(d, "Generadas $spins tiradas simuladas")
            } catch (e: IllegalArgumentException) {
                _state.update { it.copy(message = e.message) }
            }
        }
    }

    private suspend fun save(d: SpinDataset, message: String) {
        try {
            withContext(Dispatchers.IO) { store.saveDataset(d) }
            val list = withContext(Dispatchers.IO) { store.datasets() }
            _state.update { it.copy(datasets = list, message = message) }
            select(d.id)
        } catch (e: RuntimeException) {
            _state.update { it.copy(message = "No se pudo guardar: ${e.message}") }
        }
    }

    fun deleteDataset(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.deleteDataset(id) }
            val list = withContext(Dispatchers.IO) { store.datasets() }
            _state.update { s -> s.copy(datasets = list, selectedId = s.selectedId.takeIf { it != id }, bundle = s.bundle?.takeIf { it.dataset.id != id }) }
        }
    }

    fun select(id: String, profileId: String? = _state.value.profileId) {
        val info = _state.value.datasets.firstOrNull { it.id == id } ?: return
        analysisJob?.cancel()
        _state.update { it.copy(selectedId = id, profileId = profileId, analyzing = true, bias = null, segments = null, tm = null, error = null) }
        analysisJob = viewModelScope.launch {
            val bundle = withContext(Dispatchers.Default) {
                val d = store.loadDataset(info) ?: return@withContext null
                val (model, pname) = modelFor(info.wheel, profileId)
                val a = SequenceAnalysis(info.wheel, d.pockets, model, info.origin)
                AnalysisBundle(
                    info, d.pockets, a, pname, a.pocketFrequencies(), a.groupFrequencies(), a.pocketDelays(),
                    listOf(WheelCategories.color(info.wheel), WheelCategories.dozens(info.wheel), WheelCategories.columns(info.wheel)).map { it.label to a.groupDelays(it) },
                    a.standardRuns(),
                    listOf(a.transitions(WheelCategories.color(info.wheel)), a.transitions(WheelCategories.dozens(info.wheel))),
                    a.autocorrelations(), a.warnings(),
                )
            }
            _state.update { it.copy(bundle = bundle, analyzing = false, message = if (bundle == null) "No se pudo leer el conjunto de datos" else it.message) }
        }
    }

    // ---------- Perfiles ----------

    fun profileFromDataset(name: String, smoothing: Long) {
        val b = _state.value.bundle ?: return
        val p = WheelProfile.fromCounts("wp-${System.currentTimeMillis()}", name.ifBlank { "Perfil de ${b.dataset.name}" }, b.dataset.wheel, b.analysis.counts, b.dataset.origin, smoothing)
        saveProfile(p)
    }

    /** Perfil manual: peso 1 en todas las casillas salvo las indicadas como "17:2, 0:3". */
    fun manualProfile(name: String, wheel: WheelKind, spec: String) {
        val w = LongArray(wheel.pockets.size) { 1 }
        for (part in spec.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }) {
            val (k, v) = part.split(':').map { it.trim() }.takeIf { it.size == 2 } ?: run { _state.update { it.copy(message = "Formato inválido: «$part» (use número:peso)") }; return }
            val pocket = Pocket.parseOrNull(k)?.takeIf { wheel.contains(it) } ?: run { _state.update { it.copy(message = "Casilla inválida: «$k»") }; return }
            val weight = v.toLongOrNull()?.takeIf { it in 0..WheelProfile.MAX_WEIGHT } ?: run { _state.update { it.copy(message = "Peso inválido: «$v»") }; return }
            w[wheel.pockets.indexOf(pocket)] = weight
        }
        saveProfile(WheelProfile("wp-${System.currentTimeMillis()}", name.ifBlank { "Rueda experimental" }, wheel, w.toList(), DataOrigin.MANUAL, "Definido a mano: $spec"))
    }

    private fun saveProfile(p: WheelProfile) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { store.saveProfile(p) }
                val list = withContext(Dispatchers.IO) { store.profiles() }
                _state.update { it.copy(profiles = list, message = "Perfil «${p.name}» guardado") }
            } catch (e: IllegalArgumentException) {
                _state.update { it.copy(message = e.message) }
            }
        }
    }

    fun deleteProfile(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.deleteProfile(id) }
            val list = withContext(Dispatchers.IO) { store.profiles() }
            _state.update { s -> s.copy(profiles = list, profileId = s.profileId.takeIf { it != id }) }
        }
    }

    // ---------- Sesgos ----------

    fun runBias() {
        val b = _state.value.bundle ?: return
        val st = _state.value
        viewModelScope.launch {
            try {
                val (bias, seg) = withContext(Dispatchers.Default) {
                    val study = b.analysis.biasStudy(st.biasFraction, st.biasCandidates)
                    study to b.analysis.compareSegments(study.explorationSize)
                }
                _state.update { it.copy(bias = bias, segments = seg, error = null) }
            } catch (e: IllegalArgumentException) {
                _state.update { it.copy(error = e.message) }
            }
        }
    }

    // ---------- Máquina del tiempo ----------

    fun runTimeMachine(rules: RouletteRules) {
        val st = _state.value
        val b = st.bundle ?: return
        val strategy = st.tmStrategy ?: return
        val r = if (rules.wheel == b.dataset.wheel) rules else if (b.dataset.wheel == WheelKind.SINGLE_ZERO) RouletteRules.EUROPEAN else RouletteRules.AMERICAN
        if (strategy.distributions.any { it.wheel != r.wheel }) { _state.update { it.copy(error = "La estrategia no corresponde al cilindro de los datos") }; return }
        toolJob?.cancel()
        _state.update { it.copy(tmStatus = RunStatus.RUNNING, tm = null, error = null) }
        toolJob = viewModelScope.launch {
            try {
                val res = withContext(Dispatchers.Default) {
                    val ctx = coroutineContext
                    TimeMachine.replay(r, strategy, b.pockets, st.tmConsecutive, model = b.analysis.model) { !ctx.isActive }
                } ?: return@launch
                _state.update { it.copy(tmStatus = RunStatus.DONE, tm = res, tmSelected = 0) }
            } catch (e: IllegalArgumentException) {
                _state.update { it.copy(tmStatus = RunStatus.ERROR, error = e.message) }
            }
        }
    }

    // ---------- Resistencia ----------

    private fun parseMoneyList(text: String, allowNone: Boolean): List<Money?>? = splitList(text.replace("sin límite", "sin")).map { t ->
        if (allowNone && (t.startsWith("sin") || t == "-" || t == "∞")) null
        else money(t)?.takeIf { it.isPositive } ?: return null
    }

    fun runStress(rules: RouletteRules) {
        val st = _state.value
        val strategy = st.stressStrategy ?: return
        val caps = parseMoneyList(st.stressCapitals, false)?.filterNotNull()
        val maxima = parseMoneyList(st.stressMaxima, true)
        if (caps.isNullOrEmpty() || maxima.isNullOrEmpty()) { _state.update { it.copy(error = "Revise los capitales y los máximos de mesa (números separados por comas)") }; return }
        val r = if (strategy.distributions.first().wheel == rules.wheel) rules else RouletteRules.EUROPEAN
        val test = try {
            StressTest(r, strategy, StressConfig(st.scenario, st.stressLength, st.stressStart), caps, maxima)
        } catch (e: IllegalArgumentException) { _state.update { it.copy(error = e.message) }; return }
        toolJob?.cancel()
        _state.update { it.copy(stressStatus = RunStatus.RUNNING, stress = null, error = null) }
        toolJob = viewModelScope.launch {
            val out = withContext(Dispatchers.Default) { val ctx = coroutineContext; test.run { !ctx.isActive } } ?: return@launch
            _state.update { it.copy(stressStatus = RunStatus.DONE, stress = out) }
        }
    }

    // ---------- Sensibilidad ----------

    fun runSensitivity(rules: RouletteRules) {
        val st = _state.value
        val strategy = st.sensStrategy ?: return
        val values = splitList(st.sensValues).map { t ->
            if (st.parameter.isMoney) money(t)?.micros else t.toLongOrNull()
        }
        if (values.isEmpty() || values.any { it == null }) { _state.update { it.copy(error = "Valores inválidos: use números separados por comas") }; return }
        val r = if (strategy.distributions.first().wheel == rules.wheel) rules else RouletteRules.EUROPEAN
        val model = st.bundle?.analysis?.model?.takeIf { it.wheel == r.wheel && !it.isBalanced }
        val analysis = try {
            SensitivityAnalysis(r, strategy, st.parameter, values.filterNotNull(), st.sensSessions, st.sensSeed, st.sensCap, model)
        } catch (e: IllegalArgumentException) { _state.update { it.copy(error = e.message) }; return }
        val total = st.sensSessions * analysis.simulations.size
        toolJob?.cancel()
        _state.update { it.copy(sensStatus = RunStatus.RUNNING, sensRows = null, sensDone = 0, sensTotal = total, sensElapsedMs = 0, error = null, sensParameterRun = st.parameter) }
        toolJob = viewModelScope.launch {
            val t0 = SystemClock.elapsedRealtime()
            val done = AtomicLong()
            val ticker = launch { while (isActive) { delay(200); _state.update { it.copy(sensDone = done.get(), sensElapsedMs = SystemClock.elapsedRealtime() - t0) } } }
            try {
                val block = (st.sensSessions / 20).coerceIn(1, 500)
                val accs = withContext(Dispatchers.Default) {
                    analysis.simulations.map { sim ->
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
                    analysis.simulations.zip(accs).mapIndexed { i, (sim, acc) ->
                        val rep = StatsReports.mass(sim, acc!!)
                        SensitivityRow(analysis.values[i], rep, FalseStrategyDetector.evaluate(rep))
                    }
                }
                _state.update { it.copy(sensStatus = RunStatus.DONE, sensRows = rows, sensDone = total, sensElapsedMs = SystemClock.elapsedRealtime() - t0) }
            } catch (e: RuntimeException) {
                ticker.cancel()
                _state.update { it.copy(sensStatus = RunStatus.ERROR, error = e.message) }
            }
        }
    }

    fun cancelTool() {
        toolJob?.cancel()
        _state.update {
            it.copy(
                tmStatus = if (it.tmStatus == RunStatus.RUNNING) RunStatus.CANCELLED else it.tmStatus,
                stressStatus = if (it.stressStatus == RunStatus.RUNNING) RunStatus.CANCELLED else it.stressStatus,
                sensStatus = if (it.sensStatus == RunStatus.RUNNING) RunStatus.CANCELLED else it.sensStatus,
            )
        }
    }
}
