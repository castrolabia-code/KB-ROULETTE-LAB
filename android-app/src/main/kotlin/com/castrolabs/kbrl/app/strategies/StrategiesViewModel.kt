package com.castrolabs.kbrl.app.strategies

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.castrolabs.kbrl.io.StrategyCodec
import com.castrolabs.kbrl.io.StrategyFormatException
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.simulation.PocketSampler
import com.castrolabs.kbrl.simulation.RandomSpinSource
import com.castrolabs.kbrl.simulation.SessionResult
import com.castrolabs.kbrl.simulation.SessionRunner
import com.castrolabs.kbrl.simulation.Xoshiro256StarStar
import com.castrolabs.kbrl.strategies.ChipDistribution
import com.castrolabs.kbrl.strategies.DistributionLeg
import com.castrolabs.kbrl.strategies.LibraryCategory
import com.castrolabs.kbrl.strategies.StrategyCardData
import com.castrolabs.kbrl.strategies.StrategyCards
import com.castrolabs.kbrl.strategies.StrategyDefinition
import com.castrolabs.kbrl.strategies.StrategyLibrary
import com.castrolabs.kbrl.strategies.Verification
import com.castrolabs.kbrl.strategies.progression.ProgressionProgram
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Resultado de la sesión de prueba de la ficha (una sesión con semilla visible, reproducible). */
data class TrialState(val seed: Long, val running: Boolean = false, val result: SessionResult? = null, val error: String? = null)

data class StrategiesUiState(
    val user: List<StrategyDefinition> = emptyList(),
    val selected: StrategyDefinition? = null,
    val card: StrategyCardData? = null,
    val trial: TrialState = TrialState(seed = 20261220L),
    val draft: StrategyDefinition? = null,
    val message: String? = null,
    /** Identificadores de las estrategias marcadas como favoritas (sección 22). */
    val favorites: Set<String> = emptySet(),
)

class StrategiesViewModel(app: Application) : AndroidViewModel(app) {
    private val store = StrategyStore(app)
    private val favoritesStore = FavoritesStore(app)
    private val _state = MutableStateFlow(StrategiesUiState(user = store.all(), favorites = favoritesStore.all()))
    val state: StateFlow<StrategiesUiState> = _state.asStateFlow()
    private var cardJob: Job? = null
    private var trialJob: Job? = null

    val library: List<StrategyDefinition> get() = StrategyLibrary.ALL

    fun reload() = _state.update { it.copy(user = store.all(), favorites = favoritesStore.all()) }

    fun toggleFavorite(id: String) {
        favoritesStore.set(id, id !in _state.value.favorites)
        _state.update { it.copy(favorites = favoritesStore.all()) }
    }

    fun isUser(s: StrategyDefinition) = _state.value.user.any { it.id == s.id }

    fun select(s: StrategyDefinition, rules: RouletteRules) {
        _state.update { it.copy(selected = s, card = null, trial = TrialState(it.trial.seed)) }
        cardJob?.cancel()
        cardJob = viewModelScope.launch {
            val card = withContext(Dispatchers.Default) { StrategyCards.card(s, rulesFor(s, rules)) }
            _state.update { if (it.selected?.id == s.id) it.copy(card = card) else it }
        }
    }

    /** Las reglas activas si el cilindro coincide; si no, las europeas (todas las entradas actuales son de un cero). */
    fun rulesFor(s: StrategyDefinition, rules: RouletteRules): RouletteRules =
        if (s.distributions.first().wheel == rules.wheel) rules else RouletteRules.EUROPEAN

    fun setSeed(seed: Long) = _state.update { it.copy(trial = it.trial.copy(seed = seed, result = null)) }

    fun runTrial(rules: RouletteRules) {
        val s = _state.value.selected ?: return
        val seed = _state.value.trial.seed
        trialJob?.cancel()
        _state.update { it.copy(trial = TrialState(seed, running = true)) }
        trialJob = viewModelScope.launch {
            val r = rulesFor(s, rules)
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    SessionRunner(r, s, traceLimit = 200).run(
                        RandomSpinSource(PocketSampler(WheelProbabilities.balanced(r.wheel), Xoshiro256StarStar(seed))),
                    ) { !isActive }
                }
            }
            _state.update {
                it.copy(trial = TrialState(seed, result = result.getOrNull(), error = result.exceptionOrNull()?.message))
            }
        }
    }

    // ----- Editor universal -----
    fun newDraft() = _state.update {
        it.copy(draft = StrategyDefinition(
            id = "user-" + UUID.randomUUID().toString().take(8), name = "Nueva estrategia", category = LibraryCategory.USER_CREATED,
            description = "", distributions = listOf(StrategyLibrary.RED), progression = ProgressionProgram(), verification = Verification.USER,
        ))
    }

    /** Copia editable de una entrada (las entradas de la biblioteca nunca se modifican). */
    fun editCopy(s: StrategyDefinition) = _state.update {
        val own = isUser(s)
        it.copy(draft = if (own) s else s.copy(
            id = "user-" + UUID.randomUUID().toString().take(8), name = s.name + " (copia)", category = LibraryCategory.USER_CREATED,
            verification = Verification.USER, references = emptyList(),
            origin = if (s.origin.isBlank()) "" else "Copia editada de \"${s.name}\". ${s.origin}",
        ))
    }

    fun updateDraft(f: (StrategyDefinition) -> StrategyDefinition) = _state.update { st -> st.copy(draft = st.draft?.let(f)) }

    fun saveDraft(): Boolean {
        val d = _state.value.draft ?: return false
        if (d.validate().isNotEmpty()) return false
        store.save(d)
        _state.update { it.copy(user = store.all(), draft = null, selected = d, message = "Estrategia guardada") }
        return true
    }

    fun discardDraft() = _state.update { it.copy(draft = null) }

    fun delete(s: StrategyDefinition) {
        store.delete(s.id)
        _state.update { it.copy(user = store.all(), selected = null, message = "Estrategia eliminada") }
    }

    fun duplicate(s: StrategyDefinition) {
        val copy = s.copy(id = "user-" + UUID.randomUUID().toString().take(8), name = s.name + " (copia)",
            category = LibraryCategory.USER_CREATED, verification = Verification.USER)
        store.save(copy)
        _state.update { it.copy(user = store.all(), message = "Duplicada como \"${copy.name}\"") }
    }

    fun exportJson(s: StrategyDefinition): String = StrategyCodec.encode(s)

    /** Importa un archivo (una estrategia o colección). Los identificadores repetidos se renombran para no sobrescribir. */
    fun importJson(text: String) {
        val msg = try {
            val list = StrategyCodec.decodeAll(text)
            val taken = (store.all().map { it.id } + StrategyLibrary.ALL.map { it.id }).toMutableSet()
            for (s in list) {
                val id = if (s.id in taken) "user-" + UUID.randomUUID().toString().take(8) else s.id
                taken += id
                store.save(s.copy(id = id))
            }
            "Importadas: ${list.size}"
        } catch (e: StrategyFormatException) {
            "No se pudo importar: ${e.message}"
        }
        _state.update { it.copy(user = store.all(), message = msg) }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    companion object {
        /** Convierte la distribución del paño en una distribución en unidades base (MCD de los importes). */
        fun distributionFromLayout(layout: BetLayout, wheelRules: RouletteRules, name: String): Pair<ChipDistribution, Money>? {
            if (layout.isEmpty) return null
            val gcd = layout.bets.values.map { it.micros }.reduce { a, b -> gcd(a, b) }
            val legs = layout.bets.map { (spot, amount) -> DistributionLeg(spot.id, amount.micros / gcd) }
            val d = ChipDistribution(
                "user-dist-" + UUID.randomUUID().toString().take(8), name, LibraryCategory.USER_CREATED,
                "Distribución creada en el paño.", wheelRules.wheel, legs, layout.coveredPockets.size,
            )
            return d to Money(gcd)
        }

        private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)
    }
}
