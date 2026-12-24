package com.castrolabs.kbrl.app.history

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.castrolabs.kbrl.app.comparator.ComparatorState
import com.castrolabs.kbrl.app.export.ChartSpec
import com.castrolabs.kbrl.app.export.ChartSpecs
import com.castrolabs.kbrl.app.export.ExportRequest
import com.castrolabs.kbrl.app.export.Exports
import com.castrolabs.kbrl.app.simulator.DetailState
import com.castrolabs.kbrl.app.simulator.FrequencyState
import com.castrolabs.kbrl.app.simulator.MassState
import com.castrolabs.kbrl.app.stats.formatStat
import com.castrolabs.kbrl.data.ExperimentKind
import com.castrolabs.kbrl.data.ExperimentRecord
import com.castrolabs.kbrl.io.Experiments
import com.castrolabs.kbrl.io.ReportCsv
import com.castrolabs.kbrl.math.CurrencySpec
import com.castrolabs.kbrl.simulation.StatValue
import com.castrolabs.kbrl.simulation.research.FalseStrategyDetector
import java.util.UUID

/** Destino común de guardado y exportación, provisto por la aplicación a todas las pantallas de resultados. */
class ExperimentSink(val save: (ExperimentRecord) -> Unit, val export: (ExportRequest) -> Unit, val currency: CurrencySpec) {
    val format: (StatValue) -> String = { formatStat(it, currency) }
    fun newId(): String = UUID.randomUUID().toString()
}

val LocalExperimentSink = staticCompositionLocalOf<ExperimentSink?> { null }

private val Now get() = System.currentTimeMillis()

@Composable
fun MassActions(st: MassState, advanced: Boolean) {
    val sink = LocalExperimentSink.current ?: return
    val r = st.result ?: return
    val original = st.runStrategy ?: return
    val notes = FalseStrategyDetector.evaluate(r.report).let { v -> if (v.flagged) listOf(v.summary) + v.findings.map { it.text } else emptyList() }
    ExperimentActions(
        ExperimentKind.MASS_SESSIONS, r.sim.config.sessions, "${original.name} · ${r.sim.config.sessions} sesiones", ChartSpecs.mass(r, sink.currency.symbol), advanced,
        record = { c -> Experiments.fromMass(sink.newId(), c.name, Now, original, r.sim, r.acc, r.report, sink.format, c.mode, c.sampleEvery, c.tags) },
        onSave = sink.save, export = sink.export, notes = notes,
    )
}

@Composable
fun SessionActions(st: DetailState, advanced: Boolean) {
    val sink = LocalExperimentSink.current ?: return
    val a = st.analysis ?: return
    val rep = st.report ?: return
    val original = st.runStrategy ?: return
    ExperimentActions(
        ExperimentKind.SESSION, a.result.spins, "${original.name} · sesión (semilla ${st.runSeed})", ChartSpecs.session(a), advanced,
        record = { c -> Experiments.fromSession(sink.newId(), c.name, Now, original, st.runSeed, st.runCap, a, rep, sink.format, c.mode, c.sampleEvery, c.tags) },
        onSave = sink.save, export = sink.export,
    )
}

@Composable
fun SpinsActions(st: FrequencyState, advanced: Boolean) {
    val sink = LocalExperimentSink.current ?: return
    val r = st.report ?: return
    val layout = st.runLayout ?: return
    ExperimentActions(
        ExperimentKind.MASS_SPINS, st.runSpins, "Tiradas masivas · ${st.rules.displayName}", ChartSpecs.frequency(r, st.rules.wheel.pockets), advanced,
        record = { c -> Experiments.fromSpins(sink.newId(), c.name, Now, st.rules, layout, st.runSeed, st.runSpins, r, sink.format, c.mode, c.sampleEvery, c.tags) },
        onSave = sink.save, export = sink.export,
    )
}

@Composable
fun ComparisonActions(st: ComparatorState, advanced: Boolean, chart: ChartSpec?) {
    val sink = LocalExperimentSink.current ?: return
    val c = st.comparison ?: return
    if (st.rows.size != st.originals.size) return
    val reports = st.rows.map { it.report }
    val build = { ch: SaveChoice -> Experiments.fromComparison(sink.newId(), ch.name, Now, c, st.originals, reports, st.fingerprint, sink.format, ch.mode, ch.sampleEvery, ch.tags) }
    val flagged = st.rows.filter { FalseStrategyDetector.evaluate(it.report).flagged }.map { "Patrón de falsa estrategia: ${it.strategy.name}" }
    ExperimentActions(
        ExperimentKind.COMPARISON, c.sessions * st.originals.size, "Comparación de ${st.originals.size} estrategias", listOfNotNull(chart), advanced,
        record = build, onSave = sink.save, export = sink.export, notes = flagged,
        extra = listOf("CSV comparativo" to Exports.text("comparacion-${Exports.stamp()}.csv", Exports.CSV, "Comparación CSV", "Comparación exportada (CSV)") {
            ReportCsv.summary(build(SaveChoice("Comparación de ${st.originals.size} estrategias", emptySet(), com.castrolabs.kbrl.data.StorageMode.SUMMARY, 1)), it)
        }),
    )
}
