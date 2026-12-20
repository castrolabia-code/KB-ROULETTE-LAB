package com.castrolabs.kbrl.roulette

/**
 * Tipo de cilindro. El orden físico (sentido horario empezando por el cero) es distinto
 * del orden numérico del paño y se usa para sectores, vecinos y la ruleta visual 2D.
 */
public enum class WheelKind(private val orderLabels: List<String>) {
    /** Cilindro de un cero (ruleta europea y francesa): 37 casillas. */
    SINGLE_ZERO(
        listOf(
            "0", "32", "15", "19", "4", "21", "2", "25", "17", "34", "6", "27", "13", "36", "11", "30", "8", "23", "10",
            "5", "24", "16", "33", "1", "20", "14", "31", "9", "22", "18", "29", "7", "28", "12", "35", "3", "26",
        ),
    ),

    /** Cilindro de doble cero (ruleta americana): 38 casillas. */
    DOUBLE_ZERO(
        listOf(
            "0", "28", "9", "26", "30", "11", "7", "20", "32", "17", "5", "22", "34", "15", "3", "24", "36", "13", "1",
            "00", "27", "10", "25", "29", "12", "8", "19", "31", "18", "6", "21", "33", "16", "4", "23", "35", "14", "2",
        ),
    ),
    ;

    /** Casillas en orden físico del cilindro. */
    public val physicalOrder: List<Pocket> by lazy { orderLabels.map { Pocket.parseOrNull(it)!! } }

    /** Casillas en orden del paño: 0, (00), 1..36. */
    public val pockets: List<Pocket> by lazy {
        buildList {
            add(Pocket.ZERO)
            if (this@WheelKind == DOUBLE_ZERO) add(Pocket.DOUBLE_ZERO)
            for (n in 1..36) add(Pocket(n))
        }
    }

    public val size: Int get() = orderLabels.size

    public val zeroPockets: List<Pocket> get() = pockets.filter { it.isZero }

    public fun contains(pocket: Pocket): Boolean = pocket != Pocket.DOUBLE_ZERO || this == DOUBLE_ZERO

    /** Posición de la casilla en el cilindro (0 = cero). */
    public fun wheelPosition(pocket: Pocket): Int {
        val i = physicalOrder.indexOf(pocket)
        require(i >= 0) { "La casilla $pocket no pertenece al cilindro $this" }
        return i
    }

    /** La casilla y sus [radius] vecinas a cada lado en el cilindro ("vecinos de un número"). */
    public fun neighbours(pocket: Pocket, radius: Int): List<Pocket> {
        require(radius in 0..(size - 1) / 2) { "Radio de vecinos inválido: $radius" }
        val p = wheelPosition(pocket)
        return (-radius..radius).map { physicalOrder[Math.floorMod(p + it, size)] }
    }

    /** Arco del cilindro desde [from] hasta [to], ambos incluidos, en sentido horario. */
    public fun arc(from: Pocket, to: Pocket): List<Pocket> {
        val a = wheelPosition(from)
        val b = wheelPosition(to)
        val len = Math.floorMod(b - a, size) + 1
        return (0 until len).map { physicalOrder[(a + it) % size] }
    }
}
