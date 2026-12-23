package com.castrolabs.kbrl.statistics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DecimatedSeriesTest {
    @Test
    fun keepsEnvelopeAndBoundsMemory() {
        val s = DecimatedSeries(64)
        val n = 1_000_003L
        var min = Double.MAX_VALUE; var max = -Double.MAX_VALUE
        for (i in 0 until n) {
            val x = kotlin.math.sin(i / 1000.0) * 100 + if (i == 777_777L) 1e6 else 0.0
            s.add(x); if (x < min) min = x; if (x > max) max = x
        }
        val b = s.buckets()
        assertTrue(b.size <= 64)
        assertEquals(n, s.count)
        assertEquals(n, b.last().until)
        assertEquals(min, b.minOf { it.min })
        assertEquals(max, b.maxOf { it.max }) // el pico aislado no se pierde
        for (k in 1 until b.size) assertEquals(b[k - 1].until, b[k].from)
    }

    @Test
    fun smallSeriesIsExact() {
        val s = DecimatedSeries(16)
        (1..10).forEach { s.add(it.toDouble()) }
        assertEquals((1..10).map { it.toDouble() }, s.buckets().map { it.last })
    }

    @Test
    fun runLengths() {
        val h = RunLengthHistogram(4)
        listOf(1, 2, 2, 7, 0).forEach(h::add)
        assertEquals(listOf(0L, 1, 2, 0, 1), h.counts.toList())
        assertEquals(7, h.longest)
    }
}
