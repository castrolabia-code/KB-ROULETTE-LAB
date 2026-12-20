package com.castrolabs.kbrl.app.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.castrolabs.kbrl.app.R
import com.castrolabs.kbrl.app.ui.Format
import com.castrolabs.kbrl.app.ui.LocalOutcomeColors
import com.castrolabs.kbrl.math.CurrencySpec
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.BetSpot
import com.castrolabs.kbrl.roulette.LayoutAnalysis
import com.castrolabs.kbrl.roulette.PocketRow

@Composable
fun StatRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

/** Resultado monetario con color, signo y etiqueta textual (el significado no depende solo del color). */
@Composable
fun OutcomeText(net: Money, currency: CurrencySpec) {
    val oc = LocalOutcomeColors.current
    val (label, color) = when {
        net.isPositive -> stringResource(R.string.label_gain) to oc.gain
        net.isNegative -> stringResource(R.string.label_loss) to oc.loss
        else -> stringResource(R.string.label_push) to oc.push
    }
    Text("$label ${Format.signedMoney(net, currency)}", color = color, fontWeight = FontWeight.Bold)
}

@Composable
fun AnalysisPanel(analysis: LayoutAnalysis, currency: CurrencySpec, modifier: Modifier = Modifier) {
    val d = analysis.distribution
    val oc = LocalOutcomeColors.current
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(12.dp)) {
            Text(stringResource(R.string.analysis_title), style = MaterialTheme.typography.titleSmall)
            Text(analysis.rules.displayName, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(6.dp))
            StatRow(stringResource(R.string.total_staked), Format.money(analysis.totalStaked, currency))
            StatRow(stringResource(R.string.covered_numbers), "${analysis.coveredCount} / ${analysis.rules.wheel.size}")
            StatRow(stringResource(R.string.hit_probability), Format.probability(analysis.hitProbability))
            StatRow(stringResource(R.string.p_profit), Format.probability(d.probabilityOfProfit))
            StatRow(stringResource(R.string.p_loss), Format.probability(d.probabilityOfLoss))
            StatRow(stringResource(R.string.p_push), Format.probability(d.probabilityOfPush))
            StatRow(stringResource(R.string.expected_value), Format.rationalMoney(analysis.expectedValue, currency))
            StatRow(stringResource(R.string.expected_return), Format.probability(analysis.expectedReturnPerUnit))
            StatRow(stringResource(R.string.std_dev), "≈ " + Format.decimal(analysis.standardDeviation, 4))
            StatRow(stringResource(R.string.max_profit), Format.money(d.maxProfit, currency))
            StatRow(stringResource(R.string.max_loss), Format.money(d.maxLoss, currency))
            if (analysis.isDeceptive) {
                Spacer(Modifier.height(6.dp))
                Text("⚠ " + stringResource(R.string.deceptive_warning), color = oc.loss, style = MaterialTheme.typography.bodySmall)
            }
            if (!analysis.probabilities.isBalanced) {
                Text(stringResource(R.string.unbalanced_note), color = oc.held, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(6.dp))
            HorizontalDivider()
            Text(stringResource(R.string.outcome_distribution), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
            for ((net, p) in d.outcomes.entries.reversed().take(12)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    OutcomeText(net, currency)
                    Text(Format.probability(p), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (d.outcomes.size > 12) Text("… ${d.outcomes.size - 12} más", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun SettlementPanel(row: PocketRow, layout: BetLayout, currency: CurrencySpec, modifier: Modifier = Modifier) {
    val oc = LocalOutcomeColors.current
    fun amt(s: BetSpot) = layout.amountOn(s)
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(stringResource(R.string.settlement_title, row.pocket.label), style = MaterialTheme.typography.titleSmall)
            Text(Format.probability(row.probability), style = MaterialTheme.typography.labelMedium)
            BetList(stringResource(R.string.winning_bets), row.winning, oc.gain) { s ->
                "${Format.money(amt(s), currency)} → ${Format.money(amt(s) * (s.type.netOdds + 1L), currency)} (${s.type.netOdds}:1)"
            }
            BetList(stringResource(R.string.losing_bets), row.losing, oc.loss) { s -> Format.MINUS + Format.money(amt(s), currency) }
            if (row.halfReturned.isNotEmpty()) {
                BetList(stringResource(R.string.half_returned_bets), row.halfReturned, oc.held) { s -> "→ " + Format.money(amt(s).half(), currency) }
            }
            if (row.imprisoned.isNotEmpty()) {
                BetList(stringResource(R.string.held_bets), row.imprisoned, oc.held) { s -> Format.money(amt(s), currency) }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.immediate_net))
                OutcomeText(row.immediateNet, currency)
            }
            if (row.imprisoned.isNotEmpty()) {
                StatRow(stringResource(R.string.expected_net_with_prison), Format.rationalMoney(row.expectedNet, currency))
            }
        }
    }
}

@Composable
private fun BetList(title: String, spots: List<BetSpot>, color: Color, detail: (BetSpot) -> String) {
    Text(title, style = MaterialTheme.typography.labelLarge, color = color, modifier = Modifier.padding(top = 6.dp))
    if (spots.isEmpty()) Text(stringResource(R.string.none), style = MaterialTheme.typography.bodySmall)
    for (s in spots) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("• ${s.displayName}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Text(detail(s), style = MaterialTheme.typography.bodySmall)
        }
    }
}
