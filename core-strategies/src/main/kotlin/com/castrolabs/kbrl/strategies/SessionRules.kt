package com.castrolabs.kbrl.strategies

import com.castrolabs.kbrl.math.Money

/** Límites de mesa por posición (sección 14). Null = sin límite. */
public data class TableLimits(
    val minPerSpot: Money = Money.ZERO,
    val maxInsidePerSpot: Money? = null,
    val maxOutsidePerSpot: Money? = null,
    val maxTotalPerSpin: Money? = null,
)

/** Qué hacer cuando la progresión pide superar un límite de mesa. */
public enum class TableLimitPolicy(public val displayName: String) {
    STOP("Detener la sesión"),
    CAP_AT_LIMIT("Apostar el máximo permitido"),
    RESET_PROGRESSION("Reiniciar la progresión"),
}

/** Qué hacer cuando el capital no alcanza para el importe que pide la progresión. */
public enum class CapitalPolicy(public val displayName: String) {
    STOP("Detener la sesión"),
    RESET_PROGRESSION("Reiniciar la progresión"),
}

/**
 * Reglas de sesión (componente C del editor universal). Todos los importes son exactos.
 * La sesión nunca crea capital ficticio ni apuestas negativas: si no se puede pagar la apuesta, se detiene
 * o reinicia según [onInsufficientCapital].
 */
public data class SessionRules(
    val initialBankroll: Money,
    val baseUnit: Money,
    /** Paso de redondeo de los importes por unidad de distribución. */
    val stakeStep: Money,
    val targetProfit: Money? = null,
    val stopLoss: Money? = null,
    val maxSpins: Long? = null,
    val maxRounds: Long? = null,
    val limits: TableLimits = TableLimits(),
    val onTableLimit: TableLimitPolicy = TableLimitPolicy.STOP,
    val onInsufficientCapital: CapitalPolicy = CapitalPolicy.STOP,
) {
    public fun validate(): List<String> = buildList {
        if (!initialBankroll.isPositive) add("El capital inicial debe ser positivo")
        if (!baseUnit.isPositive) add("La unidad base debe ser positiva")
        if (!stakeStep.isPositive) add("El paso de apuesta debe ser positivo")
        if (baseUnit.isPositive && stakeStep.isPositive && baseUnit.micros % stakeStep.micros != 0L) add("La unidad base debe ser múltiplo del paso de apuesta")
        targetProfit?.let { if (!it.isPositive) add("El objetivo de ganancia debe ser positivo") }
        stopLoss?.let { if (!it.isPositive || it > initialBankroll) add("El límite de pérdida debe estar entre 0 y el capital inicial") }
        maxSpins?.let { if (it <= 0) add("El límite de tiradas debe ser positivo") }
        maxRounds?.let { if (it <= 0) add("El límite de rondas debe ser positivo") }
        if (limits.minPerSpot.isNegative) add("Mínimo por posición negativo")
        for (m in listOfNotNull(limits.maxInsidePerSpot, limits.maxOutsidePerSpot, limits.maxTotalPerSpin))
            if (m < limits.minPerSpot || !m.isPositive) add("Un máximo de mesa es menor que el mínimo")
        if (maxSpins == null && maxRounds == null && targetProfit == null && stopLoss == null) add("Defina al menos una condición de fin (tiradas, rondas, objetivo o límite de pérdida)")
    }

    public companion object {
        /** Sesión por defecto en unidades virtuales: 1 000 u de capital, unidad 1 u, 1 000 tiradas. */
        public val DEFAULT: SessionRules = SessionRules(
            initialBankroll = Money.ofUnits(1000),
            baseUnit = Money.ofUnits(1),
            stakeStep = Money(500_000),
            maxSpins = 1000,
            limits = TableLimits(minPerSpot = Money(500_000), maxInsidePerSpot = Money.ofUnits(100), maxOutsidePerSpot = Money.ofUnits(500)),
        )
    }
}

/** Motivo de fin de sesión (sección 14). Se distinguen siempre. */
public enum class StopReason(public val displayName: String) {
    /** El capital no alcanza ni para la apuesta base de la distribución. */
    RUIN("Ruina: no alcanza para la apuesta base"),

    /** Alcanza para la apuesta base, pero no para el importe que exige la progresión. */
    INSUFFICIENT_CAPITAL("Capital insuficiente para la progresión"),
    TABLE_LIMIT("Límite de mesa"),
    TARGET_REACHED("Objetivo de ganancia alcanzado"),
    STOP_LOSS("Límite de pérdida alcanzado"),
    SPIN_LIMIT("Límite de tiradas"),
    ROUND_LIMIT("Límite de rondas"),
    STRATEGY_STOP("Detenida por la propia estrategia"),
    SEQUENCE_EXHAUSTED("Secuencia de tiradas agotada"),
    MANUAL_STOP("Detenida manualmente"),
}
