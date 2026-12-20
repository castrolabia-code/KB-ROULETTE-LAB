package com.castrolabs.kbrl.simulation

import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.WheelProbabilities

/**
 * Genera casillas según un modelo de probabilidades. Exacto: la rueda equilibrada usa un entero
 * uniforme sin sesgo y las ruedas experimentales usan pesos enteros acumulados (sin redondeos flotantes).
 * No guarda historial: cada tirada es independiente.
 */
public class PocketSampler(public val model: WheelProbabilities, private val random: RandomSource) {
    private val pockets: List<Pocket> = model.wheel.pockets
    private val indices: IntArray = IntArray(pockets.size) { pockets[it].index }
    private val cumulative: LongArray? = if (model.isBalanced) null else {
        val w = model.weights()
        var acc = 0L
        LongArray(w.size) { acc = Math.addExact(acc, w[it]); acc }
    }

    /** Índice de casilla ([Pocket.index]) de la próxima tirada. Sin asignaciones de memoria. */
    public fun nextPocketIndex(): Int {
        val c = cumulative ?: return indices[random.nextInt(indices.size)]
        val r = random.nextLong(c[c.size - 1])
        var lo = 0
        var hi = c.size - 1
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (c[mid] > r) hi = mid else lo = mid + 1
        }
        return indices[lo]
    }

    public fun next(): Pocket = Pocket(nextPocketIndex())
}
