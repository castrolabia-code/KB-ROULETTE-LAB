package com.castrolabs.kbrl.roulette

import com.castrolabs.kbrl.math.Money

/**
 * Distribución de fichas: importe por posición de apuesta. Inmutable; cada modificación devuelve
 * una nueva instancia (lo que permite deshacer/rehacer en el editor sin copias defensivas).
 * Una posición repetida acumula importe en una sola apuesta.
 */
public class BetLayout private constructor(private val stakes: LinkedHashMap<BetSpot, Money>) {

    public val bets: Map<BetSpot, Money> get() = stakes

    public val totalStaked: Money = stakes.values.fold(Money.ZERO) { a, b -> a + b }

    public val isEmpty: Boolean get() = stakes.isEmpty()

    public val coveredPockets: Set<Pocket> get() = stakes.keys.flatMapTo(sortedSetOf()) { it.pockets }

    public fun amountOn(spot: BetSpot): Money = stakes[spot] ?: Money.ZERO

    /** Suma [amount] a la posición. */
    public fun plus(spot: BetSpot, amount: Money): BetLayout = with(spot, amountOn(spot) + amount)

    /** Fija el importe de una posición sin eliminar la apuesta (cero la elimina). */
    public fun with(spot: BetSpot, amount: Money): BetLayout {
        require(!amount.isNegative) { "No se permiten apuestas negativas" }
        val copy = LinkedHashMap(stakes)
        if (amount.isZero) copy.remove(spot) else copy[spot] = amount
        return BetLayout(copy)
    }

    public fun without(spot: BetSpot): BetLayout = with(spot, Money.ZERO)

    /** Multiplica todas las apuestas por un factor entero (p. ej. duplicar distribución). */
    public fun scaled(factor: Long): BetLayout {
        require(factor >= 0) { "Factor negativo" }
        val copy = LinkedHashMap<BetSpot, Money>()
        for ((spot, amount) in stakes) {
            val scaledAmount = amount * factor
            if (!scaledAmount.isZero) copy[spot] = scaledAmount
        }
        return BetLayout(copy)
    }

    /** Verifica que todas las posiciones sean reglamentarias para [rules]. */
    public fun validate(rules: RouletteRules): List<String> {
        val catalog = BetCatalog.of(rules)
        return stakes.keys.filterNot { catalog.isLegal(it) }.map { "Posición no reglamentaria para ${rules.displayName}: ${it.id}" }
    }

    override fun equals(other: Any?): Boolean = other is BetLayout && other.stakes == stakes
    override fun hashCode(): Int = stakes.hashCode()
    override fun toString(): String = stakes.entries.joinToString(prefix = "BetLayout(", postfix = ")") { "${it.key.id}=${it.value}" }

    public companion object {
        public val EMPTY: BetLayout = BetLayout(LinkedHashMap())

        public fun of(vararg bets: Pair<BetSpot, Money>): BetLayout = bets.fold(EMPTY) { l, (s, m) -> l.plus(s, m) }
        public fun of(bets: Iterable<Pair<BetSpot, Money>>): BetLayout = bets.fold(EMPTY) { l, (s, m) -> l.plus(s, m) }
    }
}
