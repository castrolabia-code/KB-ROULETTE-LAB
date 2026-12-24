package com.castrolabs.kbrl.simulation

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import com.castrolabs.kbrl.statistics.Inference
import com.castrolabs.kbrl.statistics.Interval
import com.castrolabs.kbrl.strategies.StopReason
import com.castrolabs.kbrl.strategies.StrategyCards
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext

/** Nivel de detalle. Los dos modos leen la MISMA lista de indicadores (sección 17, prueba 16). */
public enum class StatLevel { BASIC, ADVANCED }

public sealed interface StatValue {
    /** Valor numérico para ordenar y graficar (null si no aplica). */
    public val sortKey: Double?

    public data class Count(val n: Long) : StatValue { override val sortKey: Double get() = n.toDouble() }

    /** Importe en unidades monetarias. [exact] si se conoce sin redondeo. */
    public data class Amount(val value: Double, val exact: Money? = null, val interval: Interval? = null) : StatValue {
        override val sortKey: Double get() = value
    }

    /** Proporción observada; con intervalo de Wilson si procede. */
    public data class Proportion(val p: Double, val interval: Interval? = null) : StatValue { override val sortKey: Double get() = p }

    /** Probabilidad o tasa exacta del modelo. */
    public data class Exact(val value: Rational) : StatValue { override val sortKey: Double get() = value.toDouble() }

    public data class Number(val value: Double, val interval: Interval? = null, val decimals: Int = 2) : StatValue {
        override val sortKey: Double get() = value
    }

    public data class Text(val text: String) : StatValue { override val sortKey: Double? get() = null }
}

public data class Indicator(
    val id: String,
    val label: String,
    val level: StatLevel,
    val value: StatValue,
    val help: String = "",
)

public data class StatsNote(val level: StatLevel, val text: String)

public data class StatsReport(val indicators: List<Indicator>, val notes: List<StatsNote>) {
    /** Indicadores visibles en un modo. El Avanzado contiene todos los del Básico, con los mismos valores. */
    public fun visible(level: StatLevel): List<Indicator> =
        if (level == StatLevel.ADVANCED) indicators else indicators.filter { it.level == StatLevel.BASIC }

    public fun notes(level: StatLevel): List<StatsNote> =
        if (level == StatLevel.ADVANCED) notes else notes.filter { it.level == StatLevel.BASIC }

    public operator fun get(id: String): Indicator? = indicators.firstOrNull { it.id == id }
}

/** Construcción de informes a partir de los acumuladores. Ningún indicador se calcula dos veces. */
public object StatsReports {
    private val B = StatLevel.BASIC
    private val A = StatLevel.ADVANCED

    internal fun units(m: BigInteger): Double = BigDecimal(m).divide(BigDecimal.valueOf(Money.SCALE), MathContext.DECIMAL64).toDouble()
    private fun moneyOrNull(m: BigInteger): Money? = if (m.bitLength() < 63) Money(m.toLong()) else null
    private fun amount(m: BigInteger) = StatValue.Amount(units(m), moneyOrNull(m))
    private fun amount(m: Money) = StatValue.Amount(m.micros / 1e6, m)
    private fun wilson(k: Long, n: Long) = StatValue.Proportion(if (n == 0L) 0.0 else k.toDouble() / n, if (n == 0L) null else Inference.wilson(k, n))

    // ---------------------------------------------------------------- sesiones masivas

    public fun mass(sim: MassSimulation, acc: MassAccumulator): StatsReport {
        require(acc.sessions > 0)
        val n = acc.sessions
        val session = sim.strategy.session
        val initial = session.initialBankroll
        val facts = StrategyCards.facts(sim.strategy.distributions.first(), sim.rules, sim.wheelModel)
        val expected = sim.expectedNet(acc)
        val reasons = acc.stopReasons
        fun count(r: StopReason) = reasons[r.ordinal]
        val nets = if (acc.keepsSessions) acc.values({ it.net }) else null
        val pct = nets?.let { MassSimulation.percentiles(it) }.orEmpty().toMap()
        val drops = if (acc.keepsSessions) acc.values({ it.drop }) else null
        val dropPct = drops?.let { MassSimulation.percentiles(it, listOf(0.95)) }.orEmpty().toMap()
        val meanNetCi = if (n > 1) acc.net.meanConfidenceInterval() else null
        val pushes = n - acc.profitable - acc.losing
        val rounds = acc.rounds
        val list = mutableListOf(
            Indicator("sessions", "Sesiones simuladas", B, StatValue.Count(n)),
            Indicator("spins", "Tiradas", B, StatValue.Count(acc.spins), "Incluye los giros sin apuesta nueva que resuelven fichas en prisión."),
            Indicator("rounds", "Rondas", A, StatValue.Count(rounds)),
            Indicator("win_sessions", "Sesiones con ganancia", B, wilson(acc.profitable, n), "Proporción de sesiones que terminan con más capital del inicial. Entre corchetes, intervalo de confianza del 95 % (Wilson)."),
            Indicator("loss_sessions", "Sesiones con pérdida", B, wilson(acc.losing, n)),
            Indicator("push_sessions", "Sesiones sin cambio", B, wilson(pushes, n)),
            Indicator("won_rounds", "Rondas ganadas", B, StatValue.Proportion(if (rounds == 0L) 0.0 else acc.wonRounds.toDouble() / rounds)),
            Indicator("lost_rounds", "Rondas perdidas", B, StatValue.Proportion(if (rounds == 0L) 0.0 else acc.lostRounds.toDouble() / rounds)),
            Indicator("pushed_rounds", "Rondas empatadas", B, StatValue.Proportion(if (rounds == 0L) 0.0 else acc.pushedRounds.toDouble() / rounds)),
            Indicator("initial_capital", "Capital inicial por sesión", B, amount(initial)),
            Indicator("final_capital", "Capital final medio", B, StatValue.Amount(initial.micros / 1e6 + acc.net.mean)),
            Indicator("total_net", "Ganancia o pérdida acumulada", B, amount(acc.sumNetMicros), "Suma exacta de los resultados de todas las sesiones."),
            Indicator("total_staked", "Total apostado", B, amount(acc.sumStakedMicros)),
            Indicator("mean_net", "Resultado medio por sesión", B, StatValue.Amount(acc.net.mean, interval = meanNetCi)),
            Indicator("p_profit_round", "Probabilidad de ganar una ronda (exacta)", B, StatValue.Exact(facts.winProbability),
                "Probabilidad del modelo de que una ronda termine con beneficio, con la primera distribución de la estrategia."),
            Indicator("expected_net", "Resultado esperado (exacto)", B, StatValue.Amount(expected.toDouble()),
                "Lo apostado multiplicado por el valor esperado de la regla. Ninguna progresión lo cambia."),
            Indicator("win_streak", "Racha máxima de rondas ganadas", B, StatValue.Count(acc.longestWinStreak.toLong())),
            Indicator("loss_streak", "Racha máxima de rondas perdidas", B, StatValue.Count(acc.longestLossStreak.toLong())),
            // ---- avanzado
            Indicator("gross_profit", "Beneficio bruto (sesiones ganadoras)", A, amount(acc.sumProfitMicros)),
            Indicator("gross_loss", "Pérdida bruta (sesiones perdedoras)", A, amount(acc.sumLossMicros)),
            Indicator("net", "Beneficio neto", A, amount(acc.sumNetMicros)),
            Indicator("ev_per_unit", "Valor esperado por unidad apostada", A, StatValue.Exact(facts.expectedReturnPerUnitStaked)),
            Indicator("variance", "Varianza del resultado por sesión", A, StatValue.Number(acc.net.sampleVariance)),
            Indicator("std_dev", "Desviación estándar por sesión", A, StatValue.Number(acc.net.sampleStdDev)),
            Indicator("return_on_staked", "Retorno sobre lo apostado (observado)", A,
                StatValue.Proportion(if (acc.sumStakedMicros.signum() == 0) 0.0 else Rational.of(acc.sumNetMicros, acc.sumStakedMicros).toDouble())),
            Indicator("return_on_capital", "Retorno sobre el capital inicial (medio)", A, StatValue.Proportion(acc.net.mean / (initial.micros / 1e6))),
            Indicator("max_capital", "Capital máximo alcanzado", A, amount(acc.peakBankroll ?: initial)),
            Indicator("min_capital", "Capital mínimo alcanzado", A, amount(acc.lowestBankroll ?: initial)),
            Indicator("max_stake", "Apuesta máxima", A, amount(acc.maxStake)),
            Indicator("mean_stake", "Apuesta promedio por ronda", A, StatValue.Amount(if (rounds == 0L) 0.0 else units(acc.sumStakedMicros) / rounds)),
            Indicator("max_drawdown", "Máximo drawdown", A, StatValue.Amount(acc.drawdown.max), "Mayor caída desde un máximo previo de capital, en cualquier sesión."),
            Indicator("mean_drawdown", "Drawdown medio (máximo por sesión)", A, StatValue.Amount(acc.drawdown.mean)),
        )
        if (pct.isNotEmpty()) {
            list += Indicator("median", "Mediana del resultado por sesión", A, StatValue.Amount(pct.getValue(0.5)))
            for (p in listOf(0.05, 0.25, 0.75, 0.95)) list += Indicator("p${(p * 100).toInt()}", "Percentil ${(p * 100).toInt()} del resultado", A, StatValue.Amount(pct.getValue(p)))
        }
        list += listOf(
            Indicator("depletion", "Frecuencia de agotamiento del capital", A, wilson(count(StopReason.RUIN) + count(StopReason.INSUFFICIENT_CAPITAL), n),
                "Sesiones terminadas por ruina o por no poder pagar el paso siguiente de la progresión."),
            Indicator("ruin", "Frecuencia de ruina", A, wilson(count(StopReason.RUIN), n)),
            Indicator("table_limit", "Frecuencia de interrupción por límite de mesa", A, wilson(count(StopReason.TABLE_LIMIT), n)),
            Indicator("stop_loss", "Frecuencia de límite de pérdida", A, wilson(count(StopReason.STOP_LOSS), n)),
            Indicator("target", "Frecuencia de objetivo alcanzado", A, wilson(count(StopReason.TARGET_REACHED), n)),
            Indicator("survival", "Supervivencia media (rondas por sesión)", A, StatValue.Number(acc.roundsPerSession.mean, acc.roundsPerSession.takeIf { n > 1 }?.meanConfidenceInterval(), 1)),
        )
        if (acc.roundsToDepletion.count > 0) list += Indicator("survival_depleted", "Rondas hasta agotarse (sesiones agotadas)", A, StatValue.Number(acc.roundsToDepletion.mean, decimals = 1))
        list += Indicator("profit_factor", "Factor de beneficio", A,
            if (acc.sumLossMicros.signum() == 0) StatValue.Text("sin pérdidas") else StatValue.Number(Rational.of(acc.sumProfitMicros, acc.sumLossMicros).toDouble()),
            "Beneficio bruto / pérdida bruta. Mayor que 1 no implica esperanza positiva si la muestra es pequeña o las pérdidas son raras pero grandes.")
        if (meanNetCi != null) {
            list += Indicator("mean_net_ci", "Resultado medio por sesión (IC 95 %)", A, StatValue.Amount(acc.net.mean, interval = meanNetCi))
            list += Indicator("standard_error", "Error de estimación (error estándar de la media)", A, StatValue.Number(acc.net.standardError))
        }
        val dev = acc.deviation
        val z = if (n > 1 && dev.standardError > 0) dev.mean / dev.standardError else 0.0
        list += Indicator("theory_vs_observed", "Observado − esperado (total)", A, StatValue.Amount(units(acc.sumNetMicros) - expected.toDouble()),
            "Diferencia entre la ganancia acumulada y el resultado esperado exacto.")
        list += Indicator("theory_vs_observed_z", "Desviación en errores estándar (z)", A, StatValue.Number(z),
            "Con el modelo correcto, |z| suele ser menor que 2.")
        if (dropPct.isNotEmpty() && drops != null) {
            list += Indicator("capital_required_p95", "Capital requerido observado (P95)", A, StatValue.Amount(dropPct.getValue(0.95)),
                "Caída desde el capital inicial hasta el mínimo de la sesión que no superó el 95 % de las sesiones.")
            list += Indicator("capital_required_max", "Capital requerido observado (máximo)", A, StatValue.Amount(drops.max() / 1e6))
        }
        val notes = mutableListOf(
            StatsNote(B, "El resultado esperado lo fija la regla de la ruleta: ninguna progresión lo vuelve positivo. Un porcentaje alto de sesiones ganadoras no implica ganar en promedio."),
            StatsNote(A, "Las rondas de una misma sesión no son independientes en importe: la progresión hace depender cada apuesta de las anteriores. Los intervalos se calculan entre sesiones, que sí son independientes."),
            StatsNote(A, "Las pérdidas de las progresiones son raras pero grandes (colas pesadas): la media converge despacio y los percentiles y el máximo informan mejor del riesgo."),
        )
        if (n < 30) notes += StatsNote(B, "Muestra pequeña ($n sesiones): los porcentajes e intervalos son poco fiables.")
        if (sim.strategy.distributions.size > 1) notes += StatsNote(A, "La estrategia usa varias distribuciones: la probabilidad exacta mostrada corresponde a la primera; el resultado esperado considera todas.")
        if (acc.sumHeldMicros.signum() > 0) notes += StatsNote(A, "Algunas sesiones terminaron con fichas en prisión (${units(acc.sumHeldMicros)} en total): no se cuentan como pérdida ni como capital.")
        return StatsReport(list, notes)
    }

    // ---------------------------------------------------------------- una sesión

    public fun session(a: SessionAnalysis): StatsReport {
        val r = a.result
        val t = a.tracker
        val facts = StrategyCards.facts(a.strategy.distributions.first(), a.rules, a.model)
        val rounds = r.rounds
        fun share(k: Long) = StatValue.Proportion(if (rounds == 0L) 0.0 else k.toDouble() / rounds, if (rounds == 0L) null else Inference.wilson(k, rounds))
        val expected = a.expectedNet.toDouble()
        val list = mutableListOf(
            Indicator("spins", "Tiradas", B, StatValue.Count(r.spins)),
            Indicator("rounds", "Rondas", B, StatValue.Count(rounds)),
            Indicator("won_rounds", "Rondas ganadas", B, share(r.wins)),
            Indicator("lost_rounds", "Rondas perdidas", B, share(r.losses)),
            Indicator("pushed_rounds", "Rondas empatadas", B, share(r.pushes)),
            Indicator("initial_capital", "Capital inicial", B, amount(r.initialBankroll)),
            Indicator("final_capital", "Capital actual", B, amount(r.finalBankroll)),
            Indicator("total_net", "Ganancia o pérdida acumulada", B, amount(r.net)),
            Indicator("total_staked", "Total apostado", B, amount(r.totalStaked)),
            Indicator("mean_net", "Resultado medio por ronda", B, StatValue.Amount(t.netStats.mean)),
            Indicator("p_profit_round", "Probabilidad de ganar una ronda (exacta)", B, StatValue.Exact(facts.winProbability)),
            Indicator("expected_net", "Resultado esperado (exacto)", B, StatValue.Amount(expected), "Lo apostado multiplicado por el valor esperado de la regla."),
            Indicator("win_streak", "Racha máxima de rondas ganadas", B, StatValue.Count(r.longestWinStreak.toLong())),
            Indicator("loss_streak", "Racha máxima de rondas perdidas", B, StatValue.Count(r.longestLossStreak.toLong())),
            Indicator("stop_reason", "Motivo de fin", B, StatValue.Text(if (a.finished) r.stopReason.displayName else "Sesión en curso")),
            // ---- avanzado
            Indicator("gross_profit", "Beneficio bruto (rondas ganadoras)", A, amount(r.grossProfit)),
            Indicator("gross_loss", "Pérdida bruta (rondas perdedoras)", A, amount(r.grossLoss)),
            Indicator("net", "Beneficio neto", A, amount(r.net)),
            Indicator("ev_per_unit", "Valor esperado por unidad apostada", A, StatValue.Exact(facts.expectedReturnPerUnitStaked)),
            Indicator("variance", "Varianza del resultado por ronda", A, StatValue.Number(t.netStats.sampleVariance)),
            Indicator("std_dev", "Desviación estándar por ronda", A, StatValue.Number(t.netStats.sampleStdDev)),
            Indicator("return_on_staked", "Retorno sobre lo apostado", A, StatValue.Proportion(if (r.totalStaked.isPositive) r.net.micros.toDouble() / r.totalStaked.micros else 0.0)),
            Indicator("return_on_capital", "Retorno sobre el capital inicial", A, StatValue.Proportion(r.net.micros.toDouble() / r.initialBankroll.micros)),
            Indicator("max_capital", "Capital máximo", A, amount(r.peakBankroll)),
            Indicator("min_capital", "Capital mínimo", A, amount(r.lowestBankroll)),
            Indicator("max_stake", "Apuesta máxima", A, amount(r.maxStake)),
            Indicator("mean_stake", "Apuesta promedio", A, StatValue.Amount(t.stakeStats.mean)),
            Indicator("max_drawdown", "Máximo drawdown", A, amount(r.maxDrawdown)),
            Indicator("mean_drawdown", "Drawdown medio (por ronda)", A, StatValue.Amount(t.drawdownStats.mean)),
            Indicator("profit_factor", "Factor de beneficio", A,
                if (!r.grossLoss.isPositive) StatValue.Text("sin pérdidas") else StatValue.Number(r.grossProfit.micros.toDouble() / r.grossLoss.micros)),
            Indicator("capital_required", "Capital requerido observado", A, amount(r.initialBankroll - r.lowestBankroll),
                "Caída desde el capital inicial hasta el mínimo de la sesión."),
            Indicator("theory_vs_observed", "Observado − esperado", A, StatValue.Amount(r.net.micros / 1e6 - expected)),
            Indicator("mean_net_ci", "Resultado medio por ronda (IC 95 %)", A,
                StatValue.Amount(t.netStats.mean, interval = if (t.netStats.count > 1) t.netStats.meanConfidenceInterval() else null)),
            Indicator("standard_error", "Error de estimación por ronda", A, StatValue.Number(if (t.netStats.count > 1) t.netStats.standardError else Double.NaN)),
            Indicator("cycles", "Ciclos completados", A, StatValue.Count(r.cyclesCompleted)),
            Indicator("capped_rounds", "Rondas con tope aplicado", A, StatValue.Count(r.cappedRounds)),
        )
        if (r.heldAtEnd.isPositive) list += Indicator("held", "Retenido en prisión al terminar", A, amount(r.heldAtEnd))
        val notes = mutableListOf(
            StatsNote(B, "Una sola sesión muestra un camino posible, no lo que cabe esperar. Para estimar probabilidades use muchas sesiones."),
            StatsNote(A, "Con progresión, las rondas no tienen el mismo importe ni son independientes: el intervalo por ronda es solo orientativo."),
        )
        if (rounds < 30) notes += StatsNote(B, "Pocas rondas ($rounds): los porcentajes son poco fiables.")
        return StatsReport(list, notes)
    }
}
