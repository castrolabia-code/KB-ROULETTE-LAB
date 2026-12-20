package com.castrolabs.kbrl.app.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.castrolabs.kbrl.app.R

/** Pantalla honesta para módulos aún no desarrollados: no muestra datos ficticios. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceholderScreen(entry: ModuleEntry, onBack: () -> Unit) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(entry.title)) },
            navigationIcon = { TextButton(onClick = onBack) { Text("‹ " + stringResource(R.string.back)) } },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(entry.glyph, style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(entry.description), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.coming_in_phase, entry.phase ?: 0), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
