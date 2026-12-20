package com.castrolabs.kbrl.math

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RationalTest {
    @Test
    fun `normalization and arithmetic`() {
        assertEquals(Rational.of(1, 2), Rational.of(18, 36))
        assertEquals(Rational.of(-1, 37), Rational.of(1, -37))
        assertEquals(Rational.of(-1, 74), Rational.of(18, 37) - Rational.of(18, 37) - Rational.of(1, 74))
        assertEquals(Rational.ONE, Rational.of(18, 37) + Rational.of(19, 37))
        assertEquals(Rational.of(1, 1369), Rational.of(1, 37) * Rational.of(1, 37))
        assertEquals(Rational.parse("-1/74"), Rational.of(-1, 74))
        assertEquals(Rational.parse("0.25"), Rational.of(1, 4))
        assertTrue(Rational.of(-1, 37) < Rational.of(-1, 74))
        assertFailsWith<ArithmeticException> { Rational.ONE / Rational.ZERO }
    }

    @Test
    fun `exact linear solver`() {
        // x + y = 3, x − y = 1  ⇒  x = 2, y = 1
        val a = listOf(listOf(Rational.ONE, Rational.ONE), listOf(Rational.ONE, -Rational.ONE))
        val b = listOf(listOf(Rational.of(3)), listOf(Rational.ONE))
        val x = ExactLinearSolver.solve(a, b)
        assertEquals(Rational.of(2), x[0][0])
        assertEquals(Rational.ONE, x[1][0])
        assertFailsWith<ArithmeticException> {
            ExactLinearSolver.solve(listOf(listOf(Rational.ONE, Rational.ONE), listOf(Rational.ONE, Rational.ONE)), b)
        }
    }
}
