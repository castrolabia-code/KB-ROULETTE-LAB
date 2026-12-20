package com.castrolabs.kbrl.roulette

/**
 * Distribución precompilada para simulación masiva: devolución bruta por casilla en micro-unidades.
 * Evita crear objetos por tirada. Solo aplica a reglas sin estado (estándar y La Partage);
 * con En Prison debe usarse [SpinResolver].
 */
public class CompiledLayout(public val rules: RouletteRules, public val layout: BetLayout) {
    init {
        require(rules.zeroRule !is ZeroRule.EnPrison) { "En Prison requiere liquidación con estado (SpinResolver)" }
    }

    public val stakedMicros: Long = layout.totalStaked.micros

    /** Indexado por [Pocket.index] (0..37). */
    private val grossByPocket: LongArray = LongArray(Pocket.DOUBLE_ZERO_INDEX + 1).also { arr ->
        val resolver = SpinResolver(rules)
        for (pocket in rules.wheel.pockets) arr[pocket.index] = resolver.resolve(layout, pocket).grossReturn.micros
    }

    public fun grossMicros(pocketIndex: Int): Long = grossByPocket[pocketIndex]

    public fun netMicros(pocketIndex: Int): Long = grossByPocket[pocketIndex] - stakedMicros
}
