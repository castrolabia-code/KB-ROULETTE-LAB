package com.castrolabs.kbrl.math

import java.math.RoundingMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MoneyTest {
    @Test
    fun `decimal sums are exact`() {
        assertEquals(Money.parse("0.3"), Money.parse("0.1") + Money.parse("0.2"))
    }

    @Test
    fun `ten million additions accumulate no rounding error`() {
        var total = Money.ZERO
        val cent = Money.parse("0.01")
        repeat(10_000_000) { total += cent }
        assertEquals(Money.ofUnits(100_000), total)
    }

    @Test
    fun `payout arithmetic is exact for fractional chips`() {
        val stake = Money.parse("0.25")
        assertEquals(Money.parse("9.00"), stake * 36) // pleno: 35:1 + devolución
        assertEquals(Money.parse("0.125"), stake.half()) // La Partage
    }

    @Test
    fun `overflow is detected instead of wrapping`() {
        val big = Money(Long.MAX_VALUE - 1)
        assertFailsWith<ArithmeticException> { big + Money(10) }
        assertFailsWith<ArithmeticException> { big * 2 }
        assertFailsWith<ArithmeticException> { Money.ofUnits(Long.MAX_VALUE / 10) }
    }

    @Test
    fun `no silent rounding`() {
        assertFailsWith<ArithmeticException> { Money.parse("0.0000001") }
        assertFailsWith<ArithmeticException> { Money(3).half() }
    }

    @Test
    fun `explicit rounding to chip step`() {
        val step = Money.parse("0.5")
        assertEquals(Money.parse("1.5"), Money.parse("1.3").roundToStep(step, RoundingMode.CEILING))
        assertEquals(Money.parse("1.0"), Money.parse("1.3").roundToStep(step, RoundingMode.FLOOR))
        assertEquals(Money.parse("1.5"), Money.parse("1.25").roundToStep(step, RoundingMode.HALF_UP))
    }

    @Test
    fun `currency formatting never hides precision`() {
        val uv = CurrencySpec.VIRTUAL_UNITS
        assertEquals("1.234,50 u", uv.format(Money.parse("1234.5")))
        assertEquals("0,005 u", uv.format(Money.parse("0.005")))
        assertEquals("-35,00 u", uv.format(Money.ofUnits(-35)))
        assertEquals("US$ 1,000,000.00", CurrencySpec.USD.format(Money.ofUnits(1_000_000)))
        assertEquals("$ 0,00", CurrencySpec.ARS.format(Money.ZERO))
    }

    @Test
    fun `currency parsing respects separators and decimals`() {
        assertEquals(Money.parse("1234.56"), CurrencySpec.ARS.parse("$ 1.234,56"))
        assertEquals(Money.parse("1234.56"), CurrencySpec.USD.parse("1,234.56"))
        assertFailsWith<ArithmeticException> { CurrencySpec.ARS.parse("1,234") }
        val custom = CurrencySpec("XFI", "fi", 0, chipDenominations = listOf(Money.ofUnits(1), Money.ofUnits(5)))
        assertTrue(custom.accepts(Money.ofUnits(7)))
        assertFalse(custom.accepts(Money.parse("7.5")))
        assertFailsWith<IllegalArgumentException> {
            CurrencySpec("BAD", "b", 0, chipDenominations = listOf(Money.parse("0.5")))
        }
    }
}
