package com.castrolabs.kbrl.io

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetLayout

/**
 * Formato de texto compacto y estable para guardar distribuciones de fichas:
 * `v1;SPOT_ID=importe;SPOT_ID=importe…` (importe decimal exacto). Se valida al leer:
 * posiciones no reglamentarias o importes inválidos producen un error, nunca una distribución alterada.
 */
public object LayoutCodec {
    private const val VERSION = "v1"

    public fun encode(layout: BetLayout): String =
        (listOf(VERSION) + layout.bets.map { (spot, amount) -> "${spot.id}=${amount.toBigDecimal().toPlainString()}" })
            .joinToString(";")

    public fun decode(text: String, catalog: BetCatalog): BetLayout {
        val parts = text.trim().split(';').filter { it.isNotEmpty() }
        require(parts.firstOrNull() == VERSION) { "Formato de distribución desconocido" }
        return parts.drop(1).fold(BetLayout.EMPTY) { acc, entry ->
            val eq = entry.lastIndexOf('=')
            require(eq > 0) { "Entrada inválida: $entry" }
            val spot = catalog.require(entry.substring(0, eq))
            val amount = Money.parse(entry.substring(eq + 1))
            require(amount.isPositive) { "Importe no positivo en $entry" }
            acc.plus(spot, amount)
        }
    }
}
