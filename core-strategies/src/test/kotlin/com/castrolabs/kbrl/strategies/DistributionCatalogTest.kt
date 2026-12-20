package com.castrolabs.kbrl.strategies

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.ExactAnalyzer
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DistributionCatalogTest {
    private val catalog = BetCatalog.of(WheelKind.SINGLE_ZERO)
    private val analyzer = ExactAnalyzer(RouletteRules.EUROPEAN)
    private val unit = Money.ofUnits(1)
    private fun p(label: String) = Pocket.parseOrNull(label)!!

    @Test
    fun `the fifteen studied distributions are legal and cover the declared numbers`() {
        assertEquals(15, DistributionCatalog.STUDIED_DISTRIBUTIONS.size)
        val expected = listOf(35, 34, 33, 30, 24, 35, 34, 33, 32, 31, 30, 28, 27, 24, 24)
        DistributionCatalog.STUDIED_DISTRIBUTIONS.zip(expected).forEach { (d, n) ->
            val layout = d.toLayout(unit) // lanza si alguna posición no es reglamentaria
            assertTrue(layout.validate(RouletteRules.EUROPEAN).isEmpty(), d.id)
            assertEquals(n, d.declaredCoverage, d.id)
            assertEquals(n, layout.coveredPockets.size, d.id)
            assertTrue(Pocket.ZERO !in layout.coveredPockets, d.id)
        }
    }

    @Test
    fun `combined distributions do not overlap - each covered number is covered once`() {
        for (d in DistributionCatalog.STUDIED_DISTRIBUTIONS) {
            val layout = d.toLayout(unit)
            val total = layout.bets.keys.sumOf { it.pockets.size }
            assertEquals(layout.coveredPockets.size, total, "${d.id} tiene solapamientos")
        }
    }

    @Test
    fun `equal-return distributions are mathematically equivalent to the same number of straights`() {
        for (d in DistributionCatalog.STUDIED_DISTRIBUTIONS) {
            val a = analyzer.analyze(d.toLayout(unit))
            val n = a.coveredCount.toLong()
            val straights = BetLayout.of(a.coveredPockets.map { catalog.straight(it) to unit })
            val b = analyzer.analyze(straights)
            assertTrue(a.distribution.isEquivalentTo(b.distribution), "${d.id} debería ser equivalente a $n plenos")
            assertEquals(Money.ofUnits(n), a.totalStaked, d.id)
            assertEquals(Rational.of(-n, 37), a.expectedValue, d.id)
            assertEquals(Rational.of(-1, 37), a.expectedReturnPerUnit, d.id)
            assertEquals(Rational.of(n, 37), a.distribution.probabilityOfProfit, d.id)
        }
        // Caso concreto pedido en el requisito: dos docenas + seisena + calle + caballo ≡ 35 plenos.
        val d06 = analyzer.analyze(DistributionCatalog.D06.toLayout(unit)).distribution
        val d01 = analyzer.analyze(DistributionCatalog.D01_35_STRAIGHTS.toLayout(unit)).distribution
        assertTrue(d06.isEquivalentTo(d01))
    }

    @Test
    fun `different coverage is not equivalent`() {
        val a = analyzer.analyze(DistributionCatalog.D05_2_DOZENS.toLayout(unit))
        val b = analyzer.analyze(DistributionCatalog.D04_5_SIX_LINES.toLayout(unit))
        assertTrue(!a.distribution.isEquivalentPerUnitStaked(a.totalStaked, b.distribution, b.totalStaked))
        // Dos docenas y dos columnas, en cambio, sí son equivalentes.
        val c = analyzer.analyze(DistributionCatalog.D14_2_COLUMNS.toLayout(unit))
        assertTrue(a.distribution.isEquivalentTo(c.distribution))
    }

    @Test
    fun `sector bets match the physical arcs of the european wheel`() {
        val w = WheelKind.SINGLE_ZERO
        fun cov(d: ChipDistribution) = d.toLayout(unit).coveredPockets
        assertEquals(w.arc(p("22"), p("25")).toSet(), cov(DistributionCatalog.VOISINS_DU_ZERO))
        assertEquals(17, cov(DistributionCatalog.VOISINS_DU_ZERO).size)
        assertEquals(9L, DistributionCatalog.VOISINS_DU_ZERO.totalUnits)
        assertEquals(w.arc(p("27"), p("33")).toSet(), cov(DistributionCatalog.TIERS_DU_CYLINDRE))
        assertEquals(6L, DistributionCatalog.TIERS_DU_CYLINDRE.totalUnits)
        assertEquals((w.arc(p("17"), p("6")) + w.arc(p("1"), p("9"))).toSet(), cov(DistributionCatalog.ORPHELINS))
        assertEquals(5L, DistributionCatalog.ORPHELINS.totalUnits)
        assertEquals(w.arc(p("12"), p("15")).toSet(), cov(DistributionCatalog.JEU_ZERO))
        assertEquals(4L, DistributionCatalog.JEU_ZERO.totalUnits)
        // Voisins, Tiers y Orphelins particionan el cilindro.
        val three = listOf(DistributionCatalog.VOISINS_DU_ZERO, DistributionCatalog.TIERS_DU_CYLINDRE, DistributionCatalog.ORPHELINS)
        assertEquals(37, three.sumOf { cov(it).size })
        assertEquals(w.pockets.toSet(), three.flatMap { cov(it) }.toSet())
        assertEquals(setOf("3", "26", "0", "32", "15").map(::p).toSet(), cov(DistributionCatalog.neighbours(0, 2)))
    }

    @Test
    fun `sector bets keep the standard house edge`() {
        for (d in DistributionCatalog.SECTORS + DistributionCatalog.neighbours(17, 2)) {
            assertEquals(Rational.of(-1, 37), analyzer.analyze(d.toLayout(unit)).expectedReturnPerUnit, d.id)
        }
    }
}
