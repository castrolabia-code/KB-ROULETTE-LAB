package com.castrolabs.kbrl.strategies.progression

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import java.math.BigInteger
import java.math.RoundingMode

/** Estado de la progresión entre rondas. Inmutable. */
public data class ProgressionState(
    val units: Rational,
    val index: Int = 0,
    val line: List<Long> = emptyList(),
    val winStreak: Int = 0,
    val lossStreak: Int = 0,
    val cycleNet: Money = Money.ZERO,
    val distributionIndex: Int = 0,
    val rounds: Long = 0,
    val cycles: Long = 0,
    val stopRequested: Boolean = false,
)

/** Datos de la ronda necesarios para calcular el importe; no incluyen nada del futuro. */
public data class ProgressionContext(
    val baseUnit: Money,
    /** Paso de redondeo de los importes (ficha mínima o resolución de la moneda). */
    val stakeStep: Money,
    val bankroll: Money,
    /** Beneficio neto mínimo de un acierto con multiplicador 1 (por unidad base), para recuperación y Oscar's Grind. */
    val winNetPerUnit: Rational,
    val rounding: RoundingMode = RoundingMode.HALF_UP,
) {
    init {
        require(baseUnit.isPositive && stakeStep.isPositive) { "Unidad base y paso deben ser positivos" }
    }
}

/** Resultado del cálculo de importe: multiplicador exacto y valor de unidad redondeado explícitamente. */
public data class StakeDecision(val units: Rational, val unitValue: Money, val capped: Boolean, val stop: Boolean)

/**
 * Intérprete de [ProgressionProgram]. Determinista y puro: el mismo estado y resultado producen siempre
 * el mismo estado siguiente. Solo recibe resultados ya liquidados.
 */
public object ProgressionEngine {

    public fun initial(p: ProgressionProgram): ProgressionState =
        ProgressionState(units = p.initialUnits, line = p.initialLine)

    /** Reinicio impuesto por una política de sesión (límite de mesa o capital). Cuenta como ciclo cerrado. */
    public fun resetForPolicy(p: ProgressionProgram, s: ProgressionState): ProgressionState = resetCycle(p, s)

    private fun resetCycle(p: ProgressionProgram, s: ProgressionState): ProgressionState =
        s.copy(units = p.initialUnits, index = 0, line = p.initialLine, cycleNet = Money.ZERO, cycles = s.cycles + 1)

    /** Multiplicador de la unidad base para la próxima ronda, antes de redondear. */
    public fun rawUnits(p: ProgressionProgram, s: ProgressionState, ctx: ProgressionContext): Rational {
        val base = when (val src = p.stakeSource) {
            StakeSource.Units -> s.units
            StakeSource.Sequence -> Rational.of(p.sequence[s.index.coerceIn(0, p.sequence.size - 1)])
            StakeSource.LineEnds -> lineStake(s.line)
            is StakeSource.BankrollFraction -> ctx.bankroll.toRational() * src.fraction / ctx.baseUnit.toRational()
            StakeSource.Recovery -> unitsToReachTarget(p, s, ctx)
        }
        if (p.capToCycleTarget) {
            val needed = unitsToReachTarget(p, s, ctx)
            if (needed < base) return needed
        }
        return base
    }

    private fun lineStake(line: List<Long>): Rational = when {
        line.isEmpty() -> Rational.ZERO
        line.size == 1 -> Rational.of(line[0])
        else -> Rational.of(line.first() + line.last())
    }

    /** Mínimo número entero de unidades (≥ 1) cuyo acierto lleva el ciclo al objetivo. */
    private fun unitsToReachTarget(p: ProgressionProgram, s: ProgressionState, ctx: ProgressionContext): Rational {
        val target = (p.cycleTargetUnits ?: Rational.ONE) * ctx.baseUnit.toRational()
        val needed = target - s.cycleNet.toRational()
        if (needed.signum() <= 0) return Rational.ONE
        val perUnit = ctx.winNetPerUnit * ctx.baseUnit.toRational()
        require(perUnit.signum() > 0) { "La distribución no tiene resultados ganadores" }
        return Rational.of(ceilDiv(needed, perUnit).max(BigInteger.ONE))
    }

    private fun ceilDiv(a: Rational, b: Rational): BigInteger {
        val q = a / b
        val (d, r) = q.numerator.divideAndRemainder(q.denominator)
        return if (r.signum() > 0) d + BigInteger.ONE else d
    }

    /** Importe por unidad de la distribución para la próxima ronda, con redondeo explícito y topes propios. */
    public fun decide(p: ProgressionProgram, s: ProgressionState, ctx: ProgressionContext): StakeDecision {
        var units = rawUnits(p, s, ctx)
        var capped = false
        var stop = false
        p.maxUnits?.let { cap ->
            if (units > cap) {
                capped = true
                when (p.capPolicy) {
                    CapPolicy.RESET_CYCLE -> units = rawUnits(p, resetCycle(p, s), ctx)
                    CapPolicy.HOLD_AT_CAP -> units = cap
                    CapPolicy.STOP_SESSION -> stop = true
                }
            }
        }
        var value = toMoney(units, ctx, if (p.stakeSource is StakeSource.BankrollFraction) RoundingMode.FLOOR else ctx.rounding)
        p.maxBankrollFraction?.let { f ->
            val limit = ctx.bankroll.toRational() * f
            if (value.toRational() > limit) {
                capped = true
                when (p.capPolicy) {
                    CapPolicy.RESET_CYCLE -> { units = rawUnits(p, resetCycle(p, s), ctx); value = toMoney(units, ctx, ctx.rounding) }
                    CapPolicy.HOLD_AT_CAP -> value = Money.of(limit.toBigDecimal()).roundToStep(ctx.stakeStep, RoundingMode.FLOOR).let { if (it.isPositive) it else ctx.stakeStep }
                    CapPolicy.STOP_SESSION -> stop = true
                }
            }
        }
        return StakeDecision(units, value, capped, stop)
    }

    /**
     * Importe = multiplicador × unidad base, redondeado UNA sola vez al múltiplo de [ProgressionContext.stakeStep]
     * según [mode]. Aritmética entera exacta (Long con control de desbordamiento; BigInteger si no cabe).
     */
    private fun toMoney(units: Rational, ctx: ProgressionContext, mode: RoundingMode): Money {
        val num = units.numerator * BigInteger.valueOf(ctx.baseUnit.micros)
        val den = units.denominator * BigInteger.valueOf(ctx.stakeStep.micros)
        val q = java.math.BigDecimal(num).divide(java.math.BigDecimal(den), 0, mode).toBigInteger()
        if (q.bitLength() > 62) throw ArithmeticException("Importe fuera de rango")
        val rounded = Money(Math.multiplyExact(q.toLong(), ctx.stakeStep.micros))
        return if (rounded.isPositive) rounded else ctx.stakeStep
    }

    /** Aplica el resultado de una ronda. [stakedUnits] son las unidades efectivamente apostadas. */
    public fun update(
        p: ProgressionProgram,
        s0: ProgressionState,
        outcome: RoundOutcome,
        roundNet: Money,
        stakedUnits: Rational,
        baseUnit: Money,
        distributionCount: Int = 1,
    ): ProgressionState {
        var s = s0.copy(
            winStreak = if (outcome == RoundOutcome.WIN) s0.winStreak + 1 else 0,
            lossStreak = if (outcome == RoundOutcome.LOSS) s0.lossStreak + 1 else 0,
            cycleNet = s0.cycleNet + roundNet,
            rounds = s0.rounds + 1,
        )
        val rule = p.rules.firstOrNull { matches(it.condition, s, outcome, baseUnit.toRational()) }
        if (rule != null) for (a in rule.actions) s = apply(a, s, p, stakedUnits, distributionCount)
        // Fin automático de ciclo
        if (p.stakeSource == StakeSource.LineEnds && s.line.isEmpty()) s = resetCycle(p, s)
        if (p.stakeSource == StakeSource.Sequence && p.resetWhenSequenceCompleted && s.index >= p.sequence.size) s = resetCycle(p, s)
        if (p.stakeSource == StakeSource.Sequence) s = s.copy(index = s.index.coerceIn(0, p.sequence.size - 1))
        return s
    }

    private fun matches(c: Condition, s: ProgressionState, outcome: RoundOutcome, unit: Rational): Boolean = when (c) {
        Condition.Always -> true
        is Condition.OnOutcome -> outcome == c.outcome && when (outcome) {
            RoundOutcome.WIN -> s.winStreak >= c.minStreak
            RoundOutcome.LOSS -> s.lossStreak >= c.minStreak
            RoundOutcome.PUSH -> c.minStreak <= 1
        }
        is Condition.CycleNetAtLeast -> s.cycleNet.toRational() >= c.units * unit
        is Condition.SequenceIndexAtLeast -> s.index >= c.index
        is Condition.UnitsAtLeast -> s.units >= c.units
        is Condition.All -> c.conditions.all { matches(it, s, outcome, unit) }
    }

    private fun apply(a: Action, s: ProgressionState, p: ProgressionProgram, stakedUnits: Rational, distributions: Int): ProgressionState = when (a) {
        is Action.SetUnits -> s.copy(units = a.units)
        is Action.AddUnits -> s.copy(units = s.units + a.units)
        is Action.MultiplyUnits -> s.copy(units = s.units * a.factor)
        is Action.ClampMinUnits -> if (s.units < a.units) s.copy(units = a.units) else s
        is Action.AdvanceSequence -> s.copy(index = s.index + a.steps)
        is Action.RetreatSequence -> s.copy(index = (s.index - a.steps).coerceAtLeast(0))
        Action.LineCrossEnds -> s.copy(line = if (s.line.size <= 2) emptyList() else s.line.subList(1, s.line.size - 1))
        Action.LineAppendStake -> s.copy(line = s.line + ceilLong(stakedUnits))
        is Action.SwitchDistribution -> s.copy(distributionIndex = a.index ?: ((s.distributionIndex + 1) % distributions))
        Action.ResetCycle -> resetCycle(p, s)
        Action.ResetStreaks -> s.copy(winStreak = 0, lossStreak = 0)
        Action.StopSession -> s.copy(stopRequested = true)
    }

    private fun ceilLong(r: Rational): Long {
        val (d, rem) = r.numerator.divideAndRemainder(r.denominator)
        return (if (rem.signum() > 0) d + BigInteger.ONE else d).longValueExact()
    }
}
