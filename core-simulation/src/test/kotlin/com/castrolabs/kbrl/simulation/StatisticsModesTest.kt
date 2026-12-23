package com.castrolabs.kbrl.simulation

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.BetType
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.strategies.StrategyLibrary
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StatisticsModesTest {
    private fun lib(id: String) = requireNotNull(StrategyLibrary.byId(id))
    private val eu = RouletteRules.EUROPEAN

    private fun sampler(seed: Long, rules: RouletteRules = eu) = RandomSpinSource(PocketSampler(WheelProbabilities.balanced(rules.wheel), Xoshiro256StarStar(seed)))

    /** Prueba obligatoria 16: Básico y Avanzado usan los mismos datos; el Básico es un subconjunto con valores idénticos. */
    @Test
    fun basicAndAdvancedShareTheSameData() {
        val sim = MassSimulation(eu, lib("p02-martingala"), MassConfig(200, 7, 500))
        val acc = sim.runAll()!!
        val reports = listOf(
            StatsReports.mass(sim, acc),
            StatsReports.session(SessionAnalysis.run(eu, lib("p08-fibonacci"), sampler(3))!!),
        )
        for (r in reports) {
            val basic = r.visible(StatLevel.BASIC)
            val advanced = r.visible(StatLevel.ADVANCED)
            assertTrue(basic.isNotEmpty() && advanced.size > basic.size)
            assertTrue(advanced.containsAll(basic))
            for (b in basic) assertEquals(b, advanced.first { it.id == b.id })
            assertEquals(r.indicators.size, r.indicators.map { it.id }.toSet().size, "ids únicos")
            // Cambiar de modo no recalcula: el informe es el mismo objeto.
            assertEquals(r.indicators.filter { it.level == StatLevel.BASIC }, basic)
        }
        val mass = reports[0]
        // Sección 16 (Básico).
        for (id in listOf("spins", "win_sessions", "loss_sessions", "push_sessions", "initial_capital", "final_capital", "total_net", "total_staked",
            "mean_net", "p_profit_round", "expected_net", "win_streak", "loss_streak")) {
            assertEquals(StatLevel.BASIC, assertNotNull(mass[id], id).level, id)
        }
        // Sección 17 (Avanzado).
        for (id in listOf("gross_profit", "gross_loss", "net", "ev_per_unit", "variance", "std_dev", "return_on_staked", "return_on_capital",
            "max_capital", "min_capital", "max_stake", "mean_stake", "max_drawdown", "mean_drawdown", "median", "p5", "p25", "p75", "p95",
            "depletion", "table_limit", "survival", "profit_factor", "mean_net_ci", "standard_error", "theory_vs_observed",
            "capital_required_p95", "target")) assertNotNull(mass[id], id)
    }

    @Test
    fun indicatorsAreMutuallyConsistent() {
        val sim = MassSimulation(eu, lib("p06-dalembert"), MassConfig(300, 11, 400))
        val acc = sim.runAll()!!
        val r = StatsReports.mass(sim, acc)
        fun amt(id: String) = (r[id]!!.value as StatValue.Amount)
        assertEquals(amt("total_net").exact!!, Money(acc.sumNetMicros.toLong()))
        assertEquals(amt("gross_profit").exact!! - amt("gross_loss").exact!!, amt("net").exact!!)
        assertEquals(amt("net").exact, amt("total_net").exact)
        // Resultado esperado exacto = VE × apostado (una sola distribución).
        val staked = Rational.of(acc.sumStakedMicros, java.math.BigInteger.valueOf(Money.SCALE))
        assertEquals(sim.expectedNet(acc), staked * Rational.of(-1, 37))
        assertTrue(abs(amt("expected_net").value - (staked * Rational.of(-1, 37)).toDouble()) < 1e-6)
        val med = amt("median").value
        assertTrue(amt("p25").value <= med && med <= amt("p75").value)
        val win = (r["win_sessions"]!!.value as StatValue.Proportion)
        assertTrue(win.interval!!.lower <= win.p && win.p <= win.interval.upper)
        // La z de "observado − esperado" usa la desviación por sesión: con el modelo correcto, pequeña.
        assertTrue(abs((r["theory_vs_observed_z"]!!.value as StatValue.Number).value) < 5)
    }

    @Test
    fun grossProfitMinusGrossLossIsTheNetForEveryLibraryEntry() {
        for (rules in listOf(eu, RouletteRules.FRENCH_EN_PRISON)) for (s in StrategyLibrary.ALL) {
            val st = s.copy(session = s.session.copy(maxSpins = 300))
            val res = SessionRunner(rules, st).run(sampler(21, rules))
            assertEquals(res.net, res.grossProfit - res.grossLoss, "${rules.id} ${s.id}")
            assertEquals(res.totalStaked, res.stakedPerDistribution.fold(Money.ZERO) { a, b -> a + b }, s.id)
        }
    }

    @Test
    fun detailedSessionEqualsPlainRunAndTracksRounds() {
        val s = lib("p09-labouchere").let { it.copy(session = it.session.copy(maxSpins = 5000)) }
        val plain = SessionRunner(RouletteRules.FRENCH_EN_PRISON, s).run(sampler(5, RouletteRules.FRENCH_EN_PRISON))
        val a = SessionAnalysis.run(RouletteRules.FRENCH_EN_PRISON, s, sampler(5, RouletteRules.FRENCH_EN_PRISON), maxPoints = 64)!!
        assertEquals(plain, a.result)
        val t = a.tracker
        val completed = a.result.wins + a.result.losses + a.result.pushes
        assertEquals(completed, t.rounds)
        assertEquals(t.rounds + 1, t.capital.count)
        assertTrue(t.capital.buckets().size <= 64)
        assertEquals(a.result.longestLossStreak, t.lossRuns.longest)
        assertEquals(a.result.longestWinStreak, t.winRuns.longest)
        assertEquals(a.result.wins, (1..t.winRuns.maxLength).sumOf { it.toLong() * t.winRuns.counts[it] }.let { if (t.winRuns.longest > t.winRuns.maxLength) a.result.wins else it })
        assertEquals(a.result.lowestBankroll.micros / 1e6, t.capital.buckets().minOf { it.min })
    }

    @Test
    fun controlledComparisonUsesTheSameSequenceForEveryStrategy() {
        val flat = lib("p01-plana")
        val twin = flat.copy(id = "twin", name = "Gemela")
        val mart = lib("p02-martingala")
        val c = StrategyComparison(eu, listOf(flat, twin, mart), sessions = 50, masterSeed = 9, spinCapPerSession = 200, controlled = true)
        val accs = c.runAll()!!
        assertEquals(accs[0].sumNetMicros, accs[1].sumNetMicros)
        assertEquals(accs[0].values({ it.net }).toList(), accs[1].values({ it.net }).toList())
        // Igual a simular cada estrategia por separado con la misma semilla.
        val alone = MassSimulation(eu, mart, MassConfig(50, 9, 200)).runAll()!!
        assertEquals(alone.sumNetMicros, accs[2].sumNetMicros)
        // Misma secuencia ⇒ en cada sesión ambas ven los mismos resultados del rojo: los primeros 200 giros de la plana
        // y de la martingala ganan y pierden en las mismas rondas mientras la martingala sigue apostando.
        val u = StrategyComparison(eu, listOf(flat, twin), 50, 9, 200, controlled = false).runAll()!!
        assertNotEquals(u[0].sumNetMicros, u[1].sumNetMicros)
    }

    @Test
    fun colorFrequenciesAndRuns() {
        val cat = BetCatalog.of(eu)
        val f = SpinFrequencySimulation(eu, BetLayout.of(cat.outside(BetType.RED) to Money.ofUnits(1)), 4)
        f.step(370_000)
        val r = f.report()
        val colors = r.colorCounts
        assertEquals(370_000L, colors.sum())
        assertTrue(abs(colors[1] - 180_000L) < 5 * kotlin.math.sqrt(180_000.0 * 19 / 37))
        val spinsInRuns = r.colorRuns.sumOf { h -> (1..h.maxLength).sumOf { it.toLong() * h.counts[it] } }
        assertEquals(370_000L, spinsInRuns) // ninguna racha de 64 o más en esta muestra
        // P(racha roja de longitud ≥ 2 | empieza racha roja) = 18/37
        val red = r.colorRuns[1]
        assertTrue(abs((red.total - red.counts[1]).toDouble() / red.total - 18.0 / 37) < 0.01)
    }
}
