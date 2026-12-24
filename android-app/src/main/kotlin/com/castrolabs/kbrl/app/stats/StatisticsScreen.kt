package com.castrolabs.kbrl.app.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.castrolabs.kbrl.app.R
import com.castrolabs.kbrl.app.simulator.FrequencySummary
import com.castrolabs.kbrl.app.simulator.RunStatus
import com.castrolabs.kbrl.app.simulator.SimulatorViewModel
import com.castrolabs.kbrl.app.strategies.Choice
import com.castrolabs.kbrl.math.CurrencySpec
import com.castrolabs.kbrl.app.history.SessionActions
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.simulation.Seeds
import com.castrolabs.kbrl.simulation.StatLevel
import com.castrolabs.kbrl.strategies.StrategyDefinition

/**
 * Módulo de estadísticas: los mismos informes en modo Básico o Avanzado. El selector solo cambia lo que se muestra
 * (no recalcula ni reinicia ningún experimento).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatisticsScreen(
    vm: SimulatorViewModel,
    rules: RouletteRules,
    strategies: List<StrategyDefinition>,
    currency: CurrencySpec,
    advanced: Boolean,
    onStatsMode: (Boolean) -> Unit,
    onOpenSimulator: (tab: Int) -> Unit,
    onBack: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val level = if (advanced) StatLevel.ADVANCED else StatLevel.BASIC
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.module_statistics)) },
            navigationIcon = { TextButton(onClick = onBack) { Text("‹ " + stringResource(R.string.back)) } },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = tab) {
                listOf(R.string.stats_tab_session, R.string.sim_tab_sessions, R.string.sim_tab_spins).forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(t)) })
                }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StatsModeSelector(advanced, onStatsMode)
                Text(stringResource(if (advanced) R.string.stats_advanced_desc else R.string.stats_basic_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                when (tab) {
                    0 -> DetailTab(vm, rules, strategies, currency, level)
                    1 -> {
                        val st by vm.mass.collectAsStateWithLifecycle()
                        val r = st.result
                        if (r == null) Empty(stringResource(R.string.stats_no_mass)) { onOpenSimulator(1) }
                        else {
                            Text("${r.sim.strategy.name} · ${r.sim.rules.displayName} · ${stringResource(R.string.card_seed)} ${r.sim.config.masterSeed}", style = MaterialTheme.typography.titleSmall)
                            MassResultsView(r, level, currency)
                        }
                    }
                    else -> {
                        val st by vm.freq.collectAsStateWithLifecycle()
                        val r = st.report
                        if (r == null) Empty(stringResource(R.string.stats_no_freq)) { onOpenSimulator(2) }
                        else {
                            FrequencySummary(r, currency, level)
                            FrequencyResultsView(st.rules, r, level, currency)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Empty(text: String, onOpen: () -> Unit) {
    Text(text, style = MaterialTheme.typography.bodyMedium)
    OutlinedButton(onClick = onOpen) { Text(stringResource(R.string.stats_open_simulator)) }
}

@Composable
private fun DetailTab(vm: SimulatorViewModel, rules: RouletteRules, strategies: List<StrategyDefinition>, currency: CurrencySpec, level: StatLevel) {
    val st by vm.detail.collectAsStateWithLifecycle()
    val busy = st.status == RunStatus.RUNNING
    Text(stringResource(R.string.stats_detail_intro), style = MaterialTheme.typography.bodySmall)
    Choice(stringResource(R.string.sim_strategy), strategies.map { it.name to it }, st.strategy) { s -> vm.setDetail { it.copy(strategy = s) } }
    var cap by remember { mutableStateOf(st.spinCap.toString()) }
    OutlinedTextField(cap, { t -> cap = t; t.toLongOrNull()?.let { v -> vm.setDetail { it.copy(spinCap = v) } } }, label = { Text(stringResource(R.string.sim_spin_cap)) },
        singleLine = true, isError = cap.toLongOrNull() == null, enabled = !busy, modifier = Modifier.fillMaxWidth())
    var seed by remember(st.seed) { mutableStateOf(st.seed.toString()) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(seed, { t -> seed = t; t.toLongOrNull()?.let { v -> vm.setDetail { it.copy(seed = v) } } }, label = { Text(stringResource(R.string.card_seed)) },
            singleLine = true, isError = seed.toLongOrNull() == null, enabled = !busy, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = { vm.setDetail { it.copy(seed = Seeds.automatic()) } }, enabled = !busy) { Text(stringResource(R.string.sim_random_seed)) }
    }
    Button(onClick = { vm.runDetail(rules) }, enabled = !busy && st.strategy != null) { Text(stringResource(R.string.sim_run)) }
    if (busy) CircularProgressIndicator()
    st.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    val a = st.analysis
    val rep = st.report
    if (a != null && rep != null) {
        Text("${a.strategy.name} · ${a.rules.displayName}", style = MaterialTheme.typography.titleSmall)
        SessionResultsView(a, rep, level, currency)
        SessionActions(st, level == StatLevel.ADVANCED)
    }
}
