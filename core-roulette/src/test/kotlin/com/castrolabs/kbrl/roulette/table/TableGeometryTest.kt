package com.castrolabs.kbrl.roulette.table

import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetType
import com.castrolabs.kbrl.roulette.LayoutPoint
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.WheelKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TableGeometryTest {
    private val eu = TableGeometry.of(BetCatalog.of(WheelKind.SINGLE_ZERO))
    private val us = TableGeometry.of(BetCatalog.of(WheelKind.DOUBLE_ZERO))

    @Test
    fun `every regulation bet is reachable by tapping its own chip point`() {
        for (g in listOf(eu, us)) for (spot in g.catalog.spots) {
            assertEquals(spot, g.spotAt(g.chipPoint(spot)), "Tocar la ficha de ${spot.id}")
        }
    }

    @Test
    fun `chip points lie on the table and inside or on the edge of covered cells`() {
        for (g in listOf(eu, us)) for (spot in g.catalog.spots) {
            val p = g.chipPoint(spot)
            assertTrue(p in g.bounds, spot.id)
            if (!spot.type.isOutside) {
                val touching = g.numberCells.filter { p in it.rect }.map { it.pocket }.toSet()
                assertTrue(touching.isNotEmpty() && touching.all { it in spot.pockets }, "${spot.id} toca $touching")
            }
        }
    }

    @Test
    fun `taps resolve to the expected bets`() {
        assertEquals("STRAIGHT:17", eu.spotAt(LayoutPoint(5.5, 1.5))!!.id)
        assertEquals("STRAIGHT:17", eu.spotAt(LayoutPoint(5.7, 1.35))!!.id) // dentro de la casilla, lejos de bordes
        assertEquals("SPLIT:17-20", eu.spotAt(LayoutPoint(5.95, 1.5))!!.id)
        assertEquals("SPLIT:17-18", eu.spotAt(LayoutPoint(5.5, 1.9))!!.id)
        assertEquals("CORNER:17-18-20-21", eu.spotAt(LayoutPoint(6.05, 2.05))!!.id)
        assertEquals("STREET:16-17-18", eu.spotAt(LayoutPoint(5.5, 0.05))!!.id)
        assertEquals("SIX_LINE:16-17-18-19-20-21", eu.spotAt(LayoutPoint(6.0, -0.05))!!.id)
        assertEquals("DOZEN:2", eu.spotAt(LayoutPoint(6.0, -0.6))!!.id)
        assertEquals("RED:RED", eu.spotAt(LayoutPoint(5.0, -1.5))!!.id)
        assertEquals("COLUMN:3", eu.spotAt(LayoutPoint(12.5, 2.5))!!.id)
        assertEquals("STRAIGHT:0", eu.spotAt(LayoutPoint(-0.5, 2.9))!!.id)
        assertEquals("STRAIGHT:00", us.spotAt(LayoutPoint(-0.5, 2.6))!!.id)
        assertEquals("TOP_LINE:0-00-1-2-3", us.spotAt(LayoutPoint(0.02, 0.02))!!.id)
        assertNull(eu.spotAt(LayoutPoint(12.5, -1.5))) // fuera de cualquier zona
        assertNull(eu.spotAt(LayoutPoint(50.0, 50.0)))
    }

    @Test
    fun `screen transforms are exact inverses in both orientations`() {
        for (o in TableOrientation.entries) for (spot in eu.catalog.spots) {
            val p = eu.chipPoint(spot)
            val back = eu.fromScreen(eu.toScreen(p, o), o)
            assertEquals(p.x, back.x, 1e-12)
            assertEquals(p.y, back.y, 1e-12)
        }
        assertEquals(14.0 to 5.0, eu.screenSize(TableOrientation.HORIZONTAL))
        assertEquals(5.0 to 14.0, eu.screenSize(TableOrientation.VERTICAL))
    }

    @Test
    fun `vertical layout reads like a real table - zero on top, 1 2 3 left to right`() {
        val o = TableOrientation.VERTICAL
        fun center(n: Int) = eu.toScreen(eu.chipPoint(eu.catalog.straight(Pocket.of(n))), o)
        assertTrue(center(1).x < center(2).x && center(2).x < center(3).x)
        assertTrue(center(1).y < center(4).y && center(4).y < center(34).y)
        assertTrue(eu.toScreen(eu.chipPoint(eu.catalog.straight(Pocket.ZERO)), o).y < center(1).y)
        // Horizontal: 3, 6, 9… arriba; 1, 4, 7… abajo.
        val h = TableOrientation.HORIZONTAL
        assertTrue(eu.toScreen(eu.chipPoint(eu.catalog.straight(Pocket.of(3))), h).y < eu.toScreen(eu.chipPoint(eu.catalog.straight(Pocket.of(1))), h).y)
    }

    @Test
    fun `regions cover every pocket once and all outside bets`() {
        for (g in listOf(eu, us)) {
            assertEquals(g.wheel.pockets.toSet(), g.numberCells.map { it.pocket }.toSet())
            assertEquals(g.wheel.size, g.numberCells.size)
            assertEquals(g.catalog.spots.filter { it.type.isOutside }.toSet(), g.outsideBoxes.map { it.spot }.toSet())
            for (cell in g.numberCells) assertEquals(cell.pocket, g.pocketAt(cell.rect.center))
        }
        assertEquals(BetType.RED, eu.outsideBoxes.first { LayoutPoint(5.0, -1.5) in it.rect }.spot.type)
    }
}
