package com.castrolabs.kbrl.app.table

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.castrolabs.kbrl.app.settings.TableStyle
import com.castrolabs.kbrl.app.ui.Brand
import com.castrolabs.kbrl.app.ui.Format
import com.castrolabs.kbrl.app.ui.LocalOutcomeColors
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.BetSpot
import com.castrolabs.kbrl.roulette.BetType
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.PocketColor
import com.castrolabs.kbrl.roulette.PocketRow
import com.castrolabs.kbrl.roulette.table.TableGeometry
import com.castrolabs.kbrl.roulette.table.TableOrientation
import com.castrolabs.kbrl.roulette.table.TableRegion

/** Estado de zoom y desplazamiento del paño. */
@Stable
class TableZoomState {
    var zoom by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)
    fun reset() { zoom = 1f; pan = Offset.Zero }
}

/** Colores de un estilo de paño. Es lo ÚNICO que diferencia el paño clásico del minimalista. */
private data class TablePalette(
    val felt: Color, val line: Color, val red: Color, val black: Color, val zero: Color,
    val numberText: (PocketColor) -> Color, val label: Color,
    val coveredFill: Color, val coveredBorder: Color, val selected: Color,
    val chipFill: Color, val chipEdge: Color, val chipText: Color, val filledCells: Boolean,
)

@Composable
private fun palette(style: TableStyle): TablePalette {
    val cs = MaterialTheme.colorScheme
    return when (style) {
        TableStyle.CLASSIC -> TablePalette(
            felt = Color(0xFF0B6623), line = Color(0xE6FFFFFF), red = Color(0xFFC0392B), black = Color(0xFF1C1C1C),
            zero = Color(0xFF138D3A), numberText = { Color.White }, label = Color.White,
            coveredFill = Color(0x30FFFFFF), coveredBorder = Brand.Gold, selected = Color(0xFFFFEB3B),
            chipFill = Brand.Gold, chipEdge = Color(0xFF7A5C12), chipText = Color(0xFF2B2000), filledCells = true,
        )
        TableStyle.MINIMAL -> TablePalette(
            felt = cs.surface, line = cs.onSurface.copy(alpha = 0.28f), red = Brand.Red, black = cs.onSurface, zero = Brand.Green,
            numberText = { c -> when (c) { PocketColor.RED -> Brand.RedLight.takeIf { cs.surface.luminanceIsDark() } ?: Brand.Red; PocketColor.BLACK -> cs.onSurface; PocketColor.GREEN -> cs.primary } },
            label = cs.onSurface, coveredFill = cs.primary.copy(alpha = 0.22f), coveredBorder = cs.primary, selected = cs.secondary,
            chipFill = cs.primary, chipEdge = cs.primary, chipText = cs.onPrimary, filledCells = false,
        )
    }
}

private fun Color.luminanceIsDark(): Boolean = (0.299f * red + 0.587f * green + 0.114f * blue) < 0.5f

/**
 * Paño interactivo. Dibuja con la geometría compartida [TableGeometry]; el estilo solo cambia colores y
 * cantidad de información mostrada. [rows] (análisis exacto) permite resaltar ganadoras/perdedoras/retenidas
 * del número seleccionado y, en el estilo minimalista, mostrar el resultado neto de cada número.
 */
@Composable
fun TableCanvas(
    geometry: TableGeometry,
    layout: BetLayout,
    style: TableStyle,
    modifier: Modifier = Modifier,
    zoomState: TableZoomState = remember { TableZoomState() },
    forcedOrientation: TableOrientation? = null,
    selectedPocket: Pocket? = null,
    rows: Map<Pocket, PocketRow>? = null,
    onTap: (BetSpot?, Pocket?) -> Unit = { _, _ -> },
    onLongPress: (BetSpot) -> Unit = {},
) {
    val pal = palette(style)
    val outcome = LocalOutcomeColors.current
    val measurer = rememberTextMeasurer(cacheSize = 128)
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val orientation = forcedOrientation ?: if (hPx > wPx * 1.1f) TableOrientation.VERTICAL else TableOrientation.HORIZONTAL
        val viewport = TableViewport(geometry, orientation, wPx, hPx, zoomState.zoom, zoomState.pan)
        val currentViewport by rememberUpdatedState(viewport)
        val currentLayout by rememberUpdatedState(layout)
        val currentOnTap by rememberUpdatedState(onTap)
        val currentOnLong by rememberUpdatedState(onLongPress)

        Canvas(
            Modifier.matchParentSize()
                .testTag("table")
                .semantics { contentDescription = "Paño de ruleta con ${layout.bets.size} apuestas" }
                .pointerInput(geometry) {
                    detectTransformGestures { centroid, panChange, zoomChange, _ ->
                        val old = zoomState.zoom
                        val new = (old * zoomChange).coerceIn(1f, 5f)
                        var p = centroid - (centroid - zoomState.pan) * (new / old) + panChange
                        p = Offset(p.x.coerceIn(wPx - wPx * new, 0f), p.y.coerceIn(hPx - hPx * new, 0f))
                        zoomState.zoom = new
                        zoomState.pan = p
                    }
                }
                .pointerInput(geometry) {
                    detectTapGestures(
                        onTap = { tap ->
                            val p = currentViewport.tapToLayout(tap)
                            currentOnTap(geometry.spotAt(p), geometry.pocketAt(p))
                        },
                        onLongPress = { tap ->
                            val p = currentViewport.tapToLayout(tap)
                            val spot = geometry.spotAt(p)
                            if (spot != null && currentLayout.bets.containsKey(spot)) currentOnLong(spot)
                        },
                    )
                },
        ) {
            withTransform({
                translate(zoomState.pan.x, zoomState.pan.y)
                scale(zoomState.zoom, zoomState.zoom, pivot = Offset.Zero)
            }) {
                drawTable(geometry, viewport, layout, style, pal, measurer, selectedPocket, rows, outcome.gain, outcome.loss, outcome.held)
            }
        }
    }
}

private fun DrawScope.drawTable(
    geometry: TableGeometry,
    vp: TableViewport,
    layout: BetLayout,
    style: TableStyle,
    pal: TablePalette,
    measurer: TextMeasurer,
    selected: Pocket?,
    rows: Map<Pocket, PocketRow>?,
    gain: Color,
    loss: Color,
    held: Color,
) {
    val cell = vp.cellPx
    val line = (cell * 0.025f).coerceAtLeast(1f)
    val covered = layout.coveredPockets
    val board = vp.rectPx(geometry.bounds)
    drawRoundRect(pal.felt, board.topLeft, board.size, CornerRadius(cell * 0.12f))

    // Casillas numéricas
    for (region in geometry.numberCells) {
        val r = vp.rectPx(region.rect).deflate(line / 2)
        val pocket = region.pocket
        if (pal.filledCells) {
            val fill = when (pocket.color) { PocketColor.RED -> pal.red; PocketColor.BLACK -> pal.black; PocketColor.GREEN -> pal.zero }
            drawRect(fill, r.topLeft, r.size)
        }
        if (pocket in covered) drawRect(pal.coveredFill, r.topLeft, r.size)
        drawRect(pal.line, r.topLeft, r.size, style = Stroke(line))
        if (pocket in covered && style == TableStyle.CLASSIC) drawRect(pal.coveredBorder, r.topLeft, r.size, style = Stroke(line * 2))
        val hasNet = style == TableStyle.MINIMAL && rows != null && !layout.isEmpty
        val numberCenter = if (hasNet) Offset(r.center.x, r.center.y - cell * 0.12f) else r.center
        drawCentered(measurer, pocket.label, numberCenter, (cell * 0.36f), pal.numberText(pocket.color), bold = true)
        if (hasNet) {
            val net = rows!![pocket]?.immediateNet
            if (net != null) {
                val sign = if (net.isPositive) "+" else if (net.isNegative) Format.MINUS else "±"
                val text = sign + Format.chipLabel(if (net.isNegative) -net else net)
                drawCentered(measurer, text, Offset(r.center.x, r.center.y + cell * 0.22f), cell * 0.19f, if (net.isPositive) gain else if (net.isNegative) loss else pal.label)
            }
        }
        if (pocket == selected) drawRect(pal.selected, r.topLeft, r.size, style = Stroke(line * 4))
    }

    // Recuadros exteriores
    for (box in geometry.outsideBoxes) {
        val r = vp.rectPx(box.rect).deflate(line / 2)
        val isCovered = layout.bets.containsKey(box.spot)
        if (isCovered) drawRect(pal.coveredFill, r.topLeft, r.size)
        drawRect(pal.line, r.topLeft, r.size, style = Stroke(line))
        drawOutsideLabel(box, r, vp.labelPx(box, isCovered), cell, pal, style, measurer)
    }

    // Fichas
    val settlement = selected?.let { rows?.get(it) }
    for ((spot, amount) in layout.bets) {
        val c = vp.chipPx(spot)
        // El minimalista usa fichas más pequeñas para dejar visibles los números; la posición es la misma.
        val radius = cell * (if (style == TableStyle.MINIMAL) 0.2f else if (spot.type.isOutside) 0.3f else 0.27f)
        val ring: Color? = settlement?.let {
            when (spot) {
                in it.winning -> gain
                in it.imprisoned, in it.halfReturned -> held
                else -> null
            }
        }
        val dim = settlement != null && ring == null
        val alpha = if (dim) 0.35f else 1f
        drawCircle(pal.chipFill.copy(alpha = alpha), radius, c)
        if (style == TableStyle.CLASSIC) {
            drawCircle(pal.chipEdge.copy(alpha = alpha), radius, c, style = Stroke(radius * 0.18f))
            drawCircle(Color.White.copy(alpha = 0.8f * alpha), radius * 0.78f, c,
                style = Stroke(radius * 0.12f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(radius * 0.35f, radius * 0.25f))))
        }
        ring?.let { drawCircle(it, radius * 1.18f, c, style = Stroke(radius * 0.22f)) }
        drawCentered(measurer, Format.chipLabel(amount), c, radius * 0.75f, pal.chipText.copy(alpha = alpha), bold = true)
    }
}

private fun DrawScope.drawOutsideLabel(box: TableRegion.OutsideBox, r: Rect, center: Offset, cell: Float, pal: TablePalette, style: TableStyle, measurer: TextMeasurer) {
    val key = box.spot.id.substringAfter(':')
    val size = cell * 0.3f
    when (box.spot.type) {
        BetType.RED, BetType.BLACK -> if (style == TableStyle.CLASSIC) {
            val w = minOf(r.width, r.height) * 0.36f
            val c = center
            val path = Path().apply {
                moveTo(c.x, c.y - w * 0.6f); lineTo(c.x + w, c.y); lineTo(c.x, c.y + w * 0.6f); lineTo(c.x - w, c.y); close()
            }
            drawPath(path, if (box.spot.type == BetType.RED) pal.red else pal.black)
            drawPath(path, pal.line, style = Stroke(cell * 0.02f))
        } else {
            drawCentered(measurer, if (box.spot.type == BetType.RED) "ROJO" else "NEGRO", center, size * 0.85f,
                if (box.spot.type == BetType.RED) pal.red else pal.label, bold = true)
        }
        BetType.DOZEN -> drawCentered(measurer, "${key}ª 12", center, size, pal.label, bold = true)
        BetType.COLUMN -> drawCentered(measurer, "2:1", center, size, pal.label, bold = true)
        BetType.LOW -> drawCentered(measurer, "1-18", center, size, pal.label)
        BetType.HIGH -> drawCentered(measurer, "19-36", center, size, pal.label)
        BetType.EVEN -> drawCentered(measurer, "PAR", center, size, pal.label)
        BetType.ODD -> drawCentered(measurer, "IMPAR", center, size, pal.label)
        else -> Unit
    }
}

private fun DrawScope.drawCentered(measurer: TextMeasurer, text: String, center: Offset, sizePx: Float, color: Color, bold: Boolean = false) {
    val style = TextStyle(color = color, fontSize = (sizePx / density / fontScale).sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
    val result = measurer.measure(text, style)
    drawText(result, topLeft = Offset(center.x - result.size.width / 2f, center.y - result.size.height / 2f))
}


/**
 * Exportación del paño a PNG (sección 21) con exactamente el mismo dibujo que la pantalla, sin zoom y en horizontal.
 * Devuelve una función que genera la imagen de una distribución.
 */
@Composable
fun rememberTablePngRenderer(geometry: TableGeometry, style: TableStyle): (BetLayout) -> ByteArray {
    val pal = palette(style)
    val outcome = LocalOutcomeColors.current
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val density = LocalDensity.current
    return remember(geometry, style, pal, outcome, measurer, density) {
        { layout -> renderTablePng(geometry, layout, style, pal, measurer, outcome.gain, outcome.loss, outcome.held, density) }
    }
}

private fun renderTablePng(
    geometry: TableGeometry, layout: BetLayout, style: TableStyle, pal: TablePalette, measurer: TextMeasurer,
    gain: Color, loss: Color, held: Color, density: androidx.compose.ui.unit.Density,
): ByteArray {
    val orientation = TableOrientation.HORIZONTAL
    val units = geometry.screenSize(orientation)
    val width = 2000
    val cell = width / units.first.toFloat()
    val height = (units.second.toFloat() * cell).toInt() + 2
    val bitmap = androidx.compose.ui.graphics.ImageBitmap(width, height)
    val canvas = androidx.compose.ui.graphics.Canvas(bitmap)
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(density, androidx.compose.ui.unit.LayoutDirection.Ltr, canvas,
        androidx.compose.ui.geometry.Size(width.toFloat(), height.toFloat())) {
        drawRect(pal.felt)
        drawTable(geometry, TableViewport(geometry, orientation, width.toFloat(), height.toFloat()), layout, style, pal, measurer, null, null, gain, loss, held)
    }
    val png = bitmap.asAndroidBitmap()
    return java.io.ByteArrayOutputStream().also { png.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
}
