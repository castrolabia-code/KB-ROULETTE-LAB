package com.castrolabs.kbrl.app.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.castrolabs.kbrl.app.R
import com.castrolabs.kbrl.app.export.Exports
import com.castrolabs.kbrl.app.history.LocalExperimentSink
import com.castrolabs.kbrl.app.table.rememberTablePngRenderer
import com.castrolabs.kbrl.app.settings.AppSettings
import com.castrolabs.kbrl.app.table.TableCanvas
import com.castrolabs.kbrl.app.table.TableZoomState
import com.castrolabs.kbrl.app.ui.Brand
import com.castrolabs.kbrl.app.ui.Format
import com.castrolabs.kbrl.math.CurrencySpec
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetSpot
import com.castrolabs.kbrl.roulette.RouletteRules

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(vm: EditorViewModel, settings: AppSettings, onBack: () -> Unit, onSimulate: () -> Unit = {}) {
    val state by vm.state.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val currency = settings.currency
    val zoom = remember { TableZoomState() }
    val snackbar = remember { SnackbarHostState() }
    var editing by remember { mutableStateOf<BetSpot?>(null) }
    var savingDialog by rememberSaveable { mutableStateOf(false) }
    var loadingDialog by rememberSaveable { mutableStateOf(false) }
    var sheetOpen by rememberSaveable { mutableStateOf(false) }

    val savedMsg = stringResource(R.string.saved_ok)
    val droppedFmt = stringResource(R.string.dropped_positions, 0)
    LaunchedEffect(state.message) {
        val m = state.message ?: return@LaunchedEffect
        val text = when {
            m == "saved" -> savedMsg
            m.startsWith("dropped:") -> droppedFmt.replace("0", m.substringAfter(':'))
            else -> m
        }
        snackbar.showSnackbar(text)
        vm.consumeMessage()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.module_editor), maxLines = 1) },
                navigationIcon = { TextButton(onClick = onBack) { Text("‹ " + stringResource(R.string.back)) } },
                actions = { RulesSelector(state.rules, vm::changeRules) },
            )
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val wide = maxWidth >= 600.dp && maxWidth > maxHeight * 0.9f
            val table: @Composable (Modifier) -> Unit = { m ->
                Box(m) {
                    TableCanvas(
                        geometry = state.geometry,
                        layout = state.layout,
                        style = settings.tableStyle,
                        modifier = Modifier.fillMaxSize().padding(8.dp),
                        zoomState = zoom,
                        selectedPocket = state.selectedPocket,
                        rows = state.analysis?.rows?.associateBy { it.pocket },
                        onTap = vm::onTableTap,
                        onLongPress = { editing = it },
                    )
                    if (zoom.zoom > 1f) {
                        TextButton(onClick = zoom::reset, modifier = Modifier.align(Alignment.TopEnd)) { Text(stringResource(R.string.tool_reset_zoom)) }
                    }
                    if (state.layout.isEmpty) {
                        Text(
                            stringResource(R.string.empty_layout), style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp)
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)).padding(6.dp),
                        )
                    }
                }
            }
            val controls: @Composable () -> Unit = {
                ChipTray(currency, state.chip, vm::setChip)
                ModeRow(state.mode, vm::setMode)
                val sink = LocalExperimentSink.current
                val renderPng = rememberTablePngRenderer(state.geometry, settings.tableStyle)
                ToolRow(
                    state, onSave = { savingDialog = true }, onLoad = { loadingDialog = true },
                    vm = vm, onSimulate = onSimulate,
                    onPng = sink?.let { k ->
                        {
                            val layout = state.layout
                            k.export(Exports.bytes("pano-${Exports.slug(state.rules.displayName)}-${Exports.stamp()}.png", Exports.PNG, "Imagen del paño", "Imagen del paño exportada (PNG)") { renderPng(layout) })
                        }
                    },
                )
            }
            val details: @Composable () -> Unit = {
                val sel = state.selectedPocket
                val row = sel?.let { p -> state.analysis?.rows?.firstOrNull { it.pocket == p } }
                if (row != null) SettlementPanel(row, state.layout, currency, Modifier.padding(vertical = 4.dp))
                state.analysis?.let { AnalysisPanel(it, currency, Modifier.padding(vertical = 4.dp)) }
                state.analysisError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }

            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    table(Modifier.weight(1f).fillMaxSize())
                    Column(Modifier.width(360.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp)) {
                        controls()
                        details()
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    table(Modifier.weight(1f).fillMaxWidth())
                    Column(Modifier.padding(horizontal = 8.dp)) { controls() }
                    SummaryBar(state, currency) { sheetOpen = true }
                }
                if (sheetOpen && state.analysis != null) {
                    ModalBottomSheet(onDismissRequest = { sheetOpen = false }) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp)) { details() }
                    }
                }
            }
        }
    }

    editing?.let { spot ->
        AmountDialog(spot, state.layout.amountOn(spot), currency,
            onDismiss = { editing = null },
            onSet = { vm.setAmount(spot, it); editing = null },
            onRemove = { vm.remove(spot); editing = null })
    }
    if (savingDialog) SaveDialog(onDismiss = { savingDialog = false }) { vm.saveCurrent(it); savingDialog = false }
    if (loadingDialog) LoadDialog(saved, onDismiss = { loadingDialog = false }, onDelete = vm::deleteSaved) { vm.loadSaved(it); loadingDialog = false }
}

@Composable
private fun RulesSelector(current: RouletteRules, onSelect: (RouletteRules) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) { Text(current.displayName + " ▾", maxLines = 1) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (r in RouletteRules.PRESETS) DropdownMenuItem(text = { Text(r.displayName) }, onClick = { onSelect(r); open = false })
        }
    }
}

@Composable
private fun ChipTray(currency: CurrencySpec, selected: Money, onSelect: (Money) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.chip_value), style = MaterialTheme.typography.labelMedium)
        for (d in currency.chipDenominations) {
            val isSel = d == selected
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Brand.Gold)
                    .border(if (isSel) 3.dp else 1.dp, if (isSel) MaterialTheme.colorScheme.primary else Brand.GoldDark, CircleShape)
                    .clickable { onSelect(d) },
                contentAlignment = Alignment.Center,
            ) { Text(Format.chipLabel(d), color = androidx.compose.ui.graphics.Color(0xFF2B2000), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium) }
        }
    }
}

@Composable
private fun ModeRow(mode: EditorMode, onMode: (EditorMode) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(mode == EditorMode.PLACE, { onMode(EditorMode.PLACE) }, label = { Text(stringResource(R.string.mode_place)) })
        FilterChip(mode == EditorMode.REMOVE, { onMode(EditorMode.REMOVE) }, label = { Text(stringResource(R.string.mode_remove)) })
        FilterChip(mode == EditorMode.INSPECT, { onMode(EditorMode.INSPECT) }, label = { Text(stringResource(R.string.mode_inspect)) })
    }
}

@Composable
private fun ToolRow(state: EditorUiState, onSave: () -> Unit, onLoad: () -> Unit, vm: EditorViewModel, onSimulate: () -> Unit, onPng: (() -> Unit)? = null) {
    val e = state.editor
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Tool("↶ " + stringResource(R.string.tool_undo), e.canUndo, vm::undo)
        Tool("↷ " + stringResource(R.string.tool_redo), e.canRedo, vm::redo)
        Tool(stringResource(R.string.tool_clear), !state.layout.isEmpty, vm::clear)
        Tool(stringResource(R.string.tool_repeat), e.canRepeat, vm::repeat)
        Tool("×2 " + stringResource(R.string.tool_duplicate), !state.layout.isEmpty, vm::duplicate)
        Tool(stringResource(R.string.tool_save), !state.layout.isEmpty, onSave)
        Tool(stringResource(R.string.tool_load), true, onLoad)
        Tool(stringResource(R.string.tool_simulate), !state.layout.isEmpty, onSimulate)
        if (onPng != null) Tool(stringResource(R.string.tool_png), true, onPng)
    }
}

@Composable
private fun Tool(label: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) { Text(label, maxLines = 1) }
}

@Composable
private fun SummaryBar(state: EditorUiState, currency: CurrencySpec, onOpen: () -> Unit) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth().clickable(enabled = state.analysis != null, onClick = onOpen)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            val a = state.analysis
            when {
                state.layout.isEmpty -> Text(stringResource(R.string.analysis_title), style = MaterialTheme.typography.labelMedium)
                a == null -> Text(stringResource(R.string.computing))
                else -> {
                    Text("${stringResource(R.string.total_staked)}: ${Format.money(a.totalStaked, currency)} · ${stringResource(R.string.expected_value)}: ${Format.rationalMoney(a.expectedValue, currency)}",
                        style = MaterialTheme.typography.bodySmall)
                    val sel = state.selectedPocket?.let { p -> a.rows.firstOrNull { it.pocket == p } }
                    if (sel != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.settlement_title, sel.pocket.label) + ": ", style = MaterialTheme.typography.bodySmall)
                            OutcomeText(sel.immediateNet, currency)
                        }
                    } else {
                        Text("${stringResource(R.string.p_profit)}: ${Format.percent(a.distribution.probabilityOfProfit)} · ${stringResource(R.string.expected_return)}: ${Format.percent(a.expectedReturnPerUnit)}  ▴",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun AmountDialog(spot: BetSpot, current: Money, currency: CurrencySpec, onDismiss: () -> Unit, onSet: (Money) -> Unit, onRemove: () -> Unit) {
    var text by remember { mutableStateOf(currency.format(current, withSymbol = false)) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_amount_title, spot.displayName)) },
        text = {
            Column {
                OutlinedTextField(text, { text = it; error = false }, label = { Text(stringResource(R.string.edit_amount_label) + " (${currency.symbol})") },
                    isError = error, singleLine = true)
                if (error) Text(stringResource(R.string.invalid_amount), color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onRemove) { Text(stringResource(R.string.remove_bet), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val m = runCatching { currency.parse(text) }.getOrNull()
                if (m == null || !m.isPositive) error = true else onSet(m)
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun SaveDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.save_layout_title)) },
        text = { OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.layout_name)) }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onSave(name) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun LoadDialog(saved: List<SavedLayout>, onDismiss: () -> Unit, onDelete: (String) -> Unit, onLoad: (SavedLayout) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.load_layout_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (saved.isEmpty()) Text(stringResource(R.string.no_saved_layouts))
                for (s in saved) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { onLoad(s) }.padding(vertical = 8.dp)) {
                            Text(s.name, fontWeight = FontWeight.SemiBold)
                            Text(RouletteRules.PRESETS.firstOrNull { it.id == s.rulesId }?.displayName ?: s.rulesId, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { onDelete(s.name) }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}
