package com.castrolabs.kbrl.simulation

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.statistics.Inference
import com.castrolabs.kbrl.statistics.Interval
import com.castrolabs.kbrl.statistics.RunningStats
import com.castrolabs.kbrl.strategies.StopReason
import com.castrolabs.kbrl.strategies.StrategyDefinition
import java.math.BigInteger

/** Configuración de una simulación masiva de sesiones (sección 13). */
public data class MassConfig(
    val sessions: Long,
    val masterSeed: Long,
    /** Tope de tiradas por sesión (se aplica si la estrategia no tiene uno menor). */
    val spinCapPerSession: Long = 100_000L,
    val wheelModel: WheelProbabilities? = null,
    /** Guardar el resultado neto de cada sesión (percentiles e histograma). */
    val keepNets: Boolean = true,
) {
    public fun validate(): List<String> = buildList {
        if (sessions !in 1..MAX_SESSIONS) add("Sesiones fuera de rango (1 a $MAX_SESSIONS)")
        if (spinCapPerSession !in 1..MAX_TOTAL_SPINS) add("Tope de tiradas por sesión fuera de rango")
        if (sessions in 1..MAX_SESSIONS && spinCapPerSession > 0 && sessions > MAX_TOTAL_SPINS / spinCapPerSession)
            add("El total máximo de tiradas (${sessions} × ${spinCapPerSession}) supera $MAX_TOTAL_SPINS")
    }

    public val spinBudget: Long get() = sessions * spinCapPerSession

    public companion object {
        public const val MAX_SESSIONS: Long = 1_000_000L

        /** Límite de investigación (10⁸). El uso habitual recomendado es hasta 10⁷ (sección 13). */
        public const val MAX_TOTAL_SPINS: Long = 100_000_000L
        public const val RECOMMENDED_TOTAL_SPINS: Long = 10_000_000L
    }
}

/**
 * Acumulador de un bloque contiguo de sesiones [from, until). Los bloques se combinan en orden de índice,
 * por lo que el resultado no depende del número de hilos (prueba 15 y 20).
 */
public class MassAccumulator(public val from: Long, public val until: Long, keepNets: Boolean) {
    public var sessions: Long = 0L; private set
    public var spins: Long = 0L; private set
    public var rounds: Long = 0L; private set
    public val stopReasons: LongArray = LongArray(StopReason.entries.size)
    public var profitable: Long = 0L; private set
    public var losing: Long = 0L; private set
    public var sumNetMicros: BigInteger = BigInteger.ZERO; private set
    public var sumStakedMicros: BigInteger = BigInteger.ZERO; private set
    public var sumHeldMicros: BigInteger = BigInteger.ZERO; private set
    public val net: RunningStats = RunningStats()
    public val drawdown: RunningStats = RunningStats()
    public val roundsPerSession: RunningStats = RunningStats()
    public var maxStake: Money = Money.ZERO; private set
    public var longestLossStreak: Int = 0; private set
    internal var nets: LongArray? = if (keepNets) LongArray(Math.toIntExact(until - from)) else null

    internal fun add(r: SessionResult) {
        val netMicros = r.net.micros
        nets?.let { it[Math.toIntExact(sessions)] = netMicros }
        sessions++
        spins += r.spins
        rounds += r.rounds
        stopReasons[r.stopReason.ordinal]++
        if (netMicros > 0) profitable++ else if (netMicros < 0) losing++
        sumNetMicros += BigInteger.valueOf(netMicros)
        sumStakedMicros += BigInteger.valueOf(r.totalStaked.micros)
        sumHeldMicros += BigInteger.valueOf(r.heldAtEnd.micros)
        net.add(netMicros / 1e6)
        drawdown.add(r.maxDrawdown.micros / 1e6)
        roundsPerSession.add(r.rounds.toDouble())
        if (r.maxStake > maxStake) maxStake = r.maxStake
        if (r.longestLossStreak > longestLossStreak) longestLossStreak = r.longestLossStreak
    }

    public val isComplete: Boolean get() = sessions == until - from

    /** Combina [next] (que debe empezar donde termina este bloque) en un nuevo acumulador. */
    public fun merge(next: MassAccumulator): MassAccumulator {
        require(isComplete && next.from == until) { "Los bloques deben ser contiguos y completos" }
        val m = MassAccumulator(from, next.until, nets != null && next.nets != null)
        m.sessions = sessions + next.sessions
        m.spins = spins + next.spins
        m.rounds = rounds + next.rounds
        for (i in stopReasons.indices) m.stopReasons[i] = stopReasons[i] + next.stopReasons[i]
        m.profitable = profitable + next.profitable
        m.losing = losing + next.losing
        m.sumNetMicros = sumNetMicros + next.sumNetMicros
        m.sumStakedMicros = sumStakedMicros + next.sumStakedMicros
        m.sumHeldMicros = sumHeldMicros + next.sumHeldMicros
        m.net.merge(net).merge(next.net)
        m.drawdown.merge(drawdown).merge(next.drawdown)
        m.roundsPerSession.merge(roundsPerSession).merge(next.roundsPerSession)
        m.maxStake = maxOf(maxStake, next.maxStake)
        m.longestLossStreak = maxOf(longestLossStreak, next.longestLossStreak)
        val a = nets
        val b = next.nets
        if (a != null && b != null) m.nets = a + b
        return m
    }
}

/** Resumen estadístico de una simulación masiva. Todo se deriva de los mismos acumuladores (prueba 16). */
public data class MassSummary(
    val sessions: Long,
    val spins: Long,
    val rounds: Long,
    val stopReasons: Map<StopReason, Long>,
    val profitable: Long,
    val losing: Long,
    val probabilityOfProfit: Interval,
    val probabilityOfRuin: Interval,
    val meanNet: Double,
    val meanNetInterval: Interval,
    val netStdDev: Double,
    val minNet: Double,
    val maxNet: Double,
    /** Suma exacta de resultados netos y de importes apostados. */
    val totalNet: Money?,
    val totalStaked: Money?,
    /** Retorno observado por unidad apostada (Σ neto / Σ apostado). Por la identidad de Wald su esperanza es el VE de la regla. */
    val observedReturnPerUnitStaked: Double,
    val meanDrawdown: Double,
    val maxDrawdown: Double,
    val meanRounds: Double,
    val maxStake: Money,
    val longestLossStreak: Int,
    /** Percentiles del resultado neto (p5, p25, p50, p75, p95) si se guardaron los netos. */
    val netPercentiles: List<Pair<Double, Double>>,
)

/**
 * Simulación de muchas sesiones de una estrategia. Cada sesión i usa la semilla [Seeds.derive] (semilla maestra, i).
 * Se ejecuta por bloques ([simulateBlock]): permite progreso, pausa (no pedir más bloques), cancelación cooperativa
 * y reparto en hilos sin cambiar el resultado.
 */
public class MassSimulation(
    public val rules: RouletteRules,
    strategy: StrategyDefinition,
    public val config: MassConfig,
) {
    init {
        val errors = config.validate()
        require(errors.isEmpty()) { errors.joinToString("; ") }
    }

    /** Estrategia efectiva: la sesión con el tope de tiradas aplicado. */
    public val strategy: StrategyDefinition = strategy.copy(
        session = strategy.session.copy(maxSpins = minOf(strategy.session.maxSpins ?: Long.MAX_VALUE, config.spinCapPerSession)),
    )
    private val model = config.wheelModel ?: WheelProbabilities.balanced(rules.wheel)
    private val runner = SessionRunner(rules, this.strategy)

    init {
        require(model.wheel == rules.wheel) { "El modelo de rueda no corresponde a ${rules.displayName}" }
    }

    /** Simula las sesiones [from, until). Devuelve null si se canceló (el bloque se descarta entero). */
    public fun simulateBlock(from: Long, until: Long, cancelled: () -> Boolean = { false }): MassAccumulator? {
        require(from in 0..until && until <= config.sessions)
        val acc = MassAccumulator(from, until, config.keepNets)
        for (i in from until until) {
            if (cancelled()) return null
            val sampler = PocketSampler(model, Xoshiro256StarStar(Seeds.derive(config.masterSeed, i)))
            val r = runner.run(RandomSpinSource(sampler)) { cancelled() }
            if (r.stopReason == StopReason.MANUAL_STOP) return null
            acc.add(r)
        }
        return acc
    }

    /** Ejecuta todo en el hilo actual (pruebas y escritorio). */
    public fun runAll(blockSize: Long = 1000L, cancelled: () -> Boolean = { false }): MassAccumulator? {
        var total: MassAccumulator? = null
        var from = 0L
        while (from < config.sessions) {
            val until = minOf(config.sessions, from + blockSize)
            val block = simulateBlock(from, until, cancelled) ?: return null
            total = total?.merge(block) ?: block
            from = until
        }
        return total
    }

    public companion object {
        public fun summarize(acc: MassAccumulator, confidence: Double = 0.95): MassSummary {
            require(acc.sessions > 0)
            val reasons = StopReason.entries.associateWith { acc.stopReasons[it.ordinal] }.filterValues { it > 0 }
            val ruined = acc.stopReasons[StopReason.RUIN.ordinal]
            fun money(b: BigInteger): Money? = if (b.bitLength() < 63) Money(b.toLong()) else null
            val percentiles = acc.nets?.let { arr ->
                val sorted = DoubleArray(arr.size) { arr[it] / 1e6 }.also { it.sort() }
                listOf(0.05, 0.25, 0.5, 0.75, 0.95).map { p -> p to Inference.percentileSorted(sorted, p) }
            } ?: emptyList()
            return MassSummary(
                sessions = acc.sessions, spins = acc.spins, rounds = acc.rounds, stopReasons = reasons,
                profitable = acc.profitable, losing = acc.losing,
                probabilityOfProfit = Inference.wilson(acc.profitable, acc.sessions, confidence),
                probabilityOfRuin = Inference.wilson(ruined, acc.sessions, confidence),
                meanNet = acc.net.mean,
                meanNetInterval = if (acc.sessions > 1) acc.net.meanConfidenceInterval(confidence) else Interval(acc.net.mean, acc.net.mean, confidence),
                netStdDev = acc.net.sampleStdDev, minNet = acc.net.min, maxNet = acc.net.max,
                totalNet = money(acc.sumNetMicros), totalStaked = money(acc.sumStakedMicros),
                observedReturnPerUnitStaked = if (acc.sumStakedMicros.signum() == 0) 0.0
                else Rational.of(acc.sumNetMicros, acc.sumStakedMicros).toDouble(),
                meanDrawdown = acc.drawdown.mean, maxDrawdown = acc.drawdown.max, meanRounds = acc.roundsPerSession.mean,
                maxStake = acc.maxStake, longestLossStreak = acc.longestLossStreak, netPercentiles = percentiles,
            )
        }

        /** Histograma de netos en [bins] intervalos iguales entre el mínimo y el máximo. */
        public fun histogram(acc: MassAccumulator, bins: Int = 30): Pair<DoubleArray, LongArray>? {
            val nets = acc.nets ?: return null
            if (nets.isEmpty()) return null
            val lo = nets.min() / 1e6
            val hi = nets.max() / 1e6
            val edges = DoubleArray(bins + 1) { lo + (hi - lo) * it / bins }
            val counts = LongArray(bins)
            for (n in nets) {
                val x = n / 1e6
                val b = if (hi == lo) 0 else ((x - lo) / (hi - lo) * bins).toInt().coerceIn(0, bins - 1)
                counts[b]++
            }
            return edges to counts
        }
    }
}
