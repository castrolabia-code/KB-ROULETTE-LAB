package com.castrolabs.kbrl.statistics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/** Funciones especiales en doble precisión (Lanczos g = 7, n = 9; gamma incompleta regularizada). */
public object SpecialFunctions {
    private val LANCZOS = doubleArrayOf(
        0.99999999999980993, 676.5203681218851, -1259.1392167224028, 771.32342877765313,
        -176.61502916214059, 12.507343278686905, -0.13857109526572012, 9.9843695780195716e-6,
        1.5056327351493116e-7,
    )
    private const val EPS = 1e-16
    private const val MAX_ITER = 10_000

    public fun lnGamma(x: Double): Double {
        require(x > 0) { "lnGamma requiere x > 0" }
        if (x < 0.5) return ln(PI / abs(sin(PI * x))) - lnGamma(1 - x)
        val z = x - 1
        var a = LANCZOS[0]
        val t = z + 7.5
        for (i in 1 until 9) a += LANCZOS[i] / (z + i)
        return 0.5 * ln(2 * PI) + (z + 0.5) * ln(t) - t + ln(a)
    }

    /** P(a, x): gamma incompleta inferior regularizada. */
    public fun regularizedGammaP(a: Double, x: Double): Double {
        require(a > 0 && x >= 0)
        if (x == 0.0) return 0.0
        return if (x < a + 1) series(a, x) else 1.0 - continuedFraction(a, x)
    }

    /** Q(a, x) = 1 − P(a, x), calculada sin cancelación para colas pequeñas. */
    public fun regularizedGammaQ(a: Double, x: Double): Double {
        require(a > 0 && x >= 0)
        if (x == 0.0) return 1.0
        return if (x < a + 1) 1.0 - series(a, x) else continuedFraction(a, x)
    }

    private fun series(a: Double, x: Double): Double {
        var ap = a
        var sum = 1.0 / a
        var del = sum
        repeat(MAX_ITER) {
            ap += 1
            del *= x / ap
            sum += del
            if (abs(del) < abs(sum) * EPS) return sum * exp(-x + a * ln(x) - lnGamma(a))
        }
        throw ArithmeticException("La serie de gamma incompleta no convergió")
    }

    private fun continuedFraction(a: Double, x: Double): Double {
        val tiny = 1e-300
        var b = x + 1 - a
        var c = 1 / tiny
        var d = 1 / b
        var h = d
        for (i in 1..MAX_ITER) {
            val an = -i * (i - a)
            b += 2
            d = an * d + b
            if (abs(d) < tiny) d = tiny
            c = b + an / c
            if (abs(c) < tiny) c = tiny
            d = 1 / d
            val del = d * c
            h *= del
            if (abs(del - 1) < EPS) return exp(-x + a * ln(x) - lnGamma(a)) * h
        }
        throw ArithmeticException("La fracción continua de gamma incompleta no convergió")
    }

    /** Función de distribución normal estándar Φ(x). */
    public fun normalCdf(x: Double): Double {
        val q = 0.5 * regularizedGammaQ(0.5, x * x / 2)
        return if (x >= 0) 1 - q else q
    }

    /** Cuantil normal estándar Φ⁻¹(p) por bisección (determinista, precisión ~1e-14). */
    public fun normalQuantile(p: Double): Double {
        require(p > 0 && p < 1) { "p debe estar en (0, 1)" }
        var lo = -40.0
        var hi = 40.0
        repeat(200) {
            val mid = (lo + hi) / 2
            if (normalCdf(mid) < p) lo = mid else hi = mid
        }
        return (lo + hi) / 2
    }

    /** P(X ≥ x) para X ~ χ²(df). */
    public fun chiSquareSurvival(x: Double, df: Int): Double {
        require(df > 0)
        if (x <= 0) return 1.0
        return regularizedGammaQ(df / 2.0, x / 2)
    }

    internal fun sqrtSafe(v: Double): Double = if (v <= 0) 0.0 else sqrt(v)
}
