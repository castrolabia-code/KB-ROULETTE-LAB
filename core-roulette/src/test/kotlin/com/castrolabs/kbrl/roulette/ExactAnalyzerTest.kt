package com.castrolabs.kbrl.roulette

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExactAnalyzerTest {
    private val euCat = BetCatalog.of(RouletteRules.EUROPEAN)
    private val usCat = BetCatalog.of(RouletteRules.AMERICAN)
    private fun r(n: Long, d: Long) = Rational.of(n, d)

    @Test
    fun `1 - red wins 18 of 37 on the european wheel`() {
        val a = ExactAnalyzer(RouletteRules.EUROPEAN).analyze(BetLayout.of(euCat.outside(BetType.RED) to u(1)))
        assertEquals(r(18, 37), a.hitProbability)
        assertEquals(r(18, 37), a.distribution.probabilityOfProfit)
        assertEquals(r(19, 37), a.distribution.probabilityOfLoss)
    }

    @Test
    fun `2 - red wins 18 of 38 on the american wheel`() {
        val a = ExactAnalyzer(RouletteRules.AMERICAN).analyze(BetLayout.of(usCat.outside(BetType.RED) to u(1)))
        assertEquals(r(18, 38), a.hitProbability)
        assertEquals(r(20, 38), a.distribution.probabilityOfLoss)
    }

    @Test
    fun `3 - every european bet has expectation of minus 1 over 37 per unit`() {
        val analyzer = ExactAnalyzer(RouletteRules.EUROPEAN)
        for (spot in euCat.spots) {
            val a = analyzer.analyze(BetLayout.of(spot to u(1)))
            assertEquals(r(-1, 37), a.expectedValue, spot.id)
            assertEquals(r(spot.type.coverage.toLong(), 37), a.hitProbability, spot.id)
        }
    }

    @Test
    fun `4 - every american bet has expectation of minus 2 over 38 except the five-number bet`() {
        val analyzer = ExactAnalyzer(RouletteRules.AMERICAN)
        for (spot in usCat.spots) {
            val expected = if (spot.type == BetType.TOP_LINE) r(-3, 38) else r(-2, 38)
            assertEquals(expected, analyzer.analyze(BetLayout.of(spot to u(1))).expectedValue, spot.id)
        }
    }

    @Test
    fun `5 - la partage gives minus 1 over 74 on even-money bets only`() {
        val analyzer = ExactAnalyzer(RouletteRules.FRENCH_LA_PARTAGE)
        for (spot in euCat.spots) {
            val expected = if (spot.type.isEvenMoney) r(-1, 74) else r(-1, 37)
            assertEquals(expected, analyzer.analyze(BetLayout.of(spot to u(1))).expectedValue, spot.id)
        }
        val row = analyzer.rowFor(BetLayout.of(euCat.outside(BetType.RED) to u(10)), Pocket.ZERO)
        assertEquals(u(5), row.refund)
        assertEquals(u(-5), row.immediateNet)
    }

    @Test
    fun `6 - thirty-five straights win one unit with probability 35 over 37 and lose 35`() {
        val layout = BetLayout.of((1..35).map { euCat.straight(Pocket.of(it)) to u(1) })
        val a = ExactAnalyzer(RouletteRules.EUROPEAN).analyze(layout)
        assertEquals(r(35, 37), a.distribution.probabilityOfProfit)
        assertEquals(r(2, 37), a.distribution.probabilityOfLoss)
        assertEquals(u(1), a.distribution.maxProfit)
        assertEquals(u(35), a.distribution.maxLoss)
        assertEquals(mapOf(u(-35) to r(2, 37), u(1) to r(35, 37)), a.distribution.outcomes)
        assertEquals(r(-35, 37), a.expectedValue)
        // Alta frecuencia de beneficio con esperanza negativa: debe señalarse.
        assertTrue(a.isDeceptive)
        // Varianza exacta: E[X²] − E[X]² = (35 + 2·1225)/37 − (35/37)²
        assertEquals(r(2485, 37) - r(1225, 1369), a.variance)
    }

    @Test
    fun `7 - thirty-six straights push on covered numbers and lose everything on zero`() {
        val layout = BetLayout.of((1..36).map { euCat.straight(Pocket.of(it)) to u(1) })
        val a = ExactAnalyzer(RouletteRules.EUROPEAN).analyze(layout)
        assertEquals(r(36, 37), a.distribution.probabilityOfPush)
        assertEquals(Rational.ZERO, a.distribution.probabilityOfProfit)
        assertEquals(mapOf(u(-36) to r(1, 37), u(0) to r(36, 37)), a.distribution.outcomes)
        assertFalse(a.isDeceptive)
    }

    @Test
    fun `8 - conventional payouts and the five-number exception`() {
        val resolver = SpinResolver(RouletteRules.AMERICAN)
        val expectedNet = mapOf(
            BetType.STRAIGHT to 35, BetType.SPLIT to 17, BetType.STREET to 11, BetType.TRIO to 11,
            BetType.CORNER to 8, BetType.TOP_LINE to 6, BetType.SIX_LINE to 5, BetType.DOZEN to 2,
            BetType.COLUMN to 2, BetType.RED to 1, BetType.BLACK to 1, BetType.EVEN to 1, BetType.ODD to 1,
            BetType.LOW to 1, BetType.HIGH to 1,
        )
        for (spot in usCat.spots) {
            val hit = spot.pockets.first()
            val res = resolver.resolve(BetLayout.of(spot to u(2)), hit)
            val net = expectedNet.getValue(spot.type).toLong()
            assertEquals(u(2 * (net + 1)), res.grossReturn, "devolución bruta ${spot.id}")
            assertEquals(u(2 * net), res.cashFlow, "pago neto ${spot.id}")
        }
        assertEquals(8, BetType.FIRST_FOUR.netOdds)
        // Sin la excepción, 5 números pagarían 36/5 − 1 = 6,2: el motor usa 6:1.
        assertEquals(6, BetType.TOP_LINE.netOdds)
    }

    @Test
    fun `9 - overlapping bets settle each bet independently`() {
        val layout = BetLayout.of(
            euCat.straight(Pocket.of(17)) to u(1),
            euCat.find(BetType.SPLIT, 17, 20)!! to u(1),
            euCat.find(BetType.CORNER, 16, 17, 19, 20)!! to u(1),
            euCat.outside(BetType.RED) to u(1),
        )
        val analyzer = ExactAnalyzer(RouletteRules.EUROPEAN)
        val row17 = analyzer.rowFor(layout, Pocket.of(17))
        assertEquals(u(36 + 18 + 9), row17.grossReturn)
        assertEquals(u(59), row17.immediateNet)
        assertEquals(3, row17.winning.size)
        assertEquals(listOf(euCat.outside(BetType.RED)), row17.losing)
        assertEquals(u(23), analyzer.rowFor(layout, Pocket.of(20)).immediateNet)
        assertEquals(u(7), analyzer.rowFor(layout, Pocket.of(19)).immediateNet) // cuadro 9 + rojo 2 − 4
        assertEquals(u(-2), analyzer.rowFor(layout, Pocket.of(1)).immediateNet) // solo rojo
        assertEquals(u(-4), analyzer.rowFor(layout, Pocket.ZERO).immediateNet)
        val a = analyzer.analyze(layout)
        assertEquals(r(-4, 37), a.expectedValue)
        assertEquals(r(-1, 37), a.expectedReturnPerUnit)
        assertEquals(setOf(16, 17, 19, 20).map(Pocket::of).toSet() + euCat.outside(BetType.RED).pockets, a.coveredPockets)
    }

    @Test
    fun `adding amount to an existing bet keeps a single bet`() {
        val spot = euCat.straight(Pocket.of(5))
        val layout = BetLayout.EMPTY.plus(spot, u(1)).plus(spot, u(2))
        assertEquals(1, layout.bets.size)
        assertEquals(u(3), layout.amountOn(spot))
        assertEquals(u(5), layout.with(spot, u(5)).totalStaked)
        assertTrue(layout.without(spot).isEmpty)
    }

    @Test
    fun `experimental wheel changes probabilities and is flagged unbalanced`() {
        // Rueda sesgada: el 17 pesa el doble.
        val model = WheelProbabilities.experimental(WheelKind.SINGLE_ZERO, "Sesgo 17") { if (it.index == 17) 2 else 1 }
        assertFalse(model.isBalanced)
        assertTrue(WheelProbabilities.balanced(WheelKind.SINGLE_ZERO).isBalanced)
        val a = ExactAnalyzer(RouletteRules.EUROPEAN, model).analyze(BetLayout.of(euCat.straight(Pocket.of(17)) to u(1)))
        assertEquals(r(2, 38), a.hitProbability)
        assertEquals(r(2 * 35 - 36, 38), a.expectedValue) // esperanza positiva solo por el modelo sesgado
    }

    @Test
    fun `compiled layout matches the reference resolver`() {
        for (rules in listOf(RouletteRules.EUROPEAN, RouletteRules.AMERICAN, RouletteRules.FRENCH_LA_PARTAGE)) {
            val cat = BetCatalog.of(rules)
            val layout = BetLayout.of(
                cat.outside(BetType.RED) to Money.parse("0.5"), cat.dozen(2) to u(3), cat.straight(Pocket.ZERO) to u(1),
            )
            val compiled = CompiledLayout(rules, layout)
            val resolver = SpinResolver(rules)
            for (p in rules.wheel.pockets) assertEquals(resolver.resolve(layout, p).cashFlow.micros, compiled.netMicros(p.index))
        }
    }
}
