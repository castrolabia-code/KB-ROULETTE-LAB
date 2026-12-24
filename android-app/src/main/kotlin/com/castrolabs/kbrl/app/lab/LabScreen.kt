package com.castrolabs.kbrl.app.lab

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.castrolabs.kbrl.app.export.Exports
import com.castrolabs.kbrl.app.history.LocalExperimentSink
import com.castrolabs.kbrl.io.SpinExport
import com.castrolabs.kbrl.io.SpinFileImporter
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.castrolabs.kbrl.app.charts.BarItem
import com.castrolabs.kbrl.app.charts.BarsChart
import com.castrolabs.kbrl.app.charts.ChartLegend
import com.castrolabs.kbrl.app.charts.ColumnsChart
import com.castrolabs.kbrl.app.charts.CorrelogramChart
import com.castrolabs.kbrl.app.charts.SeriesChart
import com.castrolabs.kbrl.app.editor.StatRow
import com.castrolabs.kbrl.app.library.Section
import com.castrolabs.kbrl.app.readNBytesCompat
import com.castrolabs.kbrl.app.simulator.RunStatus
import com.castrolabs.kbrl.app.simulator.pocketColor
import com.castrolabs.kbrl.app.stats.RunsChart
import com.castrolabs.kbrl.app.stats.SessionResultsView
import com.castrolabs.kbrl.app.stats.StatsModeSelector
import com.castrolabs.kbrl.app.stats.formatStat
import com.castrolabs.kbrl.app.strategies.Choice
import com.castrolabs.kbrl.app.ui.Format
import com.castrolabs.kbrl.app.ui.LocalOutcomeColors
import com.castrolabs.kbrl.math.CurrencySpec
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelKind
import com.castrolabs.kbrl.simulation.StatLevel
import com.castrolabs.kbrl.simulation.StatValue
import com.castrolabs.kbrl.simulation.StatsReports
import com.castrolabs.kbrl.simulation.research.DataOrigin
import com.castrolabs.kbrl.simulation.research.SensitivityParameter
import com.castrolabs.kbrl.simulation.research.StressScenario
import com.castrolabs.kbrl.simulation.research.betRuns
import com.castrolabs.kbrl.statistics.Inference
import com.castrolabs.kbrl.strategies.StrategyDefinition

private const val MAX_IMPORT_BYTES = 16_000_000

private val TABS = listOf(
    R.string.lab_tab_data, R.string.lab_tab_freq, R.string.lab_tab_runs, R.string.lab_tab_indep,
    R.string.lab_tab_bias, R.string.lab_tab_time, R.string.lab_tab_stress, R.string.lab_tab_sens,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabScreen(
    vm: LabViewModel,
    rules: RouletteRules,
    layout: BetLayout,
    strategies: List<StrategyDefinition>,
    currency: CurrencySpec,
    advanced: Boolean,
    onStatsMode: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val st by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(st.message) { st.message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); vm.consumeMessage() } }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val level = if (advanced) StatLevel.ADVANCED else StatLevel.BASIC
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.module_lab)) },
            navigationIcon = { TextButton(onClick = onBack) { Text("‹ " + stringResource(R.string.back)) } },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                TABS.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(t)) }) }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (tab != 0 && tab != 6 && tab != 7) DatasetHeader(vm, st)
                if (tab in 1..4) StatsModeSelector(advanced, onStatsMode)
                when (tab) {
                    0 -> DataTab(vm, st, rules)
                    1 -> st.bundle?.let { FrequencyTab(it, level) } ?: NoData(st)
                    2 -> st.bundle?.let { RunsTab(it, rules, layout, level) } ?: NoData(st)
                    3 -> st.bundle?.let { IndependenceTab(it, level) } ?: NoData(st)
                    4 -> st.bundle?.let { BiasTab(vm, st) } ?: NoData(st)
                    5 -> st.bundle?.let { TimeMachineTab(vm, st, rules, strategies, currency, level) } ?: NoData(st)
                    6 -> StressTab(vm, st, rules, strategies, currency)
                    else -> SensitivityTab(vm, st, rules, strategies, currency, advanced, onStatsMode)
                }
                Text(stringResource(R.string.lab_disclaimer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }
        }
    }
}

@Composable
private fun NoData(st: LabState) {
    if (st.analyzing) CircularProgressIndicator() else Text(stringResource(R.string.lab_no_data), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun OriginBadge(origin: DataOrigin) {
    val c = if (origin == DataOrigin.SIMULATED) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    Text("● " + stringResource(if (origin == DataOrigin.SIMULATED) R.string.lab_origin_simulated else if (origin == DataOrigin.HISTORICAL) R.string.lab_origin_historical else R.string.lab_origin_manual),
        color = c, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun DatasetExport(vm: LabViewModel, d: DatasetInfo) {
    val sink = LocalExperimentSink.current ?: return
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable(d.id) { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) { Text(stringResource(R.string.lab_export_dataset)) }
    if (expanded) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            scope.launch {
                val ds = vm.loadForExport(d.id) ?: return@launch
                sink.export(Exports.text("${Exports.slug(d.name)}.csv", Exports.CSV, "Tiradas CSV", "Tiradas exportadas (CSV)") { SpinExport.csv(ds, it) })
            }
        }) { Text("CSV") }
        OutlinedButton(onClick = {
            scope.launch {
                val ds = vm.loadForExport(d.id) ?: return@launch
                sink.export(Exports.text("${Exports.slug(d.name)}.json", Exports.JSON, "Tiradas JSON", "Tiradas exportadas (JSON)") { it.append(SpinExport.json(ds)) })
            }
        }) { Text("JSON") }
        if (d.importLog.isNotBlank()) OutlinedButton(onClick = {
            sink.export(Exports.text("${Exports.slug(d.name)}-registro.txt", "text/plain", "Registro", "Registro de importación exportado") { it.append(d.importLog) })
        }) { Text(stringResource(R.string.lab_import_log)) }
    }
}

@Composable
private fun DatasetHeader(vm: LabViewModel, st: LabState) {
    Choice(stringResource(R.string.lab_dataset), st.datasets.map { "${it.name} (${Format.integer(it.size.toLong())})" to it.id }, st.selectedId) { vm.select(it) }
    st.selected?.let { d ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OriginBadge(d.origin)
            Text("${Format.integer(d.size.toLong())} ${stringResource(R.string.lab_spins)} · ${if (d.wheel == WheelKind.SINGLE_ZERO) "cilindro de un cero" else "cilindro 0/00"}" +
                (if (d.wheelId.isNotEmpty()) " · rueda ${d.wheelId}" else ""), style = MaterialTheme.typography.labelMedium)
        }
        if (d.firstDate != null && d.lastDate != null) Text(stringResource(R.string.lab_date_range, SpinFileImporter.formatDate(d.firstDate), SpinFileImporter.formatDate(d.lastDate)), style = MaterialTheme.typography.labelSmall)
        DatasetExport(vm, d)
        st.bundle?.let { Text(stringResource(R.string.lab_expected_model, it.profileName), style = MaterialTheme.typography.labelSmall) }
    }
    if (st.analyzing) LinearProgressIndicator(Modifier.fillMaxWidth())
}

@Composable
private fun Field(label: String, value: String, enabled: Boolean = true, modifier: Modifier = Modifier.fillMaxWidth(), onValue: (String) -> Unit) {
    OutlinedTextField(value, onValue, label = { Text(label) }, singleLine = true, enabled = enabled, modifier = modifier)
}

@Composable
private fun NumberField(label: String, value: Long, enabled: Boolean = true, modifier: Modifier = Modifier.fillMaxWidth(), onValue: (Long) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(text, { t -> text = t; t.toLongOrNull()?.let(onValue) }, label = { Text(label) }, singleLine = true, enabled = enabled,
        isError = text.toLongOrNull() == null, modifier = modifier)
}

// ============================ Datos y perfiles ============================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DataTab(vm: LabViewModel, st: LabState, rules: RouletteRules) {
    val context = LocalContext.current
    var wheel by rememberSaveable { mutableStateOf(rules.wheel) }
    var origin by rememberSaveable { mutableStateOf(DataOrigin.HISTORICAL) }
    var name by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val content = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val bytes = input.readNBytesCompat(MAX_IMPORT_BYTES + 1)
                    if (bytes.size > MAX_IMPORT_BYTES) null else String(bytes)
                }
            }.getOrNull()
            if (content == null) Toast.makeText(context, "Archivo ilegible o demasiado grande", Toast.LENGTH_LONG).show()
            else {
                val file = uri.lastPathSegment?.substringAfterLast('/')
                vm.importText(name.ifBlank { file?.substringBeforeLast('.') ?: "" }, content, wheel, origin, file)
            }
        }
    }
    Text(stringResource(R.string.lab_data_intro), style = MaterialTheme.typography.bodySmall)
    Section(stringResource(R.string.lab_datasets)) {
        if (st.datasets.isEmpty()) Text(stringResource(R.string.lab_no_datasets), style = MaterialTheme.typography.bodySmall)
        for (d in st.datasets) Row(Modifier.fillMaxWidth().clickable { vm.select(d.id) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text((if (d.id == st.selectedId) "▶ " else "") + d.name, style = MaterialTheme.typography.bodyMedium, fontWeight = if (d.id == st.selectedId) FontWeight.SemiBold else null)
                Text("${d.origin.displayName} · ${Format.integer(d.size.toLong())} ${stringResource(R.string.lab_spins)}" + if (d.notes.isNotEmpty()) " · ${d.notes}" else "", style = MaterialTheme.typography.labelSmall)
            }
            TextButton(onClick = { vm.deleteDataset(d.id) }) { Text(stringResource(R.string.delete)) }
        }
    }
    Section(stringResource(R.string.lab_import)) {
        Choice(stringResource(R.string.lab_wheel), listOf("Un cero (0)" to WheelKind.SINGLE_ZERO, "Doble cero (0, 00)" to WheelKind.DOUBLE_ZERO), wheel) { wheel = it }
        Choice(stringResource(R.string.lab_origin), listOf(DataOrigin.HISTORICAL, DataOrigin.MANUAL).map { it.displayName to it }, origin) { origin = it }
        Field(stringResource(R.string.lab_name), name) { name = it }
        OutlinedTextField(text, { text = it }, label = { Text(stringResource(R.string.lab_paste)) }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth().testTag("lab_paste"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.importText(name, text, wheel, origin); text = "" }, enabled = text.isNotBlank()) { Text(stringResource(R.string.lab_import_text)) }
            OutlinedButton(onClick = { picker.launch(arrayOf("text/*", "application/json", "application/octet-stream")) }) { Text(stringResource(R.string.lab_import_file)) }
        }
        Text(stringResource(R.string.lab_import_rules), style = MaterialTheme.typography.labelSmall)
        st.importLog?.let { log ->
            Text(stringResource(R.string.lab_import_log), style = MaterialTheme.typography.titleSmall)
            Text(log.lines().take(40).joinToString("\n"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("import_log"))
            TextButton(onClick = vm::clearImportLog) { Text(stringResource(R.string.lab_hide_log)) }
        }
    }
    var spins by rememberSaveable { mutableStateOf(10_000L) }
    var seed by rememberSaveable { mutableStateOf(20261224L) }
    var genProfile by rememberSaveable { mutableStateOf<String?>(null) }
    Section(stringResource(R.string.lab_generate)) {
        Text(stringResource(R.string.lab_generate_desc), style = MaterialTheme.typography.bodySmall)
        Choice(stringResource(R.string.lab_wheel_profile), vm.profilesFor(wheel).map { it.name to it.id }, genProfile ?: vm.profilesFor(wheel).first().id) { genProfile = it }
        NumberField(stringResource(R.string.lab_spins_count), spins) { spins = it }
        NumberField(stringResource(R.string.card_seed), seed) { seed = it }
        Button(onClick = { vm.generate(name, wheel, spins.coerceIn(1, 2_000_000).toInt(), seed, genProfile) }, enabled = spins in 1..2_000_000) { Text(stringResource(R.string.lab_generate_button)) }
    }
    ProfilesSection(vm, st, wheel)
}

@Composable
private fun ProfilesSection(vm: LabViewModel, st: LabState, wheel: WheelKind) {
    var pname by rememberSaveable { mutableStateOf("") }
    var spec by rememberSaveable { mutableStateOf("17:2") }
    var smoothing by rememberSaveable { mutableStateOf(1L) }
    Section(stringResource(R.string.lab_profiles)) {
        Text(stringResource(R.string.lab_profiles_desc), style = MaterialTheme.typography.bodySmall)
        for (p in vm.profilesFor(wheel)) Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.bodyMedium)
                Text("${p.origin.displayName}${if (p.isBalanced) " · equilibrada" else " · experimental"}${if (p.notes.isNotEmpty()) " · ${p.notes}" else ""}", style = MaterialTheme.typography.labelSmall)
            }
            if (st.bundle != null && st.bundle.dataset.wheel == p.wheel) TextButton(onClick = { vm.select(st.bundle.dataset.id, p.id) }) { Text(stringResource(R.string.lab_use_as_model)) }
            if (!p.id.startsWith("balanced-")) TextButton(onClick = { vm.deleteProfile(p.id) }) { Text(stringResource(R.string.delete)) }
        }
        HorizontalDivider()
        Field(stringResource(R.string.lab_profile_name), pname) { pname = it }
        if (st.bundle != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(stringResource(R.string.lab_smoothing), smoothing, modifier = Modifier.width(140.dp)) { smoothing = it }
            OutlinedButton(onClick = { vm.profileFromDataset(pname, smoothing.coerceIn(0, 1000)) }) { Text(stringResource(R.string.lab_profile_from_data)) }
        }
        Field(stringResource(R.string.lab_profile_spec), spec) { spec = it }
        OutlinedButton(onClick = { vm.manualProfile(pname, wheel, spec) }) { Text(stringResource(R.string.lab_profile_manual)) }
        Text(stringResource(R.string.lab_profile_note), style = MaterialTheme.typography.labelSmall)
    }
}

// ============================ Frecuencias ============================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FrequencyTab(b: AnalysisBundle, level: StatLevel) {
    val tables = listOf(b.pocketTable) + b.groupTables
    var sel by rememberSaveable(b.dataset.id) { mutableStateOf("pocket") }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (t in tables) FilterChip(sel == t.id, { sel = t.id }, label = { Text(t.label) })
    }
    val t = tables.firstOrNull { it.id == sel } ?: b.pocketTable
    Section(t.label) {
        if (t.id == "pocket") {
            ColumnsChart(t.rows.map { it.observed.toDouble() }, t.rows.map { pocketColor(it.pockets.first()) }, "Frecuencia por número",
                expected = t.rows.map { it.expected }, labels = t.rows.map { it.label })
            ChartLegend(stringResource(R.string.sim_expected_line))
        } else {
            BarsChart(t.rows.map { BarItem(it.label, it.relative, interval = it.interval, valueText = "${Format.percent(it.relative)} (esperado ${Format.percent(it.expectedProbability)})") },
                "Frecuencias: ${t.label}", format = { Format.percent(it) })
        }
        ChiLine(t.chiSquare)
        if (t.minExpected < 5) Text(stringResource(R.string.lab_small_expected, Format.decimal(t.minExpected, 1)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    Section(stringResource(R.string.lab_freq_table)) {
        val rows = if (t.id == "pocket" && level == StatLevel.BASIC) t.rows.sortedByDescending { kotlin.math.abs(it.z) }.take(8) else t.rows
        if (t.id == "pocket" && level == StatLevel.BASIC) Text(stringResource(R.string.lab_top_deviations), style = MaterialTheme.typography.labelSmall)
        DataTable(listOf("", stringResource(R.string.lab_col_obs), stringResource(R.string.lab_col_rel), stringResource(R.string.lab_col_exp), "z"),
            rows.map { r -> listOf(r.label, Format.integer(r.observed), pct1(r.relative), Format.decimal(r.expected, 1), Format.decimal(r.z, 2)) }, listOf(120, 72, 80, 84, 60))
        Text(stringResource(R.string.lab_z_note), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ChiLine(chi: Inference.ChiSquareResult?) {
    if (chi == null) return
    StatRow("χ² (${chi.degreesOfFreedom} gl)", Format.decimal(chi.statistic, 2))
    StatRow(stringResource(R.string.sim_p_value), Format.decimal(chi.pValue, 4))
}

/** Tabla con desplazamiento horizontal común a todas sus filas. [onRow]: fila tocada (índice de datos). */
@Composable
private fun DataTable(header: List<String>, rows: List<List<String>>, widths: List<Int>? = null, selected: Int? = null, onRow: ((Int) -> Unit)? = null) {
    fun w(i: Int) = (widths?.getOrNull(i) ?: if (i == 0) 96 else 72).dp
    Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Row { header.forEachIndexed { i, c -> Text(c, Modifier.width(w(i)).padding(vertical = 2.dp), maxLines = 2, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold) } }
        rows.forEachIndexed { r, cells ->
            Row(if (onRow != null) Modifier.clickable { onRow(r) } else Modifier) {
                cells.forEachIndexed { i, c ->
                    Text((if (i == 0 && selected == r) "▶ " else "") + c, Modifier.width(w(i)).padding(vertical = 3.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, fontWeight = if (selected == r) FontWeight.SemiBold else null)
                }
            }
        }
    }
}

private fun pct1(p: Double) = Format.decimal(p * 100, 1) + " %"

// ============================ Rachas y retrasos ============================

@Composable
private fun RunsTab(b: AnalysisBundle, rules: RouletteRules, layout: BetLayout, level: StatLevel) {
    val oc = LocalOutcomeColors.current
    val betRuns = remember(b, layout) {
        if (!layout.isEmpty && rules.wheel == b.dataset.wheel && layout.validate(rules).isEmpty()) b.analysis.betRuns(rules, layout) else null
    }
    for (r in listOfNotNull(betRuns) + b.runs) Section(stringResource(R.string.lab_runs_of, r.label)) {
        StatRow(stringResource(R.string.lab_longest, r.nameA), "${r.runsA.longest} (P ≈ ${Format.percent(r.pLongestA)})")
        StatRow(stringResource(R.string.lab_longest, r.nameB), "${r.runsB.longest} (P ≈ ${Format.percent(r.pLongestB)})")
        if (level == StatLevel.ADVANCED) {
            RunsChart(r.runsA, oc.gain, stringResource(R.string.lab_runs_hist, r.nameA))
            RunsChart(r.runsB, oc.loss, stringResource(R.string.lab_runs_hist, r.nameB))
            if (!r.z.isNaN()) {
                StatRow(stringResource(R.string.lab_ww), "${r.runsObserved} / ${Format.decimal(r.runsExpected, 1)}")
                StatRow("z · p", "${Format.decimal(r.z, 2)} · ${Format.decimal(r.pValue, 4)}")
            }
        }
    }
    if (betRuns == null) Text(stringResource(R.string.lab_bet_runs_hint), style = MaterialTheme.typography.labelSmall)
    Text(stringResource(R.string.lab_runs_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    for ((label, rows) in b.groupDelays) Section(stringResource(R.string.lab_delays_of, label)) {
        DataTable(listOf("", stringResource(R.string.lab_col_delay), stringResource(R.string.lab_col_max), stringResource(R.string.lab_col_gap), "P(≥)"),
            rows.map { d -> listOf(d.label, Format.integer(d.currentDelay), Format.integer(d.maxGap), Format.decimal(d.expectedGap, 1), pct1(d.pAtLeastCurrent)) }, listOf(110, 64, 70, 80, 70))
    }
    Section(stringResource(R.string.lab_pocket_delays)) {
        val rows = b.pocketDelays.sortedByDescending { it.currentDelay }.let { if (level == StatLevel.BASIC) it.take(10) else it }
        DataTable(listOf("", stringResource(R.string.lab_col_delay), stringResource(R.string.lab_col_max), stringResource(R.string.lab_col_gap), "P(≥)"),
            rows.map { d -> listOf(d.label, Format.integer(d.currentDelay), Format.integer(d.maxGap), Format.decimal(d.expectedGap, 1), pct1(d.pAtLeastCurrent)) }, listOf(110, 64, 70, 80, 70))
        Text(stringResource(R.string.lab_delay_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    }
}

// ============================ Independencia ============================

@Composable
private fun IndependenceTab(b: AnalysisBundle, level: StatLevel) {
    Text(stringResource(R.string.lab_indep_intro), style = MaterialTheme.typography.bodySmall)
    for (t in b.transitions) Section(stringResource(R.string.lab_transitions, t.label)) {
        DataTable(listOf("antes ↓ / después →") + t.categories, t.categories.mapIndexed { i, c -> listOf(c) + t.counts[i].map { Format.integer(it) } }, listOf(110) + t.categories.map { 84 })
        ChiLine(t.chiSquare)
    }
    for (a in b.autocorrelations.let { if (level == StatLevel.BASIC) it.take(1) else it }) Section(stringResource(R.string.lab_autocorr, a.label)) {
        CorrelogramChart(a.values, a.band, "Autocorrelación ${a.label}")
        StatRow("Ljung–Box Q (${a.ljungBox.degreesOfFreedom} gl)", Format.decimal(a.ljungBox.statistic, 2))
        StatRow(stringResource(R.string.sim_p_value), Format.decimal(a.ljungBox.pValue, 4))
    }
    Text(stringResource(R.string.lab_indep_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    for (w in b.warnings) Text("• $w", style = MaterialTheme.typography.bodySmall)
}

// ============================ Sesgos ============================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BiasTab(vm: LabViewModel, st: LabState) {
    Text(stringResource(R.string.lab_bias_intro), style = MaterialTheme.typography.bodySmall)
    Text(stringResource(R.string.lab_bias_split), style = MaterialTheme.typography.labelMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (f in listOf(0.3, 0.5, 0.7)) FilterChip(st.biasFraction == f, { vm.update { it.copy(biasFraction = f) } }, label = { Text("${(f * 100).toInt()} % / ${(100 - f * 100).toInt()} %") })
    }
    Text(stringResource(R.string.lab_bias_candidates), style = MaterialTheme.typography.labelMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (k in listOf(1, 3, 5)) FilterChip(st.biasCandidates == k, { vm.update { it.copy(biasCandidates = k) } }, label = { Text("$k") })
    }
    Button(onClick = vm::runBias) { Text(stringResource(R.string.lab_bias_run)) }
    st.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    val b = st.bias ?: return
    Section(stringResource(R.string.lab_bias_result)) {
        Text(b.conclusion, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        StatRow(stringResource(R.string.lab_exploration), Format.integer(b.explorationSize.toLong()))
        StatRow(stringResource(R.string.lab_validation), Format.integer(b.validationSize.toLong()))
        StatRow(stringResource(R.string.lab_corrected_alpha), Format.decimal(b.correctedAlpha, 4))
        DataTable(listOf(stringResource(R.string.lab_col_pocket), "Expl.", "z expl.", "Valid.", "Esper.", "p valid."),
            b.candidates.map { c -> listOf(c.pocket.label + if (c.significant) " ⚠" else "", Format.integer(c.explorationCount), Format.decimal(c.explorationZ, 2),
                Format.integer(c.validationCount), Format.decimal(c.validationExpected, 1), Format.decimal(c.validationP, 4)) }, listOf(70, 60, 64, 60, 64, 72))
    }
    Section(stringResource(R.string.lab_multiple)) {
        StatRow(stringResource(R.string.lab_min_p), Format.decimal(b.explorationMinP, 4))
        StatRow(stringResource(R.string.lab_false_positive), Format.percent(b.chanceOfFalsePositive))
        Text(stringResource(R.string.lab_multiple_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    }
    st.segments?.let { s ->
        Section(stringResource(R.string.lab_segments)) {
            Text("${s.labelA} frente a ${s.labelB} (${s.group})", style = MaterialTheme.typography.bodySmall)
            ChiLine(s.chiSquare)
        }
    }
    Section(stringResource(R.string.lab_required)) {
        for ((r, n) in b.requiredSpins) StatRow(stringResource(R.string.lab_required_row, (r * 100).toInt()), Format.integer(n))
        Text(stringResource(R.string.lab_required_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    }
}

// ============================ Máquina del tiempo ============================

@Composable
private fun TimeMachineTab(vm: LabViewModel, st: LabState, rules: RouletteRules, strategies: List<StrategyDefinition>, currency: CurrencySpec, level: StatLevel) {
    val b = st.bundle ?: return
    Text(stringResource(R.string.lab_tm_intro), style = MaterialTheme.typography.bodySmall)
    val compatible = strategies.filter { s -> s.distributions.all { it.wheel == b.dataset.wheel } }
    Choice(stringResource(R.string.sim_strategy), compatible.map { it.name to it }, st.tmStrategy) { s -> vm.update { it.copy(tmStrategy = s) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.lab_tm_consecutive), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.lab_tm_consecutive_desc), style = MaterialTheme.typography.bodySmall)
        }
        Switch(st.tmConsecutive, { v -> vm.update { it.copy(tmConsecutive = v) } })
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (st.tmStatus == RunStatus.RUNNING) OutlinedButton(onClick = vm::cancelTool) { Text(stringResource(R.string.cancel)) }
        else Button(onClick = { vm.runTimeMachine(rules) }, enabled = st.tmStrategy != null) { Text(stringResource(R.string.lab_tm_run)) }
    }
    if (st.tmStatus == RunStatus.RUNNING) LinearProgressIndicator(Modifier.fillMaxWidth())
    st.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    val tm = st.tm ?: return
    Section(stringResource(R.string.lab_tm_result)) {
        OriginBadge(b.dataset.origin)
        StatRow(stringResource(R.string.lab_tm_sessions), Format.integer(tm.sessions.size.toLong()))
        StatRow(stringResource(R.string.lab_tm_spins), "${Format.integer(tm.spinsUsed)} / ${Format.integer(tm.spinsAvailable.toLong())}")
        StatRow(stringResource(R.string.sim_total_net), Format.signedMoney(tm.totalNet, currency))
        if (tm.sessionLimitReached) Text(stringResource(R.string.lab_tm_limit), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    if (tm.sessions.size > 1) Section(stringResource(R.string.lab_tm_list)) {
        val oc = LocalOutcomeColors.current
        tm.sessions.take(50).forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth().clickable { vm.update { it.copy(tmSelected = i) } }.padding(vertical = 2.dp)) {
                Text((if (i == st.tmSelected) "▶ " else "") + "#${i + 1}", Modifier.width(56.dp), style = MaterialTheme.typography.bodySmall)
                Text(s.result.stopReason.displayName, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Format.signedMoney(s.result.net, currency), style = MaterialTheme.typography.bodySmall, color = if (s.result.net.isNegative) oc.loss else oc.gain)
            }
        }
        if (tm.sessions.size > 50) ChartLegend(stringResource(R.string.lab_tm_more, tm.sessions.size - 50))
    }
    val a = tm.sessions.getOrNull(st.tmSelected) ?: return
    Text(stringResource(R.string.lab_tm_session, st.tmSelected + 1), style = MaterialTheme.typography.titleSmall)
    SessionResultsView(a, remember(a) { StatsReports.session(a) }, level, currency)
}

// ============================ Resistencia ============================

@Composable
private fun StressTab(vm: LabViewModel, st: LabState, rules: RouletteRules, strategies: List<StrategyDefinition>, currency: CurrencySpec) {
    Text(stringResource(R.string.lab_stress_intro), style = MaterialTheme.typography.bodySmall)
    val busy = st.stressStatus == RunStatus.RUNNING
    Choice(stringResource(R.string.sim_strategy), strategies.map { it.name to it }, st.stressStrategy) { s -> vm.update { it.copy(stressStrategy = s) } }
    Choice(stringResource(R.string.lab_scenario), StressScenario.entries.map { it.displayName to it }, st.scenario) { s -> vm.update { it.copy(scenario = s) } }
    Text(st.scenario.description, style = MaterialTheme.typography.bodySmall)
    if (st.scenario != StressScenario.WORST_ALWAYS && st.scenario != StressScenario.CHOPPY)
        NumberField("N", st.stressLength.toLong(), !busy) { v -> vm.update { it.copy(stressLength = v.coerceIn(0, 10_000).toInt()) } }
    if (st.scenario == StressScenario.LOSS_STREAK_LATE) NumberField("M", st.stressStart.toLong(), !busy) { v -> vm.update { it.copy(stressStart = v.coerceIn(0, 1_000_000).toInt()) } }
    Field(stringResource(R.string.lab_capitals), st.stressCapitals, !busy) { v -> vm.update { it.copy(stressCapitals = v) } }
    Field(stringResource(R.string.lab_maxima), st.stressMaxima, !busy) { v -> vm.update { it.copy(stressMaxima = v) } }
    Text(stringResource(R.string.lab_list_hint), style = MaterialTheme.typography.labelSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (busy) OutlinedButton(onClick = vm::cancelTool) { Text(stringResource(R.string.cancel)) }
        else Button(onClick = { vm.runStress(rules) }, enabled = st.stressStrategy != null) { Text(stringResource(R.string.lab_stress_run)) }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    st.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    val out = st.stress ?: return
    var sel by remember(out) { mutableIntStateOf(0) }
    Section(stringResource(R.string.lab_stress_result)) {
        DataTable(
            listOf(stringResource(R.string.lab_col_capital), stringResource(R.string.lab_col_max_table), stringResource(R.string.trial_stop), stringResource(R.string.trial_rounds),
                stringResource(R.string.lab_col_final), stringResource(R.string.lab_col_dd), stringResource(R.string.lab_col_max_stake)),
            out.map { o -> listOf(Format.money(o.case.initialBankroll, currency), o.case.maxPerSpin?.let { Format.money(it, currency) } ?: "—",
                o.result.stopReason.displayName, Format.integer(o.result.rounds), Format.money(o.result.finalBankroll, currency),
                Format.money(o.result.maxDrawdown, currency), Format.money(o.result.maxStake, currency)) },
            listOf(104, 96, 170, 70, 110, 110, 110), selected = sel, onRow = { sel = it },
        )
    }
    out.getOrNull(sel)?.let { o ->
        Section(stringResource(R.string.chart_capital)) {
            SeriesChart(remember(o) { o.tracker.capital.buckets() }, "Capital en la prueba de resistencia", reference = o.case.initialBankroll.micros / 1e6)
        }
    }
    Text(stringResource(R.string.lab_stress_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
}

// ============================ Sensibilidad ============================

private val SENS_COLUMNS = listOf("final_capital", "win_sessions", "mean_net", "depletion", "max_drawdown", "capital_required_p95", "target", "total_staked")

@Composable
private fun SensitivityTab(vm: LabViewModel, st: LabState, rules: RouletteRules, strategies: List<StrategyDefinition>, currency: CurrencySpec, advanced: Boolean, onStatsMode: (Boolean) -> Unit) {
    Text(stringResource(R.string.lab_sens_intro), style = MaterialTheme.typography.bodySmall)
    val busy = st.sensStatus == RunStatus.RUNNING
    Choice(stringResource(R.string.sim_strategy), strategies.map { it.name to it }, st.sensStrategy) { s -> vm.update { it.copy(sensStrategy = s) } }
    Choice(stringResource(R.string.lab_parameter), SensitivityParameter.entries.map { it.displayName to it }, st.parameter) { p -> vm.update { it.copy(parameter = p) } }
    Field(stringResource(R.string.lab_values), st.sensValues, !busy) { v -> vm.update { it.copy(sensValues = v) } }
    Text(stringResource(R.string.lab_list_hint), style = MaterialTheme.typography.labelSmall)
    NumberField(stringResource(R.string.sim_sessions), st.sensSessions, !busy) { v -> vm.update { it.copy(sensSessions = v) } }
    NumberField(stringResource(R.string.sim_spin_cap), st.sensCap, !busy) { v -> vm.update { it.copy(sensCap = v) } }
    NumberField(stringResource(R.string.card_seed), st.sensSeed, !busy) { v -> vm.update { it.copy(sensSeed = v) } }
    st.bundle?.takeIf { !it.analysis.model.isBalanced }?.let { Text(stringResource(R.string.lab_sens_model, it.profileName), style = MaterialTheme.typography.labelSmall) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (busy) OutlinedButton(onClick = vm::cancelTool) { Text(stringResource(R.string.cancel)) }
        else Button(onClick = { vm.runSensitivity(rules) }, enabled = st.sensStrategy != null) { Text(stringResource(R.string.lab_sens_run)) }
    }
    if (busy || st.sensStatus == RunStatus.DONE) {
        LinearProgressIndicator(progress = { if (st.sensTotal == 0L) 0f else st.sensDone.toFloat() / st.sensTotal }, modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.cmp_progress, Format.integer(st.sensDone), Format.integer(st.sensTotal), Format.decimal(st.sensElapsedMs / 1000.0, 1)) +
            (st.sensRemaining?.takeIf { busy }?.let { " · " + stringResource(R.string.sim_eta, Format.decimal(it / 1000.0, 0)) } ?: ""), style = MaterialTheme.typography.bodySmall)
    }
    st.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    val rows = st.sensRows ?: return
    StatsModeSelector(advanced, onStatsMode)
    val cols = if (advanced) SENS_COLUMNS else SENS_COLUMNS.take(4)
    val labels = cols.associateWith { id -> rows.first().report[id]?.label ?: id }
    fun valueText(v: Long) = if (st.sensParameterRun.isMoney) Format.money(Money(v), currency) else Format.integer(v)
    Section(stringResource(R.string.lab_sens_table, st.sensParameterRun.displayName)) {
        DataTable(
            listOf(st.sensParameterRun.displayName) + cols.map { labels.getValue(it) } + listOf(stringResource(R.string.lab_col_pattern)),
            rows.map { r -> listOf(valueText(r.value)) + cols.map { id -> r.report[id]?.value?.let { formatStat(it, currency) } ?: "—" } + listOf(if (r.verdict.flagged) "⚠" else "—") },
            listOf(110) + cols.map { 210 } + listOf(80),
        )
    }
    var chartId by rememberSaveable { mutableStateOf("depletion") }
    Choice(stringResource(R.string.lab_chart_indicator), cols.map { labels.getValue(it) to it }, chartId) { chartId = it }
    BarsChart(
        rows.mapNotNull { r ->
            val v = r.report[chartId]?.value ?: return@mapNotNull null
            val key = v.sortKey ?: return@mapNotNull null
            val iv = when (v) { is StatValue.Proportion -> v.interval; is StatValue.Amount -> v.interval; is StatValue.Number -> v.interval; else -> null }
            BarItem(valueText(r.value), key, interval = iv, valueText = formatStat(v, currency))
        },
        "Sensibilidad: ${labels[chartId]}",
    )
    val flagged = rows.filter { it.verdict.flagged }
    Section(stringResource(R.string.lab_detector)) {
        if (flagged.isEmpty()) Text(rows.first().verdict.summary, style = MaterialTheme.typography.bodySmall)
        for (r in flagged) {
            Text("${valueText(r.value)}: ${r.verdict.summary}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            for (f in r.verdict.findings) Text("• ${f.text}", style = MaterialTheme.typography.bodySmall)
        }
    }
    Text(stringResource(R.string.lab_sens_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
}
