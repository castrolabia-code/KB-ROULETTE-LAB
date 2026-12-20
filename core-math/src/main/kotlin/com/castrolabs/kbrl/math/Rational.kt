package com.castrolabs.kbrl.math

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext

/**
 * Número racional exacto, siempre normalizado (denominador positivo, fracción irreducible).
 *
 * Se usa para probabilidades, valores esperados y varianzas analíticas: nunca se redondea.
 * La conversión a [Double] solo debe usarse para presentación o para magnitudes irracionales
 * (por ejemplo, la desviación estándar).
 */
public class Rational private constructor(
    public val numerator: BigInteger,
    public val denominator: BigInteger,
) : Comparable<Rational> {

    public operator fun plus(other: Rational): Rational =
        of(numerator * other.denominator + other.numerator * denominator, denominator * other.denominator)

    public operator fun minus(other: Rational): Rational =
        of(numerator * other.denominator - other.numerator * denominator, denominator * other.denominator)

    public operator fun times(other: Rational): Rational =
        of(numerator * other.numerator, denominator * other.denominator)

    public operator fun times(other: Long): Rational = of(numerator * BigInteger.valueOf(other), denominator)

    public operator fun div(other: Rational): Rational {
        if (other.numerator.signum() == 0) throw ArithmeticException("División por cero")
        return of(numerator * other.denominator, denominator * other.numerator)
    }

    public operator fun div(other: Long): Rational = div(of(other))

    public operator fun unaryMinus(): Rational = Rational(numerator.negate(), denominator)

    public fun abs(): Rational = if (numerator.signum() < 0) -this else this

    public fun signum(): Int = numerator.signum()

    public val isZero: Boolean get() = numerator.signum() == 0

    public fun toDouble(): Double =
        BigDecimal(numerator).divide(BigDecimal(denominator), MathContext.DECIMAL64).toDouble()

    public fun toBigDecimal(mc: MathContext = MathContext.DECIMAL128): BigDecimal =
        BigDecimal(numerator).divide(BigDecimal(denominator), mc)

    override fun compareTo(other: Rational): Int =
        (numerator * other.denominator).compareTo(other.numerator * denominator)

    override fun equals(other: Any?): Boolean =
        other is Rational && numerator == other.numerator && denominator == other.denominator

    override fun hashCode(): Int = 31 * numerator.hashCode() + denominator.hashCode()

    override fun toString(): String = if (denominator == BigInteger.ONE) "$numerator" else "$numerator/$denominator"

    public companion object {
        public val ZERO: Rational = Rational(BigInteger.ZERO, BigInteger.ONE)
        public val ONE: Rational = Rational(BigInteger.ONE, BigInteger.ONE)

        public fun of(numerator: Long, denominator: Long = 1L): Rational =
            of(BigInteger.valueOf(numerator), BigInteger.valueOf(denominator))

        public fun of(numerator: BigInteger, denominator: BigInteger = BigInteger.ONE): Rational {
            if (denominator.signum() == 0) throw ArithmeticException("Denominador cero")
            var n = numerator
            var d = denominator
            if (d.signum() < 0) {
                n = n.negate(); d = d.negate()
            }
            val g = n.gcd(d)
            if (g != BigInteger.ONE && g.signum() != 0) {
                n /= g; d /= g
            }
            if (n.signum() == 0) d = BigInteger.ONE
            return Rational(n, d)
        }

        /** Convierte un decimal exacto (sin pérdida). */
        public fun of(value: BigDecimal): Rational =
            if (value.scale() <= 0) of(value.toBigIntegerExact())
            else of(value.unscaledValue(), BigInteger.TEN.pow(value.scale()))

        /** Interpreta textos como "18/37", "-1/74", "3" o "0.25". */
        public fun parse(text: String): Rational {
            val t = text.trim()
            val slash = t.indexOf('/')
            return if (slash >= 0) of(BigInteger(t.substring(0, slash).trim()), BigInteger(t.substring(slash + 1).trim()))
            else of(BigDecimal(t))
        }
    }
}

public fun Iterable<Rational>.sumRational(): Rational = fold(Rational.ZERO) { acc, r -> acc + r }
