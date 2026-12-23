package com.castrolabs.kbrl.simulation

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.BetType
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.strategies.StopReason
import com.castrolabs.kbrl.strategies.StrategyLibrary
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MassSimulationTest {
    private fun lib(id: String) = requireNotNull(StrategyLibrary.byId(id))

    @Test
    fun fastPathMatchesTheGeneralResolverForEveryLibraryEntry() {
        for (rules in listOf(RouletteRules.EUROPEAN, RouletteRules.FRENCH_LA_PARTAGE)) for (s in StrategyLibrary.ALL) {
            val st = s.copy(session = s.session.copy(maxSpins = 400))
            fun once(fast: Boolean) = SessionRunner(rules, st, traceLimit = 50, useFastPath = fast)
                .run(RandomSpinSource(PocketSampler(WheelProbabilities.balanced(rules.wheel), Xoshiro256StarStar(99))))
            assertEquals(once(false), once(true), "${rules.id} ${s.id}")
        }
    }

    @Test
    fun liveSessionStepByStepEqualsFullRun() {
        val s = lib("p09-labouchere")
        val runner = SessionRunner(RouletteRules.FRENCH_EN_PRISON, s.copy(session = s.session.copy(maxSpins = 3000)), traceLimit = 10_000)
        val full = runner.run(RandomSpinSource(PocketSampler(WheelProbabilities.balanced(RouletteRules.FRENCH_EN_PRISON.wheel), Xoshiro256StarStar(5))))
        val sampler = PocketSampler(WheelProbabilities.balanced(RouletteRules.FRENCH_EN_PRISON.wheel), Xoshiro256StarStar(5))
        val live = runner.start()
        var sawPrison = false
        while (true) {
            when (val step = live.next()) {
                is NextStep.Finished -> { assertEquals(full, step.result); break }
                is NextStep.Bet -> { assertEquals(step.staked, step.layout.totalStaked); live.spin(sampler.next()) }
                is NextStep.PrisonSpin -> { sawPrison = true; live.spin(sampler.next()) }
            }
        }
        assertTrue(sawPrison, "La prueba debe atravesar rondas con prisión")
    }

    @Test
    fun resultsDoNotDependOnBlockSizeAndCancelledBlocksCanBeRedone() {
        val s = lib("p02-martingala")
        val cfg = MassConfig(sessions = 300, masterSeed = 2026, spinCapPerSession = 500)
        val sim = MassSimulation(RouletteRules.EUROPEAN, s, cfg)
        val a = MassSimulation.summarize(sim.runAll(blockSize = 1)!!)
        val b = MassSimulation.summarize(sim.runAll(blockSize = 7)!!)
        val c = MassSimulation.summarize(sim.runAll(blockSize = 1000)!!)
        // Exacto: conteos, sumas monetarias, motivos de fin y percentiles. Las medias en coma flotante pueden
        // diferir en el último decimal según el orden de combinación de bloques (Chan et al.).
        for (x in listOf(b, c)) {
            assertEquals(a.spins, x.spins); assertEquals(a.rounds, x.rounds); assertEquals(a.stopReasons, x.stopReasons)
            assertEquals(a.totalNet, x.totalNet); assertEquals(a.totalStaked, x.totalStaked); assertEquals(a.profitable, x.profitable)
            assertEquals(a.netPercentiles, x.netPercentiles); assertEquals(a.maxStake, x.maxStake)
            assertTrue(abs(a.meanNet - x.meanNet) < 1e-9 && abs(a.netStdDev - x.netStdDev) < 1e-6)
        }
        // Mismo tamaño de bloque ⇒ resultado idéntico bit a bit.
        assertEquals(b, MassSimulation.summarize(sim.runAll(blockSize = 7)!!))

        // Prueba 21: cancelar a mitad de un bloque lo descarta; repetirlo reproduce exactamente el mismo resultado.
        val first = sim.simulateBlock(0, 150)!!
        var calls = 0
        assertNull(sim.simulateBlock(150, 300) { ++calls > 2000 })
        val resumed = first.merge(sim.simulateBlock(150, 300)!!)
        assertEquals(a.totalNet, MassSimulation.summarize(resumed).totalNet)
        assertEquals(a.stopReasons, MassSimulation.summarize(resumed).stopReasons)
    }

    @Test
    fun flatBettingReturnPerUnitAgreesWithTheHouseEdge() {
        val s = lib("p01-plana")
        val sim = MassSimulation(RouletteRules.EUROPEAN, s.copy(session = s.session.copy(maxSpins = 500)), MassConfig(400, 77, 500))
        val sum = MassSimulation.summarize(sim.runAll()!!)
        assertEquals(200_000L, sum.spins)
        assertEquals(mapOf(StopReason.SPIN_LIMIT to 400L), sum.stopReasons)
        val se = sqrt(1.0 - (1.0 / 37) * (1.0 / 37)) / sqrt(200_000.0)
        assertTrue(abs(sum.observedReturnPerUnitStaked + 1.0 / 37) < 5 * se, "${sum.observedReturnPerUnitStaked}")
        assertTrue(sum.probabilityOfProfit.lower < sum.profitable.toDouble() / 400 && sum.profitable.toDouble() / 400 < sum.probabilityOfProfit.upper)
    }

    @Test
    fun configLimits() {
        assertTrue(MassConfig(1_000_000, 1, 101).validate().isNotEmpty())
        assertTrue(MassConfig(1000, 1, 100_000).validate().isEmpty())
        assertTrue(MassConfig(0, 1).validate().isNotEmpty())
    }

    @Test
    fun derivedSeedsAreDistinct() {
        val seen = HashSet<Long>()
        for (i in 0 until 200_000L) assertTrue(seen.add(Seeds.derive(123, i)))
        assertTrue(Seeds.derive(1, 0) != Seeds.derive(2, 0))
    }

    @Test
    fun spinFrequenciesAgreeWithTheModel() {
        val rules = RouletteRules.EUROPEAN
        val cat = BetCatalog.of(rules)
        val layout = BetLayout.of((1..35).map { cat.straight(Pocket.of(it)) to Money.ofUnits(1) })
        val sim = SpinFrequencySimulation(rules, layout, seed = 8)
        assertTrue(sim.step(1_000_000))
        val r = sim.report()
        assertTrue(r.withinFiveSe, "z=${r.zScore}")
        assertTrue(r.chiSquare.pValue > 1e-6, "p=${r.chiSquare.pValue}")
        assertEquals(1_000_000L, r.counts.sum())

        val prison = SpinFrequencySimulation(RouletteRules.FRENCH_EN_PRISON, BetLayout.of(BetCatalog.of(RouletteRules.FRENCH_EN_PRISON).outside(BetType.RED) to Money.ofUnits(1)), seed = 9)
        assertTrue(prison.step(300_000))
        val pr = prison.report()
        assertTrue(pr.spins > pr.rounds)
        assertTrue(pr.withinFiveSe, "z=${pr.zScore}")

        // Rueda experimental con el 17 el doble de probable: la frecuencia observada lo refleja.
        val biased = WheelProbabilities.experimental(rules.wheel, "17×2") { if (it == Pocket.of(17)) 2L else 1L }
        val bs = SpinFrequencySimulation(rules, layout, seed = 10, model = biased)
        assertTrue(bs.step(380_000))
        val br = bs.report()
        assertTrue(abs(br.counts[17] - 20_000L) < 5 * sqrt(20_000.0), "${br.counts[17]}")
        assertTrue(br.chiSquare.pValue > 1e-6)

        // Cancelación cooperativa.
        val cancelled = SpinFrequencySimulation(rules, layout, seed = 11)
        assertTrue(!cancelled.step(10_000_000) { true })
    }

    @Test
    fun benchmarkIsReportedNotPromised() {
        // Medición informativa (no se exige ningún valor): ver docs/SEGUIMIENTO.md.
        val s = lib("p02-martingala")
        val sim = MassSimulation(RouletteRules.EUROPEAN, s, MassConfig(2000, 1, 1000, keepNets = true))
        val t0 = System.nanoTime()
        val acc = assertNotNull(sim.runAll())
        val secs = (System.nanoTime() - t0) / 1e9
        println("BENCH sesiones martingala: ${acc.spins} tiradas en %.2f s = %.1f M tiradas/s".format(secs, acc.spins / secs / 1e6))
        val cat = BetCatalog.of(RouletteRules.EUROPEAN)
        val f = SpinFrequencySimulation(RouletteRules.EUROPEAN, BetLayout.of(cat.outside(BetType.RED) to Money.ofUnits(1)), 1)
        val t1 = System.nanoTime()
        f.step(20_000_000)
        val s2 = (System.nanoTime() - t1) / 1e9
        println("BENCH tiradas planas: 2e7 en %.2f s = %.1f M tiradas/s".format(s2, 20 / s2))
    }
}
