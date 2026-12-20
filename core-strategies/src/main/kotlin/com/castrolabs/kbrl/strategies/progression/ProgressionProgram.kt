package com.castrolabs.kbrl.strategies.progression

import com.castrolabs.kbrl.math.Rational

/** Clasificación de una ronda ya liquidada (con fichas en prisión resueltas) según su resultado neto. */
public enum class RoundOutcome { WIN, LOSS, PUSH }

/** De dónde sale el multiplicador de la unidad base en cada ronda. */
public sealed interface StakeSource {
    /** Multiplicador guardado en el estado, modificado por acciones (sumar, multiplicar, fijar). */
    public data object Units : StakeSource

    /** Elemento actual de [ProgressionProgram.sequence] (avanzar/retroceder con acciones). */
    public data object Sequence : StakeSource

    /** Labouchère: suma del primer y último número de la línea (o el único que quede). */
    public data object LineEnds : StakeSource

    /** Porcentaje del capital disponible, redondeado hacia abajo al paso de apuesta. */
    public data class BankrollFraction(val fraction: Rational) : StakeSource

    /** Recuperación: el mínimo de unidades enteras cuyo acierto recupera la pérdida del ciclo más el objetivo. */
    public data object Recovery : StakeSource
}

/** Condición sobre el historial ya conocido (nunca sobre tiradas futuras). */
public sealed interface Condition {
    public data object Always : Condition

    /** El resultado de la ronda es [outcome] y la racha actual de ese resultado es al menos [minStreak]. */
    public data class OnOutcome(val outcome: RoundOutcome, val minStreak: Int = 1) : Condition

    /** El beneficio acumulado del ciclo es al menos [units] unidades base. */
    public data class CycleNetAtLeast(val units: Rational) : Condition

    /** El índice de la secuencia es al menos [index]. */
    public data class SequenceIndexAtLeast(val index: Int) : Condition

    /** El multiplicador actual es al menos [units]. */
    public data class UnitsAtLeast(val units: Rational) : Condition

    public data class All(val conditions: List<Condition>) : Condition
}

/** Acciones declarativas del diseñador de progresiones. */
public sealed interface Action {
    public data class SetUnits(val units: Rational) : Action
    public data class AddUnits(val units: Rational) : Action
    public data class MultiplyUnits(val factor: Rational) : Action

    /** Mínimo del multiplicador tras las acciones anteriores (p. ej. D'Alembert no baja de 1). */
    public data class ClampMinUnits(val units: Rational) : Action
    public data class AdvanceSequence(val steps: Int = 1) : Action
    public data class RetreatSequence(val steps: Int = 1) : Action

    /** Labouchère: tacha el primer y el último número de la línea. */
    public data object LineCrossEnds : Action

    /** Labouchère: añade al final de la línea las unidades apostadas en la ronda. */
    public data object LineAppendStake : Action

    /** Cambia a la distribución [index], o a la siguiente (cíclicamente) si es null. */
    public data class SwitchDistribution(val index: Int? = null) : Action

    /** Reinicia el ciclo: multiplicador, secuencia, línea y beneficio del ciclo vuelven al inicio. */
    public data object ResetCycle : Action

    /** Pone a cero las rachas (para escalones que cuentan rachas de nuevo). */
    public data object ResetStreaks : Action

    /** Termina la sesión por decisión de la estrategia. */
    public data object StopSession : Action
}

public data class ProgressionRule(val condition: Condition, val actions: List<Action>)

/** Qué hacer si el multiplicador supera el tope propio de la progresión ([ProgressionProgram.maxUnits]). */
public enum class CapPolicy { RESET_CYCLE, HOLD_AT_CAP, STOP_SESSION }

/**
 * Progresión monetaria declarativa (componente B). Es solo datos: se interpreta con [ProgressionEngine].
 * Las reglas se evalúan en orden después de cada ronda y se aplica la PRIMERA cuya condición se cumpla.
 */
public data class ProgressionProgram(
    val stakeSource: StakeSource = StakeSource.Units,
    val initialUnits: Rational = Rational.ONE,
    val sequence: List<Long> = emptyList(),
    val initialLine: List<Long> = emptyList(),
    val rules: List<ProgressionRule> = emptyList(),
    /** Objetivo del ciclo en unidades base (Oscar's Grind, recuperación). */
    val cycleTargetUnits: Rational? = null,
    /** No apostar más de lo necesario para alcanzar el objetivo del ciclo (Oscar's Grind). */
    val capToCycleTarget: Boolean = false,
    val maxUnits: Rational? = null,
    val capPolicy: CapPolicy = CapPolicy.RESET_CYCLE,
    /** Fracción máxima del capital disponible por ronda; si se supera, se aplica [capPolicy]. */
    val maxBankrollFraction: Rational? = null,
    /** Reinicio automático al completar la secuencia (índice fuera de rango). */
    val resetWhenSequenceCompleted: Boolean = true,
) {
    /** Errores de validación; vacío si el programa es válido. */
    public fun validate(distributionCount: Int = 1): List<String> = buildList {
        if (initialUnits.signum() <= 0) add("El multiplicador inicial debe ser positivo")
        if (rules.size > MAX_RULES) add("Demasiadas reglas (máximo $MAX_RULES)")
        if (sequence.size > MAX_SEQUENCE) add("Secuencia demasiado larga (máximo $MAX_SEQUENCE)")
        if (initialLine.size > MAX_SEQUENCE) add("Línea demasiado larga (máximo $MAX_SEQUENCE)")
        if (sequence.any { it <= 0 }) add("La secuencia solo admite valores positivos")
        if (initialLine.any { it <= 0 }) add("La línea solo admite valores positivos")
        when (stakeSource) {
            StakeSource.Sequence -> if (sequence.isEmpty()) add("La fuente 'secuencia' requiere una secuencia")
            StakeSource.LineEnds -> if (initialLine.isEmpty()) add("La fuente 'línea' requiere una línea inicial")
            is StakeSource.BankrollFraction ->
                if (stakeSource.fraction.signum() <= 0 || stakeSource.fraction > Rational.ONE) add("Fracción de capital fuera de (0, 1]")
            StakeSource.Recovery -> if (cycleTargetUnits == null || cycleTargetUnits.signum() <= 0) add("La recuperación requiere un objetivo de ciclo positivo")
            StakeSource.Units -> Unit
        }
        if (capToCycleTarget && (cycleTargetUnits == null || cycleTargetUnits.signum() <= 0)) add("El tope por objetivo requiere un objetivo de ciclo positivo")
        maxUnits?.let { if (it.signum() <= 0) add("El tope de unidades debe ser positivo") }
        maxBankrollFraction?.let { if (it.signum() <= 0 || it > Rational.ONE) add("Fracción máxima de capital fuera de (0, 1]") }
        for ((i, r) in rules.withIndex()) {
            if (r.actions.size > MAX_ACTIONS) add("Regla ${i + 1}: demasiadas acciones")
            checkCondition(r.condition, i)
            for (a in r.actions) when (a) {
                is Action.MultiplyUnits -> if (a.factor.signum() <= 0) add("Regla ${i + 1}: factor no positivo")
                is Action.SetUnits -> if (a.units.signum() <= 0) add("Regla ${i + 1}: multiplicador no positivo")
                is Action.ClampMinUnits -> if (a.units.signum() <= 0) add("Regla ${i + 1}: mínimo no positivo")
                is Action.AdvanceSequence -> if (a.steps < 1) add("Regla ${i + 1}: pasos inválidos")
                is Action.RetreatSequence -> if (a.steps < 1) add("Regla ${i + 1}: pasos inválidos")
                is Action.SwitchDistribution -> a.index?.let { if (it !in 0 until distributionCount) add("Regla ${i + 1}: distribución inexistente") }
                is Action.LineCrossEnds, Action.LineAppendStake ->
                    if (stakeSource != StakeSource.LineEnds) add("Regla ${i + 1}: acción de línea sin fuente 'línea'")
                else -> Unit
            }
        }
    }

    private fun MutableList<String>.checkCondition(c: Condition, i: Int) {
        when (c) {
            is Condition.OnOutcome -> if (c.minStreak < 1) add("Regla ${i + 1}: racha mínima inválida")
            is Condition.All -> c.conditions.forEach { checkCondition(it, i) }
            is Condition.SequenceIndexAtLeast -> if (c.index < 0) add("Regla ${i + 1}: índice inválido")
            else -> Unit
        }
    }

    public companion object {
        public const val MAX_RULES: Int = 32
        public const val MAX_ACTIONS: Int = 8
        public const val MAX_SEQUENCE: Int = 1000
    }
}
