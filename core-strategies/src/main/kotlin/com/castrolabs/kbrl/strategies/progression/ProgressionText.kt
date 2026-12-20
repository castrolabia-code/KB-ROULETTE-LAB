package com.castrolabs.kbrl.strategies.progression

import com.castrolabs.kbrl.math.Rational

/** Descripción legible (español) de un programa de progresión, para fichas y para el diseñador visual. */
public object ProgressionText {
    private fun num(r: Rational): String = r.toString().replace('-', '−')

    public fun outcome(o: RoundOutcome): String = when (o) {
        RoundOutcome.WIN -> "gana"
        RoundOutcome.LOSS -> "pierde"
        RoundOutcome.PUSH -> "empata"
    }

    public fun condition(c: Condition): String = when (c) {
        Condition.Always -> "Siempre"
        is Condition.OnOutcome -> "Si la ronda ${outcome(c.outcome)}" + if (c.minStreak > 1) " (racha de ${c.minStreak} o más)" else ""
        is Condition.CycleNetAtLeast -> "Si el beneficio del ciclo es ≥ ${num(c.units)} u"
        is Condition.SequenceIndexAtLeast -> "Si la posición en la secuencia es ≥ ${c.index + 1}"
        is Condition.UnitsAtLeast -> "Si el multiplicador es ≥ ${num(c.units)}"
        is Condition.All -> c.conditions.mapIndexed { i, sub -> condition(sub).let { t -> if (i == 0) t else t.replaceFirstChar(Char::lowercaseChar) } }.joinToString(" y ")
    }

    public fun action(a: Action): String = when (a) {
        is Action.SetUnits -> "fijar multiplicador en ${num(a.units)}"
        is Action.AddUnits -> if (a.units.signum() >= 0) "sumar ${num(a.units)} u" else "restar ${num(a.units.abs())} u"
        is Action.MultiplyUnits -> "multiplicar por ${num(a.factor)}"
        is Action.ClampMinUnits -> "no bajar de ${num(a.units)} u"
        is Action.AdvanceSequence -> "avanzar ${a.steps} en la secuencia"
        is Action.RetreatSequence -> "retroceder ${a.steps} en la secuencia"
        Action.LineCrossEnds -> "tachar primero y último de la línea"
        Action.LineAppendStake -> "anotar lo apostado al final de la línea"
        is Action.SwitchDistribution -> a.index?.let { "pasar a la distribución ${it + 1}" } ?: "pasar a la siguiente distribución"
        Action.ResetCycle -> "reiniciar el ciclo"
        Action.ResetStreaks -> "reiniciar las rachas"
        Action.StopSession -> "detener la sesión"
    }

    public fun rule(r: ProgressionRule): String =
        condition(r.condition) + " → " + (if (r.actions.isEmpty()) "sin cambios" else r.actions.joinToString(", ") { action(it) })

    public fun stake(p: ProgressionProgram): String = when (val s = p.stakeSource) {
        StakeSource.Units -> "Multiplicador acumulado (inicial ${num(p.initialUnits)})"
        StakeSource.Sequence -> "Secuencia: " + p.sequence.joinToString("-")
        StakeSource.LineEnds -> "Línea Labouchère: " + p.initialLine.joinToString("-") + " (apuesta = primero + último)"
        is StakeSource.BankrollFraction -> "Fracción del capital: ${num(s.fraction)}"
        StakeSource.Recovery -> "Recuperación: mínimo que recupera el ciclo + ${num(p.cycleTargetUnits ?: Rational.ONE)} u"
    }

    public fun describe(p: ProgressionProgram): List<String> = buildList {
        add(stake(p))
        if (p.capToCycleTarget) add("No apostar más de lo necesario para alcanzar ${num(p.cycleTargetUnits ?: Rational.ONE)} u en el ciclo")
        p.maxUnits?.let { add("Tope propio: ${num(it)} u (${capPolicy(p.capPolicy)})") }
        p.maxBankrollFraction?.let { add("Máximo ${num(it)} del capital disponible por ronda (${capPolicy(p.capPolicy)})") }
        if (p.stakeSource == StakeSource.Sequence) add(if (p.resetWhenSequenceCompleted) "Al completar la secuencia se reinicia" else "Al llegar al final de la secuencia se mantiene el último término")
        p.rules.forEachIndexed { i, r -> add("${i + 1}. ${rule(r)}") }
        if (p.rules.isEmpty()) add("Sin reglas: importe constante")
    }

    public fun capPolicy(c: CapPolicy): String = when (c) {
        CapPolicy.RESET_CYCLE -> "al superarlo se reinicia"
        CapPolicy.HOLD_AT_CAP -> "al superarlo se mantiene en el tope"
        CapPolicy.STOP_SESSION -> "al superarlo se detiene la sesión"
    }
}
