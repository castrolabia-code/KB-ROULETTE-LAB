package com.castrolabs.kbrl.app.editor

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.castrolabs.kbrl.app.settings.SettingsRepository
import com.castrolabs.kbrl.io.LayoutCodec
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.BetSpot
import com.castrolabs.kbrl.roulette.ExactAnalyzer
import com.castrolabs.kbrl.roulette.LayoutAnalysis
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.table.LayoutEditor
import com.castrolabs.kbrl.roulette.table.TableGeometry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class EditorMode { PLACE, REMOVE, INSPECT }

data class EditorUiState(
    val rules: RouletteRules,
    val editor: LayoutEditor = LayoutEditor(),
    val mode: EditorMode = EditorMode.PLACE,
    val chip: Money,
    val selectedPocket: Pocket? = null,
    val analysis: LayoutAnalysis? = null,
    val analyzing: Boolean = false,
    val analysisError: String? = null,
    val message: String? = null,
) {
    val layout: BetLayout get() = editor.layout
    val catalog: BetCatalog get() = BetCatalog.of(rules)
    val geometry: TableGeometry get() = TableGeometry.of(catalog)
}

class EditorViewModel(app: Application) : AndroidViewModel(app) {
    val settingsRepository = SettingsRepository(app)
    private val store = SavedLayoutStore(app)

    private val _state = MutableStateFlow(
        settingsRepository.settings.value.let { EditorUiState(rules = it.rules, chip = defaultChip(it.currency.chipDenominations)) },
    )
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    private val _saved = MutableStateFlow(store.all())
    val saved: StateFlow<List<SavedLayout>> = _saved.asStateFlow()

    private var analysisJob: Job? = null

    private fun defaultChip(denoms: List<Money>): Money = denoms.firstOrNull { it == Money.ofUnits(1) } ?: denoms.first()

    fun setMode(mode: EditorMode) = _state.update { it.copy(mode = mode, selectedPocket = if (mode == EditorMode.INSPECT) it.selectedPocket else null) }
    fun setChip(chip: Money) = _state.update { it.copy(chip = chip, mode = EditorMode.PLACE) }
    fun consumeMessage() = _state.update { it.copy(message = null) }

    /** Toque sobre el paño ya traducido a apuesta/casilla por la geometría compartida. */
    fun onTableTap(spot: BetSpot?, pocket: Pocket?) {
        val s = _state.value
        when (s.mode) {
            EditorMode.PLACE -> spot?.let { edit { e -> e.place(it, s.chip) } }
            EditorMode.REMOVE -> spot?.let { edit { e -> e.remove(it) } }
            EditorMode.INSPECT -> _state.update { it.copy(selectedPocket = pocket ?: it.selectedPocket) }
        }
    }

    fun selectPocket(pocket: Pocket?) = _state.update { it.copy(selectedPocket = pocket) }

    fun setAmount(spot: BetSpot, amount: Money) = edit { it.setAmount(spot, amount) }
    fun remove(spot: BetSpot) = edit { it.remove(spot) }
    fun undo() = edit { it.undo() }
    fun redo() = edit { it.redo() }
    fun clear() = edit { it.clear() }
    fun repeat() = edit { it.repeat() }
    fun duplicate() = edit { it.duplicate() }

    fun loadLayout(rules: RouletteRules, layout: BetLayout) {
        changeRules(rules)
        edit { it.load(layout) }
    }

    fun changeRules(rules: RouletteRules) {
        val s = _state.value
        if (rules == s.rules) return
        val (migrated, dropped) = s.editor.migrate(BetCatalog.of(rules))
        _state.update {
            it.copy(
                rules = rules, editor = migrated, selectedPocket = null,
                message = if (dropped.isEmpty()) null else "dropped:${dropped.size}",
            )
        }
        reanalyze()
    }

    fun saveCurrent(name: String) {
        val s = _state.value
        store.save(SavedLayout(name, s.rules.id, LayoutCodec.encode(s.layout)))
        _saved.value = store.all()
        _state.update { it.copy(message = "saved") }
    }

    fun loadSaved(saved: SavedLayout) {
        val rules = RouletteRules.PRESETS.firstOrNull { it.id == saved.rulesId } ?: return
        runCatching { LayoutCodec.decode(saved.encoded, BetCatalog.of(rules)) }
            .onSuccess { loadLayout(rules, it) }
            .onFailure { e -> _state.update { it.copy(message = e.message) } }
    }

    fun reloadSaved() { _saved.value = store.all() }

    fun deleteSaved(name: String) {
        store.delete(name)
        _saved.value = store.all()
    }

    /** Ajusta la ficha seleccionada si la moneda cambió y ya no la admite. */
    fun onCurrencyChanged() {
        val denoms = settingsRepository.settings.value.currency.chipDenominations
        _state.update { if (it.chip in denoms) it else it.copy(chip = defaultChip(denoms)) }
    }

    private fun edit(op: (LayoutEditor) -> LayoutEditor) {
        val before = _state.value.editor
        val after = op(before)
        if (after === before) return
        _state.update { it.copy(editor = after) }
        reanalyze()
    }

    /** El análisis exacto se ejecuta fuera del hilo principal y se cancela si la distribución cambia. */
    private fun reanalyze() {
        analysisJob?.cancel()
        val s = _state.value
        if (s.layout.isEmpty) {
            _state.update { it.copy(analysis = null, analyzing = false, analysisError = null) }
            return
        }
        _state.update { it.copy(analyzing = true) }
        analysisJob = viewModelScope.launch {
            val result = withContext(Dispatchers.Default) { runCatching { ExactAnalyzer(s.rules).analyze(s.layout) } }
            _state.update {
                if (it.layout != s.layout || it.rules != s.rules) it
                else it.copy(analysis = result.getOrNull(), analysisError = result.exceptionOrNull()?.message, analyzing = false)
            }
        }
    }
}
