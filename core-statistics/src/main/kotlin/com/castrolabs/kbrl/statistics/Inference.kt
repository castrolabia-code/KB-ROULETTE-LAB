package com.castrolabs.kbrl.statistics

import kotlin.math.sqrt

/** Métodos inferenciales básicos. */
public object Inference {

    /**
     * Intervalo de Wilson para una proporción (p. ej. porcentaje de sesiones ganadoras).
     * Se comporta bien con proporciones cercanas a 0 o 1 y muestras pequeñas.
     */
    public fun wilson(successes: Long, trials: Long, confidence: Double = 0.95): Interval {
        require(trials > 0 && successes in 0..trials)
        val z = SpecialFunctions.normalQuantile(0.5 + confidence / 2)
        val n = trials.toDouble()
        val p = successes / n
        val z2 = z * z
        val denom = 1 + z2 / n
        val center = (p + z2 / (2 * n)) / denom
        val half = z / denom * sqrt(p * (1 - p) / n + z2 / (4 * n * n))
        return Interval((center - half).coerceAtLeast(0.0), (center + half).coerceAtMost(1.0), confidence)
    }

    public data class ChiSquareResult(val statistic: Double, val degreesOfFreedom: Int, val pValue: Double)

    /**
     * Prueba χ² de bondad de ajuste. [expectedProbabilities] debe sumar 1.
     * Las categorías con probabilidad esperada 0 deben excluirse antes de llamar.
     */
    public fun chiSquareGoodnessOfFit(observed: LongArray, expectedProbabilities: DoubleArray): ChiSquareResult {
        require(observed.size == expectedProbabilities.size && observed.size >= 2)
        require(expectedProbabilities.all { it > 0 }) { "Probabilidades esperadas deben ser positivas" }
        require(kotlin.math.abs(expectedProbabilities.sum() - 1.0) < 1e-9) { "Las probabilidades no suman 1" }
        val n = observed.sum().toDouble()
        require(n > 0)
        var stat = 0.0
        for (i in observed.indices) {
            val e = n * expectedProbabilities[i]
            val d = observed[i] - e
            stat += d * d / e
        }
        val df = observed.size - 1
        return ChiSquareResult(stat, df, SpecialFunctions.chiSquareSurvival(stat, df))
    }

    /** Percentil por interpolación lineal (tipo 7 de Hyndman-Fan) sobre datos ya ordenados. */
    public fun percentileSorted(sorted: DoubleArray, p: Double): Double {
        require(sorted.isNotEmpty() && p in 0.0..1.0)
        val h = (sorted.size - 1) * p
        val lo = kotlin.math.floor(h).toInt()
        val hi = kotlin.math.ceil(h).toInt()
        return sorted[lo] + (h - lo) * (sorted[hi] - sorted[lo])
    }
}
