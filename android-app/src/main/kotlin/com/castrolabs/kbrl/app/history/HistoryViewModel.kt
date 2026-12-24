package com.castrolabs.kbrl.app.history

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.castrolabs.kbrl.app.data.KbrlDatabase
import com.castrolabs.kbrl.app.editor.SavedLayout
import com.castrolabs.kbrl.app.editor.SavedLayoutStore
import com.castrolabs.kbrl.app.export.ExportCancelled
import com.castrolabs.kbrl.app.export.ExportRequest
import com.castrolabs.kbrl.app.export.Progress
import com.castrolabs.kbrl.app.lab.LabStore
import com.castrolabs.kbrl.app.strategies.FavoritesStore
import com.castrolabs.kbrl.app.strategies.StrategyStore
import com.castrolabs.kbrl.data.ExperimentKind
import com.castrolabs.kbrl.data.ExperimentRecord
import com.castrolabs.kbrl.data.StorageMode
import com.castrolabs.kbrl.io.Backup
import com.castrolabs.kbrl.io.BackupCodec
import com.castrolabs.kbrl.io.ExperimentCodec
import com.castrolabs.kbrl.io.ExperimentRunner
import com.castrolabs.kbrl.io.KbrlFormatException
import com.castrolabs.kbrl.io.SavedLayoutEntry
import com.castrolabs.kbrl.strategies.StrategyLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStreamWriter
import java.util.zip.GZIPOutputStream
import kotlin.coroutines.coroutineContext

data class JobState(val label: String, val done: Long = 0, val total: Long = 0)

data class ReplayResult(val id: String, val matches: Boolean, val engineChanged: Boolean, val fingerprint: String)

data class HistoryState(
    val entries: List<HistoryEntry> = emptyList(),
    val query: String = "",
    val kind: ExperimentKind? = null,
    val favoritesOnly: Boolean = false,
    val tag: String? = null,
    val tags: List<String> = emptyList(),
    val selected: HistoryEntry? = null,
    val replay: ReplayResult? = null,
    val job: JobState? = null,
    val message: String? = null,
    val usageBytes: Long = 0,
    val total: Long = 0,
    /** Contador de restauraciones: las demás pantallas recargan sus datos cuando cambia. */
    val restoreCount: Int = 0,
    val restoredSettings: Map<String, String>? = null,
)

/**
 * Historial, exportaciones y copia de seguridad. Todas las tareas largas (filas, repeticiones, exportaciones,
 * copias) se ejecutan fuera del hilo principal con progreso y cancelación cooperativa (sección 23).
 */
// Las tareas del historial usan el grupo elástico IO: así no esperan a otras simulaciones largas que ocupen todos
// los hilos de Default (son pocas y cada una usa un solo hilo).
class HistoryViewModel(app: Application) : AndroidViewModel(app) {
    private val store = HistoryStore(app)
    private val _state = MutableStateFlow(HistoryState())
    val state: StateFlow<HistoryState> = _state.asStateFlow()
    private var job: Job? = null
    @Volatile private var cancelRequested = false

    init { refresh() }

    fun dataFile(id: String): java.io.File = store.dataFile(id)

    private var refreshJob: Job? = null

    /** Recarga la lista; una recarga nueva cancela la anterior para que un resultado viejo no sustituya al nuevo. */
    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val s = _state.value
            val (list, tags, usage) = withContext(Dispatchers.IO) {
                Triple(store.list(s.query, s.kind, s.favoritesOnly, s.tag), store.tags(), KbrlDatabase.get(getApplication()).usageBytes())
            }
            val total = withContext(Dispatchers.IO) { store.count() }
            _state.update { st -> st.copy(entries = list, tags = tags, usageBytes = usage, total = total, selected = st.selected?.let { sel -> list.firstOrNull { it.record.id == sel.record.id } ?: store.get(sel.record.id) }) }
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }
    fun consumeRestoredSettings() = _state.update { it.copy(restoredSettings = null) }
    fun setQuery(q: String) { _state.update { it.copy(query = q.take(100)) }; refresh() }
    fun setKind(k: ExperimentKind?) { _state.update { it.copy(kind = k) }; refresh() }
    fun setFavoritesOnly(v: Boolean) { _state.update { it.copy(favoritesOnly = v) }; refresh() }
    fun setTag(t: String?) { _state.update { it.copy(tag = t) }; refresh() }
    fun select(id: String?) = _state.update { st -> st.copy(selected = id?.let { i -> st.entries.firstOrNull { it.record.id == i } }, replay = null) }

    private fun edit(id: String, f: (ExperimentRecord) -> ExperimentRecord) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.get(id)?.let { store.update(f(it.record)) } }
            refresh()
        }
    }

    fun toggleFavorite(id: String) = edit(id) { it.copy(favorite = !it.favorite) }
    fun setTags(id: String, text: String) = edit(id) { it.copy(tags = ExperimentRecord.parseTags(text)) }
    fun rename(id: String, name: String) = edit(id) { r -> r.copy(name = name.trim().take(ExperimentRecord.MAX_NAME).ifEmpty { r.name }) }
    fun setNotes(id: String, notes: String) = edit(id) { it.copy(notes = notes.take(4000)) }

    fun delete(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.delete(id) }
            _state.update { it.copy(selected = null, replay = null, message = "Experimento eliminado") }
            refresh()
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.clear() }
            _state.update { it.copy(selected = null, replay = null, message = "Historial borrado") }
            refresh()
        }
    }

    private fun progress(): Progress = object : Progress {
        override fun report(done: Long, total: Long) = _state.update { s -> s.copy(job = s.job?.copy(done = done, total = total)) }
        override val cancelled: Boolean get() = cancelRequested
    }

    private fun runJob(label: String, block: suspend (Progress) -> String) {
        if (job?.isActive == true) { _state.update { it.copy(message = "Ya hay una tarea en curso") }; return }
        cancelRequested = false
        _state.update { it.copy(job = JobState(label)) }
        job = viewModelScope.launch {
            val message = try {
                block(progress())
            } catch (_: ExportCancelled) {
                "Tarea cancelada"
            } catch (e: KbrlFormatException) {
                "Error: ${e.message}"
            } catch (e: java.io.IOException) {
                "No se pudo escribir o leer el archivo: ${e.message}"
            } catch (e: IllegalArgumentException) {
                "Error: ${e.message}"
            } catch (e: OutOfMemoryError) {
                "Memoria insuficiente para esta operación"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                "Error inesperado: ${e.javaClass.simpleName} ${e.message.orEmpty()}"
            }
            _state.update { it.copy(job = null, message = message) }
            refresh()
        }
    }

    fun cancelJob() { cancelRequested = true; job?.cancel(); _state.update { it.copy(job = null, message = "Tarea cancelada") } }

    /** Guarda un experimento. En muestreo o registro completo genera sus filas repitiéndolo (comprimidas en disco). */
    fun save(record: ExperimentRecord) {
        if (record.storageMode == StorageMode.SUMMARY) {
            viewModelScope.launch {
                withContext(Dispatchers.IO) { store.save(record) }
                _state.update { it.copy(message = "Guardado en el historial") }
                refresh()
            }
            return
        }
        runJob("Guardando filas de «${record.name}»") { p ->
            withContext(Dispatchers.IO) {
                val runner = ExperimentRunner(record)
                val file = store.dataFile(record.id)
                val tmp = java.io.File(file.parentFile, file.name + ".tmp")
                val rows = OutputStreamWriter(GZIPOutputStream(tmp.outputStream().buffered(64 * 1024)), Charsets.UTF_8).use { w ->
                    runner.writeRows(w, record.storageMode, record.sampleEvery, { p.cancelled }, { p.report(it, runner.totalWork) })
                }
                if (rows == null) { tmp.delete(); throw ExportCancelled() }
                if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
                store.save(record, rows, file.length())
                "Guardado en el historial con ${com.castrolabs.kbrl.app.ui.Format.integer(rows)} filas"
            }
        }
    }

    /** Repite el experimento y comprueba que reproduce exactamente el resultado guardado. */
    fun replay(id: String) {
        val entry = store.get(id) ?: return
        runJob("Repitiendo «${entry.record.name}»") { p ->
            val result = withContext(Dispatchers.IO) {
                val runner = ExperimentRunner(entry.record)
                val ctx = coroutineContext
                val out = runner.replay({ !ctx.isActive }) { p.report(it, runner.totalWork) } ?: throw ExportCancelled()
                ReplayResult(id, out.matches(entry.record), runner.engineChanged, out.fingerprint)
            }
            _state.update { it.copy(replay = result) }
            if (result.matches) "Repetición idéntica al resultado guardado" else "La repetición no coincide con el resultado guardado"
        }
    }

    fun export(uri: Uri, req: ExportRequest) {
        runJob(req.label) { p ->
            withContext(Dispatchers.IO) {
                val cr = getApplication<Application>().contentResolver
                (cr.openOutputStream(uri, "wt") ?: throw java.io.IOException("destino no disponible")).use { out -> req.write(out, p) }
            }
        }
    }

    /** Importa experimentos (kbrl-experiment o colección) al historial. */
    fun importExperiments(text: String) {
        runJob("Importando experimentos") {
            withContext(Dispatchers.IO) {
                val list = ExperimentCodec.decodeAll(text)
                for (r in list) store.save(r.copy(storageMode = StorageMode.SUMMARY, sampleEvery = 1))
                "${list.size} experimentos importados (solo resumen; las filas se regeneran al exportar)"
            }
        }
    }

    // ================= Copia de seguridad =================
    fun backup(uri: Uri, settings: Map<String, String>, appVersion: String) {
        runJob("Creando copia de seguridad") {
            withContext(Dispatchers.IO) {
                val app = getApplication<Application>()
                val lab = LabStore(app)
                val datasets = lab.datasets().mapNotNull { lab.loadDataset(it) }
                val b = Backup(
                    System.currentTimeMillis(), appVersion, settings, StrategyStore(app).all(), FavoritesStore(app).all(),
                    SavedLayoutStore(app).all().map { SavedLayoutEntry(it.name, it.rulesId, it.encoded) }, lab.profiles(), datasets, store.all(),
                )
                (app.contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException("destino no disponible")).use { out ->
                    OutputStreamWriter(out, Charsets.UTF_8).buffered(64 * 1024).use { BackupCodec.encode(b, it) }
                }
                "Copia creada: ${b.strategies.size} estrategias, ${b.datasets.size} conjuntos, ${b.experiments.size} experimentos"
            }
        }
    }

    /** Restaura una copia: añade o reemplaza por identificador (no borra lo que no está en la copia). */
    fun restore(text: String) {
        runJob("Restaurando copia de seguridad") {
            val b = withContext(Dispatchers.IO) { BackupCodec.decode(text) }
            withContext(Dispatchers.IO) {
                val app = getApplication<Application>()
                val library = StrategyLibrary.ALL.map { it.id }.toSet()
                val strategies = StrategyStore(app)
                b.strategies.filter { it.id !in library }.forEach { strategies.save(it) }
                val fav = FavoritesStore(app)
                b.favorites.forEach { fav.set(it, true) }
                val layouts = SavedLayoutStore(app)
                b.layouts.forEach { layouts.save(SavedLayout(it.name, it.rulesId, it.encoded)) }
                val lab = LabStore(app)
                b.profiles.forEach { lab.saveProfile(it) }
                b.datasets.forEach { lab.saveDataset(it, "Restaurado desde copia de seguridad") }
                b.experiments.forEach { store.save(it.copy(storageMode = StorageMode.SUMMARY, sampleEvery = 1)) }
            }
            _state.update { it.copy(restoreCount = it.restoreCount + 1, restoredSettings = b.settings) }
            "Copia restaurada: ${b.strategies.size} estrategias, ${b.favorites.size} favoritos, ${b.layouts.size} distribuciones, " +
                "${b.profiles.size} perfiles, ${b.datasets.size} conjuntos y ${b.experiments.size} experimentos"
        }
    }
}
