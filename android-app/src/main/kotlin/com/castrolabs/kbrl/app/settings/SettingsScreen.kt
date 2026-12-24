package com.castrolabs.kbrl.app.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.castrolabs.kbrl.app.R
import com.castrolabs.kbrl.app.export.CreateTypedDocument
import com.castrolabs.kbrl.app.export.Exports
import com.castrolabs.kbrl.app.history.formatBytes
import com.castrolabs.kbrl.app.readNBytesCompat
import com.castrolabs.kbrl.app.ui.Format
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.castrolabs.kbrl.math.CurrencySpec
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.simulation.EngineVersion

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(settings: AppSettings, versionName: String, onChange: ((AppSettings) -> AppSettings) -> Unit, onBack: () -> Unit, storage: SettingsStorage? = null) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.module_settings)) },
            navigationIcon = { TextButton(onClick = onBack) { Text("‹ " + stringResource(R.string.back)) } },
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp).widthIn(max = 720.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Section(stringResource(R.string.settings_theme)) {
                Choice(settings.themeMode == ThemeMode.SYSTEM, stringResource(R.string.theme_system)) { onChange { it.copy(themeMode = ThemeMode.SYSTEM) } }
                Choice(settings.themeMode == ThemeMode.LIGHT, stringResource(R.string.theme_light)) { onChange { it.copy(themeMode = ThemeMode.LIGHT) } }
                Choice(settings.themeMode == ThemeMode.DARK, stringResource(R.string.theme_dark)) { onChange { it.copy(themeMode = ThemeMode.DARK) } }
            }
            Section(stringResource(R.string.settings_table_style)) {
                Choice(settings.tableStyle == TableStyle.CLASSIC, stringResource(R.string.style_classic)) { onChange { it.copy(tableStyle = TableStyle.CLASSIC) } }
                Choice(settings.tableStyle == TableStyle.MINIMAL, stringResource(R.string.style_minimal)) { onChange { it.copy(tableStyle = TableStyle.MINIMAL) } }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_animations), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.settings_animations_desc), style = MaterialTheme.typography.bodySmall)
                }
                Switch(settings.animations, { v -> onChange { it.copy(animations = v) } })
            }
            if (settings.animations) Section(stringResource(R.string.settings_spin_speed)) {
                Choice(settings.spinSpeed == SpinSpeed.SLOW, stringResource(R.string.speed_slow)) { onChange { it.copy(spinSpeed = SpinSpeed.SLOW) } }
                Choice(settings.spinSpeed == SpinSpeed.NORMAL, stringResource(R.string.speed_normal)) { onChange { it.copy(spinSpeed = SpinSpeed.NORMAL) } }
                Choice(settings.spinSpeed == SpinSpeed.FAST, stringResource(R.string.speed_fast)) { onChange { it.copy(spinSpeed = SpinSpeed.FAST) } }
            }
            Section(stringResource(R.string.settings_stats_mode)) {
                Choice(!settings.statsAdvanced, stringResource(R.string.stats_basic)) { onChange { it.copy(statsAdvanced = false) } }
                Choice(settings.statsAdvanced, stringResource(R.string.stats_advanced)) { onChange { it.copy(statsAdvanced = true) } }
            }
            HorizontalDivider()
            Section(stringResource(R.string.settings_rules)) {
                for (r in RouletteRules.PRESETS) Choice(settings.rulesId == r.id, r.displayName) { onChange { it.copy(rulesId = r.id) } }
            }
            HorizontalDivider()
            Section(stringResource(R.string.settings_currency)) {
                for (c in CurrencySpec.PRESETS) Choice(settings.currency.code == c.code, "${c.code} (${c.symbol})") { onChange { it.copy(currency = c) } }
                if (CurrencySpec.PRESETS.none { it.code == settings.currency.code }) {
                    Choice(true, "${settings.currency.code} (${settings.currency.symbol})") {}
                }
            }
            Text(stringResource(R.string.currency_note), style = MaterialTheme.typography.bodySmall)
            CustomCurrencyEditor { c -> onChange { it.copy(currency = c) } }
            if (storage != null) { HorizontalDivider(); StorageSection(storage) }
            HorizontalDivider()
            Text(stringResource(R.string.about), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.about_text, versionName, EngineVersion.CURRENT, EngineVersion.RNG), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.disclaimer), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun Choice(selected: Boolean, label: String, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

@Composable
private fun CustomCurrencyEditor(onApply: (CurrencySpec) -> Unit) {
    var symbol by remember { mutableStateOf("fi") }
    var decimals by remember { mutableStateOf("0") }
    var denoms by remember { mutableStateOf("1 5 10 25 100") }
    var error by remember { mutableStateOf<String?>(null) }
    Text(stringResource(R.string.settings_custom_currency), style = MaterialTheme.typography.titleSmall)
    OutlinedTextField(symbol, { symbol = it.take(4) }, label = { Text(stringResource(R.string.currency_symbol)) }, singleLine = true)
    OutlinedTextField(decimals, { decimals = it.take(1) }, label = { Text(stringResource(R.string.currency_decimals)) }, singleLine = true)
    OutlinedTextField(denoms, { denoms = it }, label = { Text(stringResource(R.string.currency_denominations)) }, singleLine = true)
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    OutlinedButton(onClick = {
        runCatching {
            CurrencySpec(
                code = "CUSTOM", symbol = symbol.trim().ifEmpty { "¤" }, decimals = decimals.toInt(), symbolBefore = false,
                chipDenominations = denoms.trim().split(Regex("\\s+")).map { Money.parse(it.replace(',', '.')) },
            )
        }.onSuccess { error = null; onApply(it) }.onFailure { error = it.message ?: "Error" }
    }) { Text(stringResource(R.string.currency_apply)) }
}

/** Almacenamiento local y copia de seguridad (sección 22). */
class SettingsStorage(
    val usageBytes: Long,
    val experiments: Long,
    val backup: (Uri) -> Unit,
    val restore: (String) -> Unit,
    val clearHistory: () -> Unit,
    val refresh: () -> Unit,
)

/** Tamaño máximo de una copia de seguridad que se puede restaurar. */
private const val MAX_BACKUP_BYTES = 120_000_000

@Composable
private fun StorageSection(st: SettingsStorage) {
    val context = LocalContext.current
    var confirmClear by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { st.refresh() }
    val saver = rememberLauncherForActivityResult(CreateTypedDocument()) { uri -> if (uri != null) st.backup(uri) }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val bytes = input.readNBytesCompat(MAX_BACKUP_BYTES + 1)
                    if (bytes.size > MAX_BACKUP_BYTES) null else String(bytes, Charsets.UTF_8)
                }
            }.getOrNull()
            if (text == null) Toast.makeText(context, "Archivo ilegible o demasiado grande", Toast.LENGTH_LONG).show() else st.restore(text)
        }
    }
    Text(stringResource(R.string.settings_storage), style = MaterialTheme.typography.titleSmall)
    Text(stringResource(R.string.settings_storage_usage, formatBytes(st.usageBytes), Format.integer(st.experiments)), style = MaterialTheme.typography.bodySmall)
    Text(stringResource(R.string.settings_backup_desc), style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { saver.launch("kbrl-copia-${Exports.stamp()}.json" to Exports.JSON) }) { Text(stringResource(R.string.settings_backup)) }
        OutlinedButton(onClick = { opener.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }) { Text(stringResource(R.string.settings_restore)) }
        OutlinedButton(onClick = { confirmClear = true }, enabled = st.experiments > 0) { Text(stringResource(R.string.settings_clear_history)) }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text(stringResource(R.string.settings_clear_history)) },
        text = { Text(stringResource(R.string.settings_clear_confirm, Format.integer(st.experiments))) },
        confirmButton = { TextButton(onClick = { confirmClear = false; st.clearHistory() }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
    )
}
