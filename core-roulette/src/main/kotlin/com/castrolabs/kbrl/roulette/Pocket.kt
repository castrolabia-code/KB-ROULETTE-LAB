package com.castrolabs.kbrl.roulette

/**
 * Casilla de la ruleta. Índices: 0..36 para los números y 37 para el doble cero ("00").
 * Mantener 0 y 00 como casillas distintas es imprescindible en la ruleta americana y en las importaciones.
 */
@JvmInline
public value class Pocket(public val index: Int) : Comparable<Pocket> {
    init {
        require(index in 0..DOUBLE_ZERO_INDEX) { "Índice de casilla inválido: $index" }
    }

    public val isZero: Boolean get() = index == 0 || index == DOUBLE_ZERO_INDEX
    public val isDoubleZero: Boolean get() = index == DOUBLE_ZERO_INDEX

    /** Número del paño 1..36, o null para 0 y 00. */
    public val number: Int? get() = if (isZero) null else index

    public val label: String get() = if (isDoubleZero) "00" else index.toString()

    public val color: PocketColor
        get() = when {
            isZero -> PocketColor.GREEN
            index in RED_NUMBERS -> PocketColor.RED
            else -> PocketColor.BLACK
        }

    /** Orden del paño: 0, 00, 1, 2, …, 36. */
    override fun compareTo(other: Pocket): Int = layoutRank.compareTo(other.layoutRank)

    private val layoutRank: Int get() = when (index) { 0 -> 0; DOUBLE_ZERO_INDEX -> 1; else -> index + 1 }
    override fun toString(): String = label

    public companion object {
        public const val DOUBLE_ZERO_INDEX: Int = 37
        public val ZERO: Pocket = Pocket(0)
        public val DOUBLE_ZERO: Pocket = Pocket(DOUBLE_ZERO_INDEX)

        /** Números rojos reglamentarios (iguales en los cilindros europeo y americano). */
        public val RED_NUMBERS: Set<Int> =
            setOf(1, 3, 5, 7, 9, 12, 14, 16, 18, 19, 21, 23, 25, 27, 30, 32, 34, 36)

        public fun of(number: Int): Pocket {
            require(number in 0..36) { "Número fuera de rango: $number (use DOUBLE_ZERO para 00)" }
            return Pocket(number)
        }

        /** Acepta "0", "00" y "1".."36" sin ceros a la izquierda. Devuelve null si el texto no es válido. */
        public fun parseOrNull(text: String): Pocket? {
            val t = text.trim()
            if (t == "00") return DOUBLE_ZERO
            if (t == "0") return ZERO
            if (t.isEmpty() || t.length > 2 || t[0] == '0' || !t.all { it in '0'..'9' }) return null
            val n = t.toInt()
            return if (n in 1..36) Pocket(n) else null
        }
    }
}

public enum class PocketColor { GREEN, RED, BLACK }
