package com.castrolabs.kbrl.strategies

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.strategies.progression.Action
import com.castrolabs.kbrl.strategies.progression.Condition
import com.castrolabs.kbrl.strategies.progression.ProgressionProgram
import com.castrolabs.kbrl.strategies.progression.ProgressionRule
import com.castrolabs.kbrl.strategies.progression.RoundOutcome
import com.castrolabs.kbrl.strategies.progression.StakeSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StrategyLibraryTest {
    @Test
    fun exactlyFiftyValidUniqueEntries() {
        val all = StrategyLibrary.ALL
        assertEquals(50, all.size)
        assertEquals(50, all.map { it.id }.toSet().size)
        assertEquals(50, all.map { it.name }.toSet().size)
        for (s in all) assertTrue(s.validate().isEmpty(), "${s.id}: ${s.validate()}")
        assertEquals(15, all.count { it.category == LibraryCategory.CHIP_DISTRIBUTION })
        assertEquals(5, all.count { it.category == LibraryCategory.SECTOR_BET })
        // Ninguna entrada repite exactamente distribución + progresión de otra.
        assertEquals(50, all.map { it.distributions.map { d -> d.legs } to it.progression }.toSet().size)
        // Las entradas de progresión sin autor documentado se marcan como variante o definición matemática.
        assertTrue(all.filter { it.verification == Verification.DOCUMENTED }.all { it.references.isNotEmpty() })
    }

    @Test
    fun expectedReturnPerUnitIsFixedByTheRulesNotTheProgression() {
        for (s in StrategyLibrary.ALL) for (f in StrategyCards.card(s).facts) {
            // En la rueda europea estándar toda distribución de la biblioteca pierde 1/37 por unidad apostada.
            assertEquals(Rational.of(-1, 37), f.expectedReturnPerUnitStaked, s.id)
        }
    }

    @Test
    fun cardSequences() {
        val m = StrategyCards.card(StrategyLibrary.byId("p02-martingala")!!)
        assertEquals(listOf(1L, 2, 4, 8, 16, 32, 64, 128, 256, 512).map { Money.ofUnits(it) }, m.lossSequence.map { it.unitValue })
        assertEquals(Money.ofUnits(1023), m.capitalForLossSequence)
        assertEquals(9, m.lossesCoveredByBankroll) // 1+2+…+256 = 511 ≤ 1000 < 1023
        assertTrue(m.winSequence.all { it.unitValue == Money.ofUnits(1) })
        val paroli = StrategyCards.card(StrategyLibrary.byId("p11-paroli")!!)
        assertEquals(listOf(1L, 2, 4, 1, 2, 4).map { Money.ofUnits(it) }, paroli.winSequence.take(6).map { it.unitValue })
        val lab = StrategyCards.card(StrategyLibrary.byId("p09-labouchere")!!)
        assertEquals(listOf(5L, 6, 7, 8).map { Money.ofUnits(it) }, lab.lossSequence.take(4).map { it.unitValue })
        assertEquals(Money.ofUnits(10), lab.winSequence[1].cumulativeNet) // 5 + 5: ciclo cerrado en 2 aciertos
    }

    @Test
    fun enPrisonChangesTheExpectedReturnOfEvenMoneyOnly() {
        val red = StrategyCards.facts(StrategyLibrary.RED, RouletteRules.FRENCH_EN_PRISON)
        assertEquals(Rational.of(-1, 74), red.expectedReturnPerUnitStaked)
        val dz = StrategyCards.facts(StrategyLibrary.DOZEN_1, RouletteRules.FRENCH_EN_PRISON)
        assertEquals(Rational.of(-1, 37), dz.expectedReturnPerUnitStaked)
    }

    @Test
    fun programValidationRejectsInconsistentDefinitions() {
        assertTrue(ProgressionProgram(initialUnits = Rational.ZERO).validate().isNotEmpty())
        assertTrue(ProgressionProgram(stakeSource = StakeSource.Sequence).validate().isNotEmpty())
        assertTrue(ProgressionProgram(stakeSource = StakeSource.Recovery).validate().isNotEmpty())
        assertTrue(ProgressionProgram(rules = listOf(ProgressionRule(Condition.Always, listOf(Action.LineCrossEnds)))).validate().isNotEmpty())
        assertTrue(ProgressionProgram(rules = listOf(ProgressionRule(Condition.Always, listOf(Action.MultiplyUnits(Rational.of(-2)))))).validate().isNotEmpty())
        assertTrue(ProgressionProgram(rules = listOf(ProgressionRule(Condition.Always, listOf(Action.SwitchDistribution(3))))).validate(2).isNotEmpty())
        assertTrue(ProgressionProgram(rules = List(40) { ProgressionRule(Condition.OnOutcome(RoundOutcome.WIN), emptyList()) }).validate().isNotEmpty())
        assertTrue(SessionRules.DEFAULT.copy(maxSpins = null).validate().isNotEmpty())
        assertTrue(SessionRules.DEFAULT.copy(baseUnit = Money(700_000)).validate().isNotEmpty())
    }
}
