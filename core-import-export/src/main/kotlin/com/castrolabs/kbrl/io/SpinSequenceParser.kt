package com.castrolabs.kbrl.io

import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.WheelKind

public data class ImportIssue(val line: Int, val column: Int, val token: String, val message: String)

public data class SpinImport(val pockets: List<Pocket>, val issues: List<ImportIssue>) {
    val isClean: Boolean get() = issues.isEmpty()
}

/**
 * Importación de secuencias de números en texto (TXT o CSV de una columna/fila).
 * Separadores: espacios, comas, punto y coma, tabuladores y saltos de línea. Las líneas que
 * empiezan con '#' son comentarios.
 *
 * Política estricta (decisión D-012): solo se aceptan "0", "00" y "1".."36" sin ceros a la izquierda,
 * para que "0" y "00" nunca se confundan. Los tokens inválidos no se descartan en silencio: quedan
 * registrados en [SpinImport.issues] con línea y columna.
 */
public object SpinSequenceParser {
    private val SEPARATORS = charArrayOf(' ', ',', ';', '\t')

    public fun parse(text: String, wheel: WheelKind): SpinImport {
        val pockets = ArrayList<Pocket>()
        val issues = ArrayList<ImportIssue>()
        text.lineSequence().forEachIndexed { li, rawLine ->
            val line = rawLine.trimEnd('\r')
            if (line.trimStart().startsWith("#")) return@forEachIndexed
            var col = 0
            while (col < line.length) {
                if (line[col] in SEPARATORS) { col++; continue }
                val start = col
                while (col < line.length && line[col] !in SEPARATORS) col++
                val token = line.substring(start, col)
                val pocket = Pocket.parseOrNull(token)
                when {
                    pocket == null -> issues += ImportIssue(li + 1, start + 1, token, invalidReason(token))
                    !wheel.contains(pocket) -> issues += ImportIssue(li + 1, start + 1, token, "00 no existe en un cilindro de un cero")
                    else -> pockets += pocket
                }
            }
        }
        return SpinImport(pockets, issues)
    }

    internal fun invalidReason(token: String): String = when {
        token.length > 1 && token.startsWith("0") && token.all { it.isDigit() } && token != "00" ->
            "Cero a la izquierda ambiguo (use '0', '00' o el número sin ceros)"
        token.all { it.isDigit() } -> "Número fuera de rango 0-36"
        else -> "Valor no numérico"
    }

    /** Exporta una secuencia en formato de una casilla por línea (preserva 0 y 00). */
    public fun format(pockets: List<Pocket>): String = pockets.joinToString("\n") { it.label }
}
