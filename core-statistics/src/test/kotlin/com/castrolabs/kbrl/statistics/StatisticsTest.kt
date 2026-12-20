package com.castrolabs.kbrl.statistics

import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StatisticsTest {
    @Test
    fun `special functions against known values`() {
        assertEquals(ln(sqrt(PI)), SpecialFunctions.lnGamma(0.5), 1e-13)
        assertEquals(ln(120.0), SpecialFunctions.lnGamma(6.0), 1e-12)
        assertEquals(0.975, SpecialFunctions.normalCdf(1.959963984540054), 1e-12)
        assertEquals(0.5, SpecialFunctions.normalCdf(0.0), 1e-15)
        assertEquals(1.959963984540054, SpecialFunctions.normalQuantile(0.975), 1e-9)
        assertEquals(-2.5758293035489, SpecialFunctions.normalQuantile(0.005), 1e-9)
        assertEquals(0.05, SpecialFunctions.chiSquareSurvival(3.841458820694124, 1), 1e-10)
        assertEquals(0.05, SpecialFunctions.chiSquareSurvival(18.307038053275146, 10), 1e-10)
        assertEquals(0.05, SpecialFunctions.chiSquareSurvival(50.99846016571065, 36), 1e-9)
    }

    @Test
    fun `wilson interval`() {
        val i = Inference.wilson(0, 10)
        assertEquals(0.0, i.lower, 1e-12)
        assertEquals(0.27753, i.upper, 1e-5)
        val j = Inference.wilson(50, 100)
        assertEquals(0.40383, j.lower, 1e-5)
        assertEquals(0.59617, j.upper, 1e-5)
    }

    @Test
    fun `chi square goodness of fit`() {
        val r = Inference.chiSquareGoodnessOfFit(longArrayOf(10, 10, 10, 10), DoubleArray(4) { 0.25 })
        assertEquals(0.0, r.statistic, 1e-12)
        assertEquals(1.0, r.pValue, 1e-12)
        val biased = Inference.chiSquareGoodnessOfFit(longArrayOf(1000, 0, 0, 0), DoubleArray(4) { 0.25 })
        assertTrue(biased.pValue < 1e-100)
    }

    @Test
    fun `running stats match two-pass computation and merge correctly`() {
        val data = DoubleArray(10_001) { ((it * 7919L) % 1009).toDouble() - 500.0 }
        val mean = data.average()
        val variance = data.sumOf { (it - mean) * (it - mean) } / (data.size - 1)
        val all = RunningStats().apply { data.forEach(::add) }
        assertEquals(mean, all.mean, 1e-9)
        assertEquals(variance, all.sampleVariance, 1e-6)
        val a = RunningStats().apply { data.take(3333).forEach(::add) }
        val b = RunningStats().apply { data.drop(3333).forEach(::add) }
        a.merge(b)
        assertEquals(all.count, a.count)
        assertEquals(all.mean, a.mean, 1e-9)
        assertEquals(all.sampleVariance, a.sampleVariance, 1e-6)
        assertEquals(all.min, a.min)
        assertEquals(all.max, a.max)
    }

    @Test
    fun `percentiles type 7`() {
        val s = doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.0)
        assertEquals(3.0, Inference.percentileSorted(s, 0.5))
        assertEquals(2.0, Inference.percentileSorted(s, 0.25))
        assertEquals(4.8, Inference.percentileSorted(s, 0.95), 1e-12)
    }
}
