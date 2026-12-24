package com.castrolabs.kbrl.app.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.castrolabs.kbrl.app.R
import com.castrolabs.kbrl.app.Screen

/** Módulo de la pantalla principal; [phase] indica en qué fase se completa si aún no está disponible. */
data class ModuleEntry(val screen: Screen, val title: Int, val description: Int, val glyph: String, val phase: Int?)

val MODULES = listOf(
    ModuleEntry(Screen.LIBRARY, R.string.module_library, R.string.module_library_desc, "▤", null),
    ModuleEntry(Screen.EDITOR, R.string.module_editor, R.string.module_editor_desc, "◉", null),
    ModuleEntry(Screen.SIMULATOR, R.string.module_simulator, R.string.module_simulator_desc, "◎", null),
    ModuleEntry(Screen.STATISTICS, R.string.module_statistics, R.string.module_statistics_desc, "∑", null),
    ModuleEntry(Screen.COMPARATOR, R.string.module_comparator, R.string.module_comparator_desc, "⇄", null),
    ModuleEntry(Screen.LAB, R.string.module_lab, R.string.module_lab_desc, "χ²", null),
    ModuleEntry(Screen.HISTORY, R.string.module_history, R.string.module_history_desc, "⟲", null),
    ModuleEntry(Screen.SETTINGS, R.string.module_settings, R.string.module_settings_desc, "⚙", null),
)

@Composable
fun HomeScreen(onOpen: (Screen) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 220.dp),
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp)) {
                Text(stringResource(R.string.brand_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.brand_by), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.disclaimer), style = MaterialTheme.typography.bodySmall)
            }
        }
        items(MODULES) { m -> ModuleCard(m) { onOpen(m.screen) } }
    }
}

@Composable
private fun ModuleCard(m: ModuleEntry, onClick: () -> Unit) {
    val available = m.phase == null
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 104.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (available) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (available) 2.dp else 0.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(m.glyph, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(m.title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(stringResource(m.description), style = MaterialTheme.typography.bodySmall)
                if (!available) AssistChip(onClick = onClick, label = { Text(stringResource(R.string.phase_badge, m.phase!!)) })
            }
        }
    }
}
