package com.castrolabs.kbrl.app.comparator

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.castrolabs.kbrl.app.R
import com.castrolabs.kbrl.app.export.ChartSpec
import com.castrolabs.kbrl.app.history.ComparisonActions
import com.castrolabs.kbrl.app.charts.BarItem
import com.castrolabs.kbrl.app.charts.BarsChart
import com.castrolabs.kbrl.app.library.Section
import com.castrolabs.kbrl.app.simulator.RunStatus
import com.castrolabs.kbrl.app.stats.StatsModeSelector
import com.castrolabs.kbrl.app.stats.formatStat
import com.castrolabs.kbrl.app.strategies.Choice
import com.castrolabs.kbrl.app.ui.Format
import com.castrolabs.kbrl.math.CurrencySpec
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.simulation.StatValue
import com.castrolabs.kbrl.simulation.StrategyComparison
import com.castrolabs.kbrl.simulation.research.FalseStrategyDetector
import com.castrolabs.kbrl.strategies.StrategyDefinition

/** Columnas visibles en modo Básico; el Avanzado muestra todas las de [StrategyComparison.COMPARED]. */
private val BASIC_COLUMNS = listOf("final_capital", "return_on_staked", "win_sessions", "depletion", "max_drawdown")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComparatorScreen(
    vm: ComparatorViewModel,
    rules: RouletteRules,
    strategies: List<StrategyDefinition>,
    currency: CurrencySpec,
    advanced: Boolean,
    onStatsMode: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val st by vm.state.collectAsStateWithLifecycle()
    val busy = st.status == RunStatus.RUNNING
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.module_comparator)) },
            navigationIcon = { TextButton(onClick = onBack) { Text("‹ " + stringResource(R.string.back)) } },
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.cmp_intro), style = MaterialTheme.typography.bodySmall)
            Section(stringResource(R.string.cmp_config)) {
                Num(stringResource(R.string.sim_sessions), st.sessions, !busy) { v -> vm.update { it.copy(sessions = v) } }
                Num(stringResource(R.string.sim_spin_cap), st.spinCap, !busy) { v -> vm.update { it.copy(spinCap = v) } }
                Num(stringResource(R.string.card_seed), st.seed, !busy) { v -> vm.update { it.copy(seed = v) } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.cmp_controlled), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.cmp_controlled_desc), style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(st.controlled, { v -> vm.update { it.copy(controlled = v) } }, enabled = !busy)
                }
            }
            StrategyPicker(strategies, st.selected, enabled = !busy, onToggle = vm::toggle)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (busy) OutlinedButton(onClick = vm::cancel) { Text(stringResource(R.string.cancel)) }
                else Button(onClick = { vm.run(rules, strategies) }, enabled = st.selected.size >= StrategyComparison.MIN) {
                    Text(stringResource(R.string.cmp_run, st.selected.size))
                }
            }
            st.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (busy || st.status == RunStatus.DONE) {
                LinearProgressIndicator(progress = { if (st.total == 0L) 0f else st.done.toFloat() / st.total }, modifier = Modifier.fillMaxWidth())
                Text(
                    stringResource(R.string.cmp_progress, Format.integer(st.done), Format.integer(st.total), Format.decimal(st.elapsedMs / 1000.0, 1)) +
                        (st.remaining?.takeIf { busy }?.let { " · " + stringResource(R.string.sim_eta, Format.decimal(it / 1000.0, 0)) } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (st.rows.isNotEmpty()) Results(vm, st, currency, advanced, onStatsMode)
        }
    }
}

@Composable
private fun Num(label: String, value: Long, enabled: Boolean, onValue: (Long) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(text, { t -> text = t; t.toLongOrNull()?.let(onValue) }, label = { Text(label) }, singleLine = true,
        isError = text.toLongOrNull() == null, enabled = enabled, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun StrategyPicker(all: List<StrategyDefinition>, selected: List<String>, enabled: Boolean, onToggle: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(false) }
    Section(stringResource(R.string.cmp_selected, selected.size, StrategyComparison.MAX)) {
        Text(all.filter { it.id in selected }.joinToString(" · ") { it.name }, style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { expanded = !expanded }) { Text(stringResource(if (expanded) R.string.cmp_hide_list else R.string.cmp_choose)) }
        if (expanded) {
            OutlinedTextField(query, { query = it }, label = { Text(stringResource(R.string.library_search)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            val q = query.trim().lowercase()
            for (s in all.filter { q.isEmpty() || it.name.lowercase().contains(q) }) {
                Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { onToggle(s.id) }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(s.id in selected, { onToggle(s.id) }, enabled = enabled && (s.id in selected || selected.size < StrategyComparison.MAX))
                    Text(s.name, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun Results(vm: ComparatorViewModel, st: ComparatorState, currency: CurrencySpec, advanced: Boolean, onStatsMode: (Boolean) -> Unit) {
    StatsModeSelector(advanced, onStatsMode)
    val columns = if (advanced) StrategyComparison.COMPARED else BASIC_COLUMNS
    val first = st.rows.first().report
    val labels = columns.associateWith { id -> first[id]?.label ?: id }
    Text(stringResource(if (st.controlledRun) R.string.cmp_was_controlled else R.string.cmp_was_independent), style = MaterialTheme.typography.bodySmall)
    // Orden
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Choice(stringResource(R.string.cmp_sort_by), columns.map { labels.getValue(it) to it }, st.sortId) { id -> vm.view { it.copy(sortId = id) } }
        }
        OutlinedButton(onClick = { vm.view { it.copy(descending = !it.descending) } }) { Text(if (st.descending) "↓" else "↑") }
    }
    // Filtro
    Choice(stringResource(R.string.cmp_filter_by), listOf(stringResource(R.string.cmp_no_filter) to null) + columns.map { labels.getValue(it) to it }, st.filterId) { id ->
        vm.view { it.copy(filterId = id, filterMin = null, filterMax = null) }
    }
    if (st.filterId != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        var lo by remember(st.filterId) { mutableStateOf("") }
        var hi by remember(st.filterId) { mutableStateOf("") }
        OutlinedTextField(lo, { t -> lo = t; vm.view { it.copy(filterMin = t.replace(',', '.').toDoubleOrNull()) } }, label = { Text(stringResource(R.string.cmp_min)) }, singleLine = true, modifier = Modifier.weight(1f))
        OutlinedTextField(hi, { t -> hi = t; vm.view { it.copy(filterMax = t.replace(',', '.').toDoubleOrNull()) } }, label = { Text(stringResource(R.string.cmp_max)) }, singleLine = true, modifier = Modifier.weight(1f))
    }
    Text(stringResource(R.string.cmp_filter_hint), style = MaterialTheme.typography.labelSmall)
    val rows = st.visibleRows
    // Tabla
    Section(stringResource(R.string.cmp_table)) {
        Column(Modifier.horizontalScroll(rememberScrollState()).testTag("comparison_table")) {
            Row {
                Cell(stringResource(R.string.sim_strategy), 170, header = true) {}
                for (id in columns) Cell(labels.getValue(id) + if (id == st.sortId) (if (st.descending) " ↓" else " ↑") else "", 150, header = true) {
                    vm.view { if (it.sortId == id) it.copy(descending = !it.descending) else it.copy(sortId = id) }
                }
            }
            for (r in rows) Row {
                Cell(r.strategy.name, 170) {}
                for (id in columns) Cell(r.report[id]?.value?.let { formatStat(it, currency) } ?: "—", 150) {}
            }
        }
        if (rows.isEmpty()) Text(stringResource(R.string.cmp_none_pass))
    }
    // Gráfico del indicador de orden
    Section(stringResource(R.string.cmp_chart, labels[st.sortId] ?: st.sortId)) {
        BarsChart(
            rows.mapNotNull { r ->
                val v = r.report[st.sortId]?.value ?: return@mapNotNull null
                val key = v.sortKey ?: return@mapNotNull null
                val iv = when (v) { is StatValue.Proportion -> v.interval; is StatValue.Amount -> v.interval; is StatValue.Number -> v.interval; else -> null }
                BarItem(r.strategy.name, key, interval = iv, valueText = formatStat(v, currency))
            },
            "Comparación de estrategias",
        )
    }
    val flagged = remember(st.rows) { st.rows.map { it to FalseStrategyDetector.evaluate(it.report) }.filter { it.second.flagged } }
    Section(stringResource(R.string.lab_detector)) {
        if (flagged.isEmpty()) Text(stringResource(R.string.cmp_no_false), style = MaterialTheme.typography.bodySmall)
        for ((row, v) in flagged) {
            Text("⚠ ${row.strategy.name}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
            for (f in v.findings.filter { it.severe }) Text("• ${f.text}", style = MaterialTheme.typography.bodySmall)
        }
    }
    Text(stringResource(R.string.cmp_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    val sortLabel = labels[st.sortId] ?: st.sortId
    val chart = remember(rows, st.sortId) {
        val pts = rows.mapNotNull { r -> r.report[st.sortId]?.value?.sortKey?.let { r.strategy.name to it } }
        if (pts.isEmpty()) null else ChartSpec.Bars(sortLabel, pts.map { it.first }, pts.map { it.second })
    }
    ComparisonActions(st, advanced, chart)
}

@Composable
private fun Cell(text: String, width: Int, header: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.width(width.dp).height(if (header) 56.dp else 48.dp).clickable(enabled = header, onClick = onClick)) {
        Text(
            text, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = if (header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
            fontWeight = if (header) FontWeight.SemiBold else null,
            modifier = Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 4.dp),
        )
        HorizontalDivider()
    }
}
