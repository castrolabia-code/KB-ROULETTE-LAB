package com.castrolabs.kbrl.roulette

import com.castrolabs.kbrl.math.Money

/** Ficha retenida por En Prison. Nivel 1 = primera prisión; con [PrisonZeroRule.MultiLevel] puede ser mayor. */
public data class ImprisonedBet(val spot: BetSpot, val amount: Money, val level: Int = 1) {
    init {
        require(spot.type.isEvenMoney) { "Solo las apuestas sencillas pueden quedar en prisión" }
        require(amount.isPositive) { "Importe retenido no positivo" }
        require(level >= 1) { "Nivel de prisión inválido" }
    }
}

public enum class BetOutcomeKind {
    /** Apuesta ganadora: devuelve importe + pago neto. */
    WIN,

    /** Apuesta perdida. */
    LOSE,

    /** La Partage: se devuelve la mitad. */
    HALF_RETURNED,

    /** En Prison: la apuesta queda retenida (no es una pérdida definitiva). */
    IMPRISONED,

    /** Ficha en prisión liberada: se devuelve el importe sin pago. */
    PRISON_RELEASED,

    /** Ficha en prisión que acierta pero sigue retenida en un nivel menos profundo (prisión por niveles). */
    PRISON_LEVEL_UP,

    /** Ficha en prisión que sigue retenida en el mismo nivel (otro cero con regla "permanece"). */
    PRISON_STAY,

    /** Ficha en prisión que baja un nivel (otro cero con prisión por niveles). */
    PRISON_LEVEL_DOWN,

    /** Ficha en prisión perdida definitivamente. */
    PRISON_LOST,
}

public data class BetSettlement(
    val spot: BetSpot,
    val amount: Money,
    val kind: BetOutcomeKind,
    /** Importe devuelto a la caja del jugador en esta tirada (0 si pierde o queda retenida). */
    val grossReturn: Money,
    /** Nivel de prisión tras la tirada (0 si no queda retenida). */
    val prisonLevelAfter: Int = 0,
    val fromPrison: Boolean = false,
)

public data class SpinResolution(
    val pocket: Pocket,
    val settlements: List<BetSettlement>,
    /** Importe de las apuestas nuevas de esta tirada (se descuenta del capital al apostar). */
    val newlyStaked: Money,
    /** Total devuelto al jugador en esta tirada (apuestas nuevas y fichas liberadas). */
    val grossReturn: Money,
    /** Fichas que continúan retenidas tras la tirada. */
    val imprisoned: List<ImprisonedBet>,
) {
    /** Variación del efectivo del jugador en esta tirada. */
    val cashFlow: Money get() = grossReturn - newlyStaked

    val heldAmount: Money get() = imprisoned.fold(Money.ZERO) { a, b -> a + b.amount }
}

/**
 * Liquidación de una tirada. Determinista y sin estado: el estado de las fichas en prisión
 * se recibe y se devuelve explícitamente. No conoce el futuro ni modifica probabilidades.
 */
public class SpinResolver(public val rules: RouletteRules) {

    private val catalog = BetCatalog.of(rules)

    public fun resolve(layout: BetLayout, pocket: Pocket, prisoners: List<ImprisonedBet> = emptyList()): SpinResolution {
        require(rules.wheel.contains(pocket)) { "La casilla $pocket no existe en ${rules.displayName}" }
        val settlements = ArrayList<BetSettlement>(layout.bets.size + prisoners.size)
        val stillImprisoned = ArrayList<ImprisonedBet>()
        var gross = Money.ZERO

        for (prisoner in prisoners) {
            require(rules.zeroRule is ZeroRule.EnPrison) { "Hay fichas en prisión pero la regla no es En Prison" }
            val s = resolvePrisoner(prisoner, pocket, rules.zeroRule.onConsecutiveZero)
            settlements += s
            gross += s.grossReturn
            if (s.prisonLevelAfter > 0) stillImprisoned += ImprisonedBet(prisoner.spot, prisoner.amount, s.prisonLevelAfter)
        }

        for ((spot, amount) in layout.bets) {
            require(catalog.isLegal(spot)) { "Posición no reglamentaria: ${spot.id}" }
            val s = resolveNew(spot, amount, pocket)
            settlements += s
            gross += s.grossReturn
            if (s.kind == BetOutcomeKind.IMPRISONED) stillImprisoned += ImprisonedBet(spot, amount, 1)
        }
        return SpinResolution(pocket, settlements, layout.totalStaked, gross, stillImprisoned)
    }

    private fun resolveNew(spot: BetSpot, amount: Money, pocket: Pocket): BetSettlement {
        if (spot.covers(pocket)) return BetSettlement(spot, amount, BetOutcomeKind.WIN, amount * (spot.type.netOdds + 1L))
        if (pocket.isZero && spot.type.isEvenMoney) {
            when (rules.zeroRule) {
                ZeroRule.LaPartage -> return BetSettlement(spot, amount, BetOutcomeKind.HALF_RETURNED, amount.half())
                is ZeroRule.EnPrison -> return BetSettlement(spot, amount, BetOutcomeKind.IMPRISONED, Money.ZERO, prisonLevelAfter = 1)
                ZeroRule.Standard -> Unit
            }
        }
        return BetSettlement(spot, amount, BetOutcomeKind.LOSE, Money.ZERO)
    }

    private fun resolvePrisoner(p: ImprisonedBet, pocket: Pocket, rule: PrisonZeroRule): BetSettlement {
        fun s(kind: BetOutcomeKind, gross: Money, level: Int) = BetSettlement(p.spot, p.amount, kind, gross, level, fromPrison = true)
        return when {
            p.spot.covers(pocket) ->
                if (p.level == 1) s(BetOutcomeKind.PRISON_RELEASED, p.amount, 0)
                else s(BetOutcomeKind.PRISON_LEVEL_UP, Money.ZERO, p.level - 1)
            pocket.isZero -> when (rule) {
                PrisonZeroRule.LoseOnNextZero -> s(BetOutcomeKind.PRISON_LOST, Money.ZERO, 0)
                PrisonZeroRule.StayImprisoned -> s(BetOutcomeKind.PRISON_STAY, Money.ZERO, p.level)
                is PrisonZeroRule.MultiLevel ->
                    if (p.level + 1 > rule.maxLevels) s(BetOutcomeKind.PRISON_LOST, Money.ZERO, 0)
                    else s(BetOutcomeKind.PRISON_LEVEL_DOWN, Money.ZERO, p.level + 1)
            }
            else -> s(BetOutcomeKind.PRISON_LOST, Money.ZERO, 0)
        }
    }
}
