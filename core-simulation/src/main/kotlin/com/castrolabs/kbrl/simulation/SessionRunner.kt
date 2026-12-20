package com.castrolabs.kbrl.simulation

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.ImprisonedBet
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.SpinResolver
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
) {
    val net: Money get() = finalBankroll - initialBankroll
}

/**
 * Ejecuta una sesión de una estrategia (A + B + C) sobre una fuente de tiradas.
 *
 * Semántica (decisión D-024): una ronda = colocar la apuesta, girar y, si quedan fichas en prisión, seguir girando
 * sin apuestas nuevas hasta resolverlas. Cada giro cuenta como tirada. La progresión recibe el resultado NETO de la
 * ronda completa. El capital solo cambia por flujos reales: se descuenta al apostar y se acredita lo devuelto.
 */
public class SessionRunner(
    private val rules: RouletteRules,
    private val strategy: StrategyDefinition,
    private val traceLimit: Int = 0,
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

    /** Beneficio neto mínimo de un acierto con 1 unidad base por pata, expresado en unidades base. */
    private val winNetPerUnit: List<Rational> = strategy.distributions.map { StrategyCards.minWinNetPerUnit(it, rules) }

    private sealed interface Plan {
        data class Bet(val unitValue: Money, val units: Rational, val capped: Boolean) : Plan
        data class Fail(val reason: StopReason) : Plan
    }

    private fun legAmounts(d: ChipDistribution, unitValue: Money) = d.legs.map { catalog.require(it.spotId) to unitValue * it.units }

    /** Mayor valor por unidad que respeta los máximos de mesa, redondeado hacia abajo al paso. */
    private fun maxAllowedUnitValue(d: ChipDistribution): Money? {
        var best: Long? = null
        val l = session.limits
        for (leg in d.legs) {
            val max = (if (catalog.require(leg.spotId).type.isOutside) l.maxOutsidePerSpot else l.maxInsidePerSpot) ?: continue
            val v = max.micros / leg.units
            best = if (best == null) v else minOf(best, v)
        }
        l.maxTotalPerSpin?.let { val v = it.micros / d.totalUnits; best = if (best == null) v else minOf(best!!, v) }
        return best?.let { Money(it - it % session.stakeStep.micros) }
    }

    private fun violatesMax(d: ChipDistribution, unitValue: Money): Boolean = try { exceedsMax(d, unitValue) } catch (_: ArithmeticException) { true }

    private fun exceedsMax(d: ChipDistribution, unitValue: Money): Boolean {
        val l = session.limits
        for ((spot, amount) in legAmounts(d, unitValue)) {
            val max = if (spot.type.isOutside) l.maxOutsidePerSpot else l.maxInsidePerSpot
            if (max != null && amount > max) return true
        }
        val maxTotal = l.maxTotalPerSpin
        return maxTotal != null && unitValue * d.totalUnits > maxTotal
    }

    private fun violatesMin(d: ChipDistribution, unitValue: Money): Boolean =
        d.legs.any { unitValue * it.units < session.limits.minPerSpot }

    private fun plan(state: ProgressionState, bankroll: Money, allowReset: Boolean): Pair<Plan, ProgressionState> {
        val d = strategy.distributions[state.distributionIndex]
        val ctx = ProgressionContext(session.baseUnit, session.stakeStep, bankroll, winNetPerUnit[state.distributionIndex])
        // Un importe que no cabe en el rango monetario supera cualquier capital representable.
        val dec = try { ProgressionEngine.decide(program, state, ctx) } catch (_: ArithmeticException) {
            return capitalFailure(state, bankroll, allowReset)
        }
        if (dec.stop) return Plan.Fail(StopReason.STRATEGY_STOP) to state
        var unitValue = dec.unitValue
        var capped = dec.capped
        if (violatesMax(d, unitValue)) {
            when (session.onTableLimit) {
                TableLimitPolicy.STOP -> return Plan.Fail(StopReason.TABLE_LIMIT) to state
                TableLimitPolicy.CAP_AT_LIMIT -> {
                    unitValue = maxAllowedUnitValue(d) ?: return Plan.Fail(StopReason.TABLE_LIMIT) to state
                    capped = true
                }
                TableLimitPolicy.RESET_PROGRESSION ->
                    return if (allowReset) plan(ProgressionEngine.resetForPolicy(program, state), bankroll, false)
                    else Plan.Fail(StopReason.TABLE_LIMIT) to state
            }
        }
        if (!unitValue.isPositive || violatesMin(d, unitValue)) return Plan.Fail(StopReason.TABLE_LIMIT) to state
        val cost = try { unitValue * d.totalUnits } catch (_: ArithmeticException) { return capitalFailure(state, bankroll, allowReset) }
        if (cost > bankroll) return capitalFailure(state, bankroll, allowReset)
        val units = unitValue.toRational() / session.baseUnit.toRational()
        return Plan.Bet(unitValue, units, capped) to state
    }

    private fun capitalFailure(state: ProgressionState, bankroll: Money, allowReset: Boolean): Pair<Plan, ProgressionState> =
        when (session.onInsufficientCapital) {
            CapitalPolicy.STOP -> Plan.Fail(StopReason.INSUFFICIENT_CAPITAL) to state
            CapitalPolicy.RESET_PROGRESSION ->
                if (allowReset) plan(ProgressionEngine.resetForPolicy(program, state), bankroll, false)
                else Plan.Fail(StopReason.INSUFFICIENT_CAPITAL) to state
        }

    /** Ejecuta la sesión. [stopRequested] se consulta antes de cada ronda (cancelación y pausa). */
    public fun run(source: SpinSource, stopRequested: () -> Boolean = { false }): SessionResult {
        var state = ProgressionEngine.initial(program)
        var bankroll = session.initialBankroll
        var peak = bankroll
        var lowest = bankroll
        var maxDd = Money.ZERO
        var maxStake = Money.ZERO
        var totalStaked = Money.ZERO
        var spins = 0L
        var rounds = 0L
        var wins = 0L
        var losses = 0L
        var pushes = 0L
        var longestWin = 0
        var longestLoss = 0
        var winRun = 0
        var lossRun = 0
        var capped = 0L
        var held = Money.ZERO
        val trace = ArrayList<RoundRecord>(minOf(traceLimit, 4096))

        fun finish(reason: StopReason) = SessionResult(
            reason, spins, rounds, session.initialBankroll, bankroll, held, peak, lowest, maxDd, maxStake, totalStaked,
            wins, losses, pushes, longestWin, longestLoss, state.cycles, capped, trace,
        )

        while (true) {
            if (stopRequested()) return finish(StopReason.MANUAL_STOP)
            if (maxRounds != null && rounds >= maxRounds) return finish(StopReason.ROUND_LIMIT)
            if (maxSpins != null && spins >= maxSpins) return finish(StopReason.SPIN_LIMIT)
            val d = strategy.distributions[state.distributionIndex]
            if (session.baseUnit * d.totalUnits > bankroll) return finish(StopReason.RUIN)

            val (p, planned) = plan(state, bankroll, allowReset = true)
            state = planned
            val bet = when (p) {
                is Plan.Fail -> return finish(p.reason)
                is Plan.Bet -> p
            }
            val distIndex = state.distributionIndex
            val layout = BetLayout.of(legAmounts(d, bet.unitValue))
            val before = bankroll
            bankroll -= layout.totalStaked
            totalStaked += layout.totalStaked
            if (layout.totalStaked > maxStake) maxStake = layout.totalStaked
            if (bet.capped) capped++

            val pockets = ArrayList<Pocket>(2)
            var prisoners: List<ImprisonedBet> = emptyList()
            var current = layout
            var interrupted: StopReason? = null
            do {
                if (pockets.isNotEmpty() && maxSpins != null && spins >= maxSpins) { interrupted = StopReason.SPIN_LIMIT; break }
                val pocket = source.next() ?: run { interrupted = StopReason.SEQUENCE_EXHAUSTED; null } ?: break
                val res = resolver.resolve(current, pocket, prisoners)
                spins++
                pockets += pocket
                bankroll += res.grossReturn
                prisoners = res.imprisoned
                current = BetLayout.EMPTY
            } while (prisoners.isNotEmpty())

            if (interrupted != null) {
                held = prisoners.fold(Money.ZERO) { a, b -> a + b.amount }
                if (pockets.isEmpty()) { bankroll = before; totalStaked -= layout.totalStaked } // la apuesta no llegó a jugarse
                else rounds++
                if (bankroll > peak) peak = bankroll
                if (bankroll < lowest) lowest = bankroll
                if (peak - bankroll > maxDd) maxDd = peak - bankroll
                if (traceLimit > trace.size && pockets.isNotEmpty())
                    trace += RoundRecord(rounds, pockets, distIndex, bet.units, bet.unitValue, layout.totalStaked, bankroll - before, bankroll, null)
                return finish(interrupted)
            }

            rounds++
            val net = bankroll - before
            val outcome = when { net.isPositive -> RoundOutcome.WIN; net.isNegative -> RoundOutcome.LOSS; else -> RoundOutcome.PUSH }
            when (outcome) {
                RoundOutcome.WIN -> { wins++; winRun++; lossRun = 0 }
                RoundOutcome.LOSS -> { losses++; lossRun++; winRun = 0 }
                RoundOutcome.PUSH -> { pushes++; winRun = 0; lossRun = 0 }
            }
            state = ProgressionEngine.update(program, state, outcome, net, bet.units, session.baseUnit, strategy.distributions.size)
            longestWin = maxOf(longestWin, winRun)
            longestLoss = maxOf(longestLoss, lossRun)
            if (bankroll > peak) peak = bankroll
            if (bankroll < lowest) lowest = bankroll
            if (peak - bankroll > maxDd) maxDd = peak - bankroll
            if (traceLimit > trace.size)
                trace += RoundRecord(rounds, pockets, distIndex, bet.units, bet.unitValue, layout.totalStaked, net, bankroll, outcome)

            if (state.stopRequested) return finish(StopReason.STRATEGY_STOP)
            if (targetProfit != null && bankroll - session.initialBankroll >= targetProfit) return finish(StopReason.TARGET_REACHED)
            if (stopLoss != null && session.initialBankroll - bankroll >= stopLoss) return finish(StopReason.STOP_LOSS)
        }
    }
}
