package com.castrolabs.kbrl.simulation

import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.BetType
import com.castrolabs.kbrl.roulette.CompiledLayout
import com.castrolabs.kbrl.roulette.ExactAnalyzer
import com.castrolabs.kbrl.roulette.ImprisonedBet
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.SpinResolver
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.statistics.RunningStats
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Contraste simulación ↔ valores analíticos exactos. Tolerancia: 5 errores estándar teóricos
 * (σ exacta del análisis / √n). Con semilla fija las pruebas son deterministas; la probabilidad
 * de que una implementación correcta quede fuera de ±5σ es ≈ 5,7·10⁻⁷.
 */
class AnalyticAgreementTest {

    private fun assertWithin5Se(observedMean: Double, expected: Double, sigma: Double, n: Long, label: String) {
        val se = sigma / sqrt(n.toDouble())
        assertTrue(abs(observedMean - expected) <= 5 * se, "$label: observado=$observedMean esperado=$expected 5SE=${5 * se}")
    }

    @Test
    fun `thirty-five straights - simulated mean agrees with exact expectation`() {
        val rules = RouletteRules.EUROPEAN
        val cat = BetCatalog.of(rules)
        val layout = BetLayout.of((1..35).map { cat.straight(Pocket.of(it)) to Money.ofUnits(1) })
        val exact = ExactAnalyzer(rules).analyze(layout)
        val compiled = CompiledLayout(rules, layout)
        val sampler = PocketSampler(WheelProbabilities.balanced(rules.wheel), Xoshiro256StarStar(31337))
        val stats = RunningStats()
        val n = 1_000_000L
        for (i in 0 until n) stats.add(compiled.netMicros(sampler.nextPocketIndex()) / 1e6)
        assertWithin5Se(stats.mean, exact.expectedValue.toDouble(), exact.standardDeviation, n, "35 plenos")
    }

    @Test
    fun `en prison red bet - simulated rounds agree with minus 1 over 74`() {
        val rules = RouletteRules.FRENCH_EN_PRISON
        val red = BetCatalog.of(rules).outside(BetType.RED)
        val layout = BetLayout.of(red to Money.ofUnits(1))
        val exact = ExactAnalyzer(rules).analyze(layout)
        val resolver = SpinResolver(rules)
        val sampler = PocketSampler(WheelProbabilities.balanced(rules.wheel), Xoshiro256StarStar(4242))
        val stats = RunningStats()
        val rounds = 400_000L
        repeat(rounds.toInt()) {
            var res = resolver.resolve(layout, sampler.next())
            var cash = res.cashFlow
            var prisoners: List<ImprisonedBet> = res.imprisoned
            while (prisoners.isNotEmpty()) {
                res = resolver.resolve(BetLayout.EMPTY, sampler.next(), prisoners)
                cash += res.cashFlow
                prisoners = res.imprisoned
            }
            stats.add(cash.micros / 1e6)
        }
        assertWithin5Se(stats.mean, exact.expectedValue.toDouble(), exact.standardDeviation, rounds, "En Prison")
    }
}
