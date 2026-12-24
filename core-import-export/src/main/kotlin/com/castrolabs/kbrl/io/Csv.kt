package com.castrolabs.kbrl.io

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * CSV compatible con Excel en configuración española (D-059): UTF-8 con BOM, separador «;», coma decimal y
 * fin de línea CRLF. Los textos se entrecomillan cuando hace falta y los que empiezan por = + - @ se protegen
 * con un apóstrofo para que una hoja de cálculo no los ejecute como fórmulas.
 */
public class CsvWriter(private val out: Appendable, writeBom: Boolean = true) {
    init { if (writeBom) out.append('\uFEFF') }

    private var first = true
    public var rows: Long = 0L; private set

    public fun text(v: String?): CsvWriter = cell(v?.let(::quoteText) ?: "")
    public fun int(v: Long?): CsvWriter = cell(v?.toString() ?: "")
    public fun dec(v: Double?, decimals: Int = 6): CsvWriter =
        cell(if (v == null || !v.isFinite()) "" else BigDecimal(v).setScale(decimals, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString().replace('.', ','))
    public fun dec(v: BigDecimal?): CsvWriter = cell(v?.stripTrailingZeros()?.toPlainString()?.replace('.', ',') ?: "")

    public fun row(vararg texts: String?): CsvWriter { texts.forEach { text(it) }; return end() }

    public fun end(): CsvWriter { out.append("\r\n"); first = true; rows++; return this }

    private fun cell(raw: String): CsvWriter {
        if (!first) out.append(SEP)
        out.append(raw)
        first = false
        return this
    }

    public companion object {
        public const val SEP: Char = ';'

        internal fun quoteText(v: String): String {
            val safe = if (v.isNotEmpty() && v[0] in "=+-@\t\r") "'$v" else v
            return if (safe.any { it == SEP || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
        }

        /** Lee una línea CSV con comillas (para la importación). */
        public fun split(line: String, sep: Char): List<String> {
            val out = ArrayList<String>()
            val b = StringBuilder()
            var i = 0
            var quoted = false
            while (i < line.length) {
                val c = line[i]
                when {
                    quoted && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> { b.append('"'); i++ }
                    c == '"' -> quoted = !quoted
                    c == sep && !quoted -> { out += b.toString(); b.clear() }
                    else -> b.append(c)
                }
                i++
            }
            out += b.toString()
            return out
        }
    }
}
