package com.castrolabs.kbrl.app

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.castrolabs.kbrl.app.comparator.ComparatorScreen
import com.castrolabs.kbrl.app.comparator.ComparatorViewModel
import com.castrolabs.kbrl.app.editor.EditorScreen
import com.castrolabs.kbrl.app.editor.EditorViewModel
import com.castrolabs.kbrl.app.export.rememberExporter
import com.castrolabs.kbrl.app.history.ExperimentSink
import com.castrolabs.kbrl.app.history.HistoryScreen
import com.castrolabs.kbrl.app.history.HistoryViewModel
import com.castrolabs.kbrl.app.history.JobDialog
import com.castrolabs.kbrl.app.history.LocalExperimentSink
import com.castrolabs.kbrl.app.home.HomeScreen
import com.castrolabs.kbrl.app.home.MODULES
import com.castrolabs.kbrl.app.home.PlaceholderScreen
import com.castrolabs.kbrl.app.lab.LabScreen
import com.castrolabs.kbrl.app.lab.LabViewModel
import com.castrolabs.kbrl.app.library.LibraryScreen
import com.castrolabs.kbrl.app.library.StrategyDetailScreen
import com.castrolabs.kbrl.app.settings.SettingsScreen
import com.castrolabs.kbrl.app.settings.SettingsStorage
import com.castrolabs.kbrl.app.simulator.SimulatorScreen
import com.castrolabs.kbrl.app.simulator.SimulatorViewModel
import com.castrolabs.kbrl.app.stats.StatisticsScreen
import com.castrolabs.kbrl.app.strategies.StrategiesViewModel
import com.castrolabs.kbrl.app.strategies.StrategyEditorScreen
import com.castrolabs.kbrl.app.ui.KbrlTheme
import com.castrolabs.kbrl.io.StrategyCodec
import com.castrolabs.kbrl.roulette.RouletteRules

enum class Screen { HOME, LIBRARY, STRATEGY, STRATEGY_EDITOR, EDITOR, SIMULATOR, STATISTICS, COMPARATOR, LAB, HISTORY, SETTINGS }

/** Tamaño máximo de un archivo importado (2 MB, como el analizador JSON). */
private const val MAX_IMPORT_BYTES = 2_000_000

@Composable
fun KbrlApp(vm: EditorViewModel, svm: StrategiesViewModel, simVm: SimulatorViewModel, cmpVm: ComparatorViewModel, labVm: LabViewModel, histVm: HistoryViewModel, versionName: String) {
    val settings by vm.settingsRepository.settings.collectAsStateWithLifecycle()
    val sstate by svm.state.collectAsStateWithLifecycle()
    val editorState by vm.state.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var simulatorTab by rememberSaveable { mutableIntStateOf(0) }
    var simulatorBack by rememberSaveable { mutableStateOf(Screen.HOME) }
    val context = LocalContext.current
    LaunchedEffect(settings.currency) { vm.onCurrencyChanged() }
    LaunchedEffect(sstate.message) {
        sstate.message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); svm.consumeMessage() }
    }

    // Exportación/importación mediante el selector de documentos del sistema: no requiere permisos.
    var pendingExport by remember { mutableStateOf<String?>(null) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val text = pendingExport
        pendingExport = null
        if (uri != null && text != null) {
            runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } }
                .onSuccess { Toast.makeText(context, "Exportado", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(context, "No se pudo exportar", Toast.LENGTH_LONG).show() }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val bytes = input.readNBytesCompat(MAX_IMPORT_BYTES + 1)
                    if (bytes.size > MAX_IMPORT_BYTES) null else String(bytes)
                }
            }.getOrNull()
            if (text == null) Toast.makeText(context, "Archivo ilegible o demasiado grande", Toast.LENGTH_LONG).show() else svm.importJson(text)
        }
    }
    fun export(name: String, json: String) { pendingExport = json; exporter.launch("$name.json") }

    // Historial y exportaciones (Fase 7): tareas largas con progreso común y cancelación.
    val hist by histVm.state.collectAsStateWithLifecycle()
    val exportFile = rememberExporter { uri, req -> histVm.export(uri, req) }
    LaunchedEffect(hist.message) { hist.message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); histVm.consumeMessage() } }
    LaunchedEffect(hist.restoreCount) {
        if (hist.restoreCount > 0) { svm.reload(); labVm.reload(); vm.reloadSaved() }
    }
    LaunchedEffect(hist.restoredSettings) {
        hist.restoredSettings?.let { vm.settingsRepository.restore(it); histVm.consumeRestoredSettings() }
    }
    val sink = remember(settings.currency) { ExperimentSink(histVm::save, exportFile, settings.currency) }

    KbrlTheme(settings.themeMode) {
        CompositionLocalProvider(LocalExperimentSink provides sink) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            JobDialog(hist.job, histVm::cancelJob)
            val back = when (screen) {
                Screen.STRATEGY -> Screen.LIBRARY
                Screen.STRATEGY_EDITOR -> if (sstate.selected != null) Screen.STRATEGY else Screen.LIBRARY
                Screen.SIMULATOR -> simulatorBack
                else -> Screen.HOME
            }
            BackHandler(enabled = screen != Screen.HOME) {
                if (screen == Screen.STRATEGY_EDITOR) svm.discardDraft()
                screen = back
            }
            val home = { screen = Screen.HOME }
            val setStatsMode: (Boolean) -> Unit = { adv -> vm.settingsRepository.update { it.copy(statsAdvanced = adv) } }
            when (screen) {
                Screen.HOME -> HomeScreen(onOpen = { simulatorTab = 0; simulatorBack = Screen.HOME; screen = it })
                Screen.EDITOR -> EditorScreen(vm, settings, onBack = home, onSimulate = { simulatorTab = 2; simulatorBack = Screen.EDITOR; screen = Screen.SIMULATOR })
                Screen.SIMULATOR -> SimulatorScreen(
                    vm = simVm, rules = editorState.rules, layout = editorState.layout, strategies = svm.library + sstate.user,
                    currency = settings.currency, animations = settings.animations, onBack = { screen = simulatorBack }, initialTab = simulatorTab,
                    statsAdvanced = settings.statsAdvanced, onStatsMode = setStatsMode, spinMillis = settings.spinSpeed.millis, tableStyle = settings.tableStyle,
                )
                Screen.STATISTICS -> StatisticsScreen(
                    vm = simVm, rules = editorState.rules, strategies = svm.library + sstate.user, currency = settings.currency,
                    advanced = settings.statsAdvanced, onStatsMode = setStatsMode,
                    onOpenSimulator = { simulatorTab = it; simulatorBack = Screen.STATISTICS; screen = Screen.SIMULATOR }, onBack = home,
                )
                Screen.LAB -> LabScreen(
                    vm = labVm, rules = editorState.rules, layout = editorState.layout, strategies = svm.library + sstate.user,
                    currency = settings.currency, advanced = settings.statsAdvanced, onStatsMode = setStatsMode, onBack = home,
                )
                Screen.COMPARATOR -> ComparatorScreen(
                    vm = cmpVm, rules = editorState.rules, strategies = svm.library + sstate.user, currency = settings.currency,
                    advanced = settings.statsAdvanced, onStatsMode = setStatsMode, onBack = home,
                )
                Screen.LIBRARY -> LibraryScreen(
                    library = svm.library, user = sstate.user, onBack = home,
                    onOpen = { svm.select(it, vm.state.value.rules); screen = Screen.STRATEGY },
                    onNew = { svm.newDraft(); screen = Screen.STRATEGY_EDITOR },
                    onImport = { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    onExportAll = { export("mis-estrategias", StrategyCodec.encodeAll(sstate.user)) },
                    favorites = sstate.favorites, onToggleFavorite = svm::toggleFavorite,
                )
                Screen.STRATEGY -> {
                    val s = sstate.selected
                    if (s == null) screen = Screen.LIBRARY else StrategyDetailScreen(
                        state = sstate, rules = svm.rulesFor(s, editorState.rules), currency = settings.currency, isUser = svm.isUser(s),
                        onBack = { screen = Screen.LIBRARY },
                        onEdit = { svm.editCopy(s); screen = Screen.STRATEGY_EDITOR },
                        onDuplicate = { svm.duplicate(s) },
                        onDelete = { svm.delete(s); screen = Screen.LIBRARY },
                        onExport = { export(s.id, svm.exportJson(s)) },
                        onViewTable = { d, unit ->
                            val rules = if (vm.state.value.rules.wheel == d.wheel) vm.state.value.rules else RouletteRules.EUROPEAN
                            vm.loadLayout(rules, d.toLayout(unit))
                            screen = Screen.EDITOR
                        },
                        onSeed = svm::setSeed,
                        onRunTrial = { svm.runTrial(vm.state.value.rules) },
                        onSimulate = { simVm.setMass { m -> m.copy(strategy = s) }; simulatorTab = 1; simulatorBack = Screen.STRATEGY; screen = Screen.SIMULATOR },
                        onToggleFavorite = { svm.toggleFavorite(s.id) },
                    )
                }
                Screen.STRATEGY_EDITOR -> {
                    val d = sstate.draft
                    if (d == null) screen = Screen.LIBRARY else StrategyEditorScreen(
                        draft = d, onChange = svm::updateDraft,
                        onSave = { if (svm.saveDraft()) { svm.state.value.selected?.let { svm.select(it, vm.state.value.rules) }; screen = Screen.STRATEGY } },
                        onDiscard = { svm.discardDraft(); screen = back },
                        distributionFromTable = {
                            StrategiesViewModel.distributionFromLayout(vm.state.value.layout, vm.state.value.rules, "Distribución del paño")
                                ?: run { Toast.makeText(context, "El paño está vacío", Toast.LENGTH_SHORT).show(); null }
                        },
                    )
                }
                Screen.HISTORY -> HistoryScreen(histVm, exportFile, settings.statsAdvanced, setStatsMode, onBack = home)
                Screen.SETTINGS -> SettingsScreen(
                    settings, versionName, onChange = vm.settingsRepository::update, onBack = home,
                    storage = SettingsStorage(
                        usageBytes = hist.usageBytes, experiments = hist.total,
                        backup = { uri -> histVm.backup(uri, vm.settingsRepository.export(), versionName) },
                        restore = histVm::restore, clearHistory = histVm::clearHistory, refresh = histVm::refresh,
                    ),
                )
                else -> PlaceholderScreen(MODULES.first { it.screen == screen }, onBack = home)
            }
        }
        }
    }
}

/** Lee como máximo [limit] bytes (InputStream.readNBytes requiere API 33). */
internal fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (out.size() < limit) {
        val n = read(buf, 0, minOf(buf.size, limit - out.size()))
        if (n < 0) break
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}
