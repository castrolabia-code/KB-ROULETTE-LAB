package com.castrolabs.kbrl.roulette

/**
 * Punto del paño en coordenadas abstractas, independientes del estilo visual.
 *
 * Cuadrícula numérica: la casilla del número n ocupa el rectángulo [c, c+1] × [r, r+1] con
 * c = (n − 1) / 3 (columna del paño, 0..11) y r = (n − 1) % 3 (fila 0 = 1, 4, 7…; fila 2 = 3, 6, 9…).
 * La zona del cero ocupa x ∈ [−1, 0]. Las apuestas exteriores se ubican fuera de la cuadrícula.
 * Ambos paños (clásico y minimalista) dibujan a partir de estas mismas coordenadas.
 */
public data class LayoutPoint(val x: Double, val y: Double)

/**
 * Posición de apuesta reglamentaria: tipo, números cubiertos y punto geométrico donde se coloca la ficha.
 * Dos posiciones son iguales si tienen el mismo [id]. Solo [BetCatalog] crea instancias.
 */
public class BetSpot internal constructor(
    public val type: BetType,
    pockets: Collection<Pocket>,
    public val anchor: LayoutPoint,
    key: String? = null,
) {
    public val pockets: Set<Pocket> = pockets.sorted().toCollection(LinkedHashSet())
    public val id: String = type.name + ":" + (key ?: this.pockets.joinToString("-") { it.label })

    init {
        require(this.pockets.size == type.coverage) {
            "$type debe cubrir ${type.coverage} casillas, cubre ${this.pockets.size}"
        }
    }

    public fun covers(pocket: Pocket): Boolean = pocket in pockets

    public val displayName: String
        get() = if (type.isOutside) "${type.displayName}${outsideSuffix()}" else "${type.displayName} ${pockets.joinToString("-")}"

    private fun outsideSuffix(): String = when (type) {
        BetType.DOZEN, BetType.COLUMN -> " " + id.substringAfter(':')
        else -> ""
    }

    override fun equals(other: Any?): Boolean = other is BetSpot && other.id == id
    override fun hashCode(): Int = id.hashCode()
    override fun toString(): String = id
}
