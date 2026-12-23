package com.castrolabs.kbrl.app.simulator

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.castrolabs.kbrl.app.ui.Brand
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.PocketColor
import com.castrolabs.kbrl.roulette.WheelKind

fun pocketColor(p: Pocket): Color = when (p.color) {
    PocketColor.GREEN -> Brand.Green
    PocketColor.RED -> Brand.Red
    PocketColor.BLACK -> Color(0xFF212121)
}

/**
 * Cilindro 2D con el orden físico real. El resultado lo decide el motor ANTES de animar: la animación solo
 * muestra una casilla ya elegida y nunca influye en ella. Con animaciones desactivadas el giro es inmediato.
 */
@Composable
fun WheelCanvas(
    wheel: WheelKind,
    result: Pocket?,
    spinId: Long,
    animate: Boolean,
    onSettled: () -> Unit,
    durationMillis: Int = 2600,
    modifier: Modifier = Modifier,
) {
    val order = wheel.physicalOrder
    val sector = 360f / order.size
    val rotation = remember(wheel) { Animatable(0f) }
    val measurer = rememberTextMeasurer()
    LaunchedEffect(spinId) {
        if (result == null || spinId == 0L) return@LaunchedEffect
        val i = order.indexOf(result)
        val current = rotation.value
        val mod = ((current + i * sector) % 360f + 360f) % 360f
        val target = current - mod - if (animate) 4 * 360f else 0f
        if (animate) rotation.animateTo(target, tween(durationMillis, easing = FastOutSlowInEasing)) else rotation.snapTo(target)
        onSettled()
    }
    Canvas(
        modifier.widthIn(max = 380.dp).fillMaxWidth().aspectRatio(1f).testTag("wheel")
            .semantics { contentDescription = "Ruleta 2D" + (result?.let { ", resultado $it" } ?: "") },
    ) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        rotate(rotation.value, c) {
            for ((i, p) in order.withIndex()) {
                drawArc(pocketColor(p), -90f - sector / 2 + i * sector, sector, useCenter = true,
                    topLeft = Offset(c.x - r, c.y - r), size = Size(2 * r, 2 * r))
            }
            for ((i, p) in order.withIndex()) {
                rotate(i * sector, c) {
                    val layout = measurer.measure(p.label, TextStyle(color = Color.White, fontSize = (r / 15f / density).sp, fontWeight = FontWeight.Bold))
                    drawText(layout, topLeft = Offset(c.x - layout.size.width / 2f, c.y - r * 0.95f))
                }
            }
            drawCircle(Color(0xFF5D4037), radius = r * 0.62f, center = c)
            drawCircle(Color(0xFF8D6E63), radius = r * 0.62f, center = c, style = Stroke(width = r * 0.03f))
            for (k in 0 until 4) rotate(k * 90f, c) {
                drawLine(Color(0xFFD7CCC8), Offset(c.x, c.y - r * 0.55f), Offset(c.x, c.y + r * 0.55f), strokeWidth = r * 0.03f)
            }
        }
        drawCircle(Color(0xFFD7CCC8), radius = r * 0.08f, center = c)
        // Indicador fijo (parte superior): la casilla bajo él es el resultado.
        val tri = Path().apply {
            moveTo(c.x - r * 0.06f, 0f); lineTo(c.x + r * 0.06f, 0f); lineTo(c.x, r * 0.12f); close()
        }
        drawPath(tri, Color(0xFFFFD54F))
        if (result != null) drawCircle(Color.White, radius = r * 0.035f, center = Offset(c.x, c.y - r * 0.73f))
    }
}
