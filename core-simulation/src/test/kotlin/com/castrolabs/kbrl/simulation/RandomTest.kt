package com.castrolabs.kbrl.simulation

import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.WheelKind
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.statistics.Inference
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RandomTest {
    /** Vectores obtenidos de las implementaciones de referencia en C de Vigna (splitmix64.c, xoshiro256starstar.c). */
    @Test
    fun `splitmix64 matches the reference implementation`() {
        val a = SplitMix64(0)
        assertContentEquals(longArrayOf(-2152535657050944081, 7960286522194355700, 487617019471545679), LongArray(3) { a.nextLong() })
        val b = SplitMix64(42)
        assertContentEquals(longArrayOf(-4767286540954276203, 2949826092126892291, 5139283748462763858), LongArray(3) { b.nextLong() })
    }

    @Test
    fun `xoshiro256 starstar matches the reference implementation`() {
        val a = Xoshiro256StarStar(0)
        assertContentEquals(
            longArrayOf(-7355399402456485196, -4652746763540216534, 1900383378846508768, 7684712102626143532, -4925340083591827879),
            LongArray(5) { a.nextLong() },
        )
        val b = Xoshiro256StarStar(0xDEADBEEFL)
        assertContentEquals(
            longArrayOf(-4227380021375959421, 7332719151195188792, 6122488799882574371, 4799409443904522999, -356314512935789778),
            LongArray(5) { b.nextLong() },
        )
    }

    @Test
    fun `15 - same seed reproduces the same sequence and snapshots resume exactly`() {
        val s1 = PocketSampler(WheelProbabilities.balanced(WheelKind.DOUBLE_ZERO), Xoshiro256StarStar(123456789))
        val s2 = PocketSampler(WheelProbabilities.balanced(WheelKind.DOUBLE_ZERO), Xoshiro256StarStar(123456789))
        assertContentEquals(IntArray(10_000) { s1.nextPocketIndex() }, IntArray(10_000) { s2.nextPocketIndex() })

        val rng = Xoshiro256StarStar(99)
        repeat(1000) { rng.nextLong() }
        val resumed = Xoshiro256StarStar.restore(rng.snapshot())
        assertContentEquals(LongArray(100) { rng.nextLong() }, LongArray(100) { resumed.nextLong() })

        val other = Xoshiro256StarStar(124)
        assertTrue(LongArray(10) { Xoshiro256StarStar(123).nextLong() }.first() != other.nextLong())
    }

    @Test
    fun `balanced wheel is uniform - chi square with fixed seed`() {
        for (wheel in WheelKind.entries) {
            val sampler = PocketSampler(WheelProbabilities.balanced(wheel), Xoshiro256StarStar(2026))
            val counts = LongArray(Pocket.DOUBLE_ZERO_INDEX + 1)
            repeat(1_900_000) { counts[sampler.nextPocketIndex()]++ }
            val observed = wheel.pockets.map { counts[it.index] }.toLongArray()
            if (wheel == WheelKind.SINGLE_ZERO) assertEquals(0L, counts[Pocket.DOUBLE_ZERO_INDEX])
            val r = Inference.chiSquareGoodnessOfFit(observed, DoubleArray(wheel.size) { 1.0 / wheel.size })
            // Umbral conservador: con semilla fija la prueba es determinista; p < 1e-4 indicaría un defecto real.
            assertTrue(r.pValue > 1e-4, "$wheel: χ²=${r.statistic}, p=${r.pValue}")
        }
    }

    @Test
    fun `experimental wheel follows its integer weights`() {
        val model = WheelProbabilities.experimental(WheelKind.SINGLE_ZERO, "test") { if (it.index == 0) 0 else if (it.index <= 18) 1 else 3 }
        val sampler = PocketSampler(model, Xoshiro256StarStar(7))
        val counts = LongArray(38)
        repeat(1_000_000) { counts[sampler.nextPocketIndex()]++ }
        assertEquals(0L, counts[0])
        val nonZero = (1..36).map { counts[it] }.toLongArray()
        val expected = DoubleArray(36) { if (it < 18) 1.0 / 72 else 3.0 / 72 }
        assertTrue(Inference.chiSquareGoodnessOfFit(nonZero, expected).pValue > 1e-4)
    }

    @Test
    fun `bounded generation has no modulo bias and respects bounds`() {
        val rng = Xoshiro256StarStar(1)
        repeat(10_000) { assertEquals(0, rng.nextInt(1)) }
        repeat(100_000) { assertTrue(rng.nextInt(37) in 0 until 37) }
        repeat(100_000) { assertTrue(rng.nextLong(5_000_000_000L) in 0 until 5_000_000_000L) }
        repeat(100_000) { val d = rng.nextDouble(); assertTrue(d >= 0.0 && d < 1.0) }
        // Cota grande (cerca de 2^31): el método ingenuo con módulo sesgaría la mitad inferior ~33 %.
        val bound = (1 shl 30) + (1 shl 29) // 1,5·2^30
        var low = 0
        val n = 300_000
        repeat(n) { if (rng.nextInt(bound) < bound / 2) low++ }
        assertEquals(0.5, low.toDouble() / n, 0.005)
    }
}
