package com.castrolabs.kbrl.roulette

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GeometryTest {
    private val eu = BetCatalog.of(WheelKind.SINGLE_ZERO)
    private val us = BetCatalog.of(WheelKind.DOUBLE_ZERO)

    @Test
    fun `catalog sizes per bet type`() {
        fun count(c: BetCatalog, t: BetType) = c.ofType(t).size
        assertEquals(37, count(eu, BetType.STRAIGHT)); assertEquals(38, count(us, BetType.STRAIGHT))
        assertEquals(60, count(eu, BetType.SPLIT)); assertEquals(62, count(us, BetType.SPLIT))
        assertEquals(12, count(eu, BetType.STREET)); assertEquals(12, count(us, BetType.STREET))
        assertEquals(2, count(eu, BetType.TRIO)); assertEquals(3, count(us, BetType.TRIO))
        assertEquals(22, count(eu, BetType.CORNER)); assertEquals(22, count(us, BetType.CORNER))
        assertEquals(1, count(eu, BetType.FIRST_FOUR)); assertEquals(0, count(us, BetType.FIRST_FOUR))
        assertEquals(0, count(eu, BetType.TOP_LINE)); assertEquals(1, count(us, BetType.TOP_LINE))
        assertEquals(11, count(eu, BetType.SIX_LINE)); assertEquals(11, count(us, BetType.SIX_LINE))
        assertEquals(157, eu.spots.size)
        assertEquals(161, us.spots.size)
    }

    @Test
    fun `chip anchors are unique so no two bets share a position`() {
        for (c in listOf(eu, us)) assertEquals(c.spots.size, c.spots.map { it.anchor }.toSet().size)
    }

    @Test
    fun `inside bets cover rectangles of adjacent layout cells with the chip on the right spot`() {
        for (c in listOf(eu, us)) for (spot in c.spots) {
            if (spot.type.isOutside || spot.pockets.any { it.isZero }) continue
            val cols = spot.pockets.map { (it.index - 1) / 3 }
            val rows = spot.pockets.map { (it.index - 1) % 3 }
            val w = cols.max() - cols.min() + 1
            val h = rows.max() - rows.min() + 1
            assertEquals(spot.pockets.size, w * h, "${spot.id} no es un rectángulo")
            val expectedShape = when (spot.type) {
                BetType.STRAIGHT -> setOf(1 to 1)
                BetType.SPLIT -> setOf(1 to 2, 2 to 1)
                BetType.STREET -> setOf(1 to 3)
                BetType.CORNER -> setOf(2 to 2)
                BetType.SIX_LINE -> setOf(2 to 3)
                else -> error("Tipo inesperado ${spot.type}")
            }
            assertTrue((w to h) in expectedShape, "${spot.id}: forma $w×$h")
            // La ficha va en el centro del rectángulo; calles y seisenas, en el borde exterior (y = 0).
            val cx = (cols.min() + cols.max() + 1) / 2.0
            val cy = if (h == 3) 0.0 else (rows.min() + rows.max() + 1) / 2.0
            assertEquals(LayoutPoint(cx, cy), spot.anchor, spot.id)
        }
    }

    @Test
    fun `zero bets sit on or left of the zero line`() {
        for (c in listOf(eu, us)) for (spot in c.spots) {
            if (spot.pockets.any { it.isZero }) assertTrue(spot.anchor.x <= 0.0, spot.id)
        }
    }

    @Test
    fun `illegal positions are rejected`() {
        assertNull(eu.find(BetType.SPLIT, 3, 4)) // 3 y 4 no son contiguos en el paño
        assertNull(eu.find(BetType.SPLIT, 1, 5))
        assertNull(eu.find(BetType.CORNER, 3, 4, 6, 7))
        assertNull(eu.find(BetType.STREET, 2, 3, 4))
        assertNotNull(eu.find(BetType.SPLIT, 2, 3))
        assertNotNull(eu.find(BetType.CORNER, 2, 3, 5, 6))
        assertNull(eu.byId("SPLIT:0-00"))
        assertNotNull(us.byId("SPLIT:0-00"))
        val layout = BetLayout.of(us.require("SPLIT:0-00") to u(1))
        assertTrue(layout.validate(RouletteRules.EUROPEAN).isNotEmpty())
        assertTrue(layout.validate(RouletteRules.AMERICAN).isEmpty())
    }

    @Test
    fun `outside bets cover the regulation sets`() {
        assertEquals((1..12).map(Pocket::of).toSet(), eu.dozen(1).pockets)
        assertEquals((1..34 step 3).map(Pocket::of).toSet(), eu.column(1).pockets)
        assertEquals((3..36 step 3).map(Pocket::of).toSet(), eu.column(3).pockets)
        assertTrue(eu.outside(BetType.RED).pockets.all { it.color == PocketColor.RED })
        assertTrue(eu.outside(BetType.BLACK).pockets.all { it.color == PocketColor.BLACK })
        assertEquals((19..36).map(Pocket::of).toSet(), eu.outside(BetType.HIGH).pockets)
    }
}
