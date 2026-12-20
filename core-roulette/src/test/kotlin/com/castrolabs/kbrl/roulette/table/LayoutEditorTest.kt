package com.castrolabs.kbrl.roulette.table

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetType
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.WheelKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LayoutEditorTest {
    private val eu = BetCatalog.of(WheelKind.SINGLE_ZERO)
    private val us = BetCatalog.of(WheelKind.DOUBLE_ZERO)
    private fun u(n: Long) = Money.ofUnits(n)
    private val s17 = eu.straight(Pocket.of(17))
    private val red = eu.outside(BetType.RED)

    @Test
    fun `place, change amount, undo and redo`() {
        var e = LayoutEditor().place(s17, u(1)).place(s17, u(5)).place(red, u(10))
        assertEquals(u(6), e.layout.amountOn(s17))
        e = e.setAmount(s17, u(2))
        assertEquals(u(2), e.layout.amountOn(s17))
        assertEquals(2, e.layout.bets.size)
        e = e.undo()
        assertEquals(u(6), e.layout.amountOn(s17))
        assertTrue(e.canRedo)
        e = e.redo()
        assertEquals(u(2), e.layout.amountOn(s17))
        e = e.undo().place(red, u(1)) // una acción nueva borra el rehacer
        assertFalse(e.canRedo)
    }

    @Test
    fun `clear, repeat and duplicate`() {
        var e = LayoutEditor().place(s17, u(1)).place(red, u(3))
        val before = e.layout
        e = e.clear()
        assertTrue(e.layout.isEmpty && e.canRepeat)
        e = e.repeat()
        assertEquals(before, e.layout)
        e = e.duplicate()
        assertEquals(u(8), e.layout.totalStaked)
        assertEquals(u(4), e.undo().layout.totalStaked)
    }

    @Test
    fun `no-op operations do not pollute history and history is bounded`() {
        val e = LayoutEditor().remove(s17).clear()
        assertFalse(e.canUndo)
        var big = LayoutEditor()
        repeat(LayoutEditor.MAX_HISTORY + 50) { big = big.place(s17, u(1)) }
        var undos = 0
        while (big.canUndo) { big = big.undo(); undos++ }
        assertEquals(LayoutEditor.MAX_HISTORY, undos)
    }

    @Test
    fun `migrating between wheels keeps common positions and reports the rest`() {
        val e = LayoutEditor().place(us.require("SPLIT:0-00"), u(1)).place(us.straight(Pocket.of(5)), u(2))
        val (m, dropped) = e.migrate(eu)
        assertEquals(listOf("SPLIT:0-00"), dropped.map { it.id })
        assertEquals(u(2), m.layout.totalStaked)
        assertTrue(m.layout.validate(com.castrolabs.kbrl.roulette.RouletteRules.EUROPEAN).isEmpty())
    }
}
