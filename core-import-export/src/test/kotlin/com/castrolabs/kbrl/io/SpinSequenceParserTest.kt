package com.castrolabs.kbrl.io

import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.WheelKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpinSequenceParserTest {
    @Test
    fun `parses mixed separators and keeps 0 and 00 distinct`() {
        val r = SpinSequenceParser.parse("# historial\n0 00 36\n1,2;07\t37 x\r\n", WheelKind.DOUBLE_ZERO)
        assertEquals(listOf("0", "00", "36", "1", "2"), r.pockets.map { it.label })
        assertEquals(3, r.issues.size)
        assertEquals(ImportIssue(3, 5, "07", "Cero a la izquierda ambiguo (use '0', '00' o el número sin ceros)"), r.issues[0])
        assertEquals("37", r.issues[1].token)
        assertEquals("x", r.issues[2].token)
    }

    @Test
    fun `double zero is rejected on a single zero wheel`() {
        val r = SpinSequenceParser.parse("0 00 5", WheelKind.SINGLE_ZERO)
        assertEquals(listOf(Pocket.ZERO, Pocket.of(5)), r.pockets)
        assertEquals("00", r.issues.single().token)
    }

    @Test
    fun `export and re-import round trip is lossless`() {
        val seq = listOf(Pocket.DOUBLE_ZERO, Pocket.ZERO, Pocket.of(36), Pocket.of(1))
        val back = SpinSequenceParser.parse(SpinSequenceParser.format(seq), WheelKind.DOUBLE_ZERO)
        assertTrue(back.isClean)
        assertEquals(seq, back.pockets)
    }
}
