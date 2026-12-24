package com.castrolabs.kbrl.app.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.castrolabs.kbrl.app.R
import com.castrolabs.kbrl.app.charts.BarItem
import com.castrolabs.kbrl.app.charts.BarsChart
import com.castrolabs.kbrl.app.charts.CdfChart
import com.castrolabs.kbrl.app.charts.ChartLegend
import com.castrolabs.kbrl.app.charts.ColumnsChart
import com.castrolabs.kbrl.app.charts.HistogramChart
import com.castrolabs.kbrl.app.charts.SeriesChart
import com.castrolabs.kbrl.app.library.Section
import com.castrolabs.kbrl.app.simulator.pocketColor
import com.castrolabs.kbrl.app.ui.Format
import com.castrolabs.kbrl.app.ui.LocalOutcomeColors
import com.castrolabs.kbrl.math.CurrencySpec
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.simulation.FrequencyReport
import com.castrolabs.kbrl.simulation.MassAccumulator
import com.castrolabs.kbrl.simulation.MassSimulation
import com.castrolabs.kbrl.simulation.SessionAnalysis
import com.castrolabs.kbrl.simulation.StatLevel
import com.castrolabs.kbrl.simulation.StatValue
import com.castrolabs.kbrl.simulation.StatsReport
import com.castrolabs.kbrl.simulation.research.FalseStrategyDetector
import com.castrolabs.kbrl.simulation.research.FalseStrategyVerdict
import com.castrolabs.kbrl.statistics.RunLengthHistogram
import com.castrolabs.kbrl.strategies.StopReason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Selector Básico / Avanzado. Solo cambia la cantidad de información: no recalcula ni reinicia nada. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsModeSelector(advanced: Boolean, onChange: (Boolean) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.testTag("stats_mode")) {
        SegmentedButton(!advanced, { onChange(false) }, SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(R.string.stats_basic)) }
        SegmentedButton(advanced, { onChange(true) }, SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.stats_advanced)) }
    }
}

fun formatStat(v: StatValue, currency: CurrencySpec): String = when (v) {
    is StatValue.Count -> Format.integer(v.n)
    is StatValue.Amount -> {
        val main = v.exact?.let { Format.money(it, currency) } ?: Format.money(Money(Math.round(v.value * 100.0) * 10_000L), currency)
        main + (v.interval?.let { " [${Format.decimal(it.lower, 2)} ; ${Format.decimal(it.upper, 2)}]" } ?: "")
    }
    is StatValue.Proportion -> Format.percent(v.p) + (v.interval?.let { " [${Format.percent(it.lower)} – ${Format.percent(it.upper)}]" } ?: "")
    is StatValue.Exact -> Format.probability(v.value)
    is StatValue.Number -> if (v.value.isNaN()) "—" else Format.decimal(v.value, v.decimals) +
        (v.interval?.let { " [${Format.decimal(it.lower, v.decimals)} ; ${Format.decimal(it.upper, v.decimals)}]" } ?: "")
    is StatValue.Text -> v.text
}

/** Lista de indicadores del modo elegido. Tocar un indicador con ayuda muestra su explicación. */
@Composable
fun IndicatorList(report: StatsReport, level: StatLevel, currency: CurrencySpec) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        var lastLevel = StatLevel.BASIC
        for (ind in report.visible(level)) {
            if (level == StatLevel.ADVANCED && ind.level != lastLevel) {
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text(stringResource(R.string.stats_advanced_only), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                lastLevel = ind.level
            }
            Column(Modifier.fillMaxWidth().clickable(enabled = ind.help.isNotEmpty()) { open = if (open == ind.id) null else ind.id }.padding(vertical = 2.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(ind.label + if (ind.help.isNotEmpty()) " ⓘ" else "", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(formatStat(ind.value, currency), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
                if (open == ind.id) Text(ind.help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }
        }
        for (n in report.notes(level)) Text("• " + n.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Resultado de una simulación masiva listo para mostrar. */
class MassResult(val sim: MassSimulation, val acc: MassAccumulator, val report: StatsReport)

private class MassCharts(
    val histogram: Pair<DoubleArray, LongArray>?,
    val cdf: List<Pair<Double, Double>>,
    val drawdowns: Pair<DoubleArray, LongArray>?,
    val filtered: Int,
)

/** Informe y gráficos de sesiones masivas, con filtro por motivo de fin. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MassResultsView(result: MassResult, level: StatLevel, currency: CurrencySpec) {
    val acc = result.acc
    Section(stringResource(R.string.sim_results)) { IndicatorList(result.report, level, currency) }
    FalseStrategySection(remember(result) { FalseStrategyDetector.evaluate(result.report) })
    val present = StopReason.entries.filter { acc.stopReasons[it.ordinal] > 0 }
    var filter by remember(result) { mutableStateOf<Set<StopReason>>(emptySet()) }
    val charts by produceState<MassCharts?>(null, result, filter) {
        value = withContext(Dispatchers.Default) {
            if (!acc.keepsSessions) return@withContext null
            val reasons = filter.takeIf { it.isNotEmpty() }
            val nets = acc.values({ it.net }, reasons)
            MassCharts(
                MassSimulation.histogram(nets), MassSimulation.cumulative(nets),
                MassSimulation.histogram(acc.values({ it.maxDrawdown }, reasons)), nets.size,
            )
        }
    }
    val oc = LocalOutcomeColors.current
    Section(stringResource(R.string.chart_stop_reasons)) {
        BarsChart(
            present.map { BarItem(it.displayName, acc.stopReasons[it.ordinal].toDouble() / acc.sessions) },
            "Motivos de fin de las sesiones", format = { Format.percent(it) },
        )
    }
    if (present.size > 1) {
        Text(stringResource(R.string.chart_filter), style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (r in present) FilterChip(r in filter, { filter = if (r in filter) filter - r else filter + r }, label = { Text(r.displayName) })
        }
    }
    val c = charts
    if (c != null && c.filtered > 0) {
        Section(stringResource(R.string.sim_histogram)) {
            c.histogram?.let { (e, k) -> HistogramChart(e, k, "Histograma del resultado neto por sesión") }
            ChartLegend(stringResource(R.string.chart_sessions_shown, c.filtered))
        }
        if (level == StatLevel.ADVANCED) {
            Section(stringResource(R.string.chart_cdf)) { CdfChart(c.cdf, "Distribución acumulada del resultado por sesión") }
            c.drawdowns?.let { (e, k) ->
                Section(stringResource(R.string.chart_max_losses)) { HistogramChart(e, k, "Distribución de máximas pérdidas", signed = false, color = oc.loss) }
            }
            val observed = (result.report["return_on_staked"]?.value as? StatValue.Proportion)?.p
            val ev = (result.report["ev_per_unit"]?.value as? StatValue.Exact)?.value?.toDouble()
            if (observed != null && ev != null) Section(stringResource(R.string.chart_theory_vs_observed)) {
                BarsChart(
                    listOf(BarItem(stringResource(R.string.sim_exact_return), ev, oc.held), BarItem(stringResource(R.string.sim_observed_return), observed)),
                    "Retorno teórico frente a observado", format = { Format.percent(it) },
                )
                Text(stringResource(R.string.sim_wald_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }
        }
    } else if (!acc.keepsSessions) ChartLegend(stringResource(R.string.chart_no_sessions_kept))
}

/** Informe y gráficos de una sesión individual. */
@Composable
fun SessionResultsView(analysis: SessionAnalysis, report: StatsReport, level: StatLevel, currency: CurrencySpec, revision: Long = 0) {
    val t = analysis.tracker
    val oc = LocalOutcomeColors.current
    Section(stringResource(R.string.chart_capital)) {
        SeriesChart(remember(revision, t.capital.count) { t.capital.buckets() }, "Evolución del capital", reference = analysis.result.initialBankroll.micros / 1e6)
        ChartLegend(stringResource(R.string.chart_capital_legend))
    }
    Section(stringResource(R.string.sim_results)) { IndicatorList(report, level, currency) }
    if (level == StatLevel.ADVANCED && t.rounds > 0) {
        Section(stringResource(R.string.chart_stakes)) { SeriesChart(remember(revision, t.stake.count) { t.stake.buckets() }, "Evolución de las apuestas", color = oc.held) }
        Section(stringResource(R.string.chart_round_results)) { SeriesChart(remember(revision, t.roundNet.count) { t.roundNet.buckets() }, "Beneficios y pérdidas por ronda", signedColors = true) }
        Section(stringResource(R.string.chart_drawdown)) { SeriesChart(remember(revision, t.drawdownSeries.count) { t.drawdownSeries.buckets() }, "Drawdown", color = oc.loss) }
        Section(stringResource(R.string.chart_streaks)) {
            RunsChart(t.winRuns, oc.gain, stringResource(R.string.chart_win_streaks))
            RunsChart(t.lossRuns, oc.loss, stringResource(R.string.chart_loss_streaks))
        }
    }
}

/** Lectura del detector de falsas estrategias (sección 20). */
@Composable
fun FalseStrategySection(v: FalseStrategyVerdict) {
    Section(stringResource(R.string.lab_detector)) {
        Text((if (v.flagged) "⚠ " else "") + v.summary, style = MaterialTheme.typography.bodyMedium, fontWeight = if (v.flagged) FontWeight.SemiBold else null,
            color = if (v.flagged) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        for (f in v.findings) Text("• ${f.text}", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun RunsChart(h: RunLengthHistogram, color: Color, title: String) {
    if (h.total == 0L) return
    val shown = maxOf(1, minOf(h.maxLength, h.longest))
    Text(title, style = MaterialTheme.typography.labelMedium)
    ColumnsChart((1..shown).map { h.counts[it].toDouble() }, listOf(color), title, labels = (1..shown).map { if (it == h.maxLength) "≥$it" else "longitud $it" })
}

/** Frecuencias de números, de colores y rachas de color de unas tiradas masivas. */
@Composable
fun FrequencyResultsView(rules: RouletteRules, r: FrequencyReport, level: StatLevel, currency: CurrencySpec) {
    val pockets = rules.wheel.pockets
    val total = r.spins.toDouble()
    Section(stringResource(R.string.sim_frequencies)) {
        ColumnsChart(
            pockets.map { r.counts[it.index].toDouble() }, pockets.map { pocketColor(it) }, "Frecuencia observada por casilla",
            expected = List(pockets.size) { total / pockets.size }, labels = pockets.map { it.label },
        )
        Text(stringResource(R.string.sim_expected_line), style = MaterialTheme.typography.labelSmall)
    }
    val colors = r.colorCounts
    val greens = pockets.count { it.isZero }
    Section(stringResource(R.string.chart_colors)) {
        BarsChart(
            listOf(
                BarItem("Rojo", colors[1] / total, pocketColor(Pocket.of(1)), valueText = "${Format.percent(colors[1] / total)} (esperado ${Format.percent(18.0 / pockets.size)})"),
                BarItem("Negro", colors[2] / total, pocketColor(Pocket.of(2)), valueText = "${Format.percent(colors[2] / total)} (esperado ${Format.percent(18.0 / pockets.size)})"),
                BarItem("Verde", colors[0] / total, pocketColor(Pocket.ZERO), valueText = "${Format.percent(colors[0] / total)} (esperado ${Format.percent(greens.toDouble() / pockets.size)})"),
            ),
            "Frecuencia por color", format = { Format.percent(it) },
        )
    }
    if (level == StatLevel.ADVANCED && r.colorRuns.size == 3) Section(stringResource(R.string.chart_color_runs)) {
        RunsChart(r.colorRuns[1], pocketColor(Pocket.of(1)), "Rachas de rojo (longitud máxima ${r.colorRuns[1].longest})")
        RunsChart(r.colorRuns[2], pocketColor(Pocket.of(2)), "Rachas de negro (longitud máxima ${r.colorRuns[2].longest})")
        Text(stringResource(R.string.chart_runs_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    }
}

@Composable
fun NarrowColumn(content: @Composable () -> Unit) {
    Column(Modifier.widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
}
