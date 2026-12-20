package com.castrolabs.kbrl.app.strategies

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.castrolabs.kbrl.app.R
import com.castrolabs.kbrl.app.library.Section
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import com.castrolabs.kbrl.strategies.CapitalPolicy
import com.castrolabs.kbrl.strategies.ChipDistribution
import com.castrolabs.kbrl.strategies.SessionRules
import com.castrolabs.kbrl.strategies.StrategyDefinition
import com.castrolabs.kbrl.strategies.StrategyLibrary
import com.castrolabs.kbrl.strategies.TableLimitPolicy
import com.castrolabs.kbrl.strategies.progression.Action
import com.castrolabs.kbrl.strategies.progression.CapPolicy
import com.castrolabs.kbrl.strategies.progression.Condition
import com.castrolabs.kbrl.strategies.progression.ProgressionProgram
import com.castrolabs.kbrl.strategies.progression.ProgressionRule
import com.castrolabs.kbrl.strategies.progression.ProgressionText
import com.castrolabs.kbrl.strategies.progression.RoundOutcome
import com.castrolabs.kbrl.strategies.progression.StakeSource

/** Distribuciones disponibles para el componente A (sin repetir). */
val AVAILABLE_DISTRIBUTIONS: List<ChipDistribution> =
    (listOf(StrategyLibrary.RED, StrategyLibrary.BLACK, StrategyLibrary.DOZEN_1, StrategyLibrary.TWO_DOZENS, StrategyLibrary.RED_PLUS_ZERO) +
        StrategyLibrary.ALL.flatMap { it.distributions }).distinctBy { it.id }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StrategyEditorScreen(
    draft: StrategyDefinition,
    onChange: ((StrategyDefinition) -> StrategyDefinition) -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    distributionFromTable: () -> Pair<ChipDistribution, Money>?,
) {
    val errors = draft.validate()
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.se_title)) },
            navigationIcon = { TextButton(onClick = onDiscard) { Text("‹ " + stringResource(R.string.se_discard)) } },
            actions = { Button(onClick = onSave, enabled = errors.isEmpty()) { Text(stringResource(R.string.save)) } },
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ValidationBanner(errors)
            key(draft.id) {
                TextValue(stringResource(R.string.se_name), draft.name) { v -> onChange { it.copy(name = v) } }
                TextValue(stringResource(R.string.se_description), draft.description, single = false) { v -> onChange { it.copy(description = v) } }
            }

            Section(stringResource(R.string.card_distribution)) {
                draft.distributions.forEachIndexed { i, d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}. ${d.name} (${d.totalUnits} u)", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        if (draft.distributions.size > 1) TextButton(onClick = { onChange { it.copy(distributions = it.distributions.filterIndexed { j, _ -> j != i }) } }) { Text("✕") }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MenuButton(stringResource(R.string.se_add_distribution), AVAILABLE_DISTRIBUTIONS.map { it.name to it }) { d ->
                        onChange { it.copy(distributions = (it.distributions + d).distinctBy { x -> x.id }) }
                    }
                    OutlinedButton(onClick = {
                        distributionFromTable()?.let { (d, unit) ->
                            onChange { it.copy(distributions = it.distributions + d, session = it.session.copy(baseUnit = unit, stakeStep = if (unit.micros % it.session.stakeStep.micros == 0L) it.session.stakeStep else unit)) }
                        }
                    }) { Text(stringResource(R.string.se_from_table)) }
                }
            }

            Section(stringResource(R.string.card_progression)) { ProgressionEditor(draft.id, draft.progression, draft.distributions.size) { f -> onChange { it.copy(progression = f(it.progression)) } } }
            Section(stringResource(R.string.card_session)) { SessionEditor(draft.id, draft.session) { f -> onChange { it.copy(session = f(it.session)) } } }
            Section("Vista previa") { for (line in ProgressionText.describe(draft.progression)) Text(line, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun ValidationBanner(errors: List<String>) {
    Card(colors = CardDefaults.cardColors(containerColor = if (errors.isEmpty()) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.fillMaxWidth().padding(10.dp)) {
            if (errors.isEmpty()) Text(stringResource(R.string.se_valid), fontWeight = FontWeight.SemiBold)
            else {
                Text(stringResource(R.string.se_errors), fontWeight = FontWeight.SemiBold)
                for (e in errors) Text("• $e", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// ---------------- B · Progresión ----------------

private enum class SourceKind(val label: String) { UNITS("Multiplicador"), SEQUENCE("Secuencia"), LINE("Línea Labouchère"), BANKROLL("Fracción del capital"), RECOVERY("Recuperación") }

private fun kindOf(s: StakeSource) = when (s) {
    StakeSource.Units -> SourceKind.UNITS; StakeSource.Sequence -> SourceKind.SEQUENCE; StakeSource.LineEnds -> SourceKind.LINE
    is StakeSource.BankrollFraction -> SourceKind.BANKROLL; StakeSource.Recovery -> SourceKind.RECOVERY
}

private fun parseRational(t: String): Rational? = try { Rational.parse(t.replace(',', '.')) } catch (_: RuntimeException) { null }
private fun parseLongs(t: String): List<Long>? = t.trim().split(Regex("[\\s,;-]+")).filter { it.isNotEmpty() }.map { it.toLongOrNull() ?: return null }.takeIf { it.isNotEmpty() }
private fun parseMoney(t: String): Money? = try { Money.parse(t.replace(',', '.')) } catch (_: RuntimeException) { null }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProgressionEditor(owner: String, p: ProgressionProgram, distributionCount: Int, change: ((ProgressionProgram) -> ProgressionProgram) -> Unit) {
    val kind = kindOf(p.stakeSource)
    Choice(stringResource(R.string.se_stake_source), SourceKind.entries.map { it.label to it }, kind) { k ->
        change {
            when (k) {
                SourceKind.UNITS -> it.copy(stakeSource = StakeSource.Units)
                SourceKind.SEQUENCE -> it.copy(stakeSource = StakeSource.Sequence, sequence = it.sequence.ifEmpty { listOf(1L, 2L, 3L) })
                SourceKind.LINE -> it.copy(stakeSource = StakeSource.LineEnds, initialLine = it.initialLine.ifEmpty { listOf(1L, 2L, 3L, 4L) })
                SourceKind.BANKROLL -> it.copy(stakeSource = StakeSource.BankrollFraction(Rational.of(1, 50)))
                SourceKind.RECOVERY -> it.copy(stakeSource = StakeSource.Recovery, cycleTargetUnits = it.cycleTargetUnits ?: Rational.ONE)
            }
        }
    }
    key(owner, kind) {
        when (kind) {
            SourceKind.UNITS -> ParsedValue(stringResource(R.string.se_initial_units), p.initialUnits.toString(), ::parseRational) { v -> change { it.copy(initialUnits = v) } }
            SourceKind.SEQUENCE -> {
                ParsedValue(stringResource(R.string.se_sequence), p.sequence.joinToString(" "), ::parseLongs) { v -> change { it.copy(sequence = v) } }
                Toggle(stringResource(R.string.se_reset_sequence), p.resetWhenSequenceCompleted) { v -> change { it.copy(resetWhenSequenceCompleted = v) } }
            }
            SourceKind.LINE -> ParsedValue(stringResource(R.string.se_line), p.initialLine.joinToString(" "), ::parseLongs) { v -> change { it.copy(initialLine = v) } }
            SourceKind.BANKROLL -> ParsedValue(stringResource(R.string.se_fraction), (p.stakeSource as? StakeSource.BankrollFraction)?.fraction?.toString() ?: "1/50", ::parseRational) { v ->
                change { it.copy(stakeSource = StakeSource.BankrollFraction(v)) }
            }
            SourceKind.RECOVERY -> Unit
        }
        OptionalValue(stringResource(R.string.se_cycle_target), p.cycleTargetUnits?.toString(), ::parseRational) { v -> change { it.copy(cycleTargetUnits = v) } }
        Toggle(stringResource(R.string.se_cap_target), p.capToCycleTarget) { v -> change { it.copy(capToCycleTarget = v) } }
        OptionalValue(stringResource(R.string.se_max_units), p.maxUnits?.toString(), ::parseRational) { v -> change { it.copy(maxUnits = v) } }
        OptionalValue(stringResource(R.string.se_max_fraction), p.maxBankrollFraction?.toString(), ::parseRational) { v -> change { it.copy(maxBankrollFraction = v) } }
    }
    Choice(stringResource(R.string.se_cap_policy), CapPolicy.entries.map { ProgressionText.capPolicy(it) to it }, p.capPolicy) { c -> change { it.copy(capPolicy = c) } }

    Text(stringResource(R.string.se_rules), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
    p.rules.forEachIndexed { i, rule ->
        key(owner, i, p.rules.size) {
            RuleCard(i, rule, distributionCount,
                onChange = { nr -> change { it.copy(rules = it.rules.mapIndexed { j, r -> if (j == i) nr else r }) } },
                onDelete = { change { it.copy(rules = it.rules.filterIndexed { j, _ -> j != i }) } },
                onUp = if (i > 0) ({ change { it.copy(rules = it.rules.toMutableList().apply { add(i - 1, removeAt(i)) }) } }) else null,
            )
        }
    }
    OutlinedButton(onClick = { change { it.copy(rules = it.rules + ProgressionRule(Condition.OnOutcome(RoundOutcome.LOSS), listOf(Action.AddUnits(Rational.ONE)))) } }, enabled = p.rules.size < ProgressionProgram.MAX_RULES) {
        Text("+ " + stringResource(R.string.se_add_rule))
    }
}

private enum class CondKind(val label: String) { ALWAYS("Siempre"), WIN("Gana"), LOSS("Pierde"), PUSH("Empata"), CYCLE("Beneficio del ciclo ≥"), UNITS("Multiplicador ≥"), INDEX("Posición en la secuencia ≥") }

private data class CondParts(val kind: CondKind, val streak: Int = 1, val value: Rational = Rational.ONE, val index: Int = 0, val extraCycle: Rational? = null, val unsupported: Boolean = false)

private fun decompose(c: Condition): CondParts = when (c) {
    Condition.Always -> CondParts(CondKind.ALWAYS)
    is Condition.OnOutcome -> CondParts(when (c.outcome) { RoundOutcome.WIN -> CondKind.WIN; RoundOutcome.LOSS -> CondKind.LOSS; RoundOutcome.PUSH -> CondKind.PUSH }, streak = c.minStreak)
    is Condition.CycleNetAtLeast -> CondParts(CondKind.CYCLE, value = c.units)
    is Condition.UnitsAtLeast -> CondParts(CondKind.UNITS, value = c.units)
    is Condition.SequenceIndexAtLeast -> CondParts(CondKind.INDEX, index = c.index)
    is Condition.All -> {
        val o = c.conditions.singleOrNull { it is Condition.OnOutcome }
        val cy = c.conditions.singleOrNull { it is Condition.CycleNetAtLeast } as Condition.CycleNetAtLeast?
        if (c.conditions.size == 2 && o != null && cy != null) decompose(o).copy(extraCycle = cy.units) else CondParts(CondKind.ALWAYS, unsupported = true)
    }
}

private fun compose(p: CondParts): Condition {
    val base = when (p.kind) {
        CondKind.ALWAYS -> Condition.Always
        CondKind.WIN -> Condition.OnOutcome(RoundOutcome.WIN, p.streak)
        CondKind.LOSS -> Condition.OnOutcome(RoundOutcome.LOSS, p.streak)
        CondKind.PUSH -> Condition.OnOutcome(RoundOutcome.PUSH, 1)
        CondKind.CYCLE -> Condition.CycleNetAtLeast(p.value)
        CondKind.UNITS -> Condition.UnitsAtLeast(p.value)
        CondKind.INDEX -> Condition.SequenceIndexAtLeast(p.index)
    }
    return if (p.extraCycle != null && base is Condition.OnOutcome) Condition.All(listOf(base, Condition.CycleNetAtLeast(p.extraCycle))) else base
}

private val ACTION_TEMPLATES: List<Pair<String, Action>> = listOf(
    "Fijar multiplicador" to Action.SetUnits(Rational.ONE),
    "Sumar unidades" to Action.AddUnits(Rational.ONE),
    "Multiplicar" to Action.MultiplyUnits(Rational.of(2)),
    "Mínimo de unidades" to Action.ClampMinUnits(Rational.ONE),
    "Avanzar en la secuencia" to Action.AdvanceSequence(1),
    "Retroceder en la secuencia" to Action.RetreatSequence(1),
    "Tachar extremos de la línea" to Action.LineCrossEnds,
    "Anotar lo apostado en la línea" to Action.LineAppendStake,
    "Cambiar de distribución" to Action.SwitchDistribution(null),
    "Reiniciar el ciclo" to Action.ResetCycle,
    "Reiniciar rachas" to Action.ResetStreaks,
    "Detener la sesión" to Action.StopSession,
)

@Composable
private fun RuleCard(index: Int, rule: ProgressionRule, distributionCount: Int, onChange: (ProgressionRule) -> Unit, onDelete: () -> Unit, onUp: (() -> Unit)?) {
    val parts = decompose(rule.condition)
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Regla ${index + 1}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (onUp != null) TextButton(onClick = onUp) { Text("↑") }
                TextButton(onClick = onDelete) { Text("✕") }
            }
            if (parts.unsupported) Text(ProgressionText.condition(rule.condition) + " (condición compuesta: elija otra para reemplazarla)", style = MaterialTheme.typography.bodySmall)
            Choice(stringResource(R.string.se_condition), CondKind.entries.map { it.label to it }, if (parts.unsupported) null else parts.kind) { k ->
                onChange(rule.copy(condition = compose(CondParts(k))))
            }
            when (parts.kind) {
                CondKind.WIN, CondKind.LOSS -> if (!parts.unsupported) {
                    ParsedValue(stringResource(R.string.se_streak), parts.streak.toString(), { it.toIntOrNull()?.takeIf { n -> n in 1..1000 } }) { v -> onChange(rule.copy(condition = compose(parts.copy(streak = v)))) }
                    OptionalValue(stringResource(R.string.se_and_cycle), parts.extraCycle?.toString(), ::parseRational) { v -> onChange(rule.copy(condition = compose(parts.copy(extraCycle = v)))) }
                }
                CondKind.CYCLE, CondKind.UNITS -> if (!parts.unsupported) ParsedValue(stringResource(R.string.se_value), parts.value.toString(), ::parseRational) { v -> onChange(rule.copy(condition = compose(parts.copy(value = v)))) }
                CondKind.INDEX -> ParsedValue(stringResource(R.string.se_value), (parts.index + 1).toString(), { it.toIntOrNull()?.takeIf { n -> n >= 1 } }) { v -> onChange(rule.copy(condition = compose(parts.copy(index = v - 1)))) }
                else -> Unit
            }
            rule.actions.forEachIndexed { j, a ->
                key(j, a::class) {
                    ActionRow(a, distributionCount,
                        onChange = { na -> onChange(rule.copy(actions = rule.actions.mapIndexed { k, x -> if (k == j) na else x })) },
                        onDelete = { onChange(rule.copy(actions = rule.actions.filterIndexed { k, _ -> k != j })) })
                }
            }
            if (rule.actions.size < ProgressionProgram.MAX_ACTIONS) MenuButton("+ " + stringResource(R.string.se_add_action), ACTION_TEMPLATES) { a -> onChange(rule.copy(actions = rule.actions + a)) }
        }
    }
}

@Composable
private fun ActionRow(a: Action, distributionCount: Int, onChange: (Action) -> Unit, onDelete: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.weight(1f)) {
            when (a) {
                is Action.SetUnits -> ParsedValue("Fijar multiplicador en", a.units.toString(), ::parseRational) { onChange(Action.SetUnits(it)) }
                is Action.AddUnits -> ParsedValue("Sumar unidades (negativo resta)", a.units.toString(), ::parseRational) { onChange(Action.AddUnits(it)) }
                is Action.MultiplyUnits -> ParsedValue("Multiplicar por", a.factor.toString(), ::parseRational) { onChange(Action.MultiplyUnits(it)) }
                is Action.ClampMinUnits -> ParsedValue("No bajar de (u)", a.units.toString(), ::parseRational) { onChange(Action.ClampMinUnits(it)) }
                is Action.AdvanceSequence -> ParsedValue("Avanzar pasos", a.steps.toString(), { it.toIntOrNull() }) { onChange(Action.AdvanceSequence(it)) }
                is Action.RetreatSequence -> ParsedValue("Retroceder pasos", a.steps.toString(), { it.toIntOrNull() }) { onChange(Action.RetreatSequence(it)) }
                is Action.SwitchDistribution -> OptionalValue("Pasar a la distribución n.º (vacío = siguiente; hay $distributionCount)", a.index?.let { (it + 1).toString() }, { it.toIntOrNull() }) {
                    onChange(Action.SwitchDistribution(it?.minus(1)))
                }
                else -> Text("• " + ProgressionText.action(a), style = MaterialTheme.typography.bodyMedium)
            }
        }
        TextButton(onClick = onDelete) { Text("✕") }
    }
}

// ---------------- C · Sesión ----------------

@Composable
private fun SessionEditor(owner: String, x: SessionRules, change: ((SessionRules) -> SessionRules) -> Unit) {
    key(owner) {
        fun m(v: Money?) = v?.toBigDecimal()?.toPlainString()
        ParsedValue(stringResource(R.string.session_bankroll), m(x.initialBankroll)!!, ::parseMoney) { v -> change { it.copy(initialBankroll = v) } }
        ParsedValue(stringResource(R.string.session_unit), m(x.baseUnit)!!, ::parseMoney) { v -> change { it.copy(baseUnit = v) } }
        ParsedValue(stringResource(R.string.session_step), m(x.stakeStep)!!, ::parseMoney) { v -> change { it.copy(stakeStep = v) } }
        OptionalValue(stringResource(R.string.session_target), m(x.targetProfit), ::parseMoney) { v -> change { it.copy(targetProfit = v) } }
        OptionalValue(stringResource(R.string.session_stop_loss), m(x.stopLoss), ::parseMoney) { v -> change { it.copy(stopLoss = v) } }
        OptionalValue(stringResource(R.string.session_max_spins), x.maxSpins?.toString(), { it.toLongOrNull() }) { v -> change { it.copy(maxSpins = v) } }
        OptionalValue(stringResource(R.string.session_max_rounds), x.maxRounds?.toString(), { it.toLongOrNull() }) { v -> change { it.copy(maxRounds = v) } }
        ParsedValue(stringResource(R.string.session_min_spot), m(x.limits.minPerSpot)!!, ::parseMoney) { v -> change { it.copy(limits = it.limits.copy(minPerSpot = v)) } }
        OptionalValue(stringResource(R.string.session_max_inside), m(x.limits.maxInsidePerSpot), ::parseMoney) { v -> change { it.copy(limits = it.limits.copy(maxInsidePerSpot = v)) } }
        OptionalValue(stringResource(R.string.session_max_outside), m(x.limits.maxOutsidePerSpot), ::parseMoney) { v -> change { it.copy(limits = it.limits.copy(maxOutsidePerSpot = v)) } }
        OptionalValue(stringResource(R.string.session_max_total), m(x.limits.maxTotalPerSpin), ::parseMoney) { v -> change { it.copy(limits = it.limits.copy(maxTotalPerSpin = v)) } }
    }
    Choice(stringResource(R.string.session_on_limit), TableLimitPolicy.entries.map { it.displayName to it }, x.onTableLimit) { v -> change { it.copy(onTableLimit = v) } }
    Choice(stringResource(R.string.session_on_capital), CapitalPolicy.entries.map { it.displayName to it }, x.onInsufficientCapital) { v -> change { it.copy(onInsufficientCapital = v) } }
}

// ---------------- Controles genéricos ----------------

@Composable
private fun TextValue(label: String, initial: String, single: Boolean = true, onValue: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    OutlinedTextField(text, { text = it; onValue(it) }, label = { Text(label) }, singleLine = single, modifier = Modifier.fillMaxWidth().widthIn(max = 900.dp))
}

/** Campo con validación: solo comunica valores que se pueden interpretar; si no, marca error. */
@Composable
private fun <T> ParsedValue(label: String, initial: String, parse: (String) -> T?, onValid: (T) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    OutlinedTextField(text, { t -> text = t; parse(t.trim())?.let(onValid) }, label = { Text(label) }, singleLine = true,
        isError = parse(text.trim()) == null, modifier = Modifier.fillMaxWidth())
}

/** Igual que [ParsedValue], pero vacío significa "sin valor" (null). */
@Composable
private fun <T> OptionalValue(label: String, initial: String?, parse: (String) -> T?, onValid: (T?) -> Unit) {
    var text by remember { mutableStateOf(initial ?: "") }
    val invalid = text.isNotBlank() && parse(text.trim()) == null
    OutlinedTextField(text, { t -> text = t; if (t.isBlank()) onValid(null) else parse(t.trim())?.let(onValid) },
        label = { Text(label) }, placeholder = { Text(stringResource(R.string.se_optional)) }, singleLine = true, isError = invalid, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(value, onChange)
    }
}

@Composable
fun <T> Choice(label: String, options: List<Pair<String, T>>, selected: T?, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Box {
            OutlinedButton(onClick = { open = true }) { Text((options.firstOrNull { it.second == selected }?.first ?: "—") + " ▾") }
            DropdownMenu(open, { open = false }) {
                for ((text, v) in options) DropdownMenuItem(text = { Text(text) }, onClick = { open = false; onSelect(v) })
            }
        }
    }
}

@Composable
fun <T> MenuButton(label: String, options: List<Pair<String, T>>, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text(label) }
        DropdownMenu(open, { open = false }) {
            for ((text, v) in options) DropdownMenuItem(text = { Text(text) }, onClick = { open = false; onSelect(v) })
        }
    }
}
