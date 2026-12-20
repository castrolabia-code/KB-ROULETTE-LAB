package com.castrolabs.kbrl.roulette

import com.castrolabs.kbrl.math.Rational

/**
 * Modelo de probabilidad de las casillas, mediante pesos enteros exactos.
 * La rueda equilibrada asigna peso 1 a cada casilla. Cualquier otro modelo es experimental
 * y queda identificado como no equilibrado ([isBalanced] = false).
 */
public class WheelProbabilities private constructor(
    public val wheel: WheelKind,
    public val name: String,
    private val weights: LongArray,
) {
    public val totalWeight: Long = weights.fold(0L) { a, w -> Math.addExact(a, w) }

    public val isBalanced: Boolean = weights.all { it == weights[0] }

    init {
        require(weights.size == wheel.size) { "Se requieren ${wheel.size} pesos" }
        require(weights.all { it >= 0 }) { "Pesos negativos" }
        require(totalWeight > 0) { "La suma de pesos debe ser positiva" }
    }

    /** Peso de cada casilla en el orden de [WheelKind.pockets]. */
    public fun weights(): LongArray = weights.copyOf()

    public fun weight(pocket: Pocket): Long = weights[indexOf(pocket)]

    public fun probability(pocket: Pocket): Rational = Rational.of(weight(pocket), totalWeight)

    private fun indexOf(pocket: Pocket): Int {
        val i = wheel.pockets.indexOf(pocket)
        require(i >= 0) { "La casilla $pocket no pertenece a $wheel" }
        return i
    }

    public companion object {
        public fun balanced(wheel: WheelKind): WheelProbabilities =
            WheelProbabilities(wheel, "Equilibrada", LongArray(wheel.size) { 1L })

        /** Rueda experimental (no equilibrada). Los pesos siguen el orden de [WheelKind.pockets]. */
        public fun experimental(wheel: WheelKind, name: String, weights: LongArray): WheelProbabilities =
            WheelProbabilities(wheel, name, weights.copyOf())

        public fun experimental(wheel: WheelKind, name: String, weightOf: (Pocket) -> Long): WheelProbabilities =
            WheelProbabilities(wheel, name, LongArray(wheel.size) { weightOf(wheel.pockets[it]) })
    }
}
