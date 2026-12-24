package com.castrolabs.kbrl.simulation.research

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.PocketColor
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelKind
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.simulation.MassConfig
import com.castrolabs.kbrl.simulation.MassSimulation
import com.castrolabs.kbrl.simulation.StatValue
import com.castrolabs.kbrl.simulation.StatsReports
import com.castrolabs.kbrl.strategies.StopReason
import com.castrolabs.kbrl.strategies.StrategyLibrary
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ResearchTest {
    private val eu = RouletteRules.EUROPEAN
    private val wheel = WheelKind.SINGLE_ZERO
    private fun lib(id: String) = requireNotNull(StrategyLibrary.byId(id))
    private fun ps(vararg n: Int) = n.map { if (it < 0) Pocket.ZERO else Pocket.of(it) }

    @Test
    fun frequenciesAndDelaysOnAControlledSequence() {
        val seq = (1..10).flatMap { wheel.pockets } // cada casilla 10 veces, en orden 0..36
        val a = SequenceAnalysis(wheel, seq)
        val t = a.pocketFrequencies()
        assertTrue(t.rows.all { it.observed == 10L && abs(it.expected - 10.0) < 1e-9 && abs(it.z) < 1e-9 })
        assertEquals(0.0, t.chiSquare!!.statistic, 1e-9)
        assertEquals(36, t.chiSquare!!.degreesOfFreedom)
        val color = a.groupFrequencies().first { it.id == "color" }
        assertEquals(listOf(180L, 180L, 10L), color.rows.map { it.observed })
        val sectors = a.groupFrequencies().first { it.id == "sector" }
        assertEquals(listOf(170L, 120L, 80L), sectors.rows.map { it.observed }, "Voisins 17, Tiers 12, Orphelins 8")
        assertEquals(37, WheelCategories.groups(wheel).first { it.id == "sixth" }.categories.sumOf { it.pockets.size })
        val delays = a.pocketDelays().associateBy { it.label }
        assertEquals(0L, delays.getValue("36").currentDelay)
        assertEquals(36L, delays.getValue("0").currentDelay)
        assertEquals(36L, delays.getValue("0").maxGap)
        assertEquals(37.0, delays.getValue("5").expectedGap, 1e-9)
        assertEquals(Math.pow(36.0 / 37, 36.0), delays.getValue("0").pAtLeastCurrent, 1e-12)
        // Todas las agrupaciones son particiones del cilindro (europeo y americano).
        for (w in WheelKind.entries) for (g in WheelCategories.groups(w)) {
            val all = g.categories.flatMap { it.pockets }
            assertEquals(w.pockets.size, all.size, g.id)
            assertEquals(w.pockets.toSet(), all.toSet(), g.id)
        }
    }

    @Test
    fun runsAndWaldWolfowitz() {
        // R R N 0 R  → rachas rojas 2 y 1, negra 1; subsecuencia sin ceros R R N R: 3 rachas, E = 2·3·1/4 + 1 = 2,5
        val a = SequenceAnalysis(wheel, ps(1, 3, 2, -1, 5))
        val color = a.standardRuns().first()
        assertEquals(1L, color.runsA.counts[2]); assertEquals(1L, color.runsA.counts[1]); assertEquals(1L, color.runsB.counts[1])
        assertEquals(3L, color.runsObserved)
        assertEquals(2.5, color.runsExpected, 1e-12)
        assertEquals(2, color.runsA.longest)
        // Apuesta plana al rojo: ganadas/perdidas con el cero como pérdida
        val red = BetLayout.of(BetCatalog.of(eu).spots.first { it.type == com.castrolabs.kbrl.roulette.BetType.RED } to Money.ofUnits(1))
        val bet = a.betRuns(eu, red)
        assertEquals(2, bet.runsA.longest) // 1, 3
        assertEquals(2, bet.runsB.longest) // 2, 0
        assertEquals(18.0 / 37, bet.probabilityA, 1e-12)
    }

    @Test
    fun independenceTools() {
        assertEquals(0.79365, SequenceAnalysis.contingency(listOf(longArrayOf(10, 20), longArrayOf(30, 40)))!!.statistic, 1e-4)
        // Rojo y negro alternados: transiciones perfectamente dependientes y autocorrelación −1 en el retardo 1.
        val alt = SequenceAnalysis(wheel, (1..200).map { if (it % 2 == 0) Pocket.of(1) else Pocket.of(2) })
        val tm = alt.transitions(WheelCategories.color(wheel))
        assertEquals(100L, tm.counts[1][0]); assertEquals(0L, tm.counts[0][0])
        assertTrue(tm.chiSquare!!.pValue < 1e-10)
        val ac = alt.autocorrelations().first { it.label == "Rojo" }
        assertEquals(-1.0, ac.values[0], 0.02)
        assertTrue(ac.ljungBox.pValue < 1e-10)
        // Rueda equilibrada simulada (semilla fija): sin dependencia detectable.
        val fair = SequenceAnalysis(wheel, SpinDataset.simulated("s", "s", WheelProbabilities.balanced(wheel), 50_000, 11).pockets, origin = DataOrigin.SIMULATED)
        for (x in fair.autocorrelations()) assertTrue(x.ljungBox.pValue > 0.001, x.label)
        assertTrue(fair.transitions(WheelCategories.dozens(wheel)).chiSquare!!.pValue > 0.001)
        val cmp = fair.compareSegments(25_000)
        assertTrue(cmp.chiSquare!!.pValue > 0.001)
        assertTrue(fair.warnings().any { it.contains("simulados") })
    }

    @Test
    fun biasStudySeparatesExplorationAndValidation() {
        val biased = WheelProbabilities.experimental(wheel, "17 triple") { if (it == Pocket.of(17)) 3 else 1 }
        val b = SequenceAnalysis(wheel, SpinDataset.simulated("b", "b", biased, 40_000, 5).pockets).biasStudy()
        assertEquals(Pocket.of(17), b.candidates.first().pocket)
        assertTrue(b.candidates.first().significant)
        assertEquals(0.05 / 3, b.correctedAlpha, 1e-12)
        val fair = SequenceAnalysis(wheel, SpinDataset.simulated("f", "f", WheelProbabilities.balanced(wheel), 40_000, 5).pockets).biasStudy()
        assertFalse(fair.candidates.any { it.significant })
        assertTrue(fair.chanceOfFalsePositive > 0.8, "≈ 85 % con 37 casillas")
        assertTrue(fair.conclusion.startsWith("Sin evidencia"))
        val req = fair.requiredSpins.map { it.second }
        assertTrue(req.zipWithNext().all { (x, y) -> x > y }, "más tiradas para sesgos menores")
        assertFailsWith<IllegalArgumentException> { SequenceAnalysis(wheel, ps(1)).biasStudy() }
    }

    @Test
    fun timeMachineReplaysExactly() {
        // Martingala sobre rojo: 2 (negro) −1, 2 −2, 1 (rojo) +4 → +1
        val r = TimeMachine.replay(eu, lib("p02-martingala"), ps(2, 2, 1))!!
        assertEquals(1, r.sessions.size)
        assertEquals(Money.ofUnits(1), r.sessions[0].result.net)
        assertEquals(StopReason.SEQUENCE_EXHAUSTED, r.sessions[0].result.stopReason)
        assertEquals(3L, r.spinsUsed)
        // Sesiones consecutivas de 2 tiradas sobre 5 tiradas: 2 + 2 + 1
        val flat = lib("p01-plana").let { it.copy(session = it.session.copy(maxSpins = 2)) }
        val c = TimeMachine.replay(eu, flat, ps(1, 2, 3, 4, 5), consecutive = true)!!
        assertEquals(listOf(2L, 2L, 1L), c.sessions.map { it.result.spins })
        assertEquals(Money.ofUnits(1), c.totalNet) // R N | R N | R
        assertNull(TimeMachine.replay(eu, flat, ps(1, 2, 3, 4, 5), consecutive = true, cancelled = { true }), "cancelación cooperativa")
    }

    @Test
    fun stressScenarios() {
        val st = StressTest(eu, lib("p02-martingala"), StressConfig(StressScenario.WORST_ALWAYS), listOf(Money.ofUnits(100), Money.ofUnits(1000)), listOf(null, Money.ofUnits(50)))
        val out = st.run()!!
        assertEquals(4, out.size)
        for (o in out) {
            assertEquals(0L, o.result.wins)
            assertTrue(o.result.stopReason in setOf(StopReason.RUIN, StopReason.INSUFFICIENT_CAPITAL, StopReason.TABLE_LIMIT), o.result.stopReason.toString())
        }
        // Con 1000 u sin límite: 1+2+…+512 = 1023 > 1000 → se pierden 9 rondas (511 u) y la 10.ª (512) no cabe.
        val big = out.first { it.case.initialBankroll == Money.ofUnits(1000) && it.case.maxPerSpin == null }
        assertEquals(9L, big.result.losses)
        val start = StressTest(eu, lib("p01-plana"), StressConfig(StressScenario.LOSS_STREAK_START, length = 7), listOf(Money.ofUnits(1000))).run()!!.single()
        assertTrue(start.result.longestLossStreak >= 7)
        val zeros = StressTest(eu, lib("p01-plana"), StressConfig(StressScenario.ZERO_BURST, length = 5), listOf(Money.ofUnits(1000))).run()!!.single()
        assertTrue(zeros.result.longestLossStreak >= 5)
        val choppy = StressTest(eu, lib("p01-plana"), StressConfig(StressScenario.CHOPPY, spinCap = 100), listOf(Money.ofUnits(1000))).run()!!.single()
        assertEquals(50L, choppy.result.wins); assertEquals(50L, choppy.result.losses)
        assertFailsWith<IllegalArgumentException> { StressTest(eu, lib("p01-plana"), StressConfig(StressScenario.CHOPPY, length = 0), listOf(Money.ofUnits(1))) }
    }

    @Test
    fun sensitivityKeepsEverythingButTheParameter() {
        val s = SensitivityAnalysis(eu, lib("p02-martingala"), SensitivityParameter.INITIAL_CAPITAL, listOf(100_000_000L, 1_000_000_000L), 300, 9, 300)
        assertEquals(listOf(Money.ofUnits(100), Money.ofUnits(1000)), s.variants.map { it.session.initialBankroll })
        assertTrue(s.simulations.all { it.config.masterSeed == 9L })
        val reports = s.simulations.map { StatsReports.mass(it, it.runAll()!!) }
        val dep = reports.map { (it["depletion"]!!.value as StatValue.Proportion).p }
        assertTrue(dep[0] >= dep[1], "con más capital no se agota más a menudo en la misma secuencia: $dep")
        assertFailsWith<IllegalArgumentException> {
            SensitivityAnalysis(eu, lib("p01-plana"), SensitivityParameter.STOP_LOSS, listOf(10_000_000L, 5_000_000_000L), 10, 1, 10)
        }
        val unit = SensitivityParameter.BASE_UNIT.apply(lib("p01-plana"), 2_500_000)
        assertTrue(unit.validate().isEmpty())
    }

    @Test
    fun falseStrategyDetector() {
        val mart = MassSimulation(eu, lib("p02-martingala"), MassConfig(2000, 3, 500))
        val v = FalseStrategyDetector.evaluate(StatsReports.mass(mart, mart.runAll()!!))
        assertTrue(v.flagged, v.toString())
        val flat = MassSimulation(eu, lib("p01-plana"), MassConfig(2000, 3, 500))
        val f = FalseStrategyDetector.evaluate(StatsReports.mass(flat, flat.runAll()!!))
        assertFalse(f.flagged, f.toString())
    }

    @Test
    fun wheelProfilesAndExperimentalExpectation() {
        val counts = LongArray(38).also { it[17] = 9; it[0] = 1 }
        val p = WheelProfile.fromCounts("h", "Mesa 3", wheel, counts, DataOrigin.HISTORICAL)
        assertTrue(p.validate().isEmpty())
        assertEquals(10L, p.sourceSpins)
        assertEquals(10L, p.weights[17]); assertEquals(2L, p.weights[0]); assertEquals(1L, p.weights[5])
        assertFalse(p.isBalanced)
        assertTrue(WheelProfile.balanced(wheel).isBalanced)
        assertTrue(WheelProfile.balanced(wheel).model().isBalanced)
        // Rueda experimental con rojos de peso doble: el VE exacto del rojo pasa a ser positivo (antes se ignoraba el modelo).
        val redHeavy = WheelProbabilities.experimental(wheel, "rojos ×2") { if (it.color == PocketColor.RED) 2 else 1 }
        val sim = MassSimulation(eu, lib("p01-plana"), MassConfig(50, 1, 100, redHeavy))
        val ev = (StatsReports.mass(sim, sim.runAll()!!)["ev_per_unit"]!!.value as StatValue.Exact).value
        assertEquals(com.castrolabs.kbrl.math.Rational.of(17, 55), ev) // 36/55·2 − 1
        val d = SpinDataset.simulated("x", "x", WheelProbabilities.balanced(wheel), 10, 1)
        assertEquals(DataOrigin.SIMULATED, d.origin)
        assertTrue(d.validate().isEmpty())
        assertNotNull(d.notes)
    }
}
