package com.castrolabs.kbrl.app.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.castrolabs.kbrl.app.R
import com.castrolabs.kbrl.app.editor.StatRow
import com.castrolabs.kbrl.app.strategies.StrategiesUiState
import com.castrolabs.kbrl.app.ui.Format
import com.castrolabs.kbrl.math.CurrencySpec
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.strategies.ChipDistribution
import com.castrolabs.kbrl.strategies.SequenceStep
import com.castrolabs.kbrl.strategies.SessionRules
import com.castrolabs.kbrl.strategies.progression.ProgressionText

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StrategyDetailScreen(
    state: StrategiesUiState,
    rules: RouletteRules,
    currency: CurrencySpec,
    isUser: Boolean,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit,
    onViewTable: (ChipDistribution, Money) -> Unit,
    onSeed: (Long) -> Unit,
    onRunTrial: () -> Unit,
    onSimulate: () -> Unit = {},
    onToggleFavorite: () -> Unit = {},
) {
    val s = state.selected ?: return
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(s.name, maxLines = 1) },
            navigationIcon = { TextButton(onClick = onBack) { Text("‹ " + stringResource(R.string.back)) } },
            actions = {
                val fav = s.id in state.favorites
                TextButton(onClick = onToggleFavorite, modifier = Modifier.testTag("favorite")) { Text(if (fav) "★ " + stringResource(R.string.favorite_remove) else "☆ " + stringResource(R.string.favorite_add)) }
            },
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("${s.category.displayName} · ${stringResource(R.string.card_verification)}: ${s.verification.displayName}",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            if (s.description.isNotBlank()) Text(s.description, style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onEdit) { Text(stringResource(if (isUser) R.string.card_edit else R.string.card_edit_copy)) }
                OutlinedButton(onClick = onDuplicate) { Text(stringResource(R.string.card_duplicate)) }
                OutlinedButton(onClick = onExport) { Text(stringResource(R.string.card_export)) }
                if (isUser) OutlinedButton(onClick = onDelete) { Text(stringResource(R.string.delete)) }
            }
            if (s.origin.isNotBlank()) Section(stringResource(R.string.card_origin)) { Text(s.origin, style = MaterialTheme.typography.bodySmall) }

            Section(stringResource(R.string.card_distribution)) {
                for (d in s.distributions) {
                    Text(d.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                    val catalog = BetCatalog.of(d.wheel)
                    Text(d.legs.joinToString(" · ") { "${catalog.require(it.spotId).displayName} ×${it.units}" }, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { onViewTable(d, s.session.baseUnit) }) { Text(stringResource(R.string.card_view_table)) }
                }
            }
            Section(stringResource(R.string.card_progression)) {
                for (line in ProgressionText.describe(s.progression)) Text(line, style = MaterialTheme.typography.bodySmall)
            }
            if (s.rulesText.isNotEmpty() || s.onWin.isNotBlank()) Section(stringResource(R.string.card_rules)) {
                for (r in s.rulesText) Text("• $r", style = MaterialTheme.typography.bodySmall)
                if (s.onWin.isNotBlank()) StatRow(stringResource(R.string.card_on_win), s.onWin)
                if (s.onLoss.isNotBlank()) StatRow(stringResource(R.string.card_on_loss), s.onLoss)
                StatRow(stringResource(R.string.card_on_push), s.onPush)
                if (s.resetConditions.isNotBlank()) StatRow(stringResource(R.string.card_reset), s.resetConditions)
                Text("${stringResource(R.string.card_on_held)}: ${s.onHeld}", style = MaterialTheme.typography.bodySmall)
            }
            Section(stringResource(R.string.card_session)) { SessionSummary(s.session, currency) }

            Section(stringResource(R.string.card_math)) {
                val card = state.card
                if (card == null) CircularProgressIndicator() else {
                    Text(rules.displayName, style = MaterialTheme.typography.labelMedium)
                    for (f in card.facts) {
                        Text(f.distribution.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                        StatRow(stringResource(R.string.card_round_win), Format.probability(f.winProbability))
                        StatRow(stringResource(R.string.expected_return), Format.probability(f.expectedReturnPerUnitStaked))
                    }
                    Text(stringResource(R.string.card_ev_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    StatRow(stringResource(R.string.card_capital, card.lossSequence.size), Format.money(card.capitalForLossSequence, currency))
                    StatRow(stringResource(R.string.card_losses_covered), card.lossesCoveredByBankroll.toString())
                    Text(stringResource(R.string.card_loss_sequence), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                    SequenceTable(card.lossSequence, currency)
                    Text(stringResource(R.string.card_win_sequence), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                    SequenceTable(card.winSequence, currency)
                }
            }

            Section(stringResource(R.string.card_trial)) {
                var seedText by remember(state.trial.seed) { mutableStateOf(state.trial.seed.toString()) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(seedText, { t -> seedText = t; t.toLongOrNull()?.let(onSeed) }, label = { Text(stringResource(R.string.card_seed)) },
                        singleLine = true, modifier = Modifier.weight(1f), isError = seedText.toLongOrNull() == null)
                    Button(onClick = onRunTrial, enabled = !state.trial.running && seedText.toLongOrNull() != null) { Text(stringResource(R.string.card_run)) }
                }
                Text(stringResource(R.string.card_trial_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                OutlinedButton(onClick = onSimulate) { Text(stringResource(R.string.card_simulate_many)) }
                if (state.trial.running) CircularProgressIndicator()
                state.trial.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                state.trial.result?.let { r ->
                    StatRow(stringResource(R.string.trial_stop), r.stopReason.displayName)
                    StatRow(stringResource(R.string.trial_rounds), "${r.rounds} / ${r.spins}")
                    StatRow(stringResource(R.string.trial_final), Format.money(r.finalBankroll, currency))
                    StatRow(stringResource(R.string.trial_net), Format.signedMoney(r.net, currency))
                    StatRow(stringResource(R.string.trial_peak), "${Format.money(r.peakBankroll, currency)} / ${Format.money(r.lowestBankroll, currency)}")
                    StatRow(stringResource(R.string.trial_drawdown), Format.money(r.maxDrawdown, currency))
                    StatRow(stringResource(R.string.trial_max_stake), Format.money(r.maxStake, currency))
                    StatRow(stringResource(R.string.trial_record), "${r.wins} / ${r.losses} / ${r.pushes}")
                    StatRow(stringResource(R.string.trial_streaks), "${r.longestWinStreak} / ${r.longestLossStreak}")
                    if (r.heldAtEnd.isPositive) StatRow(stringResource(R.string.trial_held), Format.money(r.heldAtEnd, currency))
                }
            }

            Section(stringResource(R.string.card_references)) {
                if (s.references.isEmpty()) Text(stringResource(R.string.card_no_references), style = MaterialTheme.typography.bodySmall)
                for (ref in s.references) Text("• $ref", style = MaterialTheme.typography.bodySmall)
            }
            if (s.notes.isNotBlank()) Section(stringResource(R.string.card_notes)) { Text(s.notes, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth().widthIn(max = 900.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun SequenceTable(steps: List<SequenceStep>, currency: CurrencySpec) {
    Column {
        Row { Cell(stringResource(R.string.card_round), 0.6f, bold = true); Cell(stringResource(R.string.card_stake), 1f, bold = true); Cell(stringResource(R.string.card_cumulative), 1f, bold = true) }
        for (st in steps) Row {
            Cell(st.round.toString(), 0.6f)
            Cell(Format.money(st.staked, currency), 1f)
            Cell(Format.signedMoney(st.cumulativeNet, currency), 1f)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Cell(text: String, weight: Float, bold: Boolean = false) =
    Text(text, Modifier.weight(weight), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal)

@Composable
fun SessionSummary(x: SessionRules, currency: CurrencySpec) {
    val none = stringResource(R.string.session_unlimited)
    fun m(v: Money?) = v?.let { Format.money(it, currency) } ?: none
    StatRow(stringResource(R.string.session_bankroll), m(x.initialBankroll))
    StatRow(stringResource(R.string.session_unit), m(x.baseUnit))
    StatRow(stringResource(R.string.session_target), m(x.targetProfit))
    StatRow(stringResource(R.string.session_stop_loss), m(x.stopLoss))
    StatRow(stringResource(R.string.session_max_spins), x.maxSpins?.toString() ?: none)
    StatRow(stringResource(R.string.session_max_rounds), x.maxRounds?.toString() ?: none)
    StatRow(stringResource(R.string.session_min_spot), m(x.limits.minPerSpot))
    StatRow(stringResource(R.string.session_max_inside), m(x.limits.maxInsidePerSpot))
    StatRow(stringResource(R.string.session_max_outside), m(x.limits.maxOutsidePerSpot))
    StatRow(stringResource(R.string.session_on_limit), x.onTableLimit.displayName)
    StatRow(stringResource(R.string.session_on_capital), x.onInsufficientCapital.displayName)
}

