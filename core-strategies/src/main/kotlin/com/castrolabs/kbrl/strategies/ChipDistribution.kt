package com.castrolabs.kbrl.strategies

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.WheelKind

/** Categorías de la biblioteca (sección 8). */
public enum class LibraryCategory(public val displayName: String) {
    HISTORICAL_MARTINGALE("Martingala histórica"),
    MONETARY_PROGRESSION("Progresión monetaria"),
    CHIP_DISTRIBUTION("Distribución de fichas"),
    SECTOR_BET("Apuesta de sectores"),
    COMBINED_SYSTEM("Sistema combinado"),
    EXPERIMENTAL_VARIANT("Variante experimental"),
    USER_CREATED("Creado por el usuario"),
}

/** Una ficha de la distribución: posición reglamentaria (por id del catálogo) y cantidad de unidades base. */
public data class DistributionLeg(val spotId: String, val units: Long) {
    init {
        require(units > 0) { "Las unidades deben ser positivas" }
    }
}

/**
 * Distribución de fichas declarativa (componente A del editor universal). Se expresa en unidades base
 * para que la progresión monetaria (componente B) pueda escalarla sin alterar sus proporciones.
 */
public data class ChipDistribution(
    val id: String,
    val name: String,
    val category: LibraryCategory,
    val description: String,
    val wheel: WheelKind,
    val legs: List<DistributionLeg>,
    /** Cantidad de números cubiertos declarada; se verifica en las pruebas contra el catálogo. */
    val declaredCoverage: Int,
    val notes: String = "",
) {
    init {
        require(legs.isNotEmpty())
        require(legs.map { it.spotId }.toSet().size == legs.size) { "Posiciones repetidas en $id" }
    }

    public val totalUnits: Long get() = legs.sumOf { it.units }

    /** Construye la distribución concreta con un valor de unidad base. Lanza si alguna posición no es reglamentaria. */
    public fun toLayout(baseUnit: Money, catalog: BetCatalog = BetCatalog.of(wheel)): BetLayout {
        require(catalog.wheel == wheel) { "La distribución $id es para $wheel" }
        return BetLayout.of(legs.map { catalog.require(it.spotId) to baseUnit * it.units })
    }
}
