package com.castrolabs.kbrl.app.export

import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import com.castrolabs.kbrl.data.ExperimentKind
import com.castrolabs.kbrl.data.ExperimentRecord
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Informe PDF de un experimento (sección 21) con PdfDocument del sistema: metadatos completos (estrategia,
 * parámetros, semilla, versión del motor, reglas), indicadores, gráficos y avisos. Páginas A4.
 */
class PdfReport(private val record: ExperimentRecord, private val charts: List<ChartSpec>, private val advanced: Boolean, private val notes: List<String> = emptyList()) {
    private val pageW = 595
    private val pageH = 842
    private val margin = 40f
    private val doc = PdfDocument()
    private var page: PdfDocument.Page? = null
    private var y = 0f
    private var pageNo = 0

    private val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 17f; isFakeBoldText = true; color = Color.rgb(0x1B, 0x5E, 0x20) }
    private val h2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12.5f; isFakeBoldText = true; color = Color.rgb(0x26, 0x32, 0x38) }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9.5f; color = Color.rgb(0x26, 0x32, 0x38) }
    private val bold = Paint(body).apply { isFakeBoldText = true }
    private val muted = Paint(body).apply { color = Color.GRAY; textSize = 8.5f }
    private val rule = Paint().apply { color = Color.rgb(0xCF, 0xD8, 0xDC); strokeWidth = 0.6f }

    private fun newPage() {
        page?.let { finishPage(it) }
        pageNo++
        page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
        y = margin
    }

    private fun finishPage(p: PdfDocument.Page) {
        p.canvas.drawText("KB ROULETTE LAB · by Castro Labs · página $pageNo", margin, pageH - 20f, muted)
        doc.finishPage(p)
    }

    private fun ensure(h: Float) { if (page == null || y + h > pageH - margin) newPage() }
    private val canvas get() = page!!.canvas

    private fun wrap(text: String, paint: Paint, width: Float): List<String> {
        val out = mutableListOf<String>()
        for (para in text.split('\n')) {
            var line = ""
            for (word in para.split(' ')) {
                val cand = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(cand) <= width || line.isEmpty()) line = cand else { out += line; line = word }
            }
            out += line
        }
        return out
    }

    private fun paragraph(text: String, paint: Paint = body, gap: Float = 4f) {
        for (l in wrap(text, paint, pageW - 2 * margin)) { ensure(paint.textSize + 3); canvas.drawText(l, margin, y + paint.textSize, paint); y += paint.textSize + 3 }
        y += gap
    }

    private fun heading(text: String) { ensure(30f); y += 6f; canvas.drawText(text, margin, y + h2.textSize, h2); y += h2.textSize + 6; canvas.drawLine(margin, y, pageW - margin, y, rule); y += 6 }

    private fun row(label: String, value: String, labelW: Float = 200f) {
        val lines = wrap(value, bold, pageW - 2 * margin - labelW)
        val labelLines = wrap(label, body, labelW - 8)
        val h = maxOf(lines.size, labelLines.size) * (body.textSize + 3) + 2
        ensure(h)
        labelLines.forEachIndexed { i, l -> canvas.drawText(l, margin, y + body.textSize + i * (body.textSize + 3), body) }
        lines.forEachIndexed { i, l -> canvas.drawText(l, margin + labelW, y + body.textSize + i * (body.textSize + 3), bold) }
        y += h
    }

    fun write(out: OutputStream) {
        newPage()
        canvas.drawText("KB ROULETTE LAB — Informe de ${record.kind.displayName.lowercase()}", margin, y + title.textSize, title)
        y += title.textSize + 8
        paragraph(record.name, h2)
        val date = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("es-ES")).format(Date(record.createdAtEpochMillis))
        paragraph("Generado el $date. Este informe describe una simulación estadística: no es una predicción ni una recomendación de apuesta.", muted)

        heading("Experimento")
        if (record.strategyNames.isNotEmpty()) row(if (record.strategyNames.size > 1) "Estrategias" else "Estrategia", record.strategyNames.joinToString(", "))
        row("Reglas aplicadas", record.rulesDescription)
        row("Semilla", record.seed.toString())
        row("Versión del motor", "${record.engineVersion} · generador ${record.rngAlgorithm}")
        when (record.kind) {
            ExperimentKind.MASS_SESSIONS, ExperimentKind.COMPARISON -> { row("Sesiones", record.sessions.toString()); row("Tope de tiradas por sesión", record.spins.toString()) }
            ExperimentKind.SESSION -> row("Tope de tiradas", record.spins.toString())
            ExperimentKind.MASS_SPINS -> { row("Tiradas", record.spins.toString()); row("Distribución", record.layout.orEmpty()) }
        }
        if (record.kind == ExperimentKind.COMPARISON) row("Comparación controlada", if (record.controlled) "Sí: todas las estrategias usan las mismas secuencias" else "No")
        row("Modelo de rueda", if (record.wheelWeights == null) "Equilibrada" else "Experimental: ${record.wheelName}")
        row("Almacenamiento", record.storageMode.displayName + if (record.storageMode.name == "SAMPLED") " (1 de cada ${record.sampleEvery})" else "")
        if (record.tags.isNotEmpty()) row("Etiquetas", record.tags.joinToString(", "))

        val groups = record.summary.groupBy { it.group }
        for ((g, entries) in groups.toSortedMap()) {
            heading(if (groups.size > 1) "Indicadores: ${record.strategyNames.getOrNull(g) ?: "Estrategia ${g + 1}"}" else "Indicadores")
            for (e in entries.filter { advanced || !it.advanced }) row(e.label, e.text, 260f)
        }

        for (c in charts) {
            ensure(230f)
            ChartRenderer.draw(canvas, c, RectF(margin, y, pageW - margin, y + 210f))
            y += 222f
        }

        heading("Avisos")
        for (n in notes) paragraph("• $n")
        paragraph("• Las simulaciones son modelos estadísticos: los resultados pasados no garantizan resultados futuros.")
        paragraph("• Modificar apuestas o progresiones no cambia el valor esperado por unidad apostada, que fija la regla de la mesa.")
        paragraph("• Un porcentaje alto de sesiones ganadoras no indica una estrategia superior si el valor esperado es negativo o hay pérdidas extremas.")
        paragraph("• Misma semilla, misma versión del motor y mismos parámetros reproducen exactamente este experimento.")
        page?.let { finishPage(it) }
        page = null
        doc.writeTo(out)
        doc.close()
    }
}
