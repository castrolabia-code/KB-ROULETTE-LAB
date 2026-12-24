package com.castrolabs.kbrl.strategies

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.ExactAnalyzer
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.roulette.SpinResolver
import com.castrolabs.kbrl.strategies.progression.ProgressionContext
import com.castrolabs.kbrl.strategies.progression.ProgressionEngine
import com.castrolabs.kbrl.strategies.progression.RoundOutcome

/** Matemática exacta de una distribución para la ficha de una estrategia. */
public data class DistributionFacts(
    val distribution: ChipDistribution,
    /** Probabilidad de ronda con beneficio neto. */
    val winProbability: Rational,
    /** Valor esperado por unidad apostada: lo fija la regla de la ruleta, no la progresión. */
    val expectedReturnPerUnitStaked: Rational,
    /** Beneficio neto mínimo de un acierto, en unidades base, con 1 unidad por pata. */
    val minWinNetPerUnit: Rational,
)

/** Un paso de la secuencia monetaria ante una racha fija de resultados. */
public data class SequenceStep(val round: Int, val unitValue: Money, val staked: Money, val cumulativeNet: Money)

/** Datos calculados de la ficha (sección 8): secuencia monetaria, exposición y resultado matemático esperado. */
public data class StrategyCardData(
    val facts: List<DistributionFacts>,
    /** Importes ante pérdidas consecutivas (peor racha). */
    val lossSequence: List<SequenceStep>,
    /** Importes ante aciertos consecutivos. */
    val winSequence: List<SequenceStep>,
    /** Capital necesario para soportar [lossSequence] completa. */
    val capitalForLossSequence: Money,
    /** Pérdidas consecutivas que soporta el capital inicial antes de no poder pagar la siguiente apuesta (se cuenta hasta [MAX_COUNTED_LOSSES]). */
    val lossesCoveredByBankroll: Int,
)

public object StrategyCards {
    public const val MAX_COUNTED_LOSSES: Int = 64

    public fun minWinNetPerUnit(d: ChipDistribution, rules: RouletteRules): Rational {
        val resolver = SpinResolver(rules)
        val layout = d.toLayout(Money.ofUnits(1), BetCatalog.of(rules))
        val nets = rules.wheel.pockets.map { (resolver.resolve(layout, it).grossReturn - layout.totalStaked).micros }.filter { it > 0 }
        return if (nets.isEmpty()) Rational.ZERO else Rational.of(nets.min(), Money.SCALE)
    }

    /** Datos exactos de una distribución con apuesta de 1 u. [model]: rueda equilibrada o experimental. */
    public fun facts(d: ChipDistribution, rules: RouletteRules, model: WheelProbabilities = WheelProbabilities.balanced(rules.wheel)): DistributionFacts {
        val a = ExactAnalyzer(rules, model).analyze(d.toLayout(Money.ofUnits(1), BetCatalog.of(rules)))
        return DistributionFacts(d, a.distribution.probabilityOfProfit, a.expectedReturnPerUnit, minWinNetPerUnit(d, rules))
    }

    /** Recorre la progresión pura ante [outcome] repetido [rounds] veces (sin límites de mesa ni capital). */
    public fun sequence(
        s: StrategyDefinition,
        rules: RouletteRules,
        outcome: RoundOutcome,
        rounds: Int,
        /** Corta la secuencia cuando la suma apostada superaría este importe. */
        maxSpend: Money? = null,
    ): List<SequenceStep> {
        var spent = Money.ZERO
        val p = s.progression
        val session = s.session
        var state = ProgressionEngine.initial(p)
        var bankroll = session.initialBankroll
        var cumulative = Money.ZERO
        val winNet = s.distributions.map { minWinNetPerUnit(it, rules) }
        val out = ArrayList<SequenceStep>(rounds)
        for (i in 1..rounds) {
            val d = s.distributions[state.distributionIndex]
            val ctx = ProgressionContext(session.baseUnit, session.stakeStep, if (bankroll.isPositive) bankroll else session.stakeStep, winNet[state.distributionIndex])
            val dec = try { ProgressionEngine.decide(p, state, ctx) } catch (_: ArithmeticException) { break }
            if (dec.stop) break
            val staked = try { dec.unitValue * d.totalUnits } catch (_: ArithmeticException) { break }
            if (maxSpend != null && (staked > maxSpend || spent > maxSpend - staked)) break
            spent += staked
            val net = when (outcome) {
                RoundOutcome.LOSS -> -staked
                RoundOutcome.PUSH -> Money.ZERO
                RoundOutcome.WIN -> Money(Rational.of(dec.unitValue.micros).times(winNet[state.distributionIndex]).let { it.numerator.divide(it.denominator).toLong() })
            }
            cumulative += net
            bankroll += net
            out += SequenceStep(i, dec.unitValue, staked, cumulative)
            state = ProgressionEngine.update(p, state, outcome, net, dec.unitValue.toRational() / session.baseUnit.toRational(), session.baseUnit, s.distributions.size)
        }
        return out
    }

    public fun card(s: StrategyDefinition, rules: RouletteRules = RouletteRules.EUROPEAN, rounds: Int = 10): StrategyCardData {
        val losses = sequence(s, rules, RoundOutcome.LOSS, rounds)
        val wins = sequence(s, rules, RoundOutcome.WIN, rounds)
        val covered = sequence(s, rules, RoundOutcome.LOSS, MAX_COUNTED_LOSSES, maxSpend = s.session.initialBankroll).size
        return StrategyCardData(
            facts = s.distributions.map { facts(it, rules) },
            lossSequence = losses,
            winSequence = wins,
            capitalForLossSequence = losses.fold(Money.ZERO) { a, b -> a + b.staked },
            lossesCoveredByBankroll = covered,
        )
    }
}
