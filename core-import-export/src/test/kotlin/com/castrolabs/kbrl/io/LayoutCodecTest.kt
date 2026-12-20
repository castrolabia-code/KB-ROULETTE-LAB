package com.castrolabs.kbrl.io

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.BetType
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.WheelKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LayoutCodecTest {
    private val us = BetCatalog.of(WheelKind.DOUBLE_ZERO)

    @Test
    fun `round trip preserves positions and exact amounts`() {
        val layout = BetLayout.of(
            us.require("TOP_LINE:0-00-1-2-3") to Money.parse("0.25"),
            us.straight(Pocket.DOUBLE_ZERO) to Money.parse("1234.5"),
            us.outside(BetType.RED) to Money.ofUnits(10),
        )
        val text = LayoutCodec.encode(layout)
        assertEquals(layout, LayoutCodec.decode(text, us))
    }

    @Test
    fun `invalid input is rejected`() {
        val eu = BetCatalog.of(WheelKind.SINGLE_ZERO)
        assertFailsWith<IllegalArgumentException> { LayoutCodec.decode("v1;SPLIT:0-00=1", eu) }
        assertFailsWith<IllegalArgumentException> { LayoutCodec.decode("v1;SPLIT:3-4=1", eu) }
        assertFailsWith<IllegalArgumentException> { LayoutCodec.decode("v2;STRAIGHT:1=1", eu) }
        assertFailsWith<IllegalArgumentException> { LayoutCodec.decode("v1;STRAIGHT:1=-1", eu) }
        assertFailsWith<ArithmeticException> { LayoutCodec.decode("v1;STRAIGHT:1=0.0000001", eu) }
    }
}
