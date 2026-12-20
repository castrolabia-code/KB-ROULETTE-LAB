package com.castrolabs.kbrl.statistics

import kotlin.math.sqrt

/**
 * Estadísticas incrementales (algoritmo de Welford) con mínimo, máximo y combinación de bloques
 * (Chan et al.). Memoria constante: apta para millones de observaciones y procesamiento por bloques.
 */
public class RunningStats {
    public var count: Long = 0L; private set
    public var mean: Double = 0.0; private set
    private var m2: Double = 0.0
    public var min: Double = Double.NaN; private set
    public var max: Double = Double.NaN; private set
    public var sum: Double = 0.0; private set

    public fun add(x: Double) {
        require(!x.isNaN()) { "Observación NaN" }
        count++
        val delta = x - mean
        mean += delta / count
        m2 += delta * (x - mean)
        sum += x
        if (count == 1L) { min = x; max = x } else { if (x < min) min = x; if (x > max) max = x }
    }

    /** Varianza muestral (n − 1). */
    public val sampleVariance: Double get() = if (count < 2) 0.0 else m2 / (count - 1)

    /** Varianza poblacional (n). */
    public val populationVariance: Double get() = if (count < 1) 0.0 else m2 / count

    public val sampleStdDev: Double get() = sqrt(sampleVariance)

    /** Error estándar de la media. */
    public val standardError: Double get() = if (count < 2) Double.NaN else sqrt(sampleVariance / count)

    /** Intervalo de confianza normal para la media. */
    public fun meanConfidenceInterval(confidence: Double = 0.95): Interval {
        val z = SpecialFunctions.normalQuantile(0.5 + confidence / 2)
        val half = z * standardError
        return Interval(mean - half, mean + half, confidence)
    }

    public fun merge(other: RunningStats): RunningStats {
        if (other.count == 0L) return this
        if (count == 0L) {
            count = other.count; mean = other.mean; m2 = other.m2; min = other.min; max = other.max; sum = other.sum
            return this
        }
        val n = count + other.count
        val delta = other.mean - mean
        mean += delta * other.count / n
        m2 += other.m2 + delta * delta * count.toDouble() * other.count / n
        count = n
        sum += other.sum
        if (other.min < min) min = other.min
        if (other.max > max) max = other.max
        return this
    }
}

public data class Interval(val lower: Double, val upper: Double, val confidence: Double) {
    public operator fun contains(x: Double): Boolean = x in lower..upper
    val width: Double get() = upper - lower
}
