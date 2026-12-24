package com.castrolabs.kbrl.app.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.castrolabs.kbrl.app.ui.Format
import com.castrolabs.kbrl.app.ui.LocalOutcomeColors
import com.castrolabs.kbrl.statistics.DecimatedSeries
import com.castrolabs.kbrl.statistics.Interval
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Gráficos sobre Canvas. Solo dibujan: los valores ya vienen calculados por el núcleo. Las series largas llegan
 * reducidas ([DecimatedSeries]) y se dibujan como envolvente mínimo–máximo para no ocultar picos (sección 18).
 */

private val axisStyle @Composable get() = TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun ChartLegend(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * Serie temporal (capital, apuestas, drawdown, resultado por ronda). Pellizcar: zoom horizontal; arrastrar: desplazar;
 * tocar: ver el valor; doble toque: restablecer.
 */
@Composable
fun SeriesChart(
    buckets: List<DecimatedSeries.Bucket>,
    description: String,
    color: Color = MaterialTheme.colorScheme.primary,
    reference: Double? = null,
    signedColors: Boolean = false,
    height: Dp = 180.dp,
    xLabel: String = "ronda",
) {
    if (buckets.isEmpty()) return
    var from by remember(buckets) { mutableFloatStateOf(0f) }
    var to by remember(buckets) { mutableFloatStateOf(1f) }
    var selected by remember(buckets) { mutableStateOf<Int?>(null) }
    val measurer = rememberTextMeasurer()
    val style = axisStyle
    val oc = LocalOutcomeColors.current
    val n = buckets.size
    val i0 = (from * n).toInt().coerceIn(0, n - 1)
    val i1 = (to * n).toInt().coerceIn(i0 + 1, n)
    val visible = buckets.subList(i0, i1)
    var lo = visible.minOf { it.min }
    var hi = visible.maxOf { it.max }
    reference?.let { lo = min(lo, it); hi = max(hi, it) }
    if (hi == lo) { hi += 1.0; lo -= 1.0 }
    val pad = (hi - lo) * 0.05
    lo -= pad; hi += pad
    val sel = selected?.takeIf { it in visible.indices }?.let { visible[it] }
    Column {
        Canvas(
            Modifier.fillMaxWidth().height(height)
                .semantics { contentDescription = description }
                .pointerInput(buckets) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val span = to - from
                        val newSpan = (span / zoom).coerceIn(min(1f, 8f / n), 1f)
                        val c = from + span * (centroid.x / size.width)
                        var f = c - newSpan * (centroid.x / size.width) - pan.x / size.width * newSpan
                        f = f.coerceIn(0f, 1f - newSpan)
                        from = f; to = f + newSpan
                    }
                }
                .pointerInput(buckets, i0, i1) {
                    detectTapGestures(
                        onDoubleTap = { from = 0f; to = 1f; selected = null },
                        onTap = { o -> selected = ((o.x / size.width) * (i1 - i0)).toInt().coerceIn(0, i1 - i0 - 1) },
                    )
                },
        ) {
            val w = size.width
            val h = size.height
            fun y(v: Double) = (h - (v - lo) / (hi - lo) * h).toFloat()
            val dx = w / visible.size
            // cuadrícula: 0 y referencia
            if (lo < 0 && hi > 0) drawLine(Color.Gray.copy(alpha = 0.6f), Offset(0f, y(0.0)), Offset(w, y(0.0)), strokeWidth = 1.5f)
            reference?.let {
                drawLine(Color(0xFFFFB300), Offset(0f, y(it)), Offset(w, y(it)), strokeWidth = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f)))
            }
            val path = Path()
            for ((k, b) in visible.withIndex()) {
                val x = k * dx + dx / 2
                val bandColor = if (signedColors) (if (b.last >= 0) oc.gain else oc.loss) else color
                if (b.max != b.min) drawLine(bandColor.copy(alpha = 0.35f), Offset(x, y(b.min)), Offset(x, y(b.max)), strokeWidth = max(1f, dx * 0.8f))
                if (k == 0) path.moveTo(x, y(b.last)) else path.lineTo(x, y(b.last))
            }
            if (!signedColors) drawPath(path, color, style = Stroke(width = 2.5f))
            else for ((k, b) in visible.withIndex()) {
                val x = k * dx + dx / 2
                drawLine(if (b.last >= 0) oc.gain else oc.loss, Offset(x, y(0.0.coerceIn(lo, hi))), Offset(x, y(b.last)), strokeWidth = max(1f, dx * 0.8f))
            }
            sel?.let { b ->
                val k = visible.indexOf(b)
                val x = k * dx + dx / 2
                drawLine(Color.Gray, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                drawCircle(color, 5f, Offset(x, y(b.last)))
            }
            val top = measurer.measure(Format.decimal(hi, 1), style)
            drawText(top, topLeft = Offset(2f, 0f))
            val bottom = measurer.measure(Format.decimal(lo, 1), style)
            drawText(bottom, topLeft = Offset(2f, h - bottom.size.height))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            ChartLegend("$xLabel ${visible.first().from + 1}")
            ChartLegend(
                sel?.let {
                    val range = if (it.until - it.from > 1) "${it.from + 1}–${it.until}" else "${it.from + 1}"
                    "$xLabel $range: " + if (it.min == it.max) Format.decimal(it.last, 2) else "${Format.decimal(it.min, 2)} … ${Format.decimal(it.max, 2)} (último ${Format.decimal(it.last, 2)})"
                } ?: if (from > 0f || to < 1f) "zoom · doble toque para restablecer" else "",
            )
            ChartLegend("${visible.last().until}")
        }
    }
}

/** Histograma; las barras ≥ 0 en color de ganancia y las negativas en color de pérdida. */
@Composable
fun HistogramChart(edges: DoubleArray, counts: LongArray, description: String, signed: Boolean = true, color: Color = MaterialTheme.colorScheme.primary) {
    val oc = LocalOutcomeColors.current
    val maxCount = (counts.maxOrNull() ?: 1L).coerceAtLeast(1L)
    var selected by remember(counts) { mutableStateOf<Int?>(null) }
    Column {
        Canvas(
            Modifier.fillMaxWidth().height(170.dp).semantics { contentDescription = description }
                .pointerInput(counts) { detectTapGestures { o -> selected = ((o.x / size.width) * counts.size).toInt().coerceIn(0, counts.size - 1) } },
        ) {
            val w = size.width / counts.size
            for (i in counts.indices) {
                val h = size.height * 0.92f * counts[i] / maxCount
                val mid = (edges[i] + edges[i + 1]) / 2
                val c = if (!signed) color else if (mid >= 0) oc.gain else oc.loss
                drawRect(if (selected == i) c else c.copy(alpha = 0.85f), Offset(i * w + 1, size.height - h), Size(max(1f, w - 2), h))
            }
            val lo = edges.first(); val hi = edges.last()
            if (signed && lo < 0 && hi > 0) {
                val x = ((0 - lo) / (hi - lo) * size.width).toFloat()
                drawLine(Color.Gray, Offset(x, 0f), Offset(x, size.height), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            ChartLegend(Format.decimal(edges.first(), 1))
            ChartLegend(selected?.let { "[${Format.decimal(edges[it], 1)} ; ${Format.decimal(edges[it + 1], 1)}): ${counts[it]}" } ?: "")
            ChartLegend(Format.decimal(edges.last(), 1))
        }
    }
}

/** Distribución acumulada empírica (escalones). */
@Composable
fun CdfChart(points: List<Pair<Double, Double>>, description: String) {
    if (points.isEmpty()) return
    val color = MaterialTheme.colorScheme.primary
    val lo = points.first().first
    val hi = points.last().first.let { if (it == lo) lo + 1 else it }
    var selected by remember(points) { mutableStateOf<Pair<Double, Double>?>(null) }
    Column {
        Canvas(
            Modifier.fillMaxWidth().height(160.dp).semantics { contentDescription = description }
                .pointerInput(points) {
                    detectTapGestures { o ->
                        val x = lo + (hi - lo) * o.x / size.width
                        selected = points.lastOrNull { it.first <= x } ?: points.first()
                    }
                },
        ) {
            fun x(v: Double) = ((v - lo) / (hi - lo) * size.width).toFloat()
            fun y(p: Double) = (size.height * (1 - p)).toFloat()
            for (q in listOf(0.25, 0.5, 0.75)) drawLine(Color.Gray.copy(alpha = 0.3f), Offset(0f, y(q)), Offset(size.width, y(q)))
            if (lo < 0 && hi > 0) drawLine(Color.Gray, Offset(x(0.0), 0f), Offset(x(0.0), size.height), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
            val path = Path().apply { moveTo(x(lo), y(0.0)) }
            var prevP = 0.0
            for ((v, p) in points) { path.lineTo(x(v), y(prevP)); path.lineTo(x(v), y(p)); prevP = p }
            path.lineTo(size.width, y(prevP))
            drawPath(path, color, style = Stroke(width = 2.5f))
            selected?.let { drawCircle(color, 6f, Offset(x(it.first), y(it.second))) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            ChartLegend(Format.decimal(lo, 1))
            ChartLegend(selected?.let { "≤ ${Format.decimal(it.first, 2)}: ${Format.percent(it.second)}" } ?: "")
            ChartLegend(Format.decimal(hi, 1))
        }
    }
}

data class BarItem(val label: String, val value: Double, val color: Color? = null, val interval: Interval? = null, val valueText: String? = null)

/** Barras horizontales con etiqueta, valor e intervalo opcional (bigotes). */
@Composable
fun BarsChart(items: List<BarItem>, description: String, format: (Double) -> String = { Format.decimal(it, 2) }) {
    if (items.isEmpty()) return
    val base = MaterialTheme.colorScheme.primary
    val lo = min(0.0, items.minOf { it.interval?.lower ?: it.value })
    val hi = max(0.0, items.maxOf { it.interval?.upper ?: it.value }).let { if (it == lo) lo + 1 else it }
    Column(Modifier.semantics { contentDescription = description }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (it in items) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(it.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                Text(it.valueText ?: format(it.value), style = MaterialTheme.typography.bodySmall)
            }
            Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                fun x(v: Double) = ((v - lo) / (hi - lo) * size.width).toFloat()
                val x0 = x(0.0)
                val x1 = x(it.value)
                drawRect((it.color ?: base).copy(alpha = 0.85f), Offset(min(x0, x1), 2f), Size(max(1.5f, abs(x1 - x0)), size.height - 4f))
                it.interval?.let { iv ->
                    val cy = size.height / 2
                    drawLine(Color.DarkGray, Offset(x(iv.lower), cy), Offset(x(iv.upper), cy), strokeWidth = 2f)
                    drawLine(Color.DarkGray, Offset(x(iv.lower), 1f), Offset(x(iv.lower), size.height - 1f), strokeWidth = 2f)
                    drawLine(Color.DarkGray, Offset(x(iv.upper), 1f), Offset(x(iv.upper), size.height - 1f), strokeWidth = 2f)
                }
                if (lo < 0) drawLine(Color.Gray, Offset(x0, 0f), Offset(x0, size.height))
            }
        }
    }
}

/** Barras verticales por categoría (frecuencias por casilla o rachas) con línea esperada opcional. */
@Composable
fun ColumnsChart(values: List<Double>, colors: List<Color>, description: String, expected: List<Double>? = null, labels: List<String>? = null) {
    if (values.isEmpty()) return
    val top = max(values.max(), expected?.maxOrNull() ?: 0.0).let { if (it <= 0) 1.0 else it * 1.05 }
    var selected by remember(values) { mutableStateOf<Int?>(null) }
    Column {
        Canvas(
            Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = description }
                .pointerInput(values) { detectTapGestures { o -> selected = ((o.x / size.width) * values.size).toInt().coerceIn(0, values.size - 1) } },
        ) {
            val w = size.width / values.size
            for (i in values.indices) {
                val h = (size.height * values[i] / top).toFloat()
                drawRect(colors[i % colors.size], Offset(i * w + 0.5f, size.height - h), Size(max(1f, w - 1f), h))
                expected?.getOrNull(i)?.let { e ->
                    val y = (size.height - size.height * e / top).toFloat()
                    drawLine(Color(0xFFFFB300), Offset(i * w, y), Offset((i + 1) * w, y), strokeWidth = 3f)
                }
            }
            selected?.let { drawRect(Color.Gray.copy(alpha = 0.25f), Offset(it * w, 0f), Size(w, size.height)) }
        }
        val sel = selected
        ChartLegend(if (sel != null) "${labels?.getOrNull(sel) ?: (sel + 1)}: ${Format.decimal(values[sel], 0)}" + (expected?.getOrNull(sel)?.let { " (esperado ${Format.decimal(it, 1)})" } ?: "") else "Toque una barra para ver su valor.")
    }
}

/** Correlograma: barras alrededor de cero y banda de ±[band] (independencia aproximada al 95 %). */
@Composable
fun CorrelogramChart(values: DoubleArray, band: Double, description: String) {
    if (values.isEmpty()) return
    val color = MaterialTheme.colorScheme.primary
    val oc = LocalOutcomeColors.current
    val top = max(values.maxOf { abs(it) }, band * 1.5).coerceAtLeast(1e-9)
    var selected by remember(values) { mutableStateOf<Int?>(null) }
    Column {
        Canvas(
            Modifier.fillMaxWidth().height(130.dp).semantics { contentDescription = description }
                .pointerInput(values) { detectTapGestures { o -> selected = ((o.x / size.width) * values.size).toInt().coerceIn(0, values.size - 1) } },
        ) {
            val mid = size.height / 2
            fun y(v: Double) = (mid - v / top * mid * 0.95).toFloat()
            val w = size.width / values.size
            drawLine(Color.Gray, Offset(0f, mid), Offset(size.width, mid))
            for (b in listOf(band, -band)) drawLine(Color(0xFFFFB300), Offset(0f, y(b)), Offset(size.width, y(b)), strokeWidth = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
            for (i in values.indices) {
                val c = if (abs(values[i]) > band) oc.loss else color
                val y1 = y(values[i])
                drawRect(c, Offset(i * w + w * 0.2f, min(mid, y1)), Size(w * 0.6f, abs(y1 - mid).coerceAtLeast(1f)))
            }
        }
        val s = selected
        ChartLegend(if (s != null) "Retardo ${s + 1}: r = ${Format.decimal(values[s], 4)}" else "Retardos 1–${values.size}. Línea discontinua: ±${Format.decimal(band, 4)}.")
    }
}
