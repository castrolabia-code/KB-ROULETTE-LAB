package com.castrolabs.kbrl.roulette

/**
 * Qué ocurre con una ficha retenida "en prisión" si vuelve a salir un cero.
 * Las variantes están documentadas en docs/REGLAS.md.
 */
public sealed interface PrisonZeroRule {
    /** La ficha retenida se pierde si sale otro cero. */
    public data object LoseOnNextZero : PrisonZeroRule

    /** La ficha permanece retenida en el mismo nivel hasta que salga un número distinto de cero. */
    public data object StayImprisoned : PrisonZeroRule

    /**
     * Prisión por niveles: cada cero adicional baja la ficha un nivel (hasta [maxLevels]; superarlo la pierde)
     * y cada acierto la sube un nivel; al salir del nivel 1 se libera. `MultiLevel(1)` equivale a [LoseOnNextZero].
     */
    public data class MultiLevel(val maxLevels: Int) : PrisonZeroRule {
        init {
            require(maxLevels in 1..MAX_LEVELS) { "Niveles permitidos: 1..$MAX_LEVELS" }
        }
    }

    public companion object {
        public const val MAX_LEVELS: Int = 8
    }
}

/** Tratamiento de las apuestas sencillas (1:1) cuando sale un cero (0 o 00). */
public sealed interface ZeroRule {
    /** Las apuestas sencillas pierden completas. */
    public data object Standard : ZeroRule

    /** Se devuelve la mitad de cada apuesta sencilla. */
    public data object LaPartage : ZeroRule

    /** Las apuestas sencillas quedan retenidas y se resuelven en tiradas siguientes. */
    public data class EnPrison(val onConsecutiveZero: PrisonZeroRule = PrisonZeroRule.StayImprisoned) : ZeroRule
}

/** Conjunto completo de reglas de una mesa. */
public data class RouletteRules(
    val id: String,
    val displayName: String,
    val wheel: WheelKind,
    val zeroRule: ZeroRule,
    /** Permite la apuesta americana de cinco números (0-00-1-2-3), que paga 6:1. */
    val allowTopLine: Boolean = wheel == WheelKind.DOUBLE_ZERO,
) {
    init {
        require(!allowTopLine || wheel == WheelKind.DOUBLE_ZERO) { "La apuesta de cinco números requiere doble cero" }
    }

    public companion object {
        public val EUROPEAN: RouletteRules = RouletteRules("european", "Europea", WheelKind.SINGLE_ZERO, ZeroRule.Standard)
        public val AMERICAN: RouletteRules = RouletteRules("american", "Americana", WheelKind.DOUBLE_ZERO, ZeroRule.Standard)
        public val FRENCH: RouletteRules = RouletteRules("french", "Francesa", WheelKind.SINGLE_ZERO, ZeroRule.Standard)
        public val FRENCH_LA_PARTAGE: RouletteRules =
            RouletteRules("french-la-partage", "Francesa – La Partage", WheelKind.SINGLE_ZERO, ZeroRule.LaPartage)
        public val FRENCH_EN_PRISON: RouletteRules = RouletteRules(
            "french-en-prison", "Francesa – En Prison",
            WheelKind.SINGLE_ZERO, ZeroRule.EnPrison(PrisonZeroRule.StayImprisoned),
        )
        public val FRENCH_EN_PRISON_LOSE: RouletteRules = RouletteRules(
            "french-en-prison-lose", "Francesa – En Prison (pierde con segundo cero)",
            WheelKind.SINGLE_ZERO, ZeroRule.EnPrison(PrisonZeroRule.LoseOnNextZero),
        )

        public val PRESETS: List<RouletteRules> =
            listOf(EUROPEAN, AMERICAN, FRENCH, FRENCH_LA_PARTAGE, FRENCH_EN_PRISON, FRENCH_EN_PRISON_LOSE)
    }
}
