package com.castrolabs.kbrl.simulation

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.strategies.CapitalPolicy
import com.castrolabs.kbrl.strategies.SessionRules
import com.castrolabs.kbrl.strategies.StopReason
import com.castrolabs.kbrl.strategies.StrategyDefinition
import com.castrolabs.kbrl.strategies.StrategyLibrary
import com.castrolabs.kbrl.strategies.TableLimitPolicy
import com.castrolabs.kbrl.strategies.TableLimits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Pruebas obligatorias 12 (reglas de progresiones), 13 (límites de mesa) y 14 (capital insuficiente). */
class SessionRunnerTest {
    // Rojo: 1 (rojo, docena 1), Negro: 2 (negro, docena 1), 13 (negro, docena 2), 0.
    private val R = Pocket.of(1)
    private val B = Pocket.of(13)
    private val Z = Pocket.of(0)

    private fun lib(id: String) = requireNotNull(StrategyLibrary.byId(id)) { id }

    private fun run(
        s: StrategyDefinition,
        pockets: List<Pocket>,
        rules: RouletteRules = RouletteRules.EUROPEAN,
        session: SessionRules = s.session.copy(maxSpins = null, maxRounds = pockets.size.toLong()),
    ): SessionResult = SessionRunner(rules, s.copy(session = session), traceLimit = 10_000).run(FixedSpinSource(pockets))

    private fun stakes(id: String, pockets: List<Pocket>): List<String> =
        run(lib(id), pockets).trace.map { it.unitValue.toBigDecimal().toPlainString() }

    private fun seq(s: String) = s.map { when (it) { 'W' -> R; 'L' -> B; else -> Z } }

    @Test
    fun martingaleFamily() {
        assertEquals(listOf("1", "2", "4", "8", "1"), stakes("p02-martingala", seq("LLLWL")))
        assertEquals(listOf("1", "3", "7", "1"), stakes("p03-gran-martingala", seq("LLWL")))
        assertEquals(listOf("1", "2", "4", "8", "16", "32", "1"), stakes("p04-martingala-limitada", seq("LLLLLLL")))
        assertEquals(listOf("1", "2", "4", "8", "1", "2", "1"), stakes("p05-martingala-inversa", seq("WWWWWLW")))
        assertEquals(listOf("1", "2", "4", "1", "2"), stakes("p11-paroli", seq("WWWWL")))
        assertEquals(listOf("1", "3", "7", "15", "31", "63", "1"), stakes("p26-gran-martingala-limitada", seq("LLLLLLL")))
        val r = run(lib("p02-martingala"), seq("LLLW"))
        assertEquals(Money.ofUnits(1001), r.finalBankroll)
    }

    @Test
    fun additiveAndSequenceFamilies() {
        assertEquals(listOf("1", "2", "3", "2", "1", "1"), stakes("p06-dalembert", seq("LLWWWW")))
        assertEquals(listOf("1", "2", "3", "2", "1", "1"), stakes("p07-dalembert-inverso", seq("WWLLLL")))
        assertEquals(listOf("1", "1", "2", "3", "5", "2", "1"), stakes("p08-fibonacci", seq("LLLLWWW")))
        assertEquals(listOf("1", "3", "2", "6", "1", "1"), stakes("p13-1326", seq("WWWWLW")))
        assertEquals(listOf("1", "2", "3", "5", "1"), stakes("p14-1235", seq("WWWWW")))
        assertEquals(listOf("1", "2", "3", "4", "1"), stakes("p15-aritmetica", seq("LLLWW")))
        assertEquals(listOf("1", "1", "2", "2", "4", "4", "1"), stakes("p18-escalonada", seq("LLLLLLL")))
    }

    @Test
    fun labouchereCrossesAndAppends() {
        val r = run(lib("p09-labouchere"), seq("LWWWW"))
        assertEquals(listOf("5", "6", "6", "3", "5"), r.trace.map { it.unitValue.toBigDecimal().toPlainString() })
        // Ciclo completo: +10 unidades tras las cuatro primeras rondas, luego gana 5.
        assertEquals(Money.ofUnits(1015), r.finalBankroll)
        assertEquals(1, r.cyclesCompleted)
        // Variante inversa: al ganar anota, al perder tacha.
        assertEquals(listOf("5", "6", "6"), stakes("p10-labouchere-inverso", seq("WLL")))
    }

    @Test
    fun oscarsGrindNeverOvershootsTarget() {
        assertEquals(listOf("1", "1", "1", "2", "1"), stakes("p12-oscars-grind", seq("LLWWW")))
        // En docena (2:1): tras perder 1, basta 1 unidad para cerrar el ciclo con +1.
        val dz = run(lib("p30-oscars-grind-docena"), listOf(B, Pocket.of(2)))
        assertEquals(listOf("1", "1"), dz.trace.map { it.unitValue.toBigDecimal().toPlainString() })
        assertEquals(Money.ofUnits(1001), dz.finalBankroll)
    }

    @Test
    fun geometricRoundingIsExplicit() {
        // 1 → 1,5 → 2,25 (redondeo al paso 0,5, mitad hacia arriba: 2,5) → 3,375 (3,5)
        assertEquals(listOf("1", "1.5", "2.5", "3.5", "1"), stakes("p16-geometrica", seq("LLLWW")))
    }

    @Test
    fun percentageOfBankrollRoundsDown() {
        assertEquals(listOf("20", "19.5"), stakes("p17-porcentual", seq("LL")))
    }

    @Test
    fun capitalLimitedMartingaleResets() {
        val s = lib("p19-martingala-capital")
        val r = run(s, seq("LLLLLL"), session = s.session.copy(initialBankroll = Money.ofUnits(100), maxSpins = null, maxRounds = 6))
        assertEquals(listOf("1", "2", "4", "8", "16", "1"), r.trace.map { it.unitValue.toBigDecimal().toPlainString() })
    }

    @Test
    fun recoveryStakes() {
        // Docena 1: pierde con 13, gana con 1.
        assertEquals(listOf("1", "1", "2", "3", "1"), stakes("p20-recuperacion-docena", listOf(B, B, B, R, R)))
        // Dos docenas: pierde con 25, gana con 1. Tras perder 2 (neto de acierto: 1 por unidad), hacen falta 3 por docena.
        assertEquals(listOf("1", "3", "1"), stakes("p21-recuperacion-dos-docenas", listOf(Pocket.of(25), R, R)))
    }

    @Test
    fun alternationSwitchesDistributionAfterLoss() {
        val r = run(lib("p29-alternancia-color"), listOf(B, B, R))
        assertEquals(listOf(0, 1, 1), r.trace.map { it.distributionIndex })
        assertEquals(Money.ofUnits(999), r.finalBankroll) // −1 (rojo con 13), +1 (negro con 13), −1 (negro con 1)
    }

    @Test
    fun tableLimits() {
        val s = lib("p02-martingala")
        val base = s.session.copy(maxSpins = null, maxRounds = 6, limits = TableLimits(Money(500_000), maxOutsidePerSpot = Money.ofUnits(8)))
        val stop = run(s, seq("LLLLLL"), session = base)
        assertEquals(StopReason.TABLE_LIMIT, stop.stopReason)
        assertEquals(4, stop.rounds)
        val cap = run(s, seq("LLLLLL"), session = base.copy(onTableLimit = TableLimitPolicy.CAP_AT_LIMIT))
        assertEquals(listOf("1", "2", "4", "8", "8", "8"), cap.trace.map { it.unitValue.toBigDecimal().toPlainString() })
        assertEquals(2, cap.cappedRounds)
        val reset = run(s, seq("LLLLLL"), session = base.copy(onTableLimit = TableLimitPolicy.RESET_PROGRESSION))
        assertEquals(listOf("1", "2", "4", "8", "1", "2"), reset.trace.map { it.unitValue.toBigDecimal().toPlainString() })
        // Mínimo por posición: unidad 0,5 con mínimo 1 → no se puede apostar.
        val min = run(s, seq("L"), session = base.copy(baseUnit = Money(500_000), limits = TableLimits(Money.ofUnits(1))))
        assertEquals(StopReason.TABLE_LIMIT, min.stopReason)
        assertEquals(0, min.spins)
    }

    @Test
    fun insufficientCapitalAndRuinAreDistinguished() {
        val s = lib("p02-martingala")
        val small = s.session.copy(initialBankroll = Money.ofUnits(10), maxSpins = null, maxRounds = 10)
        val r = run(s, seq("LLLLLLLLLL"), session = small)
        assertEquals(StopReason.INSUFFICIENT_CAPITAL, r.stopReason)
        assertEquals(3, r.rounds)
        assertEquals(Money.ofUnits(3), r.finalBankroll)
        val reset = run(s, seq("LLLLLLLLLL"), session = small.copy(onInsufficientCapital = CapitalPolicy.RESET_PROGRESSION))
        assertEquals(StopReason.RUIN, reset.stopReason)
        assertEquals(Money.ZERO, reset.finalBankroll)
        assertEquals(listOf("1", "2", "4", "1", "2"), reset.trace.map { it.unitValue.toBigDecimal().toPlainString() })
        val flat = run(lib("p01-plana"), seq("LLL"), session = small.copy(initialBankroll = Money(500_000)))
        assertEquals(StopReason.RUIN, flat.stopReason)
        assertEquals(0, flat.spins)
    }

    @Test
    fun enPrisonRoundIsResolvedBeforeNextBet() {
        val s = lib("p02-martingala")
        val r = run(s, listOf(Z, R, B), rules = RouletteRules.FRENCH_EN_PRISON, session = s.session.copy(maxSpins = null, maxRounds = 2))
        assertEquals(3, r.spins)
        assertEquals(2, r.rounds)
        assertEquals(1, r.pushes) // 0 y luego rojo: se libera la ficha, neto 0
        assertEquals(listOf("1", "1"), r.trace.map { it.unitValue.toBigDecimal().toPlainString() })
        val cut = run(s, listOf(Z), rules = RouletteRules.FRENCH_EN_PRISON, session = s.session.copy(maxSpins = null, maxRounds = 5))
        assertEquals(StopReason.SEQUENCE_EXHAUSTED, cut.stopReason)
        assertEquals(Money.ofUnits(1), cut.heldAtEnd)
        assertEquals(Money.ofUnits(999), cut.finalBankroll)
    }

    @Test
    fun targetStopLossAndManualStop() {
        val s = lib("p02-martingala")
        val t = run(s, seq("LWLLL"), session = s.session.copy(maxSpins = null, maxRounds = 5, targetProfit = Money.ofUnits(1)))
        assertEquals(StopReason.TARGET_REACHED, t.stopReason)
        assertEquals(2, t.rounds)
        val sl = run(s, seq("LLLLL"), session = s.session.copy(maxSpins = null, maxRounds = 5, stopLoss = Money.ofUnits(3)))
        assertEquals(StopReason.STOP_LOSS, sl.stopReason)
        var n = 0
        val m = SessionRunner(RouletteRules.EUROPEAN, s).run(RandomSpinSource(PocketSampler(WheelProbabilities.balanced(s.distributions[0].wheel), Xoshiro256StarStar(1)))) { ++n > 5 }
        assertEquals(StopReason.MANUAL_STOP, m.stopReason)
        assertEquals(5, m.rounds)
    }

    @Test
    fun everyLibraryEntryRunsReproduciblyWithoutNegativeCapital() {
        for (s in StrategyLibrary.ALL) {
            fun once() = SessionRunner(RouletteRules.EUROPEAN, s.copy(session = s.session.copy(maxSpins = 2000)))
                .run(RandomSpinSource(PocketSampler(WheelProbabilities.balanced(s.distributions[0].wheel), Xoshiro256StarStar(42))))
            val a = once()
            val b = once()
            assertEquals(a, b, s.id)
            assertTrue(a.lowestBankroll.micros >= 0 && a.finalBankroll.micros >= 0, s.id)
            assertTrue(a.totalStaked.isPositive, s.id)
        }
    }

    @Test
    fun stakeIsDecidedBeforeTheSpinIsDrawn() {
        // La fuente registra cuántas apuestas había colocado el ejecutor cuando se pidió cada tirada.
        val s = lib("p02-martingala")
        val runner = SessionRunner(RouletteRules.EUROPEAN, s.copy(session = s.session.copy(maxSpins = null, maxRounds = 3)), traceLimit = 10)
        val log = ArrayList<Int>()
        var i = 0
        val pockets = seq("LLW")
        val r = runner.run({ log += i; pockets.getOrNull(i++) })
        assertEquals(listOf(0, 1, 2), log)
        assertEquals(Rational.of(4), r.trace[2].units)
    }
}

class SessionOverflowTest {
    @Test
    fun hugeProgressionStepsStopAsInsufficientCapitalInsteadOfOverflowing() {
        val s = StrategyLibrary.byId("p02-martingala")!!
        val big = s.copy(session = s.session.copy(initialBankroll = Money.ofUnits(9_000_000_000_000L / 1_000_000 * 1_000), maxSpins = null, maxRounds = 80, limits = TableLimits()))
        val r = SessionRunner(RouletteRules.EUROPEAN, big).run(FixedSpinSource(List(80) { Pocket.of(13) }))
        assertEquals(StopReason.INSUFFICIENT_CAPITAL, r.stopReason)
    }
}
