package com.castrolabs.kbrl.app.ui

import com.castrolabs.kbrl.math.CurrencySpec
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.Locale

/** Formateo para presentación. Nunca altera los valores calculados. */
object Format {
    private val locale: Locale = Locale.forLanguageTag("es-AR")
    const val MINUS = "−"

    /** Porcentaje con 3 decimales, p. ej. "−2,703 %". */
    fun percent(r: Rational): String = percent(r.toDouble())

    fun percent(d: Double): String = String.format(locale, "%.3f %%", d * 100).replace("-", MINUS)

    /** Fracción exacta y porcentaje: "18/37 (48,649 %)". Fracciones muy largas se muestran solo en porcentaje. */
    fun probability(r: Rational): String {
        val frac = r.toString().replace("-", MINUS)
        return if (frac.length > 18) percent(r) else "$frac (${percent(r)})"
    }

    /** Entero con separador de miles: 1.000.000. */
    fun integer(n: Long): String = String.format(locale, "%,d", n).replace("-", MINUS)

    fun decimal(d: Double, digits: Int = 4): String = String.format(locale, "%.${digits}f", d).replace("-", MINUS)

    /** Importe con signo explícito: "+59,00 u", "−4,00 u", "0,00 u". */
    fun signedMoney(m: Money, c: CurrencySpec): String = when {
        m.isPositive -> "+" + c.format(m)
        m.isNegative -> MINUS + c.format(-m)
        else -> c.format(m)
    }

    fun money(m: Money, c: CurrencySpec): String = c.format(m).replace("-", MINUS)

    /** Valor racional monetario (puede no ser representable exactamente): 6 cifras decimales máximo. */
    fun rationalMoney(r: Rational, c: CurrencySpec): String {
        val bd = r.toBigDecimal(MathContext.DECIMAL64).setScale(6, RoundingMode.HALF_EVEN).stripTrailingZeros()
        val exact = Rational.of(bd) == r
        val asMoney = Money.of(bd)
        val sign = if (r.signum() > 0) "+" else if (r.signum() < 0) MINUS else ""
        val text = sign + c.format(if (asMoney.isNegative) -asMoney else asMoney)
        return if (exact) text else "≈ $text"
    }

    /** Importe compacto para etiquetas de fichas: 5, 2,5, 1,2k, 3M. */
    fun chipLabel(m: Money): String {
        val v = m.toBigDecimal()
        fun short(x: BigDecimal, suffix: String): String {
            val s = x.setScale(1, RoundingMode.DOWN).stripTrailingZeros().toPlainString().replace('.', ',')
            return s + suffix
        }
        return when {
            v >= BigDecimal(1_000_000) -> short(v.divide(BigDecimal(1_000_000)), "M")
            v >= BigDecimal(10_000) -> short(v.divide(BigDecimal(1_000)), "k")
            else -> v.stripTrailingZeros().toPlainString().replace('.', ',')
        }
    }
}
