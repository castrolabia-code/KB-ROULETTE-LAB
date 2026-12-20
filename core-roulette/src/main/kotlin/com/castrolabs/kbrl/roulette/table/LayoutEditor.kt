package com.castrolabs.kbrl.roulette.table

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.BetSpot

/**
 * Estado inmutable del editor de apuestas con deshacer/rehacer acotados.
 * Cada operación devuelve un nuevo estado; las que no cambian la distribución no generan historial.
 */
public data class LayoutEditor(
    val layout: BetLayout = BetLayout.EMPTY,
    private val undoStack: List<BetLayout> = emptyList(),
    private val redoStack: List<BetLayout> = emptyList(),
    /** Última distribución no vacía antes de limpiar, para "repetir apuesta". */
    val lastCleared: BetLayout? = null,
) {
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val canRepeat: Boolean get() = lastCleared != null && layout.isEmpty

    private fun commit(next: BetLayout, cleared: BetLayout? = lastCleared): LayoutEditor =
        if (next == layout) this
        else LayoutEditor(next, (undoStack + layout).takeLast(MAX_HISTORY), emptyList(), cleared)

    /** Añade [amount] a la posición (colocar ficha). */
    public fun place(spot: BetSpot, amount: Money): LayoutEditor {
        require(amount.isPositive) { "El importe de la ficha debe ser positivo" }
        return commit(layout.plus(spot, amount))
    }

    /** Cambia el importe de una apuesta existente sin retirarla. */
    public fun setAmount(spot: BetSpot, amount: Money): LayoutEditor = commit(layout.with(spot, amount))

    public fun remove(spot: BetSpot): LayoutEditor = commit(layout.without(spot))

    public fun clear(): LayoutEditor = if (layout.isEmpty) this else commit(BetLayout.EMPTY, cleared = layout)

    /** Vuelve a colocar la última distribución limpiada. */
    public fun repeat(): LayoutEditor = lastCleared?.let { commit(it) } ?: this

    /** Duplica todos los importes. */
    public fun duplicate(): LayoutEditor = commit(layout.scaled(2))

    /** Reemplaza la distribución completa (cargar una guardada o de la biblioteca). */
    public fun load(newLayout: BetLayout): LayoutEditor = commit(newLayout)

    public fun undo(): LayoutEditor =
        if (!canUndo) this else copy(layout = undoStack.last(), undoStack = undoStack.dropLast(1), redoStack = redoStack + layout)

    public fun redo(): LayoutEditor =
        if (!canRedo) this else copy(layout = redoStack.last(), redoStack = redoStack.dropLast(1), undoStack = undoStack + layout)

    /**
     * Traslada la distribución a otro catálogo (p. ej. de ruleta americana a europea) conservando las
     * posiciones que existen en ambos. Devuelve el nuevo estado y las posiciones descartadas.
     */
    public fun migrate(target: BetCatalog): Pair<LayoutEditor, List<BetSpot>> {
        val dropped = ArrayList<BetSpot>()
        val migrated = layout.bets.entries.fold(BetLayout.EMPTY) { acc, (spot, amount) ->
            val t = target.byId(spot.id)
            if (t == null) { dropped += spot; acc } else acc.plus(t, amount)
        }
        return LayoutEditor(migrated) to dropped
    }

    public companion object {
        public const val MAX_HISTORY: Int = 200
    }
}
