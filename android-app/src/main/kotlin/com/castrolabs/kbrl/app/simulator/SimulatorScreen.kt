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
                when (tab) {
                    0 -> LiveTab(vm, rules, strategies, currency, animations)
                    1 -> MassTab(vm, rules, strategies, currency)
                    else -> FrequencyTab(vm, rules, layout, currency)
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
private fun LiveTab(vm: SimulatorViewModel, rules: RouletteRules, strategies: List<StrategyDefinition>, currency: CurrencySpec, animations: Boolean) {
    val st by vm.live.collectAsStateWithLifecycle()
    LaunchedEffect(rules) { if (st.history.isEmpty() && st.rules != rules) vm.configureLive(rules, st.seed, st.strategy) }
    val none = stringResource(R.string.sim_no_strategy)
    Choice(stringResource(R.string.sim_strategy), listOf(none to null) + strategies.map { it.name to it }, st.strategy) { s -> vm.configureLive(rules, st.seed, s) }
    SeedField(st.seed, enabled = !st.spinning) { vm.configureLive(rules, it, st.strategy) }
    Text("${st.rules.displayName} · ${stringResource(R.string.sim_generator)} ${Xoshiro256StarStar.ALGORITHM_ID}", style = MaterialTheme.typography.labelSmall)

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        WheelCanvas(st.rules.wheel, st.lastPocket, st.spinId, animations, onSettled = vm::settle)
    }
    val last = if (st.spinning) null else st.history.firstOrNull()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.sim_result), style = MaterialTheme.typography.titleMedium)
        if (last != null) PocketBadge(last, big = true) else Text(if (st.spinning) "…" else "—", style = MaterialTheme.typography.headlineSmall)
    }
    val finished = st.next is NextStep.Finished
    var manual by remember { mutableStateOf("") }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { vm.spin() }, enabled = !st.spinning && !finished) { Text(stringResource(R.string.sim_spin)) }
        OutlinedTextField(manual, { manual = it }, label = { Text(stringResource(R.string.sim_manual)) }, singleLine = true, modifier = Modifier.widthIn(max = 160.dp))
        val parsed = Pocket.parseOrNull(manual.trim())?.takeIf { st.rules.wheel.contains(it) }
        OutlinedButton(onClick = { parsed?.let { vm.spin(it); manual = "" } }, enabled = parsed != null && !st.spinning && !finished) { Text(stringResource(R.string.sim_use_number)) }
        OutlinedButton(onClick = { vm.configureLive(rules, st.seed, st.strategy) }, enabled = !st.spinning) { Text(stringResource(R.string.sim_restart)) }
    }
    Text(stringResource(R.string.sim_wheel_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)

    st.strategy?.let { s ->
        Section(s.name) {
            st.bankroll?.let { StatRow(stringResource(R.string.sim_bankroll), Format.money(it, currency)) }
            when (val n = st.next) {
                is NextStep.Bet -> {
                    StatRow(stringResource(R.string.sim_next_bet), "${n.distribution.name}: ${Format.money(n.staked, currency)}")
                    StatRow(stringResource(R.string.sim_unit_value), Format.money(n.unitValue, currency) + if (n.capped) " (${stringResource(R.string.sim_capped)})" else "")
                }
                is NextStep.PrisonSpin -> StatRow(stringResource(R.string.held_bets), Format.money(n.prisoners.fold(Money.ZERO) { a, b -> a + b.amount }, currency))
                is NextStep.Finished -> {
                    StatRow(stringResource(R.string.trial_stop), n.result.stopReason.displayName)
                    StatRow(stringResource(R.string.trial_net), Format.signedMoney(n.result.net, currency))
                }
                null -> Unit
            }
            st.lastReport?.completedRound?.let { r ->
                StatRow(stringResource(R.string.sim_last_round, r.round.toInt()), Format.signedMoney(r.net, currency))
            }
            if (!finished) TextButton(onClick = vm::stopLiveSession) { Text(stringResource(R.string.sim_stop_session)) }
        }
    }
    if (st.history.isNotEmpty()) Section(stringResource(R.string.sim_history, st.history.size)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (p in st.history.take(60)) PocketBadge(p)
        }
    }
}

@Composable
private fun PocketBadge(p: Pocket, big: Boolean = false) {
    Box(
        Modifier.size(if (big) 52.dp else 30.dp).background(pocketColor(p), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Text(p.label, color = Color.White, fontWeight = FontWeight.Bold, style = if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelMedium) }
}

// ===================== Sesiones masivas =====================

@Composable
private fun MassTab(vm: SimulatorViewModel, rules: RouletteRules, strategies: List<StrategyDefinition>, currency: CurrencySpec) {
    val st by vm.mass.collectAsStateWithLifecycle()
    val busy = st.status == RunStatus.RUNNING || st.status == RunStatus.PAUSED
    Choice(stringResource(R.string.sim_strategy), strategies.map { it.name to it }, st.strategy) { s -> vm.setMass { it.copy(strategy = s) } }
    LongField(stringResource(R.string.sim_sessions), st.sessions, !busy) { v -> vm.setMass { it.copy(sessions = v) } }
    LongField(stringResource(R.string.sim_spin_cap), st.spinCap, !busy) { v -> vm.setMass { it.copy(spinCap = v) } }
    SeedField(st.seed, enabled = !busy) { v -> vm.setMass { it.copy(seed = v) } }
    val budget = if (st.sessions > 0 && st.spinCap > 0 && st.sessions <= Long.MAX_VALUE / st.spinCap) st.sessions * st.spinCap else Long.MAX_VALUE
    Text(stringResource(R.string.sim_budget, Format.decimal(budget.toDouble(), 0)), style = MaterialTheme.typography.bodySmall)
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
        LinearProgressIndicator(progress = { st.done.toFloat() / st.total }, modifier = Modifier.fillMaxWidth())
        Text(
            stringResource(R.string.sim_progress, st.done, st.total, Format.decimal(st.spins.toDouble(), 0), Format.decimal(st.elapsedMs / 1000.0, 1), Format.decimal(st.spinsPerSecond / 1e6, 2)),
            style = MaterialTheme.typography.bodySmall,
        )
        if (st.status == RunStatus.PAUSED) Text(stringResource(R.string.sim_paused), style = MaterialTheme.typography.bodySmall)
    }
    val sum = st.summary
    val strategy = st.strategy
    if (sum != null && strategy != null) {
        Section(stringResource(R.string.sim_results)) {
            StatRow(stringResource(R.string.sim_sessions), sum.sessions.toString())
            StatRow(stringResource(R.string.trial_rounds), "${sum.rounds} / ${sum.spins}")
            for ((reason, n) in sum.stopReasons) StatRow(reason.displayName, "$n (${Format.percent(n.toDouble() / sum.sessions)})")
            StatRow(stringResource(R.string.sim_p_profit), "${Format.percent(sum.profitable.toDouble() / sum.sessions)} [${Format.percent(sum.probabilityOfProfit.lower)} – ${Format.percent(sum.probabilityOfProfit.upper)}]")
            StatRow(stringResource(R.string.sim_p_ruin), "[${Format.percent(sum.probabilityOfRuin.lower)} – ${Format.percent(sum.probabilityOfRuin.upper)}]")
            StatRow(stringResource(R.string.sim_mean_net), "${Format.decimal(sum.meanNet, 2)} [${Format.decimal(sum.meanNetInterval.lower, 2)} ; ${Format.decimal(sum.meanNetInterval.upper, 2)}]")
            StatRow(stringResource(R.string.std_dev), Format.decimal(sum.netStdDev, 2))
            StatRow(stringResource(R.string.sim_min_max), "${Format.decimal(sum.minNet, 2)} / ${Format.decimal(sum.maxNet, 2)}")
            for ((p, v) in sum.netPercentiles) StatRow("P${(p * 100).toInt()}", Format.decimal(v, 2))
            val exact = StrategyCards.facts(strategy.distributions.first(), st.rules).expectedReturnPerUnitStaked
            StatRow(stringResource(R.string.sim_observed_return), Format.percent(sum.observedReturnPerUnitStaked))
            StatRow(stringResource(R.string.sim_exact_return), Format.probability(exact))
            Text(stringResource(R.string.sim_wald_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            StatRow(stringResource(R.string.sim_mean_drawdown), "${Format.decimal(sum.meanDrawdown, 2)} / ${Format.decimal(sum.maxDrawdown, 2)}")
            StatRow(stringResource(R.string.trial_max_stake), Format.money(sum.maxStake, currency))
            StatRow(stringResource(R.string.sim_longest_loss), sum.longestLossStreak.toString())
            sum.totalNet?.let { StatRow(stringResource(R.string.sim_total_net), Format.signedMoney(it, currency)) }
            Text(stringResource(R.string.sim_repro, st.seed, EngineVersion.CURRENT, Xoshiro256StarStar.ALGORITHM_ID), style = MaterialTheme.typography.labelSmall)
        }
        st.histogram?.let { (edges, counts) -> Section(stringResource(R.string.sim_histogram)) { Histogram(edges, counts) } }
    }
}

@Composable
private fun Histogram(edges: DoubleArray, counts: LongArray) {
    val oc = LocalOutcomeColors.current
    val max = (counts.maxOrNull() ?: 1L).coerceAtLeast(1L)
    Canvas(Modifier.fillMaxWidth().height(180.dp).semantics { contentDescription = "Histograma del resultado neto por sesión" }) {
        val w = size.width / counts.size
        for (i in counts.indices) {
            val h = size.height * 0.9f * counts[i] / max
            val mid = (edges[i] + edges[i + 1]) / 2
            drawRect(if (mid >= 0) oc.gain else oc.loss, Offset(i * w + 1, size.height - h), Size(w - 2, h))
        }
        val lo = edges.first(); val hi = edges.last()
        if (lo < 0 && hi > 0) {
            val x = ((0 - lo) / (hi - lo) * size.width).toFloat()
            drawLine(Color.Gray, Offset(x, 0f), Offset(x, size.height), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(Format.decimal(edges.first(), 1), style = MaterialTheme.typography.labelSmall)
        Text("0", style = MaterialTheme.typography.labelSmall)
        Text(Format.decimal(edges.last(), 1), style = MaterialTheme.typography.labelSmall)
    }
}

// ===================== Tiradas masivas =====================

@Composable
private fun FrequencyTab(vm: SimulatorViewModel, rules: RouletteRules, layout: BetLayout, currency: CurrencySpec) {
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
        LinearProgressIndicator(progress = { (st.done.toFloat() / st.spins).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        val rate = if (st.elapsedMs > 0) st.done * 1000.0 / st.elapsedMs / 1e6 else 0.0
        Text(stringResource(R.string.sim_freq_progress, Format.decimal(st.done.toDouble(), 0), Format.decimal(st.elapsedMs / 1000.0, 1), Format.decimal(rate, 2)), style = MaterialTheme.typography.bodySmall)
    }
    val r = st.report ?: return
    Section(stringResource(R.string.sim_results)) {
        StatRow(stringResource(R.string.trial_rounds), "${r.rounds} / ${r.spins}")
        StatRow(stringResource(R.string.sim_mean_round), "${Format.decimal(r.meanNetPerRound, 5)} ± ${Format.decimal(r.standardError, 5)}")
        StatRow(stringResource(R.string.expected_value), Format.decimal(r.exactExpectedNet, 5))
        StatRow(stringResource(R.string.sim_z), Format.decimal(r.zScore, 2) + if (r.withinFiveSe) " ✓" else " ⚠")
        StatRow("χ² (${r.chiSquare.degreesOfFreedom} gl)", Format.decimal(r.chiSquare.statistic, 2))
        StatRow(stringResource(R.string.sim_p_value), Format.decimal(r.chiSquare.pValue, 4))
        StatRow(stringResource(R.string.sim_total_net), Format.signedMoney(r.totalNet, currency))
        StatRow(stringResource(R.string.total_staked), Format.money(r.totalStaked, currency))
        Text(stringResource(R.string.sim_freq_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    }
    Section(stringResource(R.string.sim_frequencies)) { FrequencyBars(st.rules, r.counts) }
}

@Composable
private fun FrequencyBars(rules: RouletteRules, counts: LongArray) {
    val pockets = rules.wheel.pockets
    val total = counts.sum().coerceAtLeast(1)
    val expected = total.toDouble() / pockets.size
    val max = maxOf(pockets.maxOf { counts[it.index] }.toDouble(), expected) * 1.05
    Canvas(Modifier.fillMaxWidth().height(160.dp).semantics { contentDescription = "Frecuencia observada por casilla" }) {
        val w = size.width / pockets.size
        for ((i, p) in pockets.withIndex()) {
            val h = (size.height * counts[p.index] / max).toFloat()
            drawRect(pocketColor(p), Offset(i * w + 0.5f, size.height - h), Size(w - 1f, h))
        }
        val y = (size.height - size.height * expected / max).toFloat()
        drawLine(Color(0xFFFFB300), Offset(0f, y), Offset(size.width, y), strokeWidth = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f)))
    }
    Text(stringResource(R.string.sim_expected_line), style = MaterialTheme.typography.labelSmall)
}
