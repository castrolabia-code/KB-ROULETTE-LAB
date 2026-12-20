package com.castrolabs.kbrl.roulette

import com.castrolabs.kbrl.math.Rational
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EnPrisonTest {
    private val cat = BetCatalog.of(WheelKind.SINGLE_ZERO)
    private val red = cat.outside(BetType.RED)
    private val black = cat.outside(BetType.BLACK)
    private val redLayout = BetLayout.of(red to u(10))

    private fun rules(rule: PrisonZeroRule) =
        RouletteRules("test", "test", WheelKind.SINGLE_ZERO, ZeroRule.EnPrison(rule))

    /** Reproduce una secuencia controlada: la apuesta se coloca solo en la primera tirada. */
    private fun play(rule: PrisonZeroRule, vararg spins: String): List<SpinResolution> {
        val resolver = SpinResolver(rules(rule))
        var prisoners = emptyList<ImprisonedBet>()
        return spins.mapIndexed { i, s ->
            resolver.resolve(if (i == 0) redLayout else BetLayout.EMPTY, pk(s), prisoners).also { prisoners = it.imprisoned }
        }
    }

    @Test
    fun `zero imprisons even-money bets without counting a definitive loss`() {
        val r = play(PrisonZeroRule.StayImprisoned, "0").single()
        assertEquals(BetOutcomeKind.IMPRISONED, r.settlements.single().kind)
        assertEquals(u(10), r.heldAmount)
        assertEquals(u(-10), r.cashFlow) // efectivo comprometido, no pérdida definitiva
        assertEquals(listOf(ImprisonedBet(red, u(10), 1)), r.imprisoned)
    }

    @Test
    fun `imprisoned bet is released without payout on a win and lost on a loss`() {
        val win = play(PrisonZeroRule.StayImprisoned, "0", "1")
        assertEquals(BetOutcomeKind.PRISON_RELEASED, win[1].settlements.single().kind)
        assertEquals(u(10), win[1].grossReturn)
        assertTrue(win[1].imprisoned.isEmpty())
        val lose = play(PrisonZeroRule.StayImprisoned, "0", "2")
        assertEquals(BetOutcomeKind.PRISON_LOST, lose[1].settlements.single().kind)
        assertEquals(u(0), lose[1].grossReturn)
    }

    @Test
    fun `consecutive zero rules`() {
        val stay = play(PrisonZeroRule.StayImprisoned, "0", "0", "0", "3")
        assertEquals(BetOutcomeKind.PRISON_STAY, stay[1].settlements.single().kind)
        assertEquals(BetOutcomeKind.PRISON_STAY, stay[2].settlements.single().kind)
        assertEquals(BetOutcomeKind.PRISON_RELEASED, stay[3].settlements.single().kind)

        val lose = play(PrisonZeroRule.LoseOnNextZero, "0", "0")
        assertEquals(BetOutcomeKind.PRISON_LOST, lose[1].settlements.single().kind)

        val multi = play(PrisonZeroRule.MultiLevel(2), "0", "0", "5", "7")
        assertEquals(2, multi[1].imprisoned.single().level)
        assertEquals(BetOutcomeKind.PRISON_LEVEL_UP, multi[2].settlements.single().kind)
        assertEquals(1, multi[2].imprisoned.single().level)
        assertEquals(BetOutcomeKind.PRISON_RELEASED, multi[3].settlements.single().kind)

        val tooDeep = play(PrisonZeroRule.MultiLevel(2), "0", "0", "0")
        assertEquals(BetOutcomeKind.PRISON_LOST, tooDeep[2].settlements.single().kind)
    }

    @Test
    fun `new bets and prisoners settle independently in the same spin`() {
        val resolver = SpinResolver(rules(PrisonZeroRule.StayImprisoned))
        val first = resolver.resolve(redLayout, Pocket.ZERO)
        val second = resolver.resolve(BetLayout.of(black to u(4)), pk("1"), first.imprisoned)
        assertEquals(u(10), second.grossReturn) // rojo liberado (10); negro nuevo pierde
        assertEquals(u(6), second.cashFlow)
    }

    @Test
    fun `exact expectations of en prison variants`() {
        fun ev(rule: PrisonZeroRule) = ExactAnalyzer(rules(rule)).analyze(BetLayout.of(red to u(1))).expectedValue
        assertEquals(Rational.of(-1, 74), ev(PrisonZeroRule.StayImprisoned))
        // Pierde con el segundo cero: (1/37)·(18/37·0 + 19/37·(−1)) = −19/1369
        assertEquals(Rational.of(-19, 1369), ev(PrisonZeroRule.LoseOnNextZero))
        assertEquals(ev(PrisonZeroRule.LoseOnNextZero), ev(PrisonZeroRule.MultiLevel(1)))
        // Dos niveles: liberación desde nivel 1 = p / (1 − z·p) = 666/1351 ⇒ EV = (1/37)(666/1351 − 1)
        assertEquals(Rational.of(-685, 49987), ev(PrisonZeroRule.MultiLevel(2)))
        val ml8 = ev(PrisonZeroRule.MultiLevel(8))
        assertTrue(ev(PrisonZeroRule.MultiLevel(2)) < ml8 && ml8 < ev(PrisonZeroRule.StayImprisoned))
    }

    @Test
    fun `retained chips are valued, not counted as lost`() {
        val row = ExactAnalyzer(rules(PrisonZeroRule.StayImprisoned)).rowFor(redLayout, Pocket.ZERO)
        assertEquals(listOf(red), row.imprisoned)
        assertEquals(u(10), row.heldAmount)
        assertEquals(u(-10), row.immediateNet)
        assertEquals(Rational.of(-5), row.expectedNet) // la mitad de las veces se recupera
    }

    @Test
    fun `simultaneously imprisoned red and black are correlated`() {
        val a = ExactAnalyzer(rules(PrisonZeroRule.StayImprisoned)).analyze(BetLayout.of(red to u(1), black to u(1)))
        // Tras el cero, exactamente una de las dos se libera: se recupera 1 de 2 con certeza.
        assertEquals(mapOf(u(-1) to Rational.of(1, 37), u(0) to Rational.of(36, 37)), a.distribution.outcomes)
        assertEquals(Rational.of(-1, 74), a.expectedReturnPerUnit)
    }

    @Test
    fun `en prison does not affect non even-money bets`() {
        val analyzer = ExactAnalyzer(RouletteRules.FRENCH_EN_PRISON)
        for (spot in cat.spots.filterNot { it.type.isEvenMoney }) {
            assertEquals(Rational.of(-1, 37), analyzer.analyze(BetLayout.of(spot to u(1))).expectedValue, spot.id)
        }
    }
}
