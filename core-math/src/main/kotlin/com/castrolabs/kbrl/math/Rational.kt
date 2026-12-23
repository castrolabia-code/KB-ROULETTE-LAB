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
 *
 * Rendimiento: si numerador y denominador caben en 31 bits, las operaciones usan aritmética de [Long]
 * (los productos caben sin desbordar); si no, [BigInteger]. El resultado es idéntico en ambos caminos.
 */
public class Rational private constructor(
    public val numerator: BigInteger,
    public val denominator: BigInteger,
) : Comparable<Rational> {

    private val small: Boolean = numerator.bitLength() < 31 && denominator.bitLength() < 31
    private val n: Long = if (small) numerator.toLong() else 0L
    private val d: Long = if (small) denominator.toLong() else 0L

    public operator fun plus(other: Rational): Rational =
        if (small && other.small) ofLongs(n * other.d + other.n * d, d * other.d)
        else of(numerator * other.denominator + other.numerator * denominator, denominator * other.denominator)

    public operator fun minus(other: Rational): Rational =
        if (small && other.small) ofLongs(n * other.d - other.n * d, d * other.d)
        else of(numerator * other.denominator - other.numerator * denominator, denominator * other.denominator)

    public operator fun times(other: Rational): Rational =
        if (small && other.small) ofLongs(n * other.n, d * other.d)
        else of(numerator * other.numerator, denominator * other.denominator)

    public operator fun times(other: Long): Rational =
        if (small && other in -SMALL_LIMIT..SMALL_LIMIT) ofLongs(n * other, d) else of(numerator * BigInteger.valueOf(other), denominator)

    public operator fun div(other: Rational): Rational {
        if (other.numerator.signum() == 0) throw ArithmeticException("División por cero")
        return if (small && other.small) ofLongs(n * other.d, d * other.n)
        else of(numerator * other.denominator, denominator * other.numerator)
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
        if (small && other.small) (n * other.d).compareTo(other.n * d)
        else (numerator * other.denominator).compareTo(other.numerator * denominator)

    override fun equals(other: Any?): Boolean =
        other is Rational && numerator == other.numerator && denominator == other.denominator

    override fun hashCode(): Int = 31 * numerator.hashCode() + denominator.hashCode()

    override fun toString(): String = if (denominator == BigInteger.ONE) "$numerator" else "$numerator/$denominator"

    public companion object {
        public val ZERO: Rational = Rational(BigInteger.ZERO, BigInteger.ONE)
        public val ONE: Rational = Rational(BigInteger.ONE, BigInteger.ONE)

        private const val SMALL_LIMIT: Long = (1L shl 31) - 1

        public fun of(numerator: Long, denominator: Long = 1L): Rational =
            if (numerator != Long.MIN_VALUE && denominator != Long.MIN_VALUE) ofLongs(numerator, denominator)
            else of(BigInteger.valueOf(numerator), BigInteger.valueOf(denominator))

        /** Normaliza en aritmética de [Long] (sin desbordamiento: los argumentos nunca son Long.MIN_VALUE aquí). */
        private fun ofLongs(numerator: Long, denominator: Long): Rational {
            if (denominator == 0L) throw ArithmeticException("Denominador cero")
            var a = numerator
            var b = denominator
            if (b < 0) { a = -a; b = -b }
            if (a == 0L) return ZERO
            var x = if (a < 0) -a else a
            var y = b
            while (y != 0L) { val t = x % y; x = y; y = t }
            a /= x; b /= x
            return Rational(BigInteger.valueOf(a), BigInteger.valueOf(b))
        }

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
