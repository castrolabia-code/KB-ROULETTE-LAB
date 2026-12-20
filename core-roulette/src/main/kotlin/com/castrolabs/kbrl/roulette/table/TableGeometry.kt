package com.castrolabs.kbrl.roulette.table

import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetSpot
import com.castrolabs.kbrl.roulette.BetType
import com.castrolabs.kbrl.roulette.LayoutPoint
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.WheelKind
import kotlin.math.hypot

/** Rectángulo en coordenadas abstractas del paño. */
public data class LayoutRect(val left: Double, val bottom: Double, val right: Double, val top: Double) {
    init {
        require(right > left && top > bottom) { "Rectángulo degenerado" }
    }

    val width: Double get() = right - left
    val height: Double get() = top - bottom
    val center: LayoutPoint get() = LayoutPoint((left + right) / 2, (bottom + top) / 2)
    public operator fun contains(p: LayoutPoint): Boolean = p.x in left..right && p.y in bottom..top
}

/** Zona dibujable del paño: casilla numérica o recuadro de apuesta exterior. */
public sealed interface TableRegion {
    public val rect: LayoutRect

    /** Casilla de un número (incluidos 0 y 00). */
    public data class NumberCell(val pocket: Pocket, override val rect: LayoutRect) : TableRegion

    /** Recuadro de una apuesta exterior (docena, columna o sencilla). */
    public data class OutsideBox(val spot: BetSpot, override val rect: LayoutRect) : TableRegion
}

/** Orientación del paño en pantalla. */
public enum class TableOrientation {
    /** Números en tres filas de izquierda a derecha (pantallas apaisadas). */
    HORIZONTAL,

    /** Números en tres columnas de arriba abajo, cero arriba (pantallas verticales). */
    VERTICAL,
}

/** Punto en pantalla, en unidades de celda (multiplicar por el tamaño de celda en píxeles). */
public data class ScreenPoint(val x: Double, val y: Double)

/**
 * Geometría del paño compartida por TODOS los estilos visuales (clásico y minimalista):
 * zonas, posiciones de las fichas, transformación a pantalla y detección de toques.
 * El estilo visual no forma parte de esta clase: por construcción, ambos paños colocan las
 * fichas en el mismo lugar e interpretan un toque como la misma apuesta.
 */
public class TableGeometry(public val catalog: BetCatalog) {

    public val wheel: WheelKind get() = catalog.wheel

    /** Límites del paño completo en coordenadas abstractas. */
    public val bounds: LayoutRect = LayoutRect(-1.0, -2.0, 13.0, 3.0)

    public val regions: List<TableRegion> = buildRegions()

    public val numberCells: List<TableRegion.NumberCell> = regions.filterIsInstance<TableRegion.NumberCell>()
    public val outsideBoxes: List<TableRegion.OutsideBox> = regions.filterIsInstance<TableRegion.OutsideBox>()

    private val insideSpots: List<BetSpot> = catalog.spots.filterNot { it.type.isOutside }

    /** Tamaño del paño en unidades de celda para una orientación (ancho, alto). */
    public fun screenSize(orientation: TableOrientation): Pair<Double, Double> = when (orientation) {
        TableOrientation.HORIZONTAL -> bounds.width to bounds.height
        TableOrientation.VERTICAL -> bounds.height to bounds.width
    }

    public fun toScreen(p: LayoutPoint, orientation: TableOrientation): ScreenPoint = when (orientation) {
        TableOrientation.HORIZONTAL -> ScreenPoint(p.x - bounds.left, bounds.top - p.y)
        TableOrientation.VERTICAL -> ScreenPoint(p.y - bounds.bottom, p.x - bounds.left)
    }

    public fun fromScreen(s: ScreenPoint, orientation: TableOrientation): LayoutPoint = when (orientation) {
        TableOrientation.HORIZONTAL -> LayoutPoint(s.x + bounds.left, bounds.top - s.y)
        TableOrientation.VERTICAL -> LayoutPoint(s.y + bounds.left, s.x + bounds.bottom)
    }

    /** Rectángulo en pantalla (izquierda, arriba, derecha, abajo) en unidades de celda. */
    public fun screenRect(r: LayoutRect, orientation: TableOrientation): DoubleArray {
        val a = toScreen(LayoutPoint(r.left, r.bottom), orientation)
        val b = toScreen(LayoutPoint(r.right, r.top), orientation)
        return doubleArrayOf(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y))
    }

    /** Casilla numérica en un punto, o null. */
    public fun pocketAt(p: LayoutPoint): Pocket? = numberCells.firstOrNull { p in it.rect }?.pocket

    /**
     * Apuesta correspondiente a un toque en [p]. Las intersecciones y bordes (caballos, cuadros, calles,
     * seisenas, tríos) tienen prioridad si el toque está a menos de [snapRadius] celdas de su punto;
     * si no, se elige el pleno de la casilla tocada o el recuadro exterior.
     */
    public fun spotAt(p: LayoutPoint, snapRadius: Double = DEFAULT_SNAP_RADIUS): BetSpot? {
        if (p !in bounds) return null
        val snapped = insideSpots
            .filter { it.type != BetType.STRAIGHT }
            .map { it to hypot(it.anchor.x - p.x, it.anchor.y - p.y) }
            .filter { it.second <= snapRadius }
            .minByOrNull { it.second }
        if (snapped != null) return snapped.first
        pocketAt(p)?.let { return catalog.straight(it) }
        return outsideBoxes.firstOrNull { p in it.rect }?.spot
    }

    /** Punto donde se dibuja la ficha de una apuesta. Exteriores: centro de su recuadro. */
    public fun chipPoint(spot: BetSpot): LayoutPoint =
        if (spot.type.isOutside) outsideBoxes.first { it.spot == spot }.rect.center else spot.anchor

    private fun buildRegions(): List<TableRegion> = buildList {
        if (wheel == WheelKind.SINGLE_ZERO) {
            add(TableRegion.NumberCell(Pocket.ZERO, LayoutRect(-1.0, 0.0, 0.0, 3.0)))
        } else {
            add(TableRegion.NumberCell(Pocket.ZERO, LayoutRect(-1.0, 0.0, 0.0, 1.5)))
            add(TableRegion.NumberCell(Pocket.DOUBLE_ZERO, LayoutRect(-1.0, 1.5, 0.0, 3.0)))
        }
        for (n in 1..36) {
            val c = (n - 1) / 3
            val r = (n - 1) % 3
            add(TableRegion.NumberCell(Pocket.of(n), LayoutRect(c.toDouble(), r.toDouble(), c + 1.0, r + 1.0)))
        }
        for (k in 1..3) add(TableRegion.OutsideBox(catalog.dozen(k), LayoutRect(4.0 * (k - 1), -1.0, 4.0 * k, 0.0)))
        for (k in 1..3) add(TableRegion.OutsideBox(catalog.column(k), LayoutRect(12.0, k - 1.0, 13.0, k.toDouble())))
        listOf(BetType.LOW, BetType.EVEN, BetType.RED, BetType.BLACK, BetType.ODD, BetType.HIGH).forEachIndexed { i, t ->
            add(TableRegion.OutsideBox(catalog.outside(t), LayoutRect(2.0 * i, -2.0, 2.0 * i + 2, -1.0)))
        }
    }

    public companion object {
        public const val DEFAULT_SNAP_RADIUS: Double = 0.22

        private val cache = java.util.concurrent.ConcurrentHashMap<BetCatalog, TableGeometry>()
        public fun of(catalog: BetCatalog): TableGeometry = cache.getOrPut(catalog) { TableGeometry(catalog) }

    }
}
