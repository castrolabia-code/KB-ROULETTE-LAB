package com.castrolabs.kbrl.app.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.castrolabs.kbrl.app.R
import com.castrolabs.kbrl.app.ui.Format
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.ExactAnalyzer
import com.castrolabs.kbrl.roulette.LayoutAnalysis
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.strategies.ChipDistribution
import com.castrolabs.kbrl.strategies.DistributionCatalog

private data class Entry(val distribution: ChipDistribution, val analysis: LayoutAnalysis)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(onBack: () -> Unit, onLoad: (ChipDistribution) -> Unit) {
    // Análisis exacto con unidad base 1 sobre ruleta europea (todas las entradas actuales son de un cero).
    val analyzer = remember { ExactAnalyzer(RouletteRules.EUROPEAN) }
    val studied = remember { DistributionCatalog.STUDIED_DISTRIBUTIONS.map { Entry(it, analyzer.analyze(it.toLayout(Money.ofUnits(1)))) } }
    val sectors = remember {
        (DistributionCatalog.SECTORS + DistributionCatalog.neighbours(0, 2)).map { Entry(it, analyzer.analyze(it.toLayout(Money.ofUnits(1)))) }
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.module_library)) },
            navigationIcon = { TextButton(onClick = onBack) { Text("‹ " + stringResource(R.string.back)) } },
        )
    }) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(320.dp),
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Text(stringResource(R.string.library_equivalence), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.library_pending), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Header(stringResource(R.string.library_distributions)) }
            items(studied) { EntryCard(it, onLoad) }
            item(span = { GridItemSpan(maxLineSpan) }) { Header(stringResource(R.string.library_sectors)) }
            items(sectors) { EntryCard(it, onLoad) }
        }
    }
}

@Composable
private fun Header(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))

@Composable
private fun EntryCard(e: Entry, onLoad: (ChipDistribution) -> Unit) {
    val a = e.analysis
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(e.distribution.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(e.distribution.category.displayName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            Text(e.distribution.description, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 4.dp))
            if (e.distribution.notes.isNotBlank()) Text(e.distribution.notes, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.numbers_count, a.coveredCount), style = MaterialTheme.typography.labelMedium)
                Text(stringResource(R.string.units, e.distribution.totalUnits.toInt()), style = MaterialTheme.typography.labelMedium)
            }
            Text("${stringResource(R.string.p_profit)}: ${Format.probability(a.distribution.probabilityOfProfit)}", style = MaterialTheme.typography.bodySmall)
            Text("${stringResource(R.string.expected_return)}: ${Format.probability(a.expectedReturnPerUnit)}", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { onLoad(e.distribution) }) { Text(stringResource(R.string.library_load)) }
        }
    }
}
