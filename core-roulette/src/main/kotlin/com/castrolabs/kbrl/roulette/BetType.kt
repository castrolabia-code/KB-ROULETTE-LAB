package com.castrolabs.kbrl.roulette

/**
 * Tipos de apuesta con su pago neto convencional (X:1). La devolución bruta de una apuesta
 * ganadora es `importe × (netOdds + 1)`.
 */
public enum class BetType(
    public val netOdds: Int,
    public val coverage: Int,
    public val displayName: String,
    public val isOutside: Boolean = false,
    public val isEvenMoney: Boolean = false,
) {
    STRAIGHT(35, 1, "Pleno"),
    SPLIT(17, 2, "Caballo"),
    STREET(11, 3, "Calle"),

    /** Tres números con cero (0-1-2, 0-2-3; en doble cero también 0-00-2 y 00-2-3). Paga como calle. */
    TRIO(11, 3, "Trío con cero"),
    CORNER(8, 4, "Cuadro"),

    /** 0-1-2-3 en cilindro de un cero. Paga como cuadro. */
    FIRST_FOUR(8, 4, "Primeros cuatro"),

    /** 0-00-1-2-3 en cilindro de doble cero. Excepción: paga 6:1 (no 36/5 − 1). */
    TOP_LINE(6, 5, "Cinco números"),
    SIX_LINE(5, 6, "Seisena"),
    DOZEN(2, 12, "Docena", isOutside = true),
    COLUMN(2, 12, "Columna", isOutside = true),
    RED(1, 18, "Rojo", isOutside = true, isEvenMoney = true),
    BLACK(1, 18, "Negro", isOutside = true, isEvenMoney = true),
    EVEN(1, 18, "Par", isOutside = true, isEvenMoney = true),
    ODD(1, 18, "Impar", isOutside = true, isEvenMoney = true),
    LOW(1, 18, "Primera mitad (1-18)", isOutside = true, isEvenMoney = true),
    HIGH(1, 18, "Segunda mitad (19-36)", isOutside = true, isEvenMoney = true),
}
