package com.castrolabs.kbrl.simulation

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.CompiledLayout
import com.castrolabs.kbrl.roulette.ExactAnalyzer
import com.castrolabs.kbrl.roulette.ImprisonedBet
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.SpinResolver
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.roulette.ZeroRule
import com.castrolabs.kbrl.statistics.Inference
import com.castrolabs.kbrl.statistics.RunLengthHistogram
import com.castrolabs.kbrl.statistics.RunningStats
import com.castrolabs.kbrl.roulette.PocketColor
import kotlin.math.abs
import kotlin.math.sqrt

/** Resultado de tiradas masivas de una distribución fija (apuesta plana, sin progresión). */
public data class FrequencyReport(
    val spins: Long,
    val rounds: Long,
    /** Conteo por índice de casilla (0..37). */
    val counts: LongArray,
    val chiSquare: Inference.ChiSquareResult,
    val meanNetPerRound: Double,
    val standardError: Double,
    val exactExpectedNet: Double,
    /** (media observada − exacta) / error estándar teórico. */
    val zScore: Double,
    val totalNet: Money,
    val totalStaked: Money,
    /** Rachas de color consecutivas: índice 0 verde, 1 rojo, 2 negro. */
    val colorRuns: List<RunLengthHistogram> = emptyList(),
) {
    /** Tiradas por color (verde, rojo, negro), derivadas del conteo por casilla. */
    val colorCounts: LongArray get() {
        val out = LongArray(3)
        for (i in counts.indices) if (counts[i] > 0) out[COLOR_INDEX[i].toInt()] += counts[i]
        return out
    }

    val withinFiveSe: Boolean get() = abs(zScore) <= 5.0
}

/**
 * Tiradas masivas de una distribución con apuesta plana. Sin En Prison usa el camino precompilado sin asignaciones;
 * con En Prison usa rondas completas con el liquidador. Ejecutable por bloques con [step] (pausa y cancelación).
 */
public class SpinFrequencySimulation(
    public val rules: RouletteRules,
    public val layout: BetLayout,
    seed: Long,
    model: WheelProbabilities? = null,
) {
    private val model: WheelProbabilities = model ?: WheelProbabilities.balanced(rules.wheel)
    private val random = Xoshiro256StarStar(seed)
    private val sampler = PocketSampler(this.model, random)
    private val compiled = if (rules.zeroRule is ZeroRule.EnPrison) null else CompiledLayout(rules, layout)
    private val resolver = SpinResolver(rules)
    private val exact = ExactAnalyzer(rules, this.model).analyze(layout)
    private val counts = LongArray(Pocket.DOUBLE_ZERO_INDEX + 1)
    private var netMicros = 0L
    private var stakedMicros = 0L
    private val stats = RunningStats()
    private val runs = List(3) { RunLengthHistogram() }
    private var runColor = -1
    private var runLength = 0
    public var spins: Long = 0L; private set
    public var rounds: Long = 0L; private set

    init {
        require(!layout.isEmpty) { "La distribución está vacía" }
        require(this.model.wheel == rules.wheel)
    }

    /** Simula al menos [spinCount] tiradas más (con En Prison, completa la última ronda). Devuelve falso si se canceló. */
    public fun step(spinCount: Long, cancelled: () -> Boolean = { false }): Boolean {
        val c = compiled
        val staked = layout.totalStaked.micros
        var done = 0L
        if (c != null) {
            while (done < spinCount) {
                if ((done and 0xFFFF) == 0L && cancelled()) return false
                val p = sampler.nextPocketIndex()
                counts[p]++
                track(p)
                val n = c.netMicros(p)
                netMicros = Math.addExact(netMicros, n)
                stakedMicros = Math.addExact(stakedMicros, staked)
                stats.add(n / 1e6)
                done++
            }
            spins += done
            rounds += done
        } else {
            while (done < spinCount) {
                if ((rounds and 0x3FF) == 0L && cancelled()) return false
                var res = resolver.resolve(layout, sampler.next())
                counts[res.pocket.index]++
                track(res.pocket.index)
                var cash = res.cashFlow.micros
                var prisoners: List<ImprisonedBet> = res.imprisoned
                done++
                while (prisoners.isNotEmpty()) {
                    res = resolver.resolve(BetLayout.EMPTY, sampler.next(), prisoners)
                    counts[res.pocket.index]++
                    track(res.pocket.index)
                    cash += res.cashFlow.micros
                    prisoners = res.imprisoned
                    done++
                }
                netMicros = Math.addExact(netMicros, cash)
                stakedMicros = Math.addExact(stakedMicros, staked)
                stats.add(cash / 1e6)
                rounds++
            }
            spins += done
        }
        return true
    }

    private fun track(pocketIndex: Int) {
        val c = COLOR_INDEX[pocketIndex].toInt()
        if (c == runColor) runLength++ else {
            if (runColor >= 0) runs[runColor].add(runLength)
            runColor = c
            runLength = 1
        }
    }

    public fun report(): FrequencyReport {
        require(rounds > 0)
        // Las casillas con peso 0 en un modelo experimental se excluyen del χ² (no pueden salir).
        val pockets = rules.wheel.pockets.filter { model.weight(it) > 0 }
        val chi = Inference.chiSquareGoodnessOfFit(
            LongArray(pockets.size) { counts[pockets[it].index] },
            DoubleArray(pockets.size) { model.probability(pockets[it]).toDouble() },
        )
        val sigma = exact.standardDeviation
        val se = sigma / sqrt(rounds.toDouble())
        val expected = exact.expectedValue.toDouble()
        return FrequencyReport(
            spins, rounds, counts.copyOf(), chi, stats.mean, se, expected,
            if (se == 0.0) 0.0 else (stats.mean - expected) / se, Money(netMicros), Money(stakedMicros),
            runs.mapIndexed { c, h ->
                // incluye la racha en curso sin alterar el estado
                RunLengthHistogram(h.maxLength).also { copy ->
                    h.counts.forEachIndexed { len, k -> if (k > 0) copy.addMany(len, k, if (len == h.maxLength) h.longest else len) }
                    if (c == runColor && runLength > 0) copy.add(runLength)
                }
            },
        )
    }
}

/** Color por índice de casilla: 0 verde, 1 rojo, 2 negro. */
internal val COLOR_INDEX: ByteArray = ByteArray(Pocket.DOUBLE_ZERO_INDEX + 1) { i ->
    when (Pocket(i).color) { PocketColor.GREEN -> 0; PocketColor.RED -> 1; PocketColor.BLACK -> 2 }
}
