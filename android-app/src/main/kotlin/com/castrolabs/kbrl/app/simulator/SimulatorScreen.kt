package com.castrolabs.kbrl.app.simulator

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.castrolabs.kbrl.app.R
import com.castrolabs.kbrl.app.settings.TableStyle
import com.castrolabs.kbrl.app.stats.FrequencyResultsView
import com.castrolabs.kbrl.app.stats.MassResultsView
import com.castrolabs.kbrl.app.stats.SessionResultsView
import com.castrolabs.kbrl.app.stats.StatsModeSelector
import com.castrolabs.kbrl.app.table.TableCanvas
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.table.TableGeometry
import com.castrolabs.kbrl.roulette.table.TableOrientation
import com.castrolabs.kbrl.simulation.FrequencyReport
import com.castrolabs.kbrl.simulation.StatLevel
import com.castrolabs.kbrl.strategies.progression.ProgressionState
import com.castrolabs.kbrl.app.editor.StatRow
import com.castrolabs.kbrl.app.library.Section
import com.castrolabs.kbrl.app.strategies.Choice
import com.castrolabs.kbrl.app.ui.Format
import com.castrolabs.kbrl.app.ui.LocalOutcomeColors
import com.castrolabs.kbrl.math.CurrencySpec
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.simulation.EngineVersion
import com.castrolabs.kbrl.simulation.MassConfig
import com.castrolabs.kbrl.simulation.NextStep
import com.castrolabs.kbrl.simulation.Seeds
import com.castrolabs.kbrl.simulation.Xoshiro256StarStar
import com.castrolabs.kbrl.strategies.StrategyCards
import com.castrolabs.kbrl.app.history.MassActions
import com.castrolabs.kbrl.app.history.SpinsActions
import com.castrolabs.kbrl.strategies.StrategyDefinition

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimulatorScreen(
    vm: SimulatorViewModel,
    rules: RouletteRules,
    layout: BetLayout,
    strategies: List<StrategyDefinition>,
    currency: CurrencySpec,
    animations: Boolean,
    onBack: () -> Unit,
    initialTab: Int = 0,
    statsAdvanced: Boolean = false,
    onStatsMode: (Boolean) -> Unit = {},
    spinMillis: Int = 2600,
    tableStyle: TableStyle = TableStyle.CLASSIC,
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.module_simulator)) },
            navigationIcon = { TextButton(onClick = onBack) { Text("‹ " + stringResource(R.string.back)) } },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = tab) {
                listOf(R.string.sim_tab_wheel, R.string.sim_tab_sessions, R.string.sim_tab_spins).forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(t)) })
                }
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val level = if (statsAdvanced) StatLevel.ADVANCED else StatLevel.BASIC
                when (tab) {
                    0 -> LiveTab(vm, rules, strategies, currency, animations, spinMillis, tableStyle, level, onStatsMode)
                    1 -> MassTab(vm, rules, strategies, currency, level, onStatsMode)
                    else -> FrequencyTab(vm, rules, layout, currency, level, onStatsMode)
                }
            }
        }
    }
}

@Composable
private fun SeedField(seed: Long, enabled: Boolean = true, onSeed: (Long) -> Unit) {
    var text by remember(seed) { mutableStateOf(seed.toString()) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(text, { t -> text = t; t.toLongOrNull()?.let(onSeed) }, label = { Text(stringResource(R.string.card_seed)) },
            singleLine = true, isError = text.toLongOrNull() == null, enabled = enabled, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = { onSeed(Seeds.automatic()) }, enabled = enabled) { Text(stringResource(R.string.sim_random_seed)) }
    }
}

@Composable
private fun LongField(label: String, value: Long, enabled: Boolean, onValue: (Long) -> Unit) {
    var text by remember { mutableStateOf(value.toString()) }
    OutlinedTextField(text, { t -> text = t; t.toLongOrNull()?.let(onValue) }, label = { Text(label) }, singleLine = true,
        isError = text.toLongOrNull() == null, enabled = enabled, modifier = Modifier.fillMaxWidth())
}

// ===================== Ruleta 2D =====================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveTab(
    vm: SimulatorViewModel, rules: RouletteRules, strategies: List<StrategyDefinition>, currency: CurrencySpec,
    animations: Boolean, spinMillis: Int, tableStyle: TableStyle, level: StatLevel, onStatsMode: (Boolean) -> Unit,
) {
    val st by vm.live.collectAsStateWithLifecycle()
    LaunchedEffect(rules) { if (st.history.isEmpty() && st.rules != rules) vm.configureLive(rules, st.seed, st.strategy) }
    val none = stringResource(R.string.sim_no_strategy)
    Choice(stringResource(R.string.sim_strategy), listOf(none to null) + strategies.map { it.name to it }, st.strategy) { s -> vm.configureLive(rules, st.seed, s) }
    SeedField(st.seed, enabled = !st.spinning && !st.auto) { vm.configureLive(rules, it, st.strategy) }
    Text("${st.rules.displayName} · ${stringResource(R.string.sim_generator)} ${Xoshiro256StarStar.ALGORITHM_ID}", style = MaterialTheme.typography.labelSmall)

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        WheelCanvas(st.rules.wheel, st.lastPocket, st.spinId, animations, onSettled = vm::settle, durationMillis = spinMillis)
    }
    val last = if (st.spinning) null else st.history.firstOrNull()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.sim_result), style = MaterialTheme.typography.titleMedium)
        if (last != null) PocketBadge(last, big = true) else Text(if (st.spinning) "…" else "—", style = MaterialTheme.typography.headlineSmall)
        st.lastReport?.completedRound?.takeIf { !st.spinning }?.let { r ->
            val oc = LocalOutcomeColors.current
            Text(Format.signedMoney(r.net, currency), color = if (r.net.isPositive) oc.gain else if (r.net.isNegative) oc.loss else oc.push, style = MaterialTheme.typography.titleMedium)
        }
    }
    val finished = st.next is NextStep.Finished
    var manual by remember { mutableStateOf("") }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { vm.spin() }, enabled = !st.spinning && !finished && !st.auto) { Text(stringResource(R.string.sim_spin)) }
        if (st.auto) OutlinedButton(onClick = vm::pauseAuto) { Text(stringResource(R.string.sim_pause)) }
        else OutlinedButton(onClick = vm::startAuto, enabled = !finished) { Text(stringResource(if (st.autoPaused) R.string.sim_continue else R.string.sim_auto)) }
        OutlinedButton(onClick = { vm.configureLive(rules, st.seed, st.strategy) }, enabled = !st.spinning) { Text(stringResource(R.string.sim_restart)) }
        if (st.strategy != null) OutlinedButton(onClick = vm::stopLiveSession, enabled = !finished && !st.spinning) { Text(stringResource(R.string.sim_finish)) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(manual, { manual = it }, label = { Text(stringResource(R.string.sim_manual)) }, singleLine = true, modifier = Modifier.widthIn(max = 160.dp))
        val parsed = Pocket.parseOrNull(manual.trim())?.takeIf { st.rules.wheel.contains(it) }
        OutlinedButton(onClick = { parsed?.let { vm.spin(it); manual = "" } }, enabled = parsed != null && !st.spinning && !finished && !st.auto) { Text(stringResource(R.string.sim_use_number)) }
    }
    Text(stringResource(R.string.sim_wheel_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)

    val strategy = st.strategy
    if (strategy != null) {
        Section(strategy.name) {
            st.bankroll?.let { StatRow(stringResource(R.string.sim_bankroll), Format.money(it, currency)) }
            st.analysis?.let { StatRow(stringResource(R.string.trial_net), Format.signedMoney(it.result.net, currency)) }
            when (val n = st.next) {
                is NextStep.Bet -> {
                    StatRow(stringResource(R.string.sim_next_bet), "${n.distribution.name}: ${Format.money(n.staked, currency)}")
                    StatRow(stringResource(R.string.sim_unit_value), Format.money(n.unitValue, currency) + if (n.capped) " (${stringResource(R.string.sim_capped)})" else "")
                }
                is NextStep.PrisonSpin -> StatRow(stringResource(R.string.held_bets), Format.money(n.prisoners.fold(Money.ZERO) { a, b -> a + b.amount }, currency))
                is NextStep.Finished -> StatRow(stringResource(R.string.trial_stop), n.result.stopReason.displayName)
                null -> Unit
            }
            st.progression?.let { p -> StatRow(stringResource(R.string.sim_progression_state), progressionText(p, currency)) }
        }
        val played = st.playedLayout ?: (st.next as? NextStep.Bet)?.layout
        if (played != null) Section(stringResource(if (st.playedLayout != null) R.string.sim_table_played else R.string.sim_table_next)) {
            Box(Modifier.fillMaxWidth().height(230.dp)) {
                TableCanvas(
                    geometry = TableGeometry.of(BetCatalog.of(st.rules)), layout = played, style = tableStyle,
                    modifier = Modifier.fillMaxSize(), forcedOrientation = TableOrientation.HORIZONTAL,
                    selectedPocket = if (st.playedLayout != null && !st.spinning) st.history.firstOrNull() else null,
                    rows = if (!st.spinning) st.playedRows else null,
                )
            }
            if (st.playedLayout != null) Text(stringResource(R.string.sim_table_legend), style = MaterialTheme.typography.labelSmall)
        }
        val a = st.analysis
        val rep = st.report
        if (a != null && rep != null) {
            StatsModeSelector(level == StatLevel.ADVANCED, onStatsMode)
            SessionResultsView(a, rep, level, currency, revision = st.spinId)
        }
    }
    if (st.history.isNotEmpty()) Section(stringResource(R.string.sim_history, st.history.size)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (p in st.history.take(60)) PocketBadge(p)
        }
    }
}

private fun progressionText(p: ProgressionState, currency: CurrencySpec): String = buildList {
    add("×${Format.decimal(p.units.toDouble(), 2)}")
    if (p.index > 0) add("paso ${p.index + 1}")
    if (p.line.isNotEmpty()) add("línea ${p.line.joinToString("-")}")
    if (p.lossStreak > 0) add("${p.lossStreak} perdidas seguidas")
    if (p.winStreak > 0) add("${p.winStreak} ganadas seguidas")
    if (p.cycleNet.micros != 0L) add("ciclo ${Format.signedMoney(p.cycleNet, currency)}")
    if (p.distributionIndex > 0) add("distribución ${p.distributionIndex + 1}")
}.joinToString(" · ")

@Composable
private fun PocketBadge(p: Pocket, big: Boolean = false) {
    Box(
        Modifier.size(if (big) 52.dp else 30.dp).background(pocketColor(p), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Text(p.label, color = Color.White, fontWeight = FontWeight.Bold, style = if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelMedium) }
}

@Composable
private fun ProgressLine(done: Long, total: Long, text: String, remaining: Long?) {
    LinearProgressIndicator(progress = { if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
    Text(text + (remaining?.let { " · " + stringResource(R.string.sim_eta, Format.decimal(it / 1000.0, 0)) } ?: ""), style = MaterialTheme.typography.bodySmall)
}

// ===================== Sesiones masivas =====================

@Composable
private fun MassTab(vm: SimulatorViewModel, rules: RouletteRules, strategies: List<StrategyDefinition>, currency: CurrencySpec, level: StatLevel, onStatsMode: (Boolean) -> Unit) {
    val st by vm.mass.collectAsStateWithLifecycle()
    val busy = st.status == RunStatus.RUNNING || st.status == RunStatus.PAUSED
    Choice(stringResource(R.string.sim_strategy), strategies.map { it.name to it }, st.strategy) { s -> vm.setMass { it.copy(strategy = s) } }
    LongField(stringResource(R.string.sim_sessions), st.sessions, !busy) { v -> vm.setMass { it.copy(sessions = v) } }
    LongField(stringResource(R.string.sim_spin_cap), st.spinCap, !busy) { v -> vm.setMass { it.copy(spinCap = v) } }
    SeedField(st.seed, enabled = !busy) { v -> vm.setMass { it.copy(seed = v) } }
    val budget = if (st.sessions > 0 && st.spinCap > 0 && st.sessions <= Long.MAX_VALUE / st.spinCap) st.sessions * st.spinCap else Long.MAX_VALUE
    Text(stringResource(R.string.sim_budget, Format.integer(budget)), style = MaterialTheme.typography.bodySmall)
    if (budget > MassConfig.RECOMMENDED_TOTAL_SPINS) Text(stringResource(R.string.sim_research_mode), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when (st.status) {
            RunStatus.RUNNING -> {
                OutlinedButton(onClick = vm::pauseMass) { Text(stringResource(R.string.sim_pause)) }
                OutlinedButton(onClick = vm::cancelMass) { Text(stringResource(R.string.cancel)) }
            }
            RunStatus.PAUSED -> {
                Button(onClick = vm::resumeMass) { Text(stringResource(R.string.sim_resume)) }
                OutlinedButton(onClick = vm::cancelMass) { Text(stringResource(R.string.cancel)) }
            }
            else -> Button(onClick = { vm.startMass(rules) }, enabled = st.strategy != null) { Text(stringResource(R.string.sim_run)) }
        }
    }
    st.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (st.total > 0 && st.status != RunStatus.IDLE) {
        ProgressLine(
            st.done, st.total,
            stringResource(R.string.sim_progress, Format.integer(st.done), Format.integer(st.total), Format.integer(st.spins), Format.decimal(st.elapsedMs / 1000.0, 1), Format.decimal(st.spinsPerSecond / 1e6, 2)),
            if (st.status == RunStatus.RUNNING) st.remaining else null,
        )
        if (st.status == RunStatus.PAUSED) Text(stringResource(R.string.sim_paused), style = MaterialTheme.typography.bodySmall)
    }
    val result = st.result
    if (result != null) {
        StatsModeSelector(level == StatLevel.ADVANCED, onStatsMode)
        MassResultsView(result, level, currency)
        Text(stringResource(R.string.sim_repro, st.seed, EngineVersion.CURRENT, Xoshiro256StarStar.ALGORITHM_ID), style = MaterialTheme.typography.labelSmall)
        MassActions(st, level == StatLevel.ADVANCED)
    }
}

// ===================== Tiradas masivas =====================

@Composable
private fun FrequencyTab(vm: SimulatorViewModel, rules: RouletteRules, layout: BetLayout, currency: CurrencySpec, level: StatLevel, onStatsMode: (Boolean) -> Unit) {
    val st by vm.freq.collectAsStateWithLifecycle()
    val busy = st.status == RunStatus.RUNNING
    Text(stringResource(R.string.sim_freq_intro, layout.bets.size, Format.money(layout.totalStaked, currency), rules.displayName), style = MaterialTheme.typography.bodySmall)
    LongField(stringResource(R.string.sim_spins), st.spins, !busy) { v -> vm.setFreq { it.copy(spins = v) } }
    SeedField(st.seed, enabled = !busy) { v -> vm.setFreq { it.copy(seed = v) } }
    if (st.spins > MassConfig.RECOMMENDED_TOTAL_SPINS) Text(stringResource(R.string.sim_research_mode), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (busy) OutlinedButton(onClick = vm::cancelFrequency) { Text(stringResource(R.string.cancel)) }
        else Button(onClick = { vm.startFrequency(rules, layout) }, enabled = !layout.isEmpty) { Text(stringResource(R.string.sim_run)) }
    }
    st.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (st.status != RunStatus.IDLE && st.spins > 0) {
        val rate = if (st.elapsedMs > 0) st.done * 1000.0 / st.elapsedMs / 1e6 else 0.0
        ProgressLine(st.done, st.spins, stringResource(R.string.sim_freq_progress, Format.integer(st.done), Format.decimal(st.elapsedMs / 1000.0, 1), Format.decimal(rate, 2)), if (busy) st.remaining else null)
    }
    val r = st.report ?: return
    StatsModeSelector(level == StatLevel.ADVANCED, onStatsMode)
    FrequencySummary(r, currency, level)
    FrequencyResultsView(st.rules, r, level, currency)
    SpinsActions(st, level == StatLevel.ADVANCED)
}

@Composable
fun FrequencySummary(r: FrequencyReport, currency: CurrencySpec, level: StatLevel) {
    Section(stringResource(R.string.sim_results)) {
        StatRow(stringResource(R.string.trial_rounds), "${Format.integer(r.rounds)} / ${Format.integer(r.spins)}")
        StatRow(stringResource(R.string.sim_total_net), Format.signedMoney(r.totalNet, currency))
        StatRow(stringResource(R.string.total_staked), Format.money(r.totalStaked, currency))
        StatRow(stringResource(R.string.expected_value), Format.decimal(r.exactExpectedNet, 5))
        StatRow(stringResource(R.string.sim_mean_round), "${Format.decimal(r.meanNetPerRound, 5)} ± ${Format.decimal(r.standardError, 5)}")
        if (level == StatLevel.ADVANCED) {
            StatRow(stringResource(R.string.sim_z), Format.decimal(r.zScore, 2) + if (r.withinFiveSe) " ✓" else " ⚠")
            StatRow("χ² (${r.chiSquare.degreesOfFreedom} gl)", Format.decimal(r.chiSquare.statistic, 2))
            StatRow(stringResource(R.string.sim_p_value), Format.decimal(r.chiSquare.pValue, 4))
            Text(stringResource(R.string.sim_freq_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        }
    }
}
