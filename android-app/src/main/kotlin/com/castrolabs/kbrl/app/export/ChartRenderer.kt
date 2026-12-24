package com.castrolabs.kbrl.app.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.castrolabs.kbrl.app.stats.MassResult
import com.castrolabs.kbrl.app.ui.Format
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.PocketColor
import com.castrolabs.kbrl.simulation.FrequencyReport
import com.castrolabs.kbrl.simulation.MassSimulation
import com.castrolabs.kbrl.simulation.SessionAnalysis
import com.castrolabs.kbrl.statistics.DecimatedSeries
import java.io.ByteArrayOutputStream

/** Gráfico para exportar (PNG o PDF). Se dibuja con el Canvas del sistema sobre fondo blanco, sin depender de la pantalla. */
sealed interface ChartSpec {
    val title: String

    /** Serie temporal decimada (mínimo y máximo por bloque) con línea de referencia opcional. */
    data class Series(override val title: String, val buckets: List<DecimatedSeries.Bucket>, val reference: Double? = null, val xLabel: String = "") : ChartSpec

    data class Histogram(override val title: String, val edges: DoubleArray, val counts: LongArray, val xLabel: String = "") : ChartSpec

    data class Bars(override val title: String, val labels: List<String>, val values: List<Double>, val format: (Double) -> String = { Format.decimal(it, 2) }) : ChartSpec

    data class Columns(override val title: String, val labels: List<String>, val values: List<Double>, val colors: List<Int>, val expected: List<Double>? = null) : ChartSpec
}

object ChartSpecs {
    fun mass(r: MassResult, netLabel: String): List<ChartSpec> {
        if (!r.acc.keepsSessions) return emptyList()
        val out = mutableListOf<ChartSpec>()
        MassSimulation.histogram(r.acc.values({ it.net }))?.let { (e, c) -> out += ChartSpec.Histogram("Resultado neto por sesión", e, c, netLabel) }
        MassSimulation.histogram(r.acc.values({ it.maxDrawdown }))?.let { (e, c) -> out += ChartSpec.Histogram("Drawdown máximo por sesión", e, c, netLabel) }
        return out
    }

    fun session(a: SessionAnalysis): List<ChartSpec> = listOf(
        ChartSpec.Series("Capital por ronda", a.tracker.capital.buckets(), a.result.initialBankroll.micros / 1e6, "rondas"),
    )

    fun frequency(r: FrequencyReport, pockets: List<Pocket>): List<ChartSpec> {
        val expected = r.spins.toDouble() / pockets.size
        return listOf(ChartSpec.Columns("Frecuencia por número (línea: esperada)", pockets.map { it.label }, pockets.map { r.counts[it.index].toDouble() },
            pockets.map { pocketArgb(it) }, pockets.map { expected }))
    }

    fun pocketArgb(p: Pocket): Int = when (p.color) {
        PocketColor.RED -> Color.rgb(0xC6, 0x28, 0x28)
        PocketColor.BLACK -> Color.rgb(0x21, 0x21, 0x21)
        PocketColor.GREEN -> Color.rgb(0x2E, 0x7D, 0x32)
    }
}

object ChartRenderer {
    private val ink = Color.rgb(0x26, 0x32, 0x38)
    private val grid = Color.rgb(0xCF, 0xD8, 0xDC)
    private val primary = Color.rgb(0x2E, 0x7D, 0x32)
    private val gold = Color.rgb(0xB8, 0x86, 0x0B)

    private fun paint(color: Int, size: Float = 0f, stroke: Float = 0f, fill: Boolean = true) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; textSize = size; strokeWidth = stroke; style = if (fill) Paint.Style.FILL else Paint.Style.STROKE
    }

    /** Dibuja [spec] dentro de [box] (unidades del lienzo). [scale] ajusta textos y trazos. */
    fun draw(canvas: Canvas, spec: ChartSpec, box: RectF, scale: Float = 1f) {
        val text = paint(ink, 11f * scale)
        val small = paint(ink, 9f * scale)
        canvas.drawText(spec.title, box.left, box.top + 12f * scale, paint(ink, 12f * scale).apply { isFakeBoldText = true })
        val plot = RectF(box.left + 44f * scale, box.top + 22f * scale, box.right - 6f * scale, box.bottom - 18f * scale)
        canvas.drawRect(plot, paint(grid, stroke = 1f * scale, fill = false))
        when (spec) {
            is ChartSpec.Series -> series(canvas, spec, plot, small, scale)
            is ChartSpec.Histogram -> histogram(canvas, spec, plot, small, scale)
            is ChartSpec.Bars -> bars(canvas, spec, plot, text, scale)
            is ChartSpec.Columns -> columns(canvas, spec, plot, small, scale)
        }
    }

    private fun yAxis(canvas: Canvas, plot: RectF, lo: Double, hi: Double, p: Paint, scale: Float) {
        canvas.drawText(Format.decimal(hi, 2), plot.left - 42f * scale, plot.top + 8f * scale, p)
        canvas.drawText(Format.decimal(lo, 2), plot.left - 42f * scale, plot.bottom, p)
    }

    private fun series(canvas: Canvas, s: ChartSpec.Series, plot: RectF, p: Paint, scale: Float) {
        val b = s.buckets
        if (b.isEmpty()) return
        var lo = b.minOf { it.min }; var hi = b.maxOf { it.max }
        s.reference?.let { lo = minOf(lo, it); hi = maxOf(hi, it) }
        if (hi <= lo) { hi = lo + 1 }
        fun x(i: Int) = plot.left + plot.width() * (if (b.size == 1) 0.5f else i.toFloat() / (b.size - 1))
        fun y(v: Double) = (plot.bottom - (v - lo) / (hi - lo) * plot.height()).toFloat()
        val band = paint(Color.argb(60, 0x2E, 0x7D, 0x32), stroke = 1f * scale)
        b.forEachIndexed { i, k -> canvas.drawLine(x(i), y(k.min), x(i), y(k.max), band) }
        val path = Path()
        b.forEachIndexed { i, k -> if (i == 0) path.moveTo(x(i), y(k.last)) else path.lineTo(x(i), y(k.last)) }
        canvas.drawPath(path, paint(primary, stroke = 1.6f * scale, fill = false))
        s.reference?.let { canvas.drawLine(plot.left, y(it), plot.right, y(it), paint(gold, stroke = 1f * scale)) }
        yAxis(canvas, plot, lo, hi, p, scale)
        canvas.drawText("0", plot.left, plot.bottom + 12f * scale, p)
        val end = "${Format.integer(b.last().until)} ${s.xLabel}"
        canvas.drawText(end, plot.right - p.measureText(end), plot.bottom + 12f * scale, p)
    }

    private fun histogram(canvas: Canvas, h: ChartSpec.Histogram, plot: RectF, p: Paint, scale: Float) {
        val max = (h.counts.maxOrNull() ?: 0L).coerceAtLeast(1)
        val n = h.counts.size
        val w = plot.width() / n
        h.counts.forEachIndexed { i, c ->
            val top = plot.bottom - plot.height() * c / max
            val lowEdge = h.edges[i]
            val color = if (h.edges[i + 1] <= 0.0 && lowEdge < 0.0) Color.rgb(0xC6, 0x28, 0x28) else primary
            canvas.drawRect(plot.left + i * w + 0.5f, top, plot.left + (i + 1) * w - 0.5f, plot.bottom, paint(color))
        }
        canvas.drawText(Format.integer(max), plot.left - 42f * scale, plot.top + 8f * scale, p)
        canvas.drawText(Format.decimal(h.edges.first(), 2), plot.left, plot.bottom + 12f * scale, p)
        val last = Format.decimal(h.edges.last(), 2) + " " + h.xLabel
        canvas.drawText(last, plot.right - p.measureText(last), plot.bottom + 12f * scale, p)
    }

    private fun bars(canvas: Canvas, b: ChartSpec.Bars, plot: RectF, p: Paint, scale: Float) {
        if (b.values.isEmpty()) return
        val lo = minOf(0.0, b.values.min()); val hi = maxOf(0.0, b.values.max()).let { if (it == lo) lo + 1 else it }
        val rowH = plot.height() / b.values.size
        val labelW = plot.width() * 0.38f
        val zero = plot.left + labelW + ((0 - lo) / (hi - lo) * (plot.width() - labelW)).toFloat()
        b.values.forEachIndexed { i, v ->
            val top = plot.top + i * rowH
            val label = b.labels[i].let { if (it.length > 26) it.take(25) + "…" else it }
            canvas.drawText(label, plot.left + 4f * scale, top + rowH * 0.62f, p)
            val x = plot.left + labelW + ((v - lo) / (hi - lo) * (plot.width() - labelW)).toFloat()
            canvas.drawRect(minOf(zero, x), top + rowH * 0.2f, maxOf(zero, x), top + rowH * 0.8f, paint(if (v < 0) Color.rgb(0xC6, 0x28, 0x28) else primary))
            val t = b.format(v)
            canvas.drawText(t, plot.right - p.measureText(t) - 2f * scale, top + rowH * 0.62f, p)
        }
        canvas.drawLine(zero, plot.top, zero, plot.bottom, paint(ink, stroke = 1f * scale))
    }

    private fun columns(canvas: Canvas, c: ChartSpec.Columns, plot: RectF, p: Paint, scale: Float) {
        val max = maxOf(c.values.maxOrNull() ?: 0.0, c.expected?.maxOrNull() ?: 0.0).coerceAtLeast(1e-9)
        val w = plot.width() / c.values.size
        c.values.forEachIndexed { i, v ->
            canvas.drawRect(plot.left + i * w + 0.5f, (plot.bottom - plot.height() * v / max).toFloat(), plot.left + (i + 1) * w - 0.5f, plot.bottom, paint(c.colors[i]))
            if (i % 2 == 0 || c.values.size <= 20) {
                val l = c.labels[i]
                canvas.drawText(l, plot.left + i * w + (w - p.measureText(l)) / 2, plot.bottom + 11f * scale, p)
            }
        }
        c.expected?.let { e ->
            val y = (plot.bottom - plot.height() * e.average() / max).toFloat()
            canvas.drawLine(plot.left, y, plot.right, y, paint(gold, stroke = 1.4f * scale))
        }
        canvas.drawText(Format.decimal(max, 0), plot.left - 42f * scale, plot.top + 8f * scale, p)
    }

    /** PNG de un gráfico (fondo blanco, para informes y hojas de cálculo). */
    fun png(spec: ChartSpec, width: Int = 1600, height: Int = 900): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val scale = width / 520f
        draw(canvas, spec, RectF(16f * scale, 12f * scale, width - 12f * scale, height - 30f * scale), scale)
        canvas.drawText("KB ROULETTE LAB · simulación estadística: los resultados pasados no garantizan resultados futuros",
            16f * scale, height - 10f * scale, paint(Color.GRAY, 8f * scale))
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it); bmp.recycle() }.toByteArray()
    }
}
