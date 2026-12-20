package com.castrolabs.kbrl.app.table

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.castrolabs.kbrl.roulette.BetSpot
import com.castrolabs.kbrl.roulette.LayoutPoint
import com.castrolabs.kbrl.roulette.table.TableRegion
import com.castrolabs.kbrl.roulette.table.LayoutRect
import com.castrolabs.kbrl.roulette.table.ScreenPoint
import com.castrolabs.kbrl.roulette.table.TableGeometry
import com.castrolabs.kbrl.roulette.table.TableOrientation
import kotlin.math.min

/**
 * Transformación entre coordenadas abstractas del paño y píxeles. No depende del estilo visual:
 * los paños clásico y minimalista usan exactamente la misma instancia para dibujar y para interpretar toques.
 */
class TableViewport(
    val geometry: TableGeometry,
    val orientation: TableOrientation,
    val widthPx: Float,
    val heightPx: Float,
    val zoom: Float = 1f,
    val pan: Offset = Offset.Zero,
) {
    private val units = geometry.screenSize(orientation)
    val cellPx: Float = min(widthPx / units.first.toFloat(), heightPx / units.second.toFloat())
    private val originX = (widthPx - units.first.toFloat() * cellPx) / 2f
    private val originY = (heightPx - units.second.toFloat() * cellPx) / 2f

    /** Píxel (antes de aplicar zoom/desplazamiento) de un punto del paño. */
    fun toPx(p: LayoutPoint): Offset {
        val s = geometry.toScreen(p, orientation)
        return Offset(originX + s.x.toFloat() * cellPx, originY + s.y.toFloat() * cellPx)
    }

    fun rectPx(r: LayoutRect): Rect {
        val s = geometry.screenRect(r, orientation)
        return Rect(
            originX + s[0].toFloat() * cellPx, originY + s[1].toFloat() * cellPx,
            originX + s[2].toFloat() * cellPx, originY + s[3].toFloat() * cellPx,
        )
    }

    /**
     * Centro de dibujo de una ficha. Las apuestas interiores usan su punto geométrico exacto; en las exteriores
     * la ficha se desplaza dentro de su recuadro (a lo largo del lado mayor) para no tapar la etiqueta.
     * Es la misma función para ambos estilos.
     */
    fun chipPx(spot: BetSpot): Offset {
        val c = toPx(geometry.chipPoint(spot))
        if (!spot.type.isOutside) return c
        val r = rectPx(geometry.outsideBoxes.first { it.spot == spot }.rect)
        return if (r.width >= r.height) Offset(c.x + r.width * 0.3f, c.y) else Offset(c.x, c.y + r.height * 0.3f)
    }

    /** Centro de la etiqueta de un recuadro exterior (desplazado en sentido opuesto a la ficha si hay apuesta). */
    fun labelPx(box: TableRegion.OutsideBox, hasBet: Boolean): Offset {
        val r = rectPx(box.rect)
        if (!hasBet) return r.center
        return if (r.width >= r.height) Offset(r.center.x - r.width * 0.18f, r.center.y) else Offset(r.center.x, r.center.y - r.height * 0.18f)
    }

    /** Convierte un toque en pantalla (con zoom y desplazamiento) a coordenadas del paño. */
    fun tapToLayout(tap: Offset): LayoutPoint {
        val x = (tap.x - pan.x) / zoom
        val y = (tap.y - pan.y) / zoom
        return geometry.fromScreen(ScreenPoint(((x - originX) / cellPx).toDouble(), ((y - originY) / cellPx).toDouble()), orientation)
    }
}
