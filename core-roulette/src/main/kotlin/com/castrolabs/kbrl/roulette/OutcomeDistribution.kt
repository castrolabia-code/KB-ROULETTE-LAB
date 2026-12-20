package com.castrolabs.kbrl.roulette

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import kotlin.math.sqrt

/**
 * Distribución exacta del resultado neto de una ronda (beneficio neto → probabilidad).
 * Las fichas en prisión están resueltas: nunca se cuentan como pérdida definitiva prematura.
 */
public class OutcomeDistribution(outcomes: Map<Money, Rational>) {

    /** Resultado neto → probabilidad, ordenado de peor a mejor. */
    public val outcomes: Map<Money, Rational> = outcomes.filterValues { !it.isZero }.toSortedMap()

    init {
        require(this.outcomes.isNotEmpty()) { "Distribución vacía" }
        require(this.outcomes.values.all { it.signum() > 0 }) { "Probabilidades negativas" }
        val total = this.outcomes.values.fold(Rational.ZERO) { a, b -> a + b }
        check(total == Rational.ONE) { "Las probabilidades suman $total, no 1" }
    }

    public val expectedValue: Rational by lazy {
        this.outcomes.entries.fold(Rational.ZERO) { acc, (net, p) -> acc + net.toRational() * p }
    }

    public val variance: Rational by lazy {
        val ev = expectedValue
        this.outcomes.entries.fold(Rational.ZERO) { acc, (net, p) -> val d = net.toRational() - ev; acc + d * d * p }
    }

    /** Desviación estándar (irracional en general: se informa como Double). */
    public val standardDeviation: Double get() = sqrt(variance.toDouble())

    public val probabilityOfProfit: Rational get() = sumWhere { it.isPositive }
    public val probabilityOfLoss: Rational get() = sumWhere { it.isNegative }
    public val probabilityOfPush: Rational get() = sumWhere { it.isZero }

    public val bestNet: Money get() = this.outcomes.keys.last()
    public val worstNet: Money get() = this.outcomes.keys.first()

    /** Beneficio máximo posible (0 si nunca hay beneficio). */
    public val maxProfit: Money get() = if (bestNet.isPositive) bestNet else Money.ZERO

    /** Pérdida máxima posible, expresada como importe positivo (0 si nunca hay pérdida). */
    public val maxLoss: Money get() = if (worstNet.isNegative) -worstNet else Money.ZERO

    private fun sumWhere(pred: (Money) -> Boolean): Rational =
        this.outcomes.entries.filter { pred(it.key) }.fold(Rational.ZERO) { a, e -> a + e.value }

    /** Misma distribución de resultados netos: matemáticamente equivalentes. */
    public fun isEquivalentTo(other: OutcomeDistribution): Boolean = outcomes == other.outcomes

    /** Equivalentes tras normalizar por el importe apostado (misma forma a distinta escala). */
    public fun isEquivalentPerUnitStaked(staked: Money, other: OutcomeDistribution, otherStaked: Money): Boolean {
        require(staked.isPositive && otherStaked.isPositive)
        fun norm(d: OutcomeDistribution, s: Money) = d.outcomes.entries.associate { it.key.toRational() / s.toRational() to it.value }
        return norm(this, staked) == norm(other, otherStaked)
    }

    override fun equals(other: Any?): Boolean = other is OutcomeDistribution && other.outcomes == outcomes
    override fun hashCode(): Int = outcomes.hashCode()
    override fun toString(): String = outcomes.entries.joinToString(prefix = "{", postfix = "}") { "${it.key}: ${it.value}" }
}
