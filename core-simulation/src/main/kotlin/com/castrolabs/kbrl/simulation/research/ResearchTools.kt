package com.castrolabs.kbrl.simulation.research

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.SpinResolver
import com.castrolabs.kbrl.roulette.WheelKind
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.simulation.MassConfig
import com.castrolabs.kbrl.simulation.MassSimulation
import com.castrolabs.kbrl.simulation.NextStep
import com.castrolabs.kbrl.simulation.PocketSampler
import com.castrolabs.kbrl.simulation.SessionAnalysis
import com.castrolabs.kbrl.simulation.SessionResult
import com.castrolabs.kbrl.simulation.SessionRunner
import com.castrolabs.kbrl.simulation.SessionTracker
import com.castrolabs.kbrl.simulation.SpinSource
import com.castrolabs.kbrl.simulation.StatValue
import com.castrolabs.kbrl.simulation.StatsReport
import com.castrolabs.kbrl.simulation.Xoshiro256StarStar
import com.castrolabs.kbrl.strategies.StopReason
import com.castrolabs.kbrl.strategies.StrategyDefinition
import java.math.BigInteger

// ======================================================================================
// Rachas de ganar/perder de una distribución sobre una secuencia
// ======================================================================================

/** Rachas de rondas ganadas y perdidas de una apuesta plana con [layout] en cada tirada (empates y retenciones cortan). */
public fun SequenceAnalysis.betRuns(rules: RouletteRules, layout: BetLayout): RunAnalysis {
    require(rules.wheel == wheel) { "Las reglas no corresponden al cilindro de los datos" }
    val resolver = SpinResolver(rules)
    val kind = IntArray(Pocket.DOUBLE_ZERO_INDEX + 1)
    var pWin = 0.0
    var pLoss = 0.0
    for (p in wheel.pockets) {
        val r = resolver.resolve(layout, p)
        val net = r.grossReturn - r.newlyStaked
        kind[p.index] = when {
            r.imprisoned.isNotEmpty() -> 0
            net.isPositive -> 1
            net.isNegative -> -1
            else -> 0
        }
        val pr = model.probability(p).toDouble()
        if (kind[p.index] > 0) pWin += pr else if (kind[p.index] < 0) pLoss += pr
    }
    return runs("Apuesta del paño", "Ganadas", "Perdidas", { kind[it.index] }, pWin, pLoss)
}

// ======================================================================================
// Máquina del tiempo
// ======================================================================================

public class TimeMachineResult(
    /** Sesiones jugadas en orden sobre la secuencia (detalle reducido a partir de la 21.ª). */
    public val sessions: List<SessionAnalysis>,
    public val spinsUsed: Long,
    public val spinsAvailable: Int,
    /** Se alcanzó el máximo de sesiones antes de agotar la secuencia. */
    public val sessionLimitReached: Boolean,
) {
    public val totalNet: Money get() = sessions.fold(Money.ZERO) { a, s -> a + s.result.net }
}

/**
 * Reproduce exactamente cómo habría reaccionado una estrategia ante una secuencia histórica: la apuesta de cada
 * ronda se decide antes de leer la tirada siguiente. Con [consecutive], al terminar una sesión empieza otra con las
 * tiradas restantes (capital inicial nuevo).
 */
public object TimeMachine {
    public const val MAX_SESSIONS: Int = 10_000
    private const val DETAILED_SESSIONS = 20

    public fun replay(
        rules: RouletteRules,
        strategy: StrategyDefinition,
        pockets: List<Pocket>,
        consecutive: Boolean = false,
        maxSessions: Int = 1000,
        model: WheelProbabilities = WheelProbabilities.balanced(rules.wheel),
        cancelled: () -> Boolean = { false },
    ): TimeMachineResult? {
        require(pockets.isNotEmpty()) { "La secuencia está vacía" }
        require(pockets.all { rules.wheel.contains(it) }) { "La secuencia contiene casillas que no existen en ${rules.displayName}" }
        require(maxSessions in 1..MAX_SESSIONS)
        var i = 0
        val source = SpinSource { if (i < pockets.size) pockets[i++] else null }
        val out = ArrayList<SessionAnalysis>()
        while (i < pockets.size && out.size < maxSessions) {
            val a = SessionAnalysis.run(rules, strategy, source, if (out.size < DETAILED_SESSIONS) 1024 else 16, model, cancelled) ?: return null
            out += a
            if (!consecutive || a.result.stopReason == StopReason.SEQUENCE_EXHAUSTED) break
            if (cancelled()) return null
        }
        return TimeMachineResult(out, i.toLong(), pockets.size, consecutive && i < pockets.size && out.size >= maxSessions)
    }
}

// ======================================================================================
// Pruebas de resistencia
// ======================================================================================

public enum class StressScenario(public val displayName: String, public val description: String) {
    WORST_ALWAYS("Siempre el peor resultado", "Cada ronda termina con el resultado más desfavorable para la apuesta: muestra el camino determinista hasta la ruina o el límite."),
    LOSS_STREAK_START("Racha perdedora inicial", "Las primeras N rondas pierden; después, tiradas aleatorias."),
    LOSS_STREAK_LATE("Racha perdedora tardía", "Tiradas aleatorias hasta la ronda M; después, N rondas perdidas seguidas y de nuevo aleatorias."),
    ZERO_BURST("Ráfaga de ceros", "Las primeras N tiradas son cero; después, tiradas aleatorias."),
    CHOPPY("Alternancia", "Las rondas alternan el mejor y el peor resultado posible."),
}

public data class StressConfig(
    val scenario: StressScenario,
    /** N: longitud de la racha o de la ráfaga. */
    val length: Int = 10,
    /** M: ronda a partir de la cual empieza la racha tardía. */
    val startRound: Int = 50,
    val spinCap: Long = 2000,
    val seed: Long = 20261224L,
) {
    public fun validate(): List<String> = buildList {
        if (length !in 1..10_000) add("La longitud debe estar entre 1 y 10 000")
        if (startRound !in 0..1_000_000) add("La ronda de inicio debe estar entre 0 y 1 000 000")
        if (spinCap !in 1..1_000_000) add("El tope de tiradas debe estar entre 1 y 1 000 000")
    }
}

public data class StressCase(val initialBankroll: Money, val maxPerSpin: Money?)

public class StressOutcome(public val case: StressCase, public val result: SessionResult, public val tracker: SessionTracker)

/**
 * Ejecuta un escenario desfavorable para cada combinación de capital inicial y máximo de mesa por tirada.
 * Elegir el resultado según la apuesta es parte del escenario de prueba; la estrategia sigue sin ver la tirada
 * antes de apostar. Las partes aleatorias usan la misma semilla en todos los casos.
 */
public class StressTest(
    public val rules: RouletteRules,
    public val strategy: StrategyDefinition,
    public val config: StressConfig,
    public val capitals: List<Money>,
    public val tableMaxima: List<Money?> = listOf(null),
) {
    init {
        val errors = config.validate()
        require(errors.isEmpty()) { errors.joinToString("; ") }
        require(capitals.isNotEmpty() && capitals.size <= 12) { "Indique entre 1 y 12 capitales" }
        require(tableMaxima.isNotEmpty() && tableMaxima.size <= 12) { "Indique entre 1 y 12 máximos de mesa" }
        require(capitals.all { it.isPositive }) { "Los capitales deben ser positivos" }
        require(tableMaxima.all { it == null || it.isPositive }) { "Los máximos de mesa deben ser positivos" }
        require(strategy.distributions.all { it.wheel == rules.wheel }) { "La estrategia no corresponde al cilindro" }
    }

    public val cases: List<StressCase> = capitals.flatMap { c -> tableMaxima.map { StressCase(c, it) } }

    public fun variant(case: StressCase): StrategyDefinition = strategy.copy(
        session = strategy.session.copy(
            initialBankroll = case.initialBankroll,
            stopLoss = strategy.session.stopLoss?.let { minOf(it, case.initialBankroll) },
            maxSpins = minOf(strategy.session.maxSpins ?: Long.MAX_VALUE, config.spinCap),
            limits = if (case.maxPerSpin == null) strategy.session.limits else strategy.session.limits.copy(maxTotalPerSpin = case.maxPerSpin),
        ),
    )

    public fun run(cancelled: () -> Boolean = { false }): List<StressOutcome>? = cases.map { run(it, cancelled) ?: return null }

    public fun run(case: StressCase, cancelled: () -> Boolean = { false }): StressOutcome? {
        val s = variant(case)
        val resolver = SpinResolver(rules)
        val sampler = PocketSampler(WheelProbabilities.balanced(rules.wheel), Xoshiro256StarStar(config.seed))
        val tieRng = Xoshiro256StarStar(config.seed xor 0x9E3779B97F4A7C15uL.toLong())
        val live = SessionRunner(rules, s).start(reportRounds = true)
        val tracker = SessionTracker(s.session.initialBankroll, 512)
        var round = 0
        var spins = 0L
        while (true) {
            val step = live.next()
            if (step is NextStep.Finished) { tracker.close(); return StressOutcome(case, step.result, tracker) }
            if ((spins and 0x3FF) == 0L && cancelled()) return null
            val prisoners = (step as? NextStep.PrisonSpin)?.prisoners.orEmpty()
            if (step is NextStep.Bet) round++
            val layout = if (step is NextStep.Bet) step.layout else BetLayout.EMPTY
            val mode = mode(round, spins)
            val pocket = when (mode) {
                Mode.RANDOM -> sampler.next()
                Mode.ZERO -> rules.wheel.zeroPockets.first()
                Mode.WORST, Mode.BEST -> extreme(resolver, layout, prisoners, mode == Mode.WORST, tieRng)
            }
            spins++
            live.spin(pocket).completedRound?.let(tracker::onRound)
        }
    }

    private enum class Mode { RANDOM, WORST, BEST, ZERO }

    private fun mode(round: Int, spins: Long): Mode = when (config.scenario) {
        StressScenario.WORST_ALWAYS -> Mode.WORST
        StressScenario.LOSS_STREAK_START -> if (round <= config.length) Mode.WORST else Mode.RANDOM
        StressScenario.LOSS_STREAK_LATE -> if (round > config.startRound && round <= config.startRound + config.length) Mode.WORST else Mode.RANDOM
        StressScenario.ZERO_BURST -> if (spins < config.length) Mode.ZERO else Mode.RANDOM
        StressScenario.CHOPPY -> if (round % 2 == 1) Mode.BEST else Mode.WORST
    }

    /** Casilla con el peor (o mejor) valor inmediato: devuelto + mitad de lo retenido. Empates al azar (semilla fija). */
    private fun extreme(resolver: SpinResolver, layout: BetLayout, prisoners: List<com.castrolabs.kbrl.roulette.ImprisonedBet>, worst: Boolean, rng: Xoshiro256StarStar): Pocket {
        var best = Long.MIN_VALUE
        val ties = ArrayList<Pocket>()
        for (p in rules.wheel.pockets) {
            val r = resolver.resolve(layout, p, prisoners)
            val score = (r.grossReturn.micros + r.heldAmount.micros / 2).let { if (worst) -it else it }
            if (score > best) { best = score; ties.clear(); ties += p } else if (score == best) ties += p
        }
        return if (ties.size == 1) ties[0] else ties[rng.nextLong(ties.size.toLong()).toInt()]
    }
}

// ======================================================================================
// Laboratorio de sensibilidad
// ======================================================================================

public enum class SensitivityParameter(public val displayName: String, public val isMoney: Boolean) {
    INITIAL_CAPITAL("Capital inicial", true),
    BASE_UNIT("Unidad base", true),
    TARGET("Objetivo de ganancia", true),
    STOP_LOSS("Límite de pérdida", true),
    TABLE_MAX("Máximo de mesa por tirada", true),
    MAX_SPINS("Tiradas por sesión", false),
    ;

    /** Variante de [s] con el parámetro en [value] (micras si es un importe, número si no). */
    public fun apply(s: StrategyDefinition, value: Long): StrategyDefinition {
        val r = s.session
        val m = Money(value)
        val session = when (this) {
            INITIAL_CAPITAL -> r.copy(initialBankroll = m)
            BASE_UNIT -> r.copy(baseUnit = m, stakeStep = if (value % r.stakeStep.micros == 0L) r.stakeStep else m)
            TARGET -> r.copy(targetProfit = m)
            STOP_LOSS -> r.copy(stopLoss = m)
            TABLE_MAX -> r.copy(limits = r.limits.copy(maxTotalPerSpin = m))
            MAX_SPINS -> r.copy(maxSpins = value)
        }
        return s.copy(session = session)
    }
}

/**
 * Misma estrategia, mismas semillas, un parámetro distinto en cada variante: las diferencias se deben al parámetro.
 */
public class SensitivityAnalysis(
    public val rules: RouletteRules,
    public val strategy: StrategyDefinition,
    public val parameter: SensitivityParameter,
    public val values: List<Long>,
    public val sessions: Long,
    public val masterSeed: Long,
    public val spinCapPerSession: Long,
    public val wheelModel: WheelProbabilities? = null,
) {
    public val variants: List<StrategyDefinition>

    init {
        require(values.size in 2..MAX_VALUES) { "Indique entre 2 y $MAX_VALUES valores" }
        require(values.distinct().size == values.size) { "Hay valores repetidos" }
        require(values.all { it > 0 }) { "Los valores deben ser positivos" }
        variants = values.map { v ->
            val s = parameter.apply(strategy, v)
            val errors = s.validate()
            require(errors.isEmpty()) { "Valor ${if (parameter.isMoney) Money(v).toString() else v.toString()}: ${errors.joinToString("; ")}" }
            s
        }
        val total = BigInteger.valueOf(sessions).multiply(BigInteger.valueOf(spinCapPerSession)).multiply(BigInteger.valueOf(values.size.toLong()))
        require(total <= BigInteger.valueOf(MassConfig.MAX_TOTAL_SPINS)) { "Demasiadas tiradas en total (máximo ${MassConfig.MAX_TOTAL_SPINS})" }
    }

    public val simulations: List<MassSimulation> = variants.map { MassSimulation(rules, it, MassConfig(sessions, masterSeed, spinCapPerSession, wheelModel)) }

    public companion object {
        public const val MAX_VALUES: Int = 12
    }
}

// ======================================================================================
// Detector de falsas estrategias
// ======================================================================================

public data class Finding(val text: String, val severe: Boolean)

public data class FalseStrategyVerdict(val flagged: Boolean, val summary: String, val findings: List<Finding>)

/**
 * Señala el patrón de "falsa estrategia": muchas sesiones ganadoras junto a una esperanza negativa o pérdidas raras
 * y grandes que dominan el resultado. No es una prueba estadística: es una lectura del informe.
 */
public object FalseStrategyDetector {
    public fun evaluate(report: StatsReport): FalseStrategyVerdict {
        fun prop(id: String) = (report[id]?.value as? StatValue.Proportion)?.p
        fun amount(id: String) = (report[id]?.value as? StatValue.Amount)?.value
        val sessions = (report["sessions"]?.value as? StatValue.Count)?.n ?: 0L
        val pWin = prop("win_sessions") ?: 0.0
        val pLoss = prop("loss_sessions") ?: 0.0
        val ev = (report["ev_per_unit"]?.value as? StatValue.Exact)?.value
        val evNegative = ev != null && ev.signum() < 0
        val findings = ArrayList<Finding>()
        val r1 = pWin > 0.5 && evNegative
        if (r1) findings += Finding("${pct(pWin)} de sesiones ganadoras con un valor esperado negativo por unidad apostada (${ev!!.toDouble().let { String.format(java.util.Locale.ROOT, "%.4f", it) }}).", true)
        val median = amount("median")
        val mean = amount("mean_net")
        val r2 = median != null && mean != null && median > 0 && mean < 0
        if (r2) findings += Finding("La mediana es positiva pero la media es negativa: muchas ganancias pequeñas y pocas pérdidas grandes.", true)
        val gp = amount("gross_profit")
        val gl = amount("gross_loss")
        var r3 = false
        if (gp != null && gl != null && pWin > 0 && pLoss > 0 && sessions > 0) {
            val avgGain = gp / (pWin * sessions)
            val avgLoss = gl / (pLoss * sessions)
            if (avgGain > 0) {
                val ratio = avgLoss / avgGain
                r3 = ratio >= 3 && pWin > pLoss
                if (r3) findings += Finding("Una sesión perdedora pierde en promedio ${String.format(java.util.Locale.ROOT, "%.1f", ratio)} veces lo que gana una ganadora.", true)
            }
        }
        val depletion = prop("depletion") ?: 0.0
        val r4 = depletion >= 0.01 && pWin >= 0.6
        if (r4) findings += Finding("El capital se agota en ${pct(depletion)} de las sesiones aunque la mayoría terminen ganando.", true)
        if (sessions in 1 until 100) findings += Finding("Solo $sessions sesiones: las pérdidas extremas pueden no haber aparecido todavía.", false)
        val flagged = r1 && (r2 || r3 || r4)
        val summary = when {
            flagged -> "Posible falsa estrategia: gana a menudo, pero las pérdidas raras y grandes dominan el resultado."
            ev != null && ev.signum() >= 0 -> "Valor esperado no negativo con este modelo de rueda: solo es posible en una rueda experimental con sesgo."
            else -> "No muestra el patrón de falsa estrategia, pero su valor esperado sigue siendo negativo: ninguna progresión lo cambia."
        }
        return FalseStrategyVerdict(flagged, summary, findings)
    }

    private fun pct(p: Double) = String.format(java.util.Locale.ROOT, "%.1f %%", p * 100)
}

// ======================================================================================
// Perfiles de rueda y conjuntos de datos
// ======================================================================================

/** Perfil de rueda: pesos por casilla (orden del paño) para datos históricos o ruedas experimentales. */
public data class WheelProfile(
    val id: String,
    val name: String,
    val wheel: WheelKind,
    /** Peso por casilla en el orden de [WheelKind.pockets]. */
    val weights: List<Long>,
    val origin: DataOrigin,
    val notes: String = "",
    /** Tiradas de las que se estimó (0 si se definió a mano). */
    val sourceSpins: Long = 0,
) {
    public fun validate(): List<String> = buildList {
        if (id.isBlank()) add("Identificador vacío")
        if (name.isBlank()) add("Nombre vacío")
        if (weights.size != wheel.pockets.size) add("Se necesitan ${wheel.pockets.size} pesos")
        if (weights.any { it < 0 }) add("Hay pesos negativos")
        if (weights.all { it == 0L }) add("Todos los pesos son cero")
        if (weights.any { it > MAX_WEIGHT }) add("Peso demasiado grande (máximo $MAX_WEIGHT)")
    }

    val isBalanced: Boolean get() = weights.isNotEmpty() && weights.all { it == weights[0] }

    public fun model(): WheelProbabilities {
        val errors = validate()
        require(errors.isEmpty()) { errors.joinToString("; ") }
        return if (isBalanced) WheelProbabilities.balanced(wheel) else WheelProbabilities.experimental(wheel, name, weights.toLongArray())
    }

    public companion object {
        public const val MAX_WEIGHT: Long = 1_000_000_000L

        public fun balanced(wheel: WheelKind): WheelProfile =
            WheelProfile("balanced-${wheel.name.lowercase()}", "Rueda equilibrada (${wheel.pockets.size} casillas)", wheel, List(wheel.pockets.size) { 1L }, DataOrigin.MANUAL)

        /**
         * Perfil estimado de unas frecuencias observadas con suavizado de Laplace ([smoothing] añadido a cada
         * casilla). Es una descripción de los datos, no una prueba de sesgo.
         */
        public fun fromCounts(id: String, name: String, wheel: WheelKind, counts: LongArray, origin: DataOrigin, smoothing: Long = 1): WheelProfile {
            require(smoothing >= 0)
            val w = wheel.pockets.map { counts[it.index] + smoothing }
            return WheelProfile(id, name, wheel, w, origin, "Estimado de ${counts.sum()} tiradas con suavizado +$smoothing", counts.sum())
        }
    }
}

/** Conjunto de tiradas con su procedencia (histórico, simulado o manual). */
public data class SpinDataset(
    val id: String,
    val name: String,
    val wheel: WheelKind,
    val origin: DataOrigin,
    val pockets: List<Pocket>,
    val notes: String = "",
    /** Fecha de cada tirada en segundos desde 1970 (hora local sin zona), o null si el conjunto no tiene fechas. */
    val dates: LongArray? = null,
    /** Identificador opcional de la rueda física (mesa) de la que proceden los datos. */
    val wheelId: String = "",
) {
    public fun validate(): List<String> = buildList {
        if (id.isBlank()) add("Identificador vacío")
        if (dates != null && dates.size != pockets.size) add("Hay fechas que no corresponden a ninguna tirada")
        if (name.isBlank()) add("Nombre vacío")
        if (pockets.isEmpty()) add("No hay tiradas")
        if (pockets.size > MAX_SPINS) add("Demasiadas tiradas (máximo $MAX_SPINS)")
        if (pockets.any { !wheel.contains(it) }) add("Hay casillas que no existen en este cilindro")
    }

    public companion object {
        public const val MAX_SPINS: Int = 2_000_000

        /** Conjunto simulado con el generador documentado (siempre marcado como simulado). */
        public fun simulated(id: String, name: String, model: WheelProbabilities, spins: Int, seed: Long): SpinDataset {
            require(spins in 1..MAX_SPINS)
            val s = PocketSampler(model, Xoshiro256StarStar(seed))
            return SpinDataset(id, name, model.wheel, DataOrigin.SIMULATED, List(spins) { s.next() }, "Modelo «${model.name}», semilla $seed")
        }
    }
}
