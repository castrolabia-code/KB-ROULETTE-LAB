package com.castrolabs.kbrl.simulation

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.ImprisonedBet
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.SpinResolver
import com.castrolabs.kbrl.roulette.ZeroRule
import com.castrolabs.kbrl.strategies.CapitalPolicy
import com.castrolabs.kbrl.strategies.ChipDistribution
import com.castrolabs.kbrl.strategies.StopReason
import com.castrolabs.kbrl.strategies.StrategyCards
import com.castrolabs.kbrl.strategies.StrategyDefinition
import com.castrolabs.kbrl.strategies.TableLimitPolicy
import com.castrolabs.kbrl.strategies.progression.ProgressionContext
import com.castrolabs.kbrl.strategies.progression.ProgressionEngine
import com.castrolabs.kbrl.strategies.progression.ProgressionState
import com.castrolabs.kbrl.strategies.progression.RoundOutcome

/** Fuente de tiradas. La estrategia nunca la ve: el ejecutor fija la apuesta antes de pedir la tirada. */
public fun interface SpinSource {
    /** Próxima casilla, o null si la fuente se agotó. */
    public fun next(): Pocket?
}

/** Secuencia fija (importada o de prueba). */
public class FixedSpinSource(private val pockets: List<Pocket>) : SpinSource {
    private var i = 0
    override fun next(): Pocket? = if (i < pockets.size) pockets[i++] else null
}

/** Tiradas aleatorias del generador documentado. */
public class RandomSpinSource(private val sampler: PocketSampler) : SpinSource {
    override fun next(): Pocket = sampler.next()
}

/** Registro de una ronda (apuesta + tiradas necesarias para resolver las fichas en prisión). */
public data class RoundRecord(
    val round: Long,
    val pockets: List<Pocket>,
    val distributionIndex: Int,
    val units: Rational,
    val unitValue: Money,
    val staked: Money,
    val net: Money,
    val bankrollAfter: Money,
    /** null si la sesión terminó antes de resolver las fichas en prisión. */
    val outcome: RoundOutcome?,
)

public data class SessionResult(
    val stopReason: StopReason,
    val spins: Long,
    val rounds: Long,
    val initialBankroll: Money,
    val finalBankroll: Money,
    /** Importe retenido en prisión al terminar (solo si la sesión cortó una ronda sin resolver). */
    val heldAtEnd: Money,
    val peakBankroll: Money,
    val lowestBankroll: Money,
    val maxDrawdown: Money,
    val maxStake: Money,
    val totalStaked: Money,
    val wins: Long,
    val losses: Long,
    val pushes: Long,
    val longestWinStreak: Int,
    val longestLossStreak: Int,
    val cyclesCompleted: Long,
    val cappedRounds: Long,
    val trace: List<RoundRecord>,
    /** Suma de los netos positivos de las rondas. */
    val grossProfit: Money = Money.ZERO,
    /** Suma (en valor absoluto) de los netos negativos de las rondas. grossProfit − grossLoss = net. */
    val grossLoss: Money = Money.ZERO,
    /** Importe apostado con cada distribución de la estrategia (mismo orden que en la estrategia). */
    val stakedPerDistribution: List<Money> = emptyList(),
) {
    val net: Money get() = finalBankroll - initialBankroll
}

/** Próximo paso de una sesión en vivo. */
public sealed interface NextStep {
    /** Apuesta decidida ANTES de conocer la tirada. */
    public class Bet(
        public val distributionIndex: Int,
        public val distribution: ChipDistribution,
        public val unitValue: Money,
        public val units: Rational,
        public val staked: Money,
        public val capped: Boolean,
        private val catalog: BetCatalog,
    ) : NextStep {
        public val layout: BetLayout by lazy { BetLayout.of(distribution.legs.map { catalog.require(it.spotId) to unitValue * it.units }) }
    }

    /** Giro sin apuesta nueva para resolver fichas en prisión. */
    public class PrisonSpin(public val prisoners: List<ImprisonedBet>) : NextStep

    public class Finished(public val result: SessionResult) : NextStep
}

/** Informe de un giro aplicado a una sesión en vivo. */
public data class SpinReport(
    val pocket: Pocket,
    val newlyStaked: Money,
    val grossReturn: Money,
    val bankrollAfter: Money,
    val prisonersAfter: List<ImprisonedBet>,
    /** Registro de la ronda si este giro la completó. */
    val completedRound: RoundRecord?,
)

/**
 * Ejecuta sesiones de una estrategia (A + B + C).
 *
 * Semántica (decisión D-024): una ronda = colocar la apuesta, girar y, si quedan fichas en prisión, seguir girando
 * sin apuestas nuevas hasta resolverlas. Cada giro cuenta como tirada. La progresión recibe el resultado NETO de la
 * ronda completa. El capital solo cambia por flujos reales: se descuenta al apostar y se acredita lo devuelto.
 */
public class SessionRunner(
    private val rules: RouletteRules,
    private val strategy: StrategyDefinition,
    private val traceLimit: Int = 0,
    /** Camino rápido sin asignaciones (reglas sin En Prison). Desactivarlo solo para verificar que coincide con el lento. */
    private val useFastPath: Boolean = true,
) {
    private val resolver = SpinResolver(rules)
    private val catalog = BetCatalog.of(rules)
    private val session = strategy.session
    private val program = strategy.progression
    private val maxSpins = session.maxSpins
    private val maxRounds = session.maxRounds
    private val targetProfit = session.targetProfit
    private val stopLoss = session.stopLoss

    init {
        val errors = strategy.validate()
        require(errors.isEmpty()) { "Estrategia inválida: ${errors.joinToString("; ")}" }
        require(strategy.distributions.all { it.wheel == rules.wheel }) { "La estrategia no corresponde al cilindro de ${rules.displayName}" }
        for (d in strategy.distributions) d.toLayout(session.baseUnit, catalog)
    }

    private val dists = strategy.distributions
    private val winNetPerUnit: List<Rational> = dists.map { StrategyCards.minWinNetPerUnit(it, rules) }
    private val totalUnits = LongArray(dists.size) { dists[it].totalUnits }
    private val minLegUnits = LongArray(dists.size) { i -> dists[i].legs.minOf { it.units } }
    private val maxInsideLegUnits = LongArray(dists.size) { i -> dists[i].legs.filter { !catalog.require(it.spotId).type.isOutside }.maxOfOrNull { it.units } ?: 0L }
    private val maxOutsideLegUnits = LongArray(dists.size) { i -> dists[i].legs.filter { catalog.require(it.spotId).type.isOutside }.maxOfOrNull { it.units } ?: 0L }

    /**
     * Camino rápido (sin estado de prisión): devolución bruta por casilla, en medias unidades, para 1 unidad base por pata.
     * La devolución es lineal en el valor de la unidad, así que gross = valor × g2 / 2 de forma exacta.
     */
    private val grossHalfUnits: Array<IntArray>? = if (!useFastPath || rules.zeroRule is ZeroRule.EnPrison) null else Array(dists.size) { i ->
        val layout = dists[i].toLayout(Money.ofUnits(2), catalog) // 2 unidades: la mitad (La Partage) sigue siendo entera
        IntArray(Pocket.DOUBLE_ZERO_INDEX + 1) { idx ->
            if (!rules.wheel.contains(Pocket(idx))) 0 else {
                val g = resolver.resolve(layout, Pocket(idx)).grossReturn.micros
                require(g % Money.SCALE == 0L)
                Math.toIntExact(g / Money.SCALE) // = medias unidades para 1 unidad base
            }
        }
    }

    private class Plan(val unitValue: Money, val units: Rational, val capped: Boolean, val state: ProgressionState)

    private fun exceedsMax(i: Int, unitValue: Money): Boolean = try {
        val l = session.limits
        val mi = l.maxInsidePerSpot
        val mo = l.maxOutsidePerSpot
        val mt = l.maxTotalPerSpin
        (mi != null && maxInsideLegUnits[i] > 0 && unitValue * maxInsideLegUnits[i] > mi) ||
            (mo != null && maxOutsideLegUnits[i] > 0 && unitValue * maxOutsideLegUnits[i] > mo) ||
            (mt != null && unitValue * totalUnits[i] > mt)
    } catch (_: ArithmeticException) { true }

    /** Mayor valor por unidad que respeta los máximos de mesa, redondeado hacia abajo al paso. */
    private fun maxAllowedUnitValue(i: Int): Money? {
        val l = session.limits
        var best = Long.MAX_VALUE
        l.maxInsidePerSpot?.let { if (maxInsideLegUnits[i] > 0) best = minOf(best, it.micros / maxInsideLegUnits[i]) }
        l.maxOutsidePerSpot?.let { if (maxOutsideLegUnits[i] > 0) best = minOf(best, it.micros / maxOutsideLegUnits[i]) }
        l.maxTotalPerSpin?.let { best = minOf(best, it.micros / totalUnits[i]) }
        return if (best == Long.MAX_VALUE) null else Money(best - best % session.stakeStep.micros)
    }

    /** Planifica la apuesta; devuelve el motivo de fin si no se puede apostar. */
    private fun plan(state: ProgressionState, bankroll: Money, allowReset: Boolean): Any {
        val i = state.distributionIndex
        val ctx = ProgressionContext(session.baseUnit, session.stakeStep, bankroll, winNetPerUnit[i])
        val dec = try { ProgressionEngine.decide(program, state, ctx) } catch (_: ArithmeticException) {
            return capitalFailure(state, bankroll, allowReset)
        }
        if (dec.stop) return StopReason.STRATEGY_STOP
        var unitValue = dec.unitValue
        var capped = dec.capped
        if (exceedsMax(i, unitValue)) {
            when (session.onTableLimit) {
                TableLimitPolicy.STOP -> return StopReason.TABLE_LIMIT
                TableLimitPolicy.CAP_AT_LIMIT -> {
                    unitValue = maxAllowedUnitValue(i) ?: return StopReason.TABLE_LIMIT
                    capped = true
                }
                TableLimitPolicy.RESET_PROGRESSION ->
                    return if (allowReset) plan(ProgressionEngine.resetForPolicy(program, state), bankroll, false) else StopReason.TABLE_LIMIT
            }
        }
        if (!unitValue.isPositive || unitValue * minLegUnits[i] < session.limits.minPerSpot) return StopReason.TABLE_LIMIT
        val cost = try { unitValue * totalUnits[i] } catch (_: ArithmeticException) { return capitalFailure(state, bankroll, allowReset) }
        if (cost > bankroll) return capitalFailure(state, bankroll, allowReset)
        return Plan(unitValue, unitValue.toRational() / session.baseUnit.toRational(), capped, state)
    }

    private fun capitalFailure(state: ProgressionState, bankroll: Money, allowReset: Boolean): Any =
        when (session.onInsufficientCapital) {
            CapitalPolicy.STOP -> StopReason.INSUFFICIENT_CAPITAL
            CapitalPolicy.RESET_PROGRESSION ->
                if (allowReset) plan(ProgressionEngine.resetForPolicy(program, state), bankroll, false) else StopReason.INSUFFICIENT_CAPITAL
        }

    /** Sesión paso a paso: [LiveSession.next] decide la apuesta; [LiveSession.spin] aplica la tirada. */
    /** [reportRounds]: construir el registro de cada ronda para [SpinReport.completedRound] aunque no se guarde traza. */
    public fun start(reportRounds: Boolean = false): LiveSession = LiveSession(reportRounds)

    public inner class LiveSession internal constructor(private val reportRounds: Boolean) {
        private var state = ProgressionEngine.initial(program)
        public var bankroll: Money = session.initialBankroll
            private set
        private var peak = bankroll
        private var lowest = bankroll
        private var maxDd = Money.ZERO
        private var maxStake = Money.ZERO
        private var totalStaked = Money.ZERO
        public var spins: Long = 0L
            private set
        public var rounds: Long = 0L
            private set
        private var wins = 0L
        private var losses = 0L
        private var pushes = 0L
        private var longestWin = 0
        private var longestLoss = 0
        private var winRun = 0
        private var lossRun = 0
        private var capped = 0L
        private var grossProfit = 0L
        private var grossLoss = 0L
        private val stakedPerDist = LongArray(dists.size)
        private val trace = ArrayList<RoundRecord>(minOf(traceLimit, 4096))
        private var finished: SessionResult? = null

        // Ronda en curso
        private var pending: NextStep.Bet? = null
        private var inRound = false
        private var roundBet: NextStep.Bet? = null
        private var roundStart = Money.ZERO
        private var roundPockets: ArrayList<Pocket>? = null
        private var prisoners: List<ImprisonedBet> = emptyList()

        public val progressionState: ProgressionState get() = state
        public val prisonersPending: List<ImprisonedBet> get() = prisoners
        public val result: SessionResult? get() = finished

        /** Verdadero si no hay una ronda en curso (ninguna ficha en prisión pendiente). */
        public val betweenRounds: Boolean get() = !inRound

        /** Decide el próximo paso. [stopRequested] solo se atiende entre rondas (nunca con fichas en prisión). */
        public fun next(stopRequested: Boolean = false): NextStep {
            finished?.let { return NextStep.Finished(it) }
            if (inRound) {
                if (maxSpins != null && spins >= maxSpins) return NextStep.Finished(finish(StopReason.SPIN_LIMIT))
                return NextStep.PrisonSpin(prisoners)
            }
            pending?.let { return it }
            if (stopRequested) return NextStep.Finished(finish(StopReason.MANUAL_STOP))
            if (maxRounds != null && rounds >= maxRounds) return NextStep.Finished(finish(StopReason.ROUND_LIMIT))
            if (maxSpins != null && spins >= maxSpins) return NextStep.Finished(finish(StopReason.SPIN_LIMIT))
            val i = state.distributionIndex
            if (session.baseUnit * totalUnits[i] > bankroll) return NextStep.Finished(finish(StopReason.RUIN))
            return when (val p = plan(state, bankroll, allowReset = true)) {
                is StopReason -> NextStep.Finished(finish(p))
                is Plan -> {
                    state = p.state
                    val d = state.distributionIndex
                    NextStep.Bet(d, dists[d], p.unitValue, p.units, p.unitValue * totalUnits[d], p.capped, catalog).also { pending = it }
                }
                else -> error("plan")
            }
        }

        /** Aplica una tirada. Requiere haber llamado a [next] y que no haya terminado. */
        public fun spin(pocket: Pocket): SpinReport {
            check(finished == null) { "La sesión terminó" }
            require(rules.wheel.contains(pocket)) { "La casilla $pocket no existe en ${rules.displayName}" }
            var staked = Money.ZERO
            val gross: Money
            if (!inRound) {
                val bet = checkNotNull(pending) { "Llame a next() antes de girar" }
                pending = null
                inRound = true
                roundBet = bet
                roundStart = bankroll
                roundPockets = if (reportRounds || traceLimit > trace.size) ArrayList(2) else null
                staked = bet.staked
                bankroll -= staked
                totalStaked += staked
                stakedPerDist[bet.distributionIndex] = Math.addExact(stakedPerDist[bet.distributionIndex], staked.micros)
                if (staked > maxStake) maxStake = staked
                if (bet.capped) capped++
                val g2 = grossHalfUnits
                if (g2 != null && bet.unitValue.micros % 2L == 0L) {
                    gross = Money(Math.multiplyExact(bet.unitValue.micros / 2L, g2[bet.distributionIndex][pocket.index].toLong()))
                    prisoners = emptyList()
                } else {
                    val res = resolver.resolve(bet.layout, pocket, emptyList())
                    gross = res.grossReturn
                    prisoners = res.imprisoned
                }
            } else {
                val res = resolver.resolve(BetLayout.EMPTY, pocket, prisoners)
                gross = res.grossReturn
                prisoners = res.imprisoned
            }
            spins++
            roundPockets?.add(pocket)
            bankroll += gross
            var record: RoundRecord? = null
            if (prisoners.isEmpty()) record = completeRound()
            return SpinReport(pocket, staked, gross, bankroll, prisoners, record)
        }

        private fun completeRound(): RoundRecord? {
            val bet = roundBet!!
            inRound = false
            rounds++
            val net = bankroll - roundStart
            addGross(net)
            val outcome = when { net.isPositive -> RoundOutcome.WIN; net.isNegative -> RoundOutcome.LOSS; else -> RoundOutcome.PUSH }
            when (outcome) {
                RoundOutcome.WIN -> { wins++; winRun++; lossRun = 0 }
                RoundOutcome.LOSS -> { losses++; lossRun++; winRun = 0 }
                RoundOutcome.PUSH -> { pushes++; winRun = 0; lossRun = 0 }
            }
            state = ProgressionEngine.update(program, state, outcome, net, bet.units, session.baseUnit, dists.size)
            if (winRun > longestWin) longestWin = winRun
            if (lossRun > longestLoss) longestLoss = lossRun
            trackExtremes()
            val record = roundPockets?.let { RoundRecord(rounds, it, bet.distributionIndex, bet.units, bet.unitValue, bet.staked, net, bankroll, outcome) }
            if (record != null && traceLimit > trace.size) trace += record
            roundBet = null
            roundPockets = null
            if (state.stopRequested) finish(StopReason.STRATEGY_STOP)
            else if (targetProfit != null && bankroll - session.initialBankroll >= targetProfit) finish(StopReason.TARGET_REACHED)
            else if (stopLoss != null && session.initialBankroll - bankroll >= stopLoss) finish(StopReason.STOP_LOSS)
            return record
        }

        private fun addGross(net: Money) {
            if (net.isPositive) grossProfit = Math.addExact(grossProfit, net.micros)
            else if (net.isNegative) grossLoss = Math.subtractExact(grossLoss, net.micros)
        }

        private fun trackExtremes() {
            if (bankroll > peak) peak = bankroll
            if (bankroll < lowest) lowest = bankroll
            if (peak - bankroll > maxDd) maxDd = peak - bankroll
        }

        /**
         * Estado actual como resultado provisional (sesión en curso): mismo formato que el final, sin traza. El motivo
         * de fin es provisional y no debe mostrarse como tal.
         */
        public fun snapshot(): SessionResult = finished ?: SessionResult(
            StopReason.MANUAL_STOP, spins, rounds, session.initialBankroll, bankroll, prisoners.fold(Money.ZERO) { a, b -> a + b.amount },
            maxOf(peak, bankroll), minOf(lowest, bankroll), maxDd, maxStake, totalStaked, wins, losses, pushes, longestWin, longestLoss,
            state.cycles, capped, emptyList(), Money(grossProfit), Money(grossLoss), stakedPerDist.map { Money(it) },
        )

        /** Termina la sesión. Una ronda cortada con fichas en prisión cuenta como ronda y su retenido se informa aparte. */
        public fun finish(reason: StopReason): SessionResult {
            finished?.let { return it }
            pending = null
            var held = Money.ZERO
            if (inRound) {
                held = prisoners.fold(Money.ZERO) { a, b -> a + b.amount }
                rounds++
                addGross(bankroll - roundStart)
                trackExtremes()
                val bet = roundBet!!
                roundPockets?.takeIf { traceLimit > trace.size }?.let { trace += RoundRecord(rounds, it, bet.distributionIndex, bet.units, bet.unitValue, bet.staked, bankroll - roundStart, bankroll, null) }
                inRound = false
            }
            return SessionResult(
                reason, spins, rounds, session.initialBankroll, bankroll, held, peak, lowest, maxDd, maxStake, totalStaked,
                wins, losses, pushes, longestWin, longestLoss, state.cycles, capped, trace.toList(),
                Money(grossProfit), Money(grossLoss), stakedPerDist.map { Money(it) },
            ).also { finished = it }
        }
    }

    /** Ejecuta la sesión completa. [stopRequested] se consulta antes de cada ronda (cancelación y pausa). */
    public fun run(source: SpinSource, stopRequested: () -> Boolean = { false }): SessionResult {
        val s = start()
        while (true) {
            when (val step = s.next(s.betweenRounds && stopRequested())) {
                is NextStep.Finished -> return step.result
                else -> {
                    val pocket = source.next() ?: return s.finish(StopReason.SEQUENCE_EXHAUSTED)
                    s.spin(pocket)
                }
            }
        }
    }
}
