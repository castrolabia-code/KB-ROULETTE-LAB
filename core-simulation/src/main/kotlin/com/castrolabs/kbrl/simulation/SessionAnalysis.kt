package com.castrolabs.kbrl.simulation

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.statistics.DecimatedSeries
import com.castrolabs.kbrl.statistics.RunLengthHistogram
import com.castrolabs.kbrl.statistics.RunningStats
import com.castrolabs.kbrl.strategies.StopReason
import com.castrolabs.kbrl.strategies.StrategyCards
import com.castrolabs.kbrl.strategies.StrategyDefinition
import com.castrolabs.kbrl.strategies.progression.RoundOutcome
import java.math.BigInteger

/**
 * Seguimiento ronda a ronda de UNA sesión: series para gráficos (memoria acotada) y estadísticas por ronda.
 * Los indicadores monetarios exactos salen del [SessionResult]; aquí solo se añade lo que requiere ver cada ronda.
 */
public class SessionTracker(public val initialBankroll: Money, maxPoints: Int = 1024) {
    public val capital: DecimatedSeries = DecimatedSeries(maxPoints).also { it.add(initialBankroll.micros / 1e6) }
    public val stake: DecimatedSeries = DecimatedSeries(maxPoints)
    public val roundNet: DecimatedSeries = DecimatedSeries(maxPoints)
    public val drawdownSeries: DecimatedSeries = DecimatedSeries(maxPoints).also { it.add(0.0) }
    public val netStats: RunningStats = RunningStats()
    public val stakeStats: RunningStats = RunningStats()
    /** Caída respecto del máximo previo, ronda a ronda (para el drawdown medio). */
    public val drawdownStats: RunningStats = RunningStats()
    public val winRuns: RunLengthHistogram = RunLengthHistogram()
    public val lossRuns: RunLengthHistogram = RunLengthHistogram()
    private var peak = initialBankroll.micros
    private var run = 0
    private var runOutcome: RoundOutcome? = null
    public var rounds: Long = 0L; private set

    public fun onRound(r: RoundRecord) {
        rounds++
        val bank = r.bankrollAfter.micros
        capital.add(bank / 1e6)
        stake.add(r.staked.micros / 1e6)
        roundNet.add(r.net.micros / 1e6)
        netStats.add(r.net.micros / 1e6)
        stakeStats.add(r.staked.micros / 1e6)
        if (bank > peak) peak = bank
        val dd = (peak - bank) / 1e6
        drawdownSeries.add(dd)
        drawdownStats.add(dd)
        val o = r.outcome
        if (o == runOutcome && o != null && o != RoundOutcome.PUSH) run++ else { flush(); runOutcome = o; run = if (o == RoundOutcome.WIN || o == RoundOutcome.LOSS) 1 else 0 }
    }

    private fun flush() {
        when (runOutcome) {
            RoundOutcome.WIN -> winRuns.add(run)
            RoundOutcome.LOSS -> lossRuns.add(run)
            else -> Unit
        }
        run = 0
    }

    /** Cierra la racha en curso (llamar al terminar la sesión). Idempotente. */
    public fun close() { flush(); runOutcome = null }
}

/** Sesión individual analizada: resultado exacto + seguimiento + datos exactos de la regla. */
public class SessionAnalysis(
    public val rules: RouletteRules,
    public val strategy: StrategyDefinition,
    public val result: SessionResult,
    public val tracker: SessionTracker,
    /** Falso para una sesión en curso (resultado provisional). */
    public val finished: Boolean = true,
    /** Modelo de rueda para los valores exactos (equilibrada salvo perfil experimental). */
    public val model: WheelProbabilities = WheelProbabilities.balanced(rules.wheel),
) {
    /** Valor esperado exacto por unidad apostada de cada distribución. */
    public val expectedReturnPerDistribution: List<Rational> = strategy.distributions.map { StrategyCards.facts(it, rules, model).expectedReturnPerUnitStaked }

    /** Neto esperado exacto dado lo apostado (identidad de Wald). */
    public val expectedNet: Rational get() = result.stakedPerDistribution.withIndex().fold(Rational.ZERO) { sum, (d, m) ->
        sum + expectedReturnPerDistribution[d] * Rational.of(BigInteger.valueOf(m.micros), BigInteger.valueOf(Money.SCALE))
    }

    public companion object {
        /** Ejecuta una sesión completa con seguimiento. Devuelve null si se canceló. */
        public fun run(
            rules: RouletteRules,
            strategy: StrategyDefinition,
            source: SpinSource,
            maxPoints: Int = 1024,
            model: WheelProbabilities = WheelProbabilities.balanced(rules.wheel),
            cancelled: () -> Boolean = { false },
        ): SessionAnalysis? {
            val runner = SessionRunner(rules, strategy)
            val live = runner.start(reportRounds = true)
            val tracker = SessionTracker(strategy.session.initialBankroll, maxPoints)
            var n = 0L
            while (true) {
                when (val step = live.next()) {
                    is NextStep.Finished -> { tracker.close(); return SessionAnalysis(rules, strategy, step.result, tracker, model = model) }
                    else -> {
                        if ((++n and 0xFFF) == 0L && cancelled()) return null
                        val pocket = source.next()
                        if (pocket == null) {
                            val r = live.finish(StopReason.SEQUENCE_EXHAUSTED)
                            tracker.close()
                            return SessionAnalysis(rules, strategy, r, tracker, model = model)
                        }
                        live.spin(pocket).completedRound?.let(tracker::onRound)
                    }
                }
            }
        }
    }
}
