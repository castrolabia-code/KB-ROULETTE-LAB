package com.castrolabs.kbrl.simulation

import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.strategies.StrategyDefinition

/**
 * Comparación de varias estrategias (sección 19). Cada estrategia conserva capital, estado, reglas y condiciones de
 * detención propios: se simula con su propio [SessionRunner].
 *
 * Comparación controlada: en la sesión i, TODAS las estrategias reciben la misma secuencia de casillas (misma semilla
 * derivada), así las diferencias se deben a las estrategias y no al azar de cada una. Sin control, cada estrategia usa
 * una secuencia independiente (decisión D-040).
 */
public class StrategyComparison(
    public val rules: RouletteRules,
    strategies: List<StrategyDefinition>,
    public val sessions: Long,
    public val masterSeed: Long,
    public val spinCapPerSession: Long,
    public val controlled: Boolean = true,
    wheelModel: WheelProbabilities? = null,
) {
    init {
        require(strategies.size in MIN..MAX) { "Se comparan de $MIN a $MAX estrategias" }
        require(strategies.map { it.id }.toSet().size == strategies.size) { "Estrategias repetidas" }
        require(sessions > 0 && spinCapPerSession > 0)
        val total = java.math.BigInteger.valueOf(sessions) * java.math.BigInteger.valueOf(spinCapPerSession) * java.math.BigInteger.valueOf(strategies.size.toLong())
        require(total <= java.math.BigInteger.valueOf(MassConfig.MAX_TOTAL_SPINS)) { "El total máximo de tiradas (sesiones × tope × estrategias) supera ${MassConfig.MAX_TOTAL_SPINS}" }
    }

    /** Una simulación por estrategia; en modo controlado todas comparten la semilla maestra. */
    public val simulations: List<MassSimulation> = strategies.mapIndexed { k, s ->
        val seed = if (controlled) masterSeed else Seeds.derive(masterSeed xor UNCONTROLLED_SALT, k.toLong())
        MassSimulation(rules, s, MassConfig(sessions, seed, spinCapPerSession, wheelModel))
    }

    /** Ejecuta todo en el hilo actual (pruebas). */
    public fun runAll(cancelled: () -> Boolean = { false }): List<MassAccumulator>? =
        simulations.map { it.runAll(cancelled = cancelled) ?: return null }

    public companion object {
        public const val MIN: Int = 2
        public const val MAX: Int = 16
        private const val UNCONTROLLED_SALT: Long = 0x5DEECE66DL

        /** Indicadores que se comparan (identificadores de [StatsReports.mass]). */
        public val COMPARED: List<String> = listOf(
            "final_capital", "return_on_staked", "win_sessions", "mean_net", "min_capital", "std_dev",
            "max_drawdown", "mean_drawdown", "survival", "depletion", "total_staked", "target", "capital_required_p95",
        )
    }
}

/** Fila del comparador: estrategia e informe (mismos indicadores que la simulación masiva). */
public data class ComparisonRow(val strategy: StrategyDefinition, val report: StatsReport)
