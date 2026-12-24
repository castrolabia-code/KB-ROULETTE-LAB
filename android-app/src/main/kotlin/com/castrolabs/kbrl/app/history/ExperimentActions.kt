package com.castrolabs.kbrl.app.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.castrolabs.kbrl.app.R
import com.castrolabs.kbrl.app.export.ChartSpec
import com.castrolabs.kbrl.app.export.ExportRequest
import com.castrolabs.kbrl.app.export.Exports
import com.castrolabs.kbrl.app.library.Section
import com.castrolabs.kbrl.app.ui.Format
import com.castrolabs.kbrl.data.ExperimentKind
import com.castrolabs.kbrl.data.ExperimentRecord
import com.castrolabs.kbrl.data.StorageEstimator
import com.castrolabs.kbrl.data.StorageMode

/** Parámetros elegidos al guardar un experimento. */
data class SaveChoice(val name: String, val tags: Set<String>, val mode: StorageMode, val sampleEvery: Long)

fun formatBytes(b: Long): String = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> Format.decimal(b / 1024.0, 1) + " KB"
    b < 1024L * 1024 * 1024 -> Format.decimal(b / 1048576.0, 1) + " MB"
    else -> Format.decimal(b / 1073741824.0, 2) + " GB"
}

/**
 * Diálogo para guardar en el historial: nombre, etiquetas y modalidad de almacenamiento (sección 22) con el
 * tamaño aproximado de cada una antes de elegirla.
 */
@Composable
fun SaveExperimentDialog(kind: ExperimentKind, totalRows: Long, defaultName: String, onDismiss: () -> Unit, onSave: (SaveChoice) -> Unit) {
    var name by rememberSaveable { mutableStateOf(defaultName) }
    var tags by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(StorageMode.SUMMARY) }
    var every by rememberSaveable { mutableStateOf(StorageEstimator.defaultSampleEvery(totalRows).toString()) }
    val sampleEvery = every.toLongOrNull()?.takeIf { it >= 1 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.hist_save_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(name, { name = it.take(ExperimentRecord.MAX_NAME) }, label = { Text(stringResource(R.string.hist_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(tags, { tags = it }, label = { Text(stringResource(R.string.hist_tags)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.hist_storage), style = MaterialTheme.typography.titleSmall)
                for (m in StorageMode.entries) {
                    val rows = StorageEstimator.rows(m, totalRows, sampleEvery ?: 1)
                    val bytes = StorageEstimator.estimateBytes(kind, m, totalRows, sampleEvery ?: 1)
                    val tooBig = m == StorageMode.FULL && totalRows > StorageEstimator.MAX_FULL_ROWS
                    Row(Modifier.fillMaxWidth().selectable(mode == m, enabled = !tooBig) { mode = m }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(mode == m, null, enabled = !tooBig)
                        Column(Modifier.padding(start = 6.dp)) {
                            Text(m.displayName + " · ≈ " + formatBytes(bytes) + if (m != StorageMode.SUMMARY) " · ${Format.integer(rows)} ${kind.rowName}" else "",
                                style = MaterialTheme.typography.bodyMedium)
                            Text(if (tooBig) stringResource(R.string.hist_full_too_big, Format.integer(StorageEstimator.MAX_FULL_ROWS)) else m.description,
                                style = MaterialTheme.typography.bodySmall, color = if (tooBig) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
                if (mode == StorageMode.SAMPLED) OutlinedTextField(every, { every = it.filter(Char::isDigit).take(12) }, label = { Text(stringResource(R.string.hist_sample_every)) },
                    singleLine = true, isError = sampleEvery == null, modifier = Modifier.fillMaxWidth())
                if (mode != StorageMode.SUMMARY) Text(stringResource(R.string.hist_rows_note), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(onClick = { onSave(SaveChoice(name.trim().ifEmpty { defaultName }, ExperimentRecord.parseTags(tags), mode, if (mode == StorageMode.SAMPLED) sampleEvery ?: 1 else 1)) },
                enabled = mode != StorageMode.SAMPLED || sampleEvery != null, modifier = Modifier.testTag("save_confirm")) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Acciones de un resultado: guardar en el historial y exportar CSV, PDF, PNG y JSON. [record] construye el registro
 * con la elección del usuario (los valores ya calculados no se recalculan).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExperimentActions(
    kind: ExperimentKind,
    totalRows: Long,
    defaultName: String,
    charts: List<ChartSpec>,
    advanced: Boolean,
    record: (SaveChoice) -> ExperimentRecord,
    onSave: (ExperimentRecord) -> Unit,
    export: (ExportRequest) -> Unit,
    notes: List<String> = emptyList(),
    extra: List<Pair<String, ExportRequest>> = emptyList(),
) {
    var saving by rememberSaveable { mutableStateOf(false) }
    val quick = { record(SaveChoice(defaultName, emptySet(), StorageMode.SUMMARY, 1)) }
    Section(stringResource(R.string.hist_actions)) {
        Button(onClick = { saving = true }, modifier = Modifier.testTag("save_history")) { Text(stringResource(R.string.hist_save)) }
        Text(stringResource(R.string.hist_export), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { export(Exports.summaryCsv(quick())) }) { Text("CSV") }
            OutlinedButton(onClick = { export(Exports.pdf(quick(), charts, advanced, notes)) }) { Text("PDF") }
            OutlinedButton(onClick = { export(Exports.json(quick())) }) { Text("JSON") }
            for (c in charts) OutlinedButton(onClick = { export(Exports.png(c.title, c)) }) { Text("PNG: " + c.title.substringBefore(" (")) }
            for ((label, req) in extra) OutlinedButton(onClick = { export(req) }) { Text(label) }
        }
        Text(stringResource(R.string.hist_export_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    }
    if (saving) SaveExperimentDialog(kind, totalRows, defaultName, { saving = false }) { choice -> saving = false; onSave(record(choice)) }
}

/** Progreso de la tarea larga en curso (guardado de filas, exportación, repetición o copia), con cancelación. */
@Composable
fun JobDialog(job: JobState?, onCancel: () -> Unit) {
    if (job == null) return
    AlertDialog(
        onDismissRequest = {},
        title = { Text(job.label) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (job.total > 0) LinearProgressIndicator(progress = { (job.done.toFloat() / job.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
                if (job.total > 0) Text("${Format.integer(job.done)} / ${Format.integer(job.total)}", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}
