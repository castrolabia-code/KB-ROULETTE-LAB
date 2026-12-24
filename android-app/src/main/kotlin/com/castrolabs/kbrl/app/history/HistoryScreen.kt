package com.castrolabs.kbrl.app.history

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.castrolabs.kbrl.app.R
import com.castrolabs.kbrl.app.editor.StatRow
import com.castrolabs.kbrl.app.export.ChartSpec
import com.castrolabs.kbrl.app.export.ExportRequest
import com.castrolabs.kbrl.app.export.Exports
import com.castrolabs.kbrl.app.library.Section
import com.castrolabs.kbrl.app.readNBytesCompat
import com.castrolabs.kbrl.app.stats.StatsModeSelector
import com.castrolabs.kbrl.app.ui.Format
import com.castrolabs.kbrl.data.ExperimentKind
import com.castrolabs.kbrl.data.ExperimentRecord
import com.castrolabs.kbrl.data.StorageEstimator
import com.castrolabs.kbrl.data.StorageMode
import com.castrolabs.kbrl.io.ExperimentCodec
import com.castrolabs.kbrl.io.ReportCsv
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val DATE = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("es-ES"))
fun formatDate(ms: Long): String = synchronized(DATE) { DATE.format(Date(ms)) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(vm: HistoryViewModel, export: (ExportRequest) -> Unit, advanced: Boolean, onStatsMode: (Boolean) -> Unit, onBack: () -> Unit) {
    val st by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.refresh() }
    LaunchedEffect(st.message) { st.message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); vm.consumeMessage() } }
    val selected = st.selected
    BackHandler(selected != null) { vm.select(null) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (selected == null) stringResource(R.string.module_history) else selected.record.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { TextButton(onClick = { if (selected != null) vm.select(null) else onBack() }) { Text("‹ " + stringResource(R.string.back)) } },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (selected == null) HistoryList(vm, st, export) else HistoryDetail(vm, st, selected, export, advanced, onStatsMode)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryList(vm: HistoryViewModel, st: HistoryState, export: (ExportRequest) -> Unit) {
    val context = LocalContext.current
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching { context.contentResolver.openInputStream(uri)?.use { String(it.readNBytesCompat(64_000_001)) } }.getOrNull()
            if (text == null || text.length > 64_000_000) Toast.makeText(context, "Archivo ilegible o demasiado grande", Toast.LENGTH_LONG).show()
            else vm.importExperiments(text)
        }
    }
    Text(stringResource(R.string.hist_intro), style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(st.query, vm::setQuery, label = { Text(stringResource(R.string.hist_search)) }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("hist_search"))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(st.kind == null, { vm.setKind(null) }, label = { Text(stringResource(R.string.library_all)) })
        for (k in ExperimentKind.entries) FilterChip(st.kind == k, { vm.setKind(if (st.kind == k) null else k) }, label = { Text(k.displayName) })
        FilterChip(st.favoritesOnly, { vm.setFavoritesOnly(!st.favoritesOnly) }, label = { Text("★ " + stringResource(R.string.favorites)) })
    }
    if (st.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (t in st.tags) FilterChip(st.tag.equals(t, true), { vm.setTag(if (st.tag.equals(t, true)) null else t) }, label = { Text("#$t") })
    }
    Text(stringResource(R.string.hist_count, Format.integer(st.entries.size.toLong()), Format.integer(st.total), formatBytes(st.usageBytes)), style = MaterialTheme.typography.labelMedium)
    if (st.entries.isEmpty()) Text(stringResource(R.string.hist_empty), style = MaterialTheme.typography.bodyMedium)
    for (e in st.entries) {
        val r = e.record
        Card(Modifier.fillMaxWidth().widthIn(max = 900.dp).clickable { vm.select(r.id) }) {
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { vm.toggleFavorite(r.id) }) { Text(if (r.favorite) "★" else "☆", style = MaterialTheme.typography.titleLarge) }
                Column(Modifier.weight(1f)) {
                    Text(r.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${r.kind.displayName} · ${formatDate(r.createdAtEpochMillis)}" + if (r.strategyNames.isNotEmpty()) " · " + r.strategyNames.joinToString(", ") else "",
                        style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(r.storageMode.displayName + (if (e.dataRows > 0) " · ${Format.integer(e.dataRows)} ${r.kind.rowName} · ${formatBytes(e.dataBytes)}" else "") +
                        if (r.tags.isNotEmpty()) " · " + r.tags.joinToString(" ") { "#$it" } else "", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
    Section(stringResource(R.string.hist_files)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val all = st.entries.map { it.record }
                export(Exports.text("historial-${Exports.stamp()}.csv", Exports.CSV, "Historial CSV", "Historial exportado (CSV)") { ReportCsv.history(all, it) })
            }, enabled = st.entries.isNotEmpty()) { Text(stringResource(R.string.hist_export_csv)) }
            OutlinedButton(onClick = {
                val all = st.entries.map { it.record }
                export(Exports.text("historial-${Exports.stamp()}.json", Exports.JSON, "Historial JSON", "Historial exportado (JSON)") { it.append(ExperimentCodec.encodeAll(all)) })
            }, enabled = st.entries.isNotEmpty()) { Text(stringResource(R.string.hist_export_json)) }
            OutlinedButton(onClick = { importer.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }) { Text(stringResource(R.string.hist_import)) }
        }
        Text(stringResource(R.string.hist_files_note), style = MaterialTheme.typography.bodySmall)
    }
}

/** Gráfico derivado del resumen guardado (comparaciones): no requiere repetir el experimento. */
fun summaryCharts(r: ExperimentRecord): List<ChartSpec> {
    if (r.kind != ExperimentKind.COMPARISON) return emptyList()
    val values = r.strategyNames.indices.map { g -> r.summary.firstOrNull { it.group == g && it.id == "mean_net" }?.value }
    if (values.any { it == null }) return emptyList()
    return listOf(ChartSpec.Bars("Resultado medio por sesión", r.strategyNames, values.map { it!! }))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryDetail(vm: HistoryViewModel, st: HistoryState, e: HistoryEntry, export: (ExportRequest) -> Unit, advanced: Boolean, onStatsMode: (Boolean) -> Unit) {
    val r = e.record
    var tags by remember(r.id, r.tags) { mutableStateOf(r.tags.joinToString(", ")) }
    var notes by remember(r.id, r.notes) { mutableStateOf(r.notes) }
    var name by remember(r.id, r.name) { mutableStateOf(r.name) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { vm.toggleFavorite(r.id) }) { Text(if (r.favorite) "★ " + stringResource(R.string.favorite_remove) else "☆ " + stringResource(R.string.favorite_add)) }
    }
    Section(stringResource(R.string.hist_experiment)) {
        StatRow(stringResource(R.string.hist_kind), r.kind.displayName)
        StatRow(stringResource(R.string.hist_date), formatDate(r.createdAtEpochMillis))
        if (r.strategyNames.isNotEmpty()) StatRow(stringResource(R.string.hist_strategies), r.strategyNames.joinToString(", "))
        Text(r.rulesDescription, style = MaterialTheme.typography.bodySmall)
        StatRow(stringResource(R.string.card_seed), r.seed.toString())
        StatRow(stringResource(R.string.hist_engine), "${r.engineVersion} · ${r.rngAlgorithm.substringBefore('/')}")
        when (r.kind) {
            ExperimentKind.MASS_SESSIONS, ExperimentKind.COMPARISON -> {
                StatRow(stringResource(R.string.sim_sessions), Format.integer(r.sessions)); StatRow(stringResource(R.string.sim_spin_cap), Format.integer(r.spins))
            }
            ExperimentKind.SESSION -> StatRow(stringResource(R.string.sim_spin_cap), Format.integer(r.spins))
            ExperimentKind.MASS_SPINS -> StatRow(stringResource(R.string.lab_spins_count), Format.integer(r.spins))
        }
        if (r.kind == ExperimentKind.COMPARISON) StatRow(stringResource(R.string.hist_controlled), if (r.controlled) "Sí" else "No")
        StatRow(stringResource(R.string.hist_model), if (r.wheelWeights == null) "Equilibrada" else r.wheelName)
        StatRow(stringResource(R.string.hist_storage), r.storageMode.displayName + if (e.dataRows > 0) " · ${Format.integer(e.dataRows)} ${r.kind.rowName} · ${formatBytes(e.dataBytes)}" else "")
    }
    Section(stringResource(R.string.hist_organize)) {
        OutlinedTextField(name, { name = it.take(ExperimentRecord.MAX_NAME) }, label = { Text(stringResource(R.string.hist_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(tags, { tags = it }, label = { Text(stringResource(R.string.hist_tags)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.hist_notes)) }, minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth())
        Button(onClick = { vm.rename(r.id, name); vm.setTags(r.id, tags); vm.setNotes(r.id, notes) }) { Text(stringResource(R.string.save)) }
    }
    Section(stringResource(R.string.hist_replay_title)) {
        Text(stringResource(R.string.hist_replay_desc), style = MaterialTheme.typography.bodySmall)
        Button(onClick = { vm.replay(r.id) }, modifier = Modifier.testTag("replay")) { Text(stringResource(R.string.hist_replay)) }
        st.replay?.takeIf { it.id == r.id }?.let { res ->
            Text(
                if (res.matches) stringResource(R.string.hist_replay_ok) else stringResource(R.string.hist_replay_diff) + if (res.engineChanged) " " + stringResource(R.string.hist_engine_changed) else "",
                color = if (res.matches) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold,
            )
        }
    }
    StatsModeSelector(advanced, onStatsMode)
    val groups = r.summary.groupBy { it.group }
    for ((g, entries) in groups.toSortedMap()) Section(if (groups.size > 1) r.strategyNames.getOrNull(g) ?: "Estrategia ${g + 1}" else stringResource(R.string.sim_results)) {
        for (s in entries.filter { advanced || !it.advanced }) StatRow(s.label, s.text)
    }
    Section(stringResource(R.string.hist_export)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { export(Exports.summaryCsv(r)) }) { Text(stringResource(R.string.hist_csv_summary)) }
            OutlinedButton(onClick = { export(Exports.pdf(r, summaryCharts(r), advanced)) }) { Text("PDF") }
            OutlinedButton(onClick = { export(Exports.json(r)) }) { Text("JSON") }
            if (e.dataRows > 0) OutlinedButton(onClick = { export(Exports.rows(r, r.storageMode, r.sampleEvery, vmDataFile(vm, r.id))) }) {
                Text(stringResource(R.string.hist_csv_saved_rows, Format.integer(e.dataRows)))
            }
            val full = r.fullRows
            if (full <= StorageEstimator.MAX_FULL_ROWS * 5) OutlinedButton(onClick = { export(Exports.rows(r, StorageMode.FULL, 1, vmDataFile(vm, r.id))) }) {
                Text(stringResource(R.string.hist_csv_full, Format.integer(full)))
            }
        }
        Text(stringResource(R.string.hist_full_note, formatBytes(StorageEstimator.estimateBytes(r.kind, StorageMode.FULL, r.fullRows) * 3)), style = MaterialTheme.typography.bodySmall)
    }
    OutlinedButton(onClick = { confirmDelete = true }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(R.string.hist_delete_title)) },
        text = { Text(r.name) },
        confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete(r.id) }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun vmDataFile(vm: HistoryViewModel, id: String) = vm.dataFile(id)
