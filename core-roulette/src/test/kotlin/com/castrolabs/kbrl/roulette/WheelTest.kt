package com.castrolabs.kbrl.roulette

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class WheelTest {
    @Test
    fun `physical order is a permutation of the pockets`() {
        for (w in WheelKind.entries) {
            assertEquals(w.size, w.physicalOrder.size)
            assertEquals(w.pockets.toSet(), w.physicalOrder.toSet())
            assertEquals(Pocket.ZERO, w.physicalOrder[0])
        }
        assertEquals(37, WheelKind.SINGLE_ZERO.size)
        assertEquals(38, WheelKind.DOUBLE_ZERO.size)
    }

    @Test
    fun `cylinder order differs from layout order`() {
        assertNotEquals(WheelKind.SINGLE_ZERO.pockets, WheelKind.SINGLE_ZERO.physicalOrder)
        assertEquals(listOf("0", "32", "15", "19", "4"), WheelKind.SINGLE_ZERO.physicalOrder.take(5).map { it.label })
        assertEquals(listOf("0", "28", "9", "26", "30"), WheelKind.DOUBLE_ZERO.physicalOrder.take(5).map { it.label })
    }

    @Test
    fun `colours alternate around both wheels`() {
        for (w in WheelKind.entries) {
            val order = w.physicalOrder
            for (i in order.indices) {
                val a = order[i]
                val b = order[(i + 1) % order.size]
                if (!a.isZero && !b.isZero) assertNotEquals(a.color, b.color, "$w: $a y $b son contiguos y del mismo color")
            }
        }
    }

    @Test
    fun `american wheel places consecutive numbers opposite each other`() {
        val w = WheelKind.DOUBLE_ZERO
        fun opposite(p: Pocket) = w.physicalOrder[(w.wheelPosition(p) + 19) % 38]
        assertEquals(Pocket.DOUBLE_ZERO, opposite(Pocket.ZERO))
        for (n in 1..35 step 2) assertEquals(Pocket.of(n + 1), opposite(Pocket.of(n)))
    }

    @Test
    fun `eighteen red and eighteen black`() {
        for (w in WheelKind.entries) {
            val byColor = w.pockets.groupingBy { it.color }.eachCount()
            assertEquals(18, byColor[PocketColor.RED])
            assertEquals(18, byColor[PocketColor.BLACK])
            assertEquals(w.size - 36, byColor[PocketColor.GREEN])
        }
    }

    @Test
    fun `zero and double zero are distinct`() {
        assertEquals(Pocket.ZERO, Pocket.parseOrNull("0"))
        assertEquals(Pocket.DOUBLE_ZERO, Pocket.parseOrNull("00"))
        assertNotEquals(Pocket.ZERO, Pocket.DOUBLE_ZERO)
        assertNull(Pocket.parseOrNull("000"))
        assertNull(Pocket.parseOrNull("07"))
        assertNull(Pocket.parseOrNull("37"))
        assertEquals(false, WheelKind.SINGLE_ZERO.contains(Pocket.DOUBLE_ZERO))
    }

    @Test
    fun `neighbours and arcs`() {
        val w = WheelKind.SINGLE_ZERO
        assertEquals(listOf("3", "26", "0", "32", "15"), w.neighbours(Pocket.ZERO, 2).map { it.label })
        assertEquals(listOf("35", "3", "26", "0", "32"), w.arc(pk("35"), pk("32")).map { it.label })
    }
}
