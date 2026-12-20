package com.castrolabs.kbrl.math

import java.math.BigDecimal

/**
 * Representación de una moneda. Cambiar de moneda es solo un cambio de presentación:
 * no hay conversiones por cotización (decisión D-007).
 */
public data class CurrencySpec(
    val code: String,
    val symbol: String,
    val decimals: Int,
    val symbolBefore: Boolean = true,
    val groupingSeparator: Char = '.',
    val decimalSeparator: Char = ',',
    val chipDenominations: List<Money>,
) {
    init {
        require(code.isNotBlank()) { "Código de moneda vacío" }
        require(decimals in 0..MAX_DECIMALS) { "Decimales permitidos: 0..$MAX_DECIMALS" }
        require(groupingSeparator != decimalSeparator) { "Separadores iguales" }
        require(chipDenominations.isNotEmpty()) { "Se requiere al menos una denominación de ficha" }
        chipDenominations.forEach {
            require(it.isPositive) { "Denominación no positiva: $it" }
            require(it.fitsDecimals(decimals)) { "La denominación $it excede $decimals decimales" }
        }
        require(chipDenominations.toSet().size == chipDenominations.size) { "Denominaciones repetidas" }
    }

    /** Verdadero si el importe es expresable con los decimales de esta moneda. */
    public fun accepts(amount: Money): Boolean = amount.fitsDecimals(decimals)

    /**
     * Formatea sin ocultar precisión: muestra al menos [decimals] decimales y, si el importe
     * tiene más (p. ej. media ficha devuelta por La Partage), los muestra también.
     */
    public fun format(amount: Money, withSymbol: Boolean = true): String {
        val bd = BigDecimal.valueOf(amount.micros, Money.SCALE_DIGITS).stripTrailingZeros()
        val shown = if (bd.scale() < decimals) bd.setScale(decimals) else bd
        val plain = shown.abs().toPlainString()
        val intPart = plain.substringBefore('.')
        val fracPart = if (plain.contains('.')) plain.substringAfter('.') else ""
        val grouped = intPart.reversed().chunked(3).joinToString(groupingSeparator.toString()).reversed()
        val number = if (fracPart.isEmpty()) grouped else "$grouped$decimalSeparator$fracPart"
        val sign = if (amount.isNegative) "-" else ""
        if (!withSymbol) return sign + number
        return if (symbolBefore) "$sign$symbol $number" else "$sign$number $symbol"
    }

    /** Interpreta un importe escrito con los separadores de esta moneda. Rechaza precisión excesiva. */
    public fun parse(text: String): Money {
        var t = text.trim().removePrefix(symbol).removeSuffix(symbol).trim()
        t = t.replace(groupingSeparator.toString(), "").replace(decimalSeparator, '.')
        val m = Money.parse(t)
        if (!accepts(m)) throw ArithmeticException("El importe '$text' excede $decimals decimales")
        return m
    }

    public companion object {
        public const val MAX_DECIMALS: Int = 4

        private fun chips(vararg v: String) = v.map { Money.parse(it) }

        public val VIRTUAL_UNITS: CurrencySpec = CurrencySpec(
            code = "UV", symbol = "u", decimals = 2, symbolBefore = false,
            chipDenominations = chips("0.5", "1", "5", "10", "25", "100", "500"),
        )
        public val ARS: CurrencySpec = CurrencySpec(
            code = "ARS", symbol = "$", decimals = 2,
            chipDenominations = chips("100", "500", "1000", "5000", "10000", "50000"),
        )
        public val USD: CurrencySpec = CurrencySpec(
            code = "USD", symbol = "US$", decimals = 2, groupingSeparator = ',', decimalSeparator = '.',
            chipDenominations = chips("1", "5", "25", "100", "500", "1000"),
        )
        public val EUR: CurrencySpec = CurrencySpec(
            code = "EUR", symbol = "€", decimals = 2, symbolBefore = false,
            chipDenominations = chips("2", "5", "10", "25", "100", "500"),
        )
        public val PRESETS: List<CurrencySpec> = listOf(VIRTUAL_UNITS, ARS, USD, EUR)
    }
}
