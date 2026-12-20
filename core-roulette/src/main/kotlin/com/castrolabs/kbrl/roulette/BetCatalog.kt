package com.castrolabs.kbrl.roulette

/**
 * Catálogo de todas las posiciones de apuesta reglamentarias para un juego de reglas.
 * Es la única fuente de verdad de la geometría: el editor, los paños y el motor lo comparten.
 */
public class BetCatalog private constructor(public val wheel: WheelKind, public val allowTopLine: Boolean) {

    public val spots: List<BetSpot> = buildSpots()

    private val byId: Map<String, BetSpot> = spots.associateBy { it.id }.also {
        check(it.size == spots.size) { "Identificadores de apuesta duplicados" }
    }
    private val byShape: Map<Pair<BetType, Set<Pocket>>, BetSpot> = spots.associateBy { it.type to it.pockets }

    public fun byId(id: String): BetSpot? = byId[id]

    public fun require(id: String): BetSpot = byId[id] ?: throw IllegalArgumentException("Apuesta desconocida o no reglamentaria: $id")

    /** Busca la posición reglamentaria de un tipo con esos números; null si no existe en el paño. */
    public fun find(type: BetType, pockets: Collection<Pocket>): BetSpot? = byShape[type to pockets.toSet()]

    public fun find(type: BetType, vararg numbers: Int): BetSpot? = find(type, numbers.map { Pocket.of(it) })

    public fun straight(pocket: Pocket): BetSpot = find(BetType.STRAIGHT, listOf(pocket))!!

    public fun isLegal(spot: BetSpot): Boolean = byId[spot.id] === spot || byId[spot.id]?.let { it.type == spot.type && it.pockets == spot.pockets } == true

    public fun ofType(type: BetType): List<BetSpot> = spots.filter { it.type == type }

    public fun dozen(k: Int): BetSpot = require("DOZEN:$k")
    public fun column(k: Int): BetSpot = require("COLUMN:$k")
    public fun outside(type: BetType): BetSpot {
        require(type.isEvenMoney) { "$type no es una apuesta sencilla" }
        return require("${type.name}:${type.name}")
    }

    private fun buildSpots(): List<BetSpot> = buildList {
        fun p(n: Int) = Pocket.of(n)
        fun col(n: Int) = (n - 1) / 3
        fun row(n: Int) = (n - 1) % 3
        val zero = Pocket.ZERO
        val dz = Pocket.DOUBLE_ZERO
        val single = wheel == WheelKind.SINGLE_ZERO

        // Plenos
        if (single) {
            add(BetSpot(BetType.STRAIGHT, listOf(zero), LayoutPoint(-0.5, 1.5)))
        } else {
            add(BetSpot(BetType.STRAIGHT, listOf(zero), LayoutPoint(-0.5, 0.75)))
            add(BetSpot(BetType.STRAIGHT, listOf(dz), LayoutPoint(-0.5, 2.25)))
        }
        for (n in 1..36) add(BetSpot(BetType.STRAIGHT, listOf(p(n)), LayoutPoint(col(n) + 0.5, row(n) + 0.5)))

        // Caballos con cero
        if (single) {
            add(BetSpot(BetType.SPLIT, listOf(zero, p(1)), LayoutPoint(0.0, 0.5)))
            add(BetSpot(BetType.SPLIT, listOf(zero, p(2)), LayoutPoint(0.0, 1.5)))
            add(BetSpot(BetType.SPLIT, listOf(zero, p(3)), LayoutPoint(0.0, 2.5)))
        } else {
            add(BetSpot(BetType.SPLIT, listOf(zero, dz), LayoutPoint(-0.5, 1.5)))
            add(BetSpot(BetType.SPLIT, listOf(zero, p(1)), LayoutPoint(0.0, 0.5)))
            add(BetSpot(BetType.SPLIT, listOf(zero, p(2)), LayoutPoint(0.0, 1.25)))
            add(BetSpot(BetType.SPLIT, listOf(dz, p(2)), LayoutPoint(0.0, 1.75)))
            add(BetSpot(BetType.SPLIT, listOf(dz, p(3)), LayoutPoint(0.0, 2.5)))
        }
        // Caballos verticales (n, n+1) dentro de la misma columna del paño
        for (n in 1..36) if (row(n) < 2) add(BetSpot(BetType.SPLIT, listOf(p(n), p(n + 1)), LayoutPoint(col(n) + 0.5, row(n) + 1.0)))
        // Caballos horizontales (n, n+3)
        for (n in 1..33) add(BetSpot(BetType.SPLIT, listOf(p(n), p(n + 3)), LayoutPoint(col(n) + 1.0, row(n) + 0.5)))

        // Calles
        for (c in 0..11) add(BetSpot(BetType.STREET, (1..3).map { p(3 * c + it) }, LayoutPoint(c + 0.5, 0.0)))

        // Tríos con cero
        if (single) {
            add(BetSpot(BetType.TRIO, listOf(zero, p(1), p(2)), LayoutPoint(0.0, 1.0)))
            add(BetSpot(BetType.TRIO, listOf(zero, p(2), p(3)), LayoutPoint(0.0, 2.0)))
        } else {
            add(BetSpot(BetType.TRIO, listOf(zero, p(1), p(2)), LayoutPoint(0.0, 1.0)))
            add(BetSpot(BetType.TRIO, listOf(zero, dz, p(2)), LayoutPoint(0.0, 1.5)))
            add(BetSpot(BetType.TRIO, listOf(dz, p(2), p(3)), LayoutPoint(0.0, 2.0)))
        }

        // Cuadros
        for (n in 1..32) if (row(n) < 2) {
            add(BetSpot(BetType.CORNER, listOf(p(n), p(n + 1), p(n + 3), p(n + 4)), LayoutPoint(col(n) + 1.0, row(n) + 1.0)))
        }
        if (single) add(BetSpot(BetType.FIRST_FOUR, listOf(zero, p(1), p(2), p(3)), LayoutPoint(0.0, 0.0)))
        if (!single && allowTopLine) add(BetSpot(BetType.TOP_LINE, listOf(zero, dz, p(1), p(2), p(3)), LayoutPoint(0.0, 0.0)))

        // Seisenas
        for (c in 0..10) add(BetSpot(BetType.SIX_LINE, (1..6).map { p(3 * c + it) }, LayoutPoint(c + 1.0, 0.0)))

        // Exteriores
        for (k in 1..3) add(BetSpot(BetType.DOZEN, (12 * (k - 1) + 1..12 * k).map(::p), LayoutPoint(4.0 * k - 2.0, -0.5), "$k"))
        for (k in 1..3) add(BetSpot(BetType.COLUMN, (1..36).filter { row(it) == k - 1 }.map(::p), LayoutPoint(12.5, k - 0.5), "$k"))
        val evenMoney = listOf(
            BetType.LOW to (1..18).toList(),
            BetType.EVEN to (1..36).filter { it % 2 == 0 },
            BetType.RED to Pocket.RED_NUMBERS.toList(),
            BetType.BLACK to (1..36).filter { it !in Pocket.RED_NUMBERS },
            BetType.ODD to (1..36).filter { it % 2 == 1 },
            BetType.HIGH to (19..36).toList(),
        )
        evenMoney.forEachIndexed { i, (type, nums) ->
            add(BetSpot(type, nums.map(::p), LayoutPoint(2.0 * i + 1.0, -1.5), type.name))
        }
    }

    public companion object {
        private val cache = java.util.concurrent.ConcurrentHashMap<Pair<WheelKind, Boolean>, BetCatalog>()

        public fun of(wheel: WheelKind, allowTopLine: Boolean = wheel == WheelKind.DOUBLE_ZERO): BetCatalog =
            cache.getOrPut(wheel to allowTopLine) { BetCatalog(wheel, allowTopLine) }

        public fun of(rules: RouletteRules): BetCatalog = of(rules.wheel, rules.allowTopLine)
    }
}
