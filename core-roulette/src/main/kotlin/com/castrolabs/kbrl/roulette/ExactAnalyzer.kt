package com.castrolabs.kbrl.roulette

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational

/** Liquidación de una distribución de fichas para un número concreto. */
public data class PocketRow(
    val pocket: Pocket,
    val probability: Rational,
    val staked: Money,
    val winning: List<BetSpot>,
    val losing: List<BetSpot>,
    /** La Partage: apuestas a las que se devuelve la mitad. */
    val halfReturned: List<BetSpot>,
    /** En Prison: apuestas retenidas (pendientes de liquidación). */
    val imprisoned: List<BetSpot>,
    /** Reembolso inmediato sin pago (mitades de La Partage). */
    val refund: Money,
    /** Pago bruto de las apuestas ganadoras (importe + pago neto). */
    val winningGross: Money,
    /** Importe retenido en prisión. */
    val heldAmount: Money,
    /** Resultado neto inmediato: devuelto en la tirada − apostado. Las fichas retenidas aún no cuentan. */
    val immediateNet: Money,
    /** Resultado neto esperado, valorando las fichas retenidas por su esperanza exacta. */
    val expectedNet: Rational,
) {
    val grossReturn: Money get() = winningGross + refund
}

/** Análisis exacto de una distribución de fichas para una ronda. */
public data class LayoutAnalysis(
    val rules: RouletteRules,
    val probabilities: WheelProbabilities,
    val layout: BetLayout,
    val rows: List<PocketRow>,
    val distribution: OutcomeDistribution,
) {
    val totalStaked: Money get() = layout.totalStaked
    val coveredPockets: Set<Pocket> get() = layout.coveredPockets
    val coveredCount: Int get() = coveredPockets.size

    /** Probabilidad de que salga un número cubierto por al menos una apuesta. */
    val hitProbability: Rational
        get() = rows.filter { it.pocket in coveredPockets }.fold(Rational.ZERO) { a, r -> a + r.probability }

    val expectedValue: Rational get() = distribution.expectedValue

    /** Retorno esperado por unidad apostada (valor esperado / total apostado). */
    val expectedReturnPerUnit: Rational get() = expectedValue / totalStaked.toRational()

    val variance: Rational get() = distribution.variance
    val standardDeviation: Double get() = distribution.standardDeviation

    /** Advertencia: alta probabilidad de beneficio con esperanza negativa (sección 20, detector de falsas estrategias). */
    val isDeceptive: Boolean
        get() = distribution.probabilityOfProfit > Rational.of(1, 2) && expectedValue.signum() < 0
}

/**
 * Motor matemático exacto: evalúa todos los resultados posibles de una distribución de fichas
 * antes de simular. Usa aritmética racional; con En Prison resuelve exactamente las fichas
 * retenidas mediante [PrisonChain].
 */
public class ExactAnalyzer(
    public val rules: RouletteRules,
    public val probabilities: WheelProbabilities = WheelProbabilities.balanced(rules.wheel),
) {
    init {
        require(probabilities.wheel == rules.wheel) { "El modelo de probabilidades no corresponde al cilindro" }
    }

    private val resolver = SpinResolver(rules)
    private val prisonChain = if (rules.zeroRule is ZeroRule.EnPrison) PrisonChain(rules, probabilities) else null

    public fun analyze(layout: BetLayout): LayoutAnalysis {
        require(!layout.isEmpty) { "La distribución no tiene apuestas" }
        val problems = layout.validate(rules)
        require(problems.isEmpty()) { problems.joinToString("; ") }

        val rows = ArrayList<PocketRow>(rules.wheel.size)
        val dist = HashMap<Money, Rational>()
        for (pocket in rules.wheel.pockets) {
            val p = probabilities.probability(pocket)
            val res = resolver.resolve(layout, pocket)
            val byKind = res.settlements.groupBy { it.kind }
            fun spots(k: BetOutcomeKind) = byKind[k].orEmpty().map { it.spot }
            val winningGross = byKind[BetOutcomeKind.WIN].orEmpty().fold(Money.ZERO) { a, s -> a + s.grossReturn }
            val refund = byKind[BetOutcomeKind.HALF_RETURNED].orEmpty().fold(Money.ZERO) { a, s -> a + s.grossReturn }
            val immediateNet = res.cashFlow

            var expectedNet = immediateNet.toRational()
            if (res.imprisoned.isEmpty()) {
                if (!p.isZero) dist.merge(immediateNet, p, Rational::plus)
            } else {
                val refunds = prisonChain!!.refundDistribution(res.imprisoned.map { it.spot to it.amount })
                for ((r, q) in refunds) {
                    expectedNet += r.toRational() * q
                    if (!p.isZero) dist.merge(immediateNet + r, p * q, Rational::plus)
                }
                // Probabilidad de no recuperar nada (todas las fichas retenidas perdidas)
                val lostAll = Rational.ONE - refunds.values.fold(Rational.ZERO) { a, b -> a + b }
                if (!lostAll.isZero && !p.isZero) dist.merge(immediateNet, p * lostAll, Rational::plus)
            }

            rows += PocketRow(
                pocket = pocket,
                probability = p,
                staked = layout.totalStaked,
                winning = spots(BetOutcomeKind.WIN),
                losing = spots(BetOutcomeKind.LOSE),
                halfReturned = spots(BetOutcomeKind.HALF_RETURNED),
                imprisoned = spots(BetOutcomeKind.IMPRISONED),
                refund = refund,
                winningGross = winningGross,
                heldAmount = res.heldAmount,
                immediateNet = immediateNet,
                expectedNet = expectedNet,
            )
        }
        return LayoutAnalysis(rules, probabilities, layout, rows, OutcomeDistribution(dist))
    }

    /** Liquidación para un número elegido en el paño (ganadoras, perdedoras, retenidas y resultado). */
    public fun rowFor(layout: BetLayout, pocket: Pocket): PocketRow = analyze(layout).rows.first { it.pocket == pocket }
}
