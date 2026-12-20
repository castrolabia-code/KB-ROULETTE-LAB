package com.castrolabs.kbrl.math

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Importe monetario en punto fijo: un entero de 64 bits que cuenta micro-unidades (10⁻⁶).
 *
 * - Toda suma, resta y multiplicación es exacta y verifica desbordamiento (lanza [ArithmeticException]).
 * - Las monedas configurables admiten hasta 4 decimales; así, cualquier importe válido es múltiplo de
 *   100 micro-unidades y su mitad (La Partage) sigue siendo exacta.
 * - Nunca se redondea de forma implícita: los redondeos (p. ej. progresiones porcentuales) son explícitos
 *   mediante [roundToStep].
 *
 * Rango: ±9,22 × 10¹² unidades.
 */
@JvmInline
public value class Money(public val micros: Long) : Comparable<Money> {

    public operator fun plus(other: Money): Money = Money(Math.addExact(micros, other.micros))
    public operator fun minus(other: Money): Money = Money(Math.subtractExact(micros, other.micros))
    public operator fun times(factor: Long): Money = Money(Math.multiplyExact(micros, factor))
    public operator fun times(factor: Int): Money = times(factor.toLong())
    public operator fun unaryMinus(): Money = Money(Math.negateExact(micros))

    /** Mitad exacta; lanza [ArithmeticException] si el importe no es divisible sin resto. */
    public fun half(): Money {
        if (micros % 2L != 0L) throw ArithmeticException("La mitad de $this no es representable exactamente")
        return Money(micros / 2L)
    }

    public val isZero: Boolean get() = micros == 0L
    public val isNegative: Boolean get() = micros < 0L
    public val isPositive: Boolean get() = micros > 0L

    override fun compareTo(other: Money): Int = micros.compareTo(other.micros)

    public fun toBigDecimal(): BigDecimal = BigDecimal.valueOf(micros, SCALE_DIGITS).stripTrailingZeros()

    public fun toRational(): Rational = Rational.of(micros, SCALE)

    /** Redondea explícitamente a un múltiplo de [step] (p. ej. la ficha mínima). */
    public fun roundToStep(step: Money, mode: RoundingMode): Money {
        require(step.isPositive) { "El paso de redondeo debe ser positivo" }
        val q = BigDecimal.valueOf(micros).divide(BigDecimal.valueOf(step.micros), 0, mode).longValueExact()
        return Money(Math.multiplyExact(q, step.micros))
    }

    /** Verdadero si el importe es múltiplo exacto de 10^-[decimals]. */
    public fun fitsDecimals(decimals: Int): Boolean {
        require(decimals in 0..SCALE_DIGITS)
        return micros % pow10(SCALE_DIGITS - decimals) == 0L
    }

    override fun toString(): String = toBigDecimal().toPlainString()

    public companion object {
        public const val SCALE_DIGITS: Int = 6
        public const val SCALE: Long = 1_000_000L
        public val ZERO: Money = Money(0L)

        public fun ofUnits(units: Long): Money = Money(Math.multiplyExact(units, SCALE))
        public fun ofUnits(units: Int): Money = ofUnits(units.toLong())

        /** Convierte un decimal exacto; rechaza más de 6 decimales en vez de redondear. */
        public fun of(value: BigDecimal): Money {
            val scaled = value.movePointRight(SCALE_DIGITS)
            return try {
                Money(scaled.setScale(0, RoundingMode.UNNECESSARY).longValueExact())
            } catch (e: ArithmeticException) {
                throw ArithmeticException("Importe no representable exactamente: ${value.toPlainString()}")
            }
        }

        public fun parse(text: String): Money = of(BigDecimal(text.trim()))

        internal fun pow10(n: Int): Long {
            var r = 1L
            repeat(n) { r *= 10L }
            return r
        }
    }
}

public fun Iterable<Money>.sumMoney(): Money = fold(Money.ZERO) { acc, m -> acc + m }
