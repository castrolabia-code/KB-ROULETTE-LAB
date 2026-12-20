package com.castrolabs.kbrl.roulette

import com.castrolabs.kbrl.math.ExactLinearSolver
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational

/**
 * Resolución exacta del destino de fichas retenidas por En Prison mediante una cadena de Markov absorbente.
 *
 * Estado: nivel de cada ficha (0 = resuelta) y total devuelto hasta el momento. Las fichas retenidas
 * simultáneamente comparten las tiradas siguientes, por lo que sus resultados están correlacionados:
 * la cadena los trata de forma conjunta. Los auto-lazos (otro cero con "permanece retenida") se
 * resuelven exactamente por el sistema lineal.
 */
internal class PrisonChain(private val rules: RouletteRules, private val probabilities: WheelProbabilities) {

    private val prisonRule = (rules.zeroRule as? ZeroRule.EnPrison)?.onConsecutiveZero
        ?: throw IllegalArgumentException("Las reglas no son En Prison")
    private val pocketProbs = rules.wheel.pockets.map { it to probabilities.probability(it) }.filter { !it.second.isZero }
    private val cache = HashMap<List<Pair<BetSpot, Money>>, Map<Money, Rational>>()

    private data class State(val levels: List<Int>, val refund: Long) {
        val absorbed: Boolean get() = levels.all { it == 0 }
    }

    /** Distribución exacta del importe total devuelto por fichas que acaban de entrar en prisión (nivel 1). */
    fun refundDistribution(prisoners: List<Pair<BetSpot, Money>>): Map<Money, Rational> =
        cache.getOrPut(prisoners) { compute(prisoners) }

    private fun step(state: State, pocket: Pocket, prisoners: List<Pair<BetSpot, Money>>): State {
        var refund = state.refund
        val levels = state.levels.mapIndexed { i, level ->
            if (level == 0) return@mapIndexed 0
            val (spot, amount) = prisoners[i]
            when {
                spot.covers(pocket) -> if (level == 1) {
                    refund = Math.addExact(refund, amount.micros); 0
                } else level - 1
                pocket.isZero -> when (prisonRule) {
                    PrisonZeroRule.LoseOnNextZero -> 0
                    PrisonZeroRule.StayImprisoned -> level
                    is PrisonZeroRule.MultiLevel -> if (level + 1 > prisonRule.maxLevels) 0 else level + 1
                }
                else -> 0
            }
        }
        return State(levels, refund)
    }

    private fun compute(prisoners: List<Pair<BetSpot, Money>>): Map<Money, Rational> {
        val start = State(List(prisoners.size) { 1 }, 0L)
        val index = LinkedHashMap<State, Int>()
        val transitions = ArrayList<Map<State, Rational>>()
        val queue = ArrayDeque<State>()
        index[start] = 0; queue += start
        while (queue.isNotEmpty()) {
            val s = queue.removeFirst()
            val next = HashMap<State, Rational>()
            for ((pocket, prob) in pocketProbs) {
                val t = step(s, pocket, prisoners)
                next[t] = (next[t] ?: Rational.ZERO) + prob
                if (!t.absorbed && t !in index) {
                    if (index.size >= MAX_STATES) {
                        throw UnsupportedOperationException(
                            "La cadena de En Prison supera $MAX_STATES estados: use simulación para esta configuración",
                        )
                    }
                    index[t] = index.size; queue += t
                }
            }
            transitions += next
        }
        val outcomes = transitions.flatMap { m -> m.keys.filter { it.absorbed }.map { it.refund } }.distinct().sorted()
        val n = index.size
        val a = List(n) { i ->
            List(n) { j ->
                val q = transitions[i].entries.firstOrNull { !it.key.absorbed && index[it.key] == j }?.value ?: Rational.ZERO
                (if (i == j) Rational.ONE else Rational.ZERO) - q
            }
        }
        val b = List(n) { i -> outcomes.map { v -> transitions[i].entries.filter { it.key.absorbed && it.key.refund == v }.fold(Rational.ZERO) { acc, e -> acc + e.value } } }
        val x = ExactLinearSolver.solve(a, b)
        return outcomes.mapIndexed { k, v -> Money(v) to x[0][k] }.filter { !it.second.isZero }.toMap()
    }

    companion object {
        const val MAX_STATES = 600
    }
}
