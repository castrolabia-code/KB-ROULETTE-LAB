package com.castrolabs.kbrl.io

import com.castrolabs.kbrl.io.J.arr
import com.castrolabs.kbrl.io.J.opt
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.WheelKind
import com.castrolabs.kbrl.simulation.research.DataOrigin
import com.castrolabs.kbrl.simulation.research.SpinDataset
import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

public enum class SpinFileFormat(public val displayName: String) { TXT("TXT"), CSV("CSV"), JSON("JSON") }

/** Una tirada importada: casilla, fecha opcional (segundos desde 1970 en hora local sin zona) y rueda opcional. */
public data class SpinRecord(val pocket: Pocket, val epochSecond: Long? = null, val wheelId: String? = null)

public data class SpinFileImport(
    val format: SpinFileFormat,
    val records: List<SpinRecord>,
    /** Primeros [SpinFileImporter.MAX_ISSUES] errores, con línea y columna (o elemento en JSON). */
    val issues: List<ImportIssue>,
    /** Total de valores rechazados (puede superar el tamaño de [issues]). */
    val rejected: Long,
    /** Avisos que no rechazan valores (reordenación por fecha, fechas incompletas…). */
    val notes: List<String>,
    /** Nombre, cilindro y procedencia declarados en un archivo kbrl-spins. */
    val declaredName: String? = null,
    val declaredWheel: WheelKind? = null,
    val declaredOrigin: DataOrigin? = null,
) {
    val hasDates: Boolean get() = records.any { it.epochSecond != null }
    val wheelIds: List<String> get() = records.mapNotNullTo(LinkedHashSet()) { it.wheelId }.toList()

    /** Registro de errores en texto (se guarda con el conjunto). */
    public fun log(): String = buildString {
        append("Formato ${format.displayName}: ${records.size} tiradas aceptadas, $rejected valores rechazados.\n")
        for (n in notes) append("Aviso: ").append(n).append('\n')
        for (i in issues) append(if (format == SpinFileFormat.JSON) "Elemento ${i.line}" else "Línea ${i.line}, columna ${i.column}")
            .append(": «").append(i.token.take(40)).append("» — ").append(i.message).append('\n')
        if (rejected > issues.size) append("… y ${rejected - issues.size} errores más.\n")
    }

    /**
     * Conjuntos resultantes: uno por identificador de rueda (o uno solo si no hay identificadores), para crear
     * perfiles independientes por rueda (sección 20).
     */
    public fun toDatasets(idPrefix: String, name: String, wheel: WheelKind, origin: DataOrigin, splitByWheel: Boolean = true): List<SpinDataset> {
        val groups = if (splitByWheel && wheelIds.size > 1) records.groupBy { it.wheelId ?: "" } else mapOf((wheelIds.singleOrNull() ?: "") to records)
        return groups.entries.mapIndexed { k, (wid, list) ->
            val dated = list.all { it.epochSecond != null }
            SpinDataset(
                id = if (groups.size == 1) idPrefix else "$idPrefix-${k + 1}",
                name = if (groups.size == 1 || wid.isEmpty()) name else "$name · $wid",
                wheel = wheel, origin = origin,
                pockets = list.map { it.pocket },
                notes = "Importado (${format.displayName})" + if (rejected > 0) ", $rejected valores rechazados" else "",
                dates = if (dated) LongArray(list.size) { list[it].epochSecond!! } else null,
                wheelId = wid,
            )
        }.filter { it.pockets.isNotEmpty() }
    }
}

/**
 * Importación de tiradas en TXT, CSV o JSON (sección 21) con fechas e identificadores de rueda opcionales.
 *
 * - **TXT**: números separados por espacios, comas, «;» o tabuladores. Una línea puede empezar con una fecha
 *   (`2026-12-24`, `2026-12-24T18:30`, `2026-12-24 18:30` o `24/12/2026 18:30`) que se aplica a sus números.
 *   Una línea `rueda: Mesa 3` fija la rueda de las tiradas siguientes. `#` inicia un comentario.
 * - **CSV**: con cabecera (columnas número/resultado, fecha, hora, rueda/mesa) o sin ella (fecha;número;rueda o
 *   solo números). Separador «;», «,» o tabulador, detectado automáticamente.
 * - **JSON**: lista de números o textos (`[0, "00", 17]`), lista de objetos `{"numero": "00", "fecha": "…",
 *   "rueda": "…"}` o un objeto `kbrl-spins` con `spins`.
 *
 * Igual que [SpinSequenceParser], solo se aceptan 0, 00 y 1–36 sin ceros a la izquierda (D-012), y cada valor
 * rechazado queda en el registro de errores.
 */
public object SpinFileImporter {
    public const val MAX_ISSUES: Int = 1000
    public const val MAX_TEXT: Int = 32_000_000
    public const val FORMAT: String = "kbrl-spins"

    public fun detect(fileName: String?, text: String): SpinFileFormat {
        when (fileName?.substringAfterLast('.', "")?.lowercase()) {
            "json" -> return SpinFileFormat.JSON
            "csv" -> return SpinFileFormat.CSV
            "txt" -> return SpinFileFormat.TXT
        }
        val head = text.trimStart('\uFEFF', ' ', '\r', '\n', '\t')
        if (head.startsWith("[") || head.startsWith("{")) return SpinFileFormat.JSON
        val first = head.lineSequence().firstOrNull { it.isNotBlank() && !it.trimStart().startsWith("#") }.orEmpty()
        // Una cabecera CSV tiene separadores; «rueda: Mesa 1» es una directiva de TXT.
        val separated = first.any { it == ';' || it == ',' || it == '\t' } && !first.trimStart().matches(Regex("(?i)^[a-záéíóúñ]+\\s*:.*"))
        return if (separated && first.any { it.isLetter() } && HEADER_WORDS.any { normalize(first).contains(it) }) SpinFileFormat.CSV else SpinFileFormat.TXT
    }

    public fun import(text: String, wheel: WheelKind, format: SpinFileFormat = detect(null, text), sortByDate: Boolean = true): SpinFileImport {
        if (text.length > MAX_TEXT) throw KbrlFormatException("Archivo demasiado grande (máximo ${MAX_TEXT / 1_000_000} millones de caracteres)")
        val c = Collector(wheel)
        val body = text.removePrefix("\uFEFF")
        var declared: Triple<String?, WheelKind?, DataOrigin?> = Triple(null, null, null)
        when (format) {
            SpinFileFormat.TXT -> txt(body, c)
            SpinFileFormat.CSV -> csv(body, c)
            SpinFileFormat.JSON -> declared = json(body, c)
        }
        val notes = ArrayList(c.notes)
        var records: List<SpinRecord> = c.records
        val dated = records.count { it.epochSecond != null }
        if (dated in 1 until records.size) notes += "${records.size - dated} tiradas sin fecha: el conjunto se guarda sin fechas y no se reordena."
        else if (dated > 0 && records.zipWithNext().any { (a, b) -> b.epochSecond!! < a.epochSecond!! }) {
            if (sortByDate) {
                records = records.sortedBy { it.epochSecond } // estable: conserva el orden del archivo dentro de una misma fecha
                notes += "Las tiradas no estaban en orden cronológico: se ordenaron por fecha (mismo orden del archivo dentro de cada fecha)."
            } else notes += "Las tiradas no están en orden cronológico."
        }
        if (records.size > SpinDataset.MAX_SPINS) throw KbrlFormatException("Demasiadas tiradas (máximo ${SpinDataset.MAX_SPINS})")
        return SpinFileImport(format, records, c.issues, c.rejected, notes, declared.first, declared.second, declared.third)
    }

    // ---------------- TXT ----------------
    private fun txt(text: String, c: Collector) {
        var wheelId: String? = null
        text.lineSequence().forEachIndexed { li, raw ->
            val line = raw.trimEnd('\r')
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("#")) return@forEachIndexed
            WHEEL_DIRECTIVE.matchEntire(t)?.let { wheelId = it.groupValues[2].trim().take(MAX_WHEEL_ID).ifEmpty { null }; return@forEachIndexed }
            val tokens = tokens(line)
            var k = 0
            var date: Long? = null
            if (tokens.isNotEmpty() && looksLikeDate(tokens[0].second)) {
                val withTime = tokens.size > 1 && TIME.matches(tokens[1].second)
                val dateText = if (withTime) tokens[0].second + "T" + tokens[1].second else tokens[0].second
                date = parseDate(dateText)
                if (date == null) { c.issue(li + 1, tokens[0].first + 1, dateText, "Fecha no válida"); return@forEachIndexed }
                k = if (withTime) 2 else 1
            }
            while (k < tokens.size) { c.pocket(tokens[k].second, li + 1, tokens[k].first + 1, date, wheelId); k++ }
        }
    }

    private fun tokens(line: String): List<Pair<Int, String>> {
        val out = ArrayList<Pair<Int, String>>()
        var i = 0
        while (i < line.length) {
            if (line[i] in " ,;\t") { i++; continue }
            val start = i
            while (i < line.length && line[i] !in " ,;\t") i++
            out += start to line.substring(start, i)
        }
        return out
    }

    // ---------------- CSV ----------------
    private fun csv(text: String, c: Collector) {
        val lines = text.lineSequence().map { it.trimEnd('\r') }.withIndex().filter { (_, l) -> l.isNotBlank() && !l.trimStart().startsWith("#") }.toList()
        if (lines.isEmpty()) return
        val sep = listOf(';', '\t', ',').maxBy { s -> lines.take(20).sumOf { (_, l) -> CsvWriter.split(l, s).size } }
        val headerCells = CsvWriter.split(lines[0].value, sep).map { normalize(it) }
        val isHeader = headerCells.any { h -> h.isNotEmpty() && Pocket.parseOrNull(h) == null && !looksLikeDate(h) && h.any { it.isLetter() } }
        var numberCol = -1; var dateCol = -1; var timeCol = -1; var wheelCol = -1
        val data = if (isHeader) {
            headerCells.forEachIndexed { i, h ->
                when {
                    h in NUMBER_NAMES && numberCol < 0 -> numberCol = i
                    h in DATE_NAMES && dateCol < 0 -> dateCol = i
                    h in TIME_NAMES && timeCol < 0 -> timeCol = i
                    h in WHEEL_NAMES && wheelCol < 0 -> wheelCol = i
                }
            }
            if (numberCol < 0) {
                c.notes += "La cabecera no tiene una columna de número (número, numero, resultado, casilla): se leen todas las celdas como números."
            }
            lines.drop(1)
        } else {
            val sample = CsvWriter.split(lines[0].value, sep)
            if (sample.size in 2..3 && looksLikeDate(sample[0].trim())) { dateCol = 0; numberCol = 1; if (sample.size == 3) wheelCol = 2 }
            lines
        }
        for ((li, line) in data) {
            val cells = CsvWriter.split(line, sep)
            if (numberCol < 0) {
                var col = 1
                for (cell in cells) { if (cell.isNotBlank()) c.pocket(cell.trim(), li + 1, col, null, null); col += cell.length + 1 }
                continue
            }
            val number = cells.getOrNull(numberCol)?.trim().orEmpty()
            var date: Long? = null
            if (dateCol >= 0) {
                val d = cells.getOrNull(dateCol)?.trim().orEmpty()
                val t = if (timeCol >= 0) cells.getOrNull(timeCol)?.trim().orEmpty() else ""
                if (d.isNotEmpty()) {
                    date = parseDate(if (t.isNotEmpty()) "${d}T$t" else d)
                    if (date == null) { c.issue(li + 1, dateCol + 1, d, "Fecha no válida"); continue }
                }
            }
            val wheelId = if (wheelCol >= 0) cells.getOrNull(wheelCol)?.trim()?.take(MAX_WHEEL_ID)?.ifEmpty { null } else null
            if (number.isEmpty()) { c.issue(li + 1, numberCol + 1, "", "Falta el número"); continue }
            c.pocket(number, li + 1, numberCol + 1, date, wheelId)
        }
    }

    // ---------------- JSON ----------------
    private fun json(text: String, c: Collector): Triple<String?, WheelKind?, DataOrigin?> {
        val root = try { Json.parse(text, MAX_TEXT) } catch (e: JsonException) { throw KbrlFormatException("JSON inválido: ${e.message}") }
        var items: List<JsonValue> = emptyList()
        var name: String? = null
        var kind: WheelKind? = null
        var origin: DataOrigin? = null
        var defaultWheelId: String? = null
        when (root) {
            is JsonValue.Arr -> items = root.items
            is JsonValue.Obj -> {
                val f = root.opt("format")
                if (f != null && (f as? JsonValue.Str)?.value != FORMAT) throw KbrlFormatException("\$.format: no es un archivo de tiradas ($FORMAT)")
                items = (root.opt("spins") ?: throw KbrlFormatException("\$.spins: falta la lista de tiradas")).arr("\$.spins")
                name = (root.opt("name") as? JsonValue.Str)?.value?.take(80)
                kind = (root.opt("wheel") as? JsonValue.Str)?.value?.let { w -> WheelKind.entries.firstOrNull { it.name == w } }
                origin = (root.opt("origin") as? JsonValue.Str)?.value?.let { o -> DataOrigin.entries.firstOrNull { it.name == o } }
                defaultWheelId = (root.opt("wheelId") as? JsonValue.Str)?.value?.take(MAX_WHEEL_ID)?.ifEmpty { null }
            }
            else -> throw KbrlFormatException("\$: se esperaba una lista o un objeto")
        }
        items.forEachIndexed { i, v ->
            val n = i + 1
            when (v) {
                is JsonValue.Num -> c.pocket(v.text, n, 0, null, defaultWheelId)
                is JsonValue.Str -> c.pocket(v.value, n, 0, null, defaultWheelId)
                is JsonValue.Obj -> {
                    val key = v.fields.keys.firstOrNull { normalize(it) in NUMBER_NAMES }
                    val num = when (val x = key?.let { v.fields[it] }) { is JsonValue.Num -> x.text; is JsonValue.Str -> x.value; else -> null }
                    if (num == null) { c.issue(n, 0, "", "Falta el número (campo «numero» o «number»)"); return@forEachIndexed }
                    val dk = v.fields.keys.firstOrNull { normalize(it) in DATE_NAMES }
                    var date: Long? = null
                    if (dk != null) {
                        val d = (v.fields[dk] as? JsonValue.Str)?.value
                        date = d?.let { parseDate(it) }
                        if (date == null) { c.issue(n, 0, d ?: "", "Fecha no válida"); return@forEachIndexed }
                    }
                    val wk = v.fields.keys.firstOrNull { normalize(it) in WHEEL_NAMES }
                    val wid = (wk?.let { v.fields[it] } as? JsonValue.Str)?.value?.take(MAX_WHEEL_ID)?.ifEmpty { null } ?: defaultWheelId
                    c.pocket(num, n, 0, date, wid)
                }
                else -> c.issue(n, 0, v.toString().take(20), "Valor no numérico")
            }
        }
        return Triple(name, kind, origin)
    }

    // ---------------- Fechas ----------------
    private val DMY = DateTimeFormatter.ofPattern("d/M/uuuu")

    /** Fecha u hora local en segundos desde 1970 (sin zona; con desplazamiento se convierte a UTC). Null si no es válida. */
    public fun parseDate(text: String): Long? {
        val t = text.trim().replace(' ', 'T')
        return try {
            when {
                t.length == 10 && t[4] == '-' -> LocalDate.parse(t).atStartOfDay().toEpochSecond(ZoneOffset.UTC)
                t.endsWith("Z") || OFFSET.containsMatchIn(t) -> OffsetDateTime.parse(t).toEpochSecond()
                t.length >= 16 && t[4] == '-' -> LocalDateTime.parse(t).toEpochSecond(ZoneOffset.UTC)
                '/' in t -> {
                    val parts = t.split('T')
                    val d = LocalDate.parse(parts[0], DMY)
                    val time = parts.getOrNull(1)?.let { LocalTime.parse(if (it.length == 4) "0$it" else it) } ?: LocalTime.MIDNIGHT
                    d.atTime(time).toEpochSecond(ZoneOffset.UTC)
                }
                else -> null
            }
        } catch (_: DateTimeParseException) { null }
    }

    /** Fecha en formato ISO (sin la hora si es medianoche). */
    public fun formatDate(epochSecond: Long): String {
        val dt = LocalDateTime.ofEpochSecond(epochSecond, 0, ZoneOffset.UTC)
        return if (dt.toLocalTime() == LocalTime.MIDNIGHT) dt.toLocalDate().toString() else dt.toString()
    }

    private fun looksLikeDate(t: String) = DATE_START.matches(t)

    internal fun normalize(s: String): String =
        Normalizer.normalize(s.trim().lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").replace(' ', '_')

    private const val MAX_WHEEL_ID = 40
    private val DATE_START = Regex("""\d{4}-\d{2}-\d{2}([T ].*)?|\d{1,2}/\d{1,2}/\d{4}""")
    private val TIME = Regex("""\d{1,2}:\d{2}(:\d{2})?""")
    private val OFFSET = Regex("""T.*[+-]\d{2}:\d{2}$""")
    private val WHEEL_DIRECTIVE = Regex("""(?i)(rueda|wheel|mesa)\s*:\s*(.*)""")
    private val NUMBER_NAMES = setOf("numero", "number", "n", "num", "resultado", "result", "casilla", "pocket", "spin", "tirada", "n.o", "nº", "no")
    private val DATE_NAMES = setOf("fecha", "date", "datetime", "timestamp", "fecha_hora", "fecha_y_hora", "momento")
    private val TIME_NAMES = setOf("hora", "time")
    private val WHEEL_NAMES = setOf("rueda", "wheel", "mesa", "table", "cilindro", "wheel_id", "id_rueda", "ruleta")
    private val HEADER_WORDS = listOf("numero", "number", "resultado", "fecha", "date", "rueda", "wheel", "casilla", "mesa")

    private class Collector(val wheel: WheelKind) {
        val records = ArrayList<SpinRecord>()
        val issues = ArrayList<ImportIssue>()
        val notes = ArrayList<String>()
        var rejected = 0L

        fun issue(line: Int, col: Int, token: String, msg: String) {
            rejected++
            if (issues.size < MAX_ISSUES) issues += ImportIssue(line, col, token, msg)
        }

        fun pocket(token: String, line: Int, col: Int, date: Long?, wheelId: String?) {
            val p = Pocket.parseOrNull(token)
            when {
                p == null -> issue(line, col, token, SpinSequenceParser.invalidReason(token))
                !wheel.contains(p) -> issue(line, col, token, "00 no existe en un cilindro de un cero")
                records.size >= SpinDataset.MAX_SPINS -> issue(line, col, token, "Se superó el máximo de ${SpinDataset.MAX_SPINS} tiradas")
                else -> records += SpinRecord(p, date, wheelId)
            }
        }
    }
}

/** Exportación de conjuntos de tiradas (CSV compatible con Excel y JSON kbrl-spins v1, reimportables). */
public object SpinExport {
    public fun csv(d: SpinDataset, out: Appendable) {
        val w = CsvWriter(out)
        w.row("n.º", "fecha", "número", "rueda")
        for (i in d.pockets.indices) {
            w.int(i + 1L).text(d.dates?.let { SpinFileImporter.formatDate(it[i]) }).text(d.pockets[i].label).text(d.wheelId.ifEmpty { null }).end()
        }
    }

    public fun json(d: SpinDataset): String {
        val spins = d.pockets.indices.map { i ->
            val dt = d.dates
            if (dt == null) J.s(d.pockets[i].label) else J.obj("numero" to J.s(d.pockets[i].label), "fecha" to J.s(SpinFileImporter.formatDate(dt[i])))
        }
        return Json.write(J.obj(
            "format" to J.s(SpinFileImporter.FORMAT), "version" to J.n(1), "name" to J.s(d.name), "wheel" to J.s(d.wheel.name),
            "origin" to J.s(d.origin.name), "wheelId" to d.wheelId.takeIf { it.isNotEmpty() }?.let { J.s(it) },
            "notes" to J.s(d.notes), "spins" to J.arr(spins),
        ), indent = "")
    }
}
