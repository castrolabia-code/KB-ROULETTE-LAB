package com.castrolabs.kbrl.simulation

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.statistics.Inference
import com.castrolabs.kbrl.statistics.Interval
import com.castrolabs.kbrl.statistics.RunningStats
import com.castrolabs.kbrl.strategies.StopReason
import com.castrolabs.kbrl.strategies.StrategyCards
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

/** Datos por sesión de un bloque (para percentiles, histogramas y filtros). */
public class SessionColumns internal constructor(n: Int) {
    public val net: LongArray = LongArray(n)
    public val maxDrawdown: LongArray = LongArray(n)
    /** Caída desde el capital inicial hasta el mínimo de la sesión (capital que hizo falta). */
    public val drop: LongArray = LongArray(n)
    public val rounds: LongArray = LongArray(n)
    public val reason: ByteArray = ByteArray(n)
}

/**
 * Acumulador de un bloque contiguo de sesiones [from, until). Los bloques se combinan en orden de índice,
 * por lo que el resultado no depende del número de hilos (pruebas 15 y 20).
 */
public class MassAccumulator(public val from: Long, public val until: Long, keepNets: Boolean, distributionCount: Int = 1) {
    public var sessions: Long = 0L; private set
    public var spins: Long = 0L; private set
    public var rounds: Long = 0L; private set
    public val stopReasons: LongArray = LongArray(StopReason.entries.size)
    public var profitable: Long = 0L; private set
    public var losing: Long = 0L; private set
    public var sumNetMicros: BigInteger = BigInteger.ZERO; private set
    public var sumStakedMicros: BigInteger = BigInteger.ZERO; private set
    public var sumHeldMicros: BigInteger = BigInteger.ZERO; private set
    /** Suma de netos de las sesiones ganadoras / de las perdedoras (en valor absoluto). */
    public var sumProfitMicros: BigInteger = BigInteger.ZERO; private set
    public var sumLossMicros: BigInteger = BigInteger.ZERO; private set
    public var stakedPerDistribution: Array<BigInteger> = Array(distributionCount) { BigInteger.ZERO }; private set
    public val net: RunningStats = RunningStats()
    public val drawdown: RunningStats = RunningStats()
    public val roundsPerSession: RunningStats = RunningStats()
    /** Rondas de las sesiones terminadas por ruina o capital insuficiente. */
    public val roundsToDepletion: RunningStats = RunningStats()
    /** Neto observado − neto esperado exacto de cada sesión (identidad de Wald: media 0). */
    public val deviation: RunningStats = RunningStats()
    public var maxStake: Money = Money.ZERO; private set
    public var peakBankroll: Money? = null; private set
    public var lowestBankroll: Money? = null; private set
    public var longestLossStreak: Int = 0; private set
    public var longestWinStreak: Int = 0; private set
    public var wonRounds: Long = 0L; private set
    public var lostRounds: Long = 0L; private set
    public var pushedRounds: Long = 0L; private set
    private var chunks: MutableList<SessionColumns> = if (keepNets) mutableListOf(SessionColumns(Math.toIntExact(until - from))) else mutableListOf()
    private var keepFlag: Boolean = keepNets
    private val keep: Boolean get() = keepFlag

    internal fun add(r: SessionResult, expectedNet: Double) {
        val netMicros = r.net.micros
        if (keep) {
            val c = chunks[0]
            val i = Math.toIntExact(sessions)
            c.net[i] = netMicros
            c.maxDrawdown[i] = r.maxDrawdown.micros
            c.drop[i] = (r.initialBankroll - r.lowestBankroll).micros
            c.rounds[i] = r.rounds
            c.reason[i] = r.stopReason.ordinal.toByte()
        }
        sessions++
        spins += r.spins
        rounds += r.rounds
        stopReasons[r.stopReason.ordinal]++
        if (netMicros > 0) { profitable++; sumProfitMicros += BigInteger.valueOf(netMicros) }
        else if (netMicros < 0) { losing++; sumLossMicros -= BigInteger.valueOf(netMicros) }
        sumNetMicros += BigInteger.valueOf(netMicros)
        sumStakedMicros += BigInteger.valueOf(r.totalStaked.micros)
        sumHeldMicros += BigInteger.valueOf(r.heldAtEnd.micros)
        for ((d, m) in r.stakedPerDistribution.withIndex()) stakedPerDistribution[d] += BigInteger.valueOf(m.micros)
        net.add(netMicros / 1e6)
        drawdown.add(r.maxDrawdown.micros / 1e6)
        roundsPerSession.add(r.rounds.toDouble())
        if (r.stopReason == StopReason.RUIN || r.stopReason == StopReason.INSUFFICIENT_CAPITAL) roundsToDepletion.add(r.rounds.toDouble())
        deviation.add(netMicros / 1e6 - expectedNet)
        if (r.maxStake > maxStake) maxStake = r.maxStake
        peakBankroll = peakBankroll?.let { maxOf(it, r.peakBankroll) } ?: r.peakBankroll
        lowestBankroll = lowestBankroll?.let { minOf(it, r.lowestBankroll) } ?: r.lowestBankroll
        if (r.longestLossStreak > longestLossStreak) longestLossStreak = r.longestLossStreak
        if (r.longestWinStreak > longestWinStreak) longestWinStreak = r.longestWinStreak
        wonRounds += r.wins; lostRounds += r.losses; pushedRounds += r.pushes
    }

    public val isComplete: Boolean get() = sessions == until - from

    /** Columnas por sesión, en orden de índice (vacío si no se guardaron). */
    public val columns: List<SessionColumns> get() = chunks

    public val keepsSessions: Boolean get() = keep

    /** Combina [next] (que debe empezar donde termina este bloque) en un nuevo acumulador. No copia las columnas. */
    public fun merge(next: MassAccumulator): MassAccumulator {
        require(isComplete && next.from == until) { "Los bloques deben ser contiguos y completos" }
        require(stakedPerDistribution.size == next.stakedPerDistribution.size)
        val m = MassAccumulator(from, next.until, false, stakedPerDistribution.size)
        m.sessions = sessions + next.sessions
        m.spins = spins + next.spins
        m.rounds = rounds + next.rounds
        for (i in stopReasons.indices) m.stopReasons[i] = stopReasons[i] + next.stopReasons[i]
        m.profitable = profitable + next.profitable
        m.losing = losing + next.losing
        m.sumNetMicros = sumNetMicros + next.sumNetMicros
        m.sumStakedMicros = sumStakedMicros + next.sumStakedMicros
        m.sumHeldMicros = sumHeldMicros + next.sumHeldMicros
        m.sumProfitMicros = sumProfitMicros + next.sumProfitMicros
        m.sumLossMicros = sumLossMicros + next.sumLossMicros
        m.stakedPerDistribution = Array(stakedPerDistribution.size) { stakedPerDistribution[it] + next.stakedPerDistribution[it] }
        m.net.merge(net).merge(next.net)
        m.drawdown.merge(drawdown).merge(next.drawdown)
        m.roundsPerSession.merge(roundsPerSession).merge(next.roundsPerSession)
        m.roundsToDepletion.merge(roundsToDepletion).merge(next.roundsToDepletion)
        m.deviation.merge(deviation).merge(next.deviation)
        m.maxStake = maxOf(maxStake, next.maxStake)
        m.peakBankroll = listOfNotNull(peakBankroll, next.peakBankroll).maxOrNull()
        m.lowestBankroll = listOfNotNull(lowestBankroll, next.lowestBankroll).minOrNull()
        m.longestLossStreak = maxOf(longestLossStreak, next.longestLossStreak)
        m.longestWinStreak = maxOf(longestWinStreak, next.longestWinStreak)
        m.wonRounds = wonRounds + next.wonRounds; m.lostRounds = lostRounds + next.lostRounds; m.pushedRounds = pushedRounds + next.pushedRounds
        if (keep && next.keep) {
            m.chunks = (chunks + next.chunks).toMutableList()
            m.keepFlag = true
        }
        return m
    }

    /** Valores de una columna de todas las sesiones, opcionalmente filtrados por motivo de fin. */
    public fun values(column: (SessionColumns) -> LongArray, reasons: Set<StopReason>? = null): LongArray {
        val ords = reasons?.map { it.ordinal.toByte() }?.toSet()
        val out = LongArray(chunks.sumOf { it.net.size })
        var n = 0
        for (c in chunks) {
            val col = column(c)
            for (i in col.indices) if (ords == null || c.reason[i] in ords) out[n++] = col[i]
        }
        return out.copyOf(n)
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

    /** Modelo de rueda de la simulación (equilibrada salvo que se indique un perfil experimental). */
    public val wheelModel: WheelProbabilities get() = model
    private val runner = SessionRunner(rules, this.strategy)

    /** Valor esperado exacto por unidad apostada de cada distribución (lo fija la regla, no la progresión). */
    public val expectedReturnPerDistribution: List<Rational> =
        this.strategy.distributions.map { StrategyCards.facts(it, rules, model).expectedReturnPerUnitStaked }
    private val evDouble = expectedReturnPerDistribution.map { it.toDouble() }

    /** Neto esperado exacto del conjunto: Σ (apostado con la distribución d × VE por unidad de d). Identidad de Wald. */
    public fun expectedNet(acc: MassAccumulator): Rational =
        acc.stakedPerDistribution.withIndex().fold(Rational.ZERO) { sum, (d, staked) ->
            sum + expectedReturnPerDistribution[d] * Rational.of(staked, BigInteger.valueOf(Money.SCALE))
        }

    init {
        require(model.wheel == rules.wheel) { "El modelo de rueda no corresponde a ${rules.displayName}" }
    }

    /** Simula las sesiones [from, until). Devuelve null si se canceló (el bloque se descarta entero). */
    public fun simulateBlock(from: Long, until: Long, cancelled: () -> Boolean = { false }): MassAccumulator? {
        require(from in 0..until && until <= config.sessions)
        val acc = MassAccumulator(from, until, config.keepNets, strategy.distributions.size)
        for (i in from until until) {
            if (cancelled()) return null
            val sampler = PocketSampler(model, Xoshiro256StarStar(Seeds.derive(config.masterSeed, i)))
            val r = runner.run(RandomSpinSource(sampler)) { cancelled() }
            if (r.stopReason == StopReason.MANUAL_STOP) return null
            var expected = 0.0
            for ((d, m) in r.stakedPerDistribution.withIndex()) expected += m.micros / 1e6 * evDouble[d]
            acc.add(r, expected)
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
            val percentiles = if (!acc.keepsSessions) emptyList() else percentiles(acc.values({ it.net }))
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

        /** Percentiles p5, p25, p50, p75 y p95 de importes en micras (tipo 7 de Hyndman-Fan). */
        public fun percentiles(micros: LongArray, ps: List<Double> = listOf(0.05, 0.25, 0.5, 0.75, 0.95)): List<Pair<Double, Double>> {
            if (micros.isEmpty()) return emptyList()
            val sorted = DoubleArray(micros.size) { micros[it] / 1e6 }.also { it.sort() }
            return ps.map { p -> p to Inference.percentileSorted(sorted, p) }
        }

        /** Histograma de netos en [bins] intervalos iguales entre el mínimo y el máximo. */
        public fun histogram(acc: MassAccumulator, bins: Int = 30): Pair<DoubleArray, LongArray>? =
            if (!acc.keepsSessions) null else histogram(acc.values({ it.net }), bins)

        /** Histograma de importes en micras, en [bins] intervalos iguales entre el mínimo y el máximo. */
        public fun histogram(micros: LongArray, bins: Int = 30): Pair<DoubleArray, LongArray>? {
            if (micros.isEmpty()) return null
            val lo = micros.min() / 1e6
            val hi = micros.max() / 1e6
            val edges = DoubleArray(bins + 1) { lo + (hi - lo) * it / bins }
            val counts = LongArray(bins)
            for (n in micros) {
                val x = n / 1e6
                val b = if (hi == lo) 0 else ((x - lo) / (hi - lo) * bins).toInt().coerceIn(0, bins - 1)
                counts[b]++
            }
            return edges to counts
        }

        /** Distribución acumulada empírica: valores ordenados (reducidos a ≤ [maxPoints]) y su proporción acumulada. */
        public fun cumulative(micros: LongArray, maxPoints: Int = 512): List<Pair<Double, Double>> {
            if (micros.isEmpty()) return emptyList()
            val sorted = micros.copyOf().also { it.sort() }
            val n = sorted.size
            val step = maxOf(1, n / maxPoints)
            val out = ArrayList<Pair<Double, Double>>()
            var i = 0
            while (i < n) {
                // último índice con el mismo valor: F(x) = proporción ≤ x
                var j = i
                while (j + 1 < n && sorted[j + 1] == sorted[i]) j++
                out += sorted[i] / 1e6 to (j + 1).toDouble() / n
                i = maxOf(j + 1, i + step)
            }
            if (out.last().second < 1.0) out += sorted[n - 1] / 1e6 to 1.0
            return out
        }
    }
}
