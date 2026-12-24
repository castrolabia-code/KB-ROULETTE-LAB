package com.castrolabs.kbrl.app.library

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.castrolabs.kbrl.app.R
import com.castrolabs.kbrl.strategies.LibraryCategory
import com.castrolabs.kbrl.strategies.StrategyDefinition
import com.castrolabs.kbrl.strategies.progression.ProgressionText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    library: List<StrategyDefinition>,
    user: List<StrategyDefinition>,
    onBack: () -> Unit,
    onOpen: (StrategyDefinition) -> Unit,
    onNew: () -> Unit,
    onImport: () -> Unit,
    onExportAll: () -> Unit,
    favorites: Set<String> = emptySet(),
    onToggleFavorite: (String) -> Unit = {},
) {
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var onlyFavorites by rememberSaveable { mutableStateOf(false) }
    fun matches(s: StrategyDefinition) = (filter == null || s.category.name == filter) && (!onlyFavorites || s.id in favorites) &&
        (query.isBlank() || s.name.contains(query, ignoreCase = true) || s.description.contains(query, ignoreCase = true))
    val sections = listOf(
        R.string.favorites to (library + user).filter { it.id in favorites && !onlyFavorites },
        R.string.library_user to user,
        R.string.library_distributions to library.filter { it.category == LibraryCategory.CHIP_DISTRIBUTION },
        R.string.library_sectors to library.filter { it.category == LibraryCategory.SECTOR_BET },
        R.string.library_systems to library.filter { it.category != LibraryCategory.CHIP_DISTRIBUTION && it.category != LibraryCategory.SECTOR_BET },
    ).map { (t, l) -> t to l.filter(::matches) }.filter { it.second.isNotEmpty() }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.module_library)) },
            navigationIcon = { TextButton(onClick = onBack) { Text("‹ " + stringResource(R.string.back)) } },
            actions = {
                TextButton(onClick = onNew) { Text("+ " + stringResource(R.string.library_new)) }
                TextButton(onClick = onImport) { Text(stringResource(R.string.library_import)) }
                if (user.isNotEmpty()) TextButton(onClick = onExportAll) { Text(stringResource(R.string.library_export_all)) }
            },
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
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.library_intro), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.library_equivalence), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    OutlinedTextField(query, { query = it }, label = { Text(stringResource(R.string.library_search)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(onlyFavorites, { onlyFavorites = !onlyFavorites }, label = { Text("★ " + stringResource(R.string.favorites)) })
                        FilterChip(filter == null, { filter = null }, label = { Text(stringResource(R.string.library_all)) })
                        for (c in LibraryCategory.entries) {
                            if ((library + user).none { it.category == c }) continue
                            FilterChip(filter == c.name, { filter = if (filter == c.name) null else c.name }, label = { Text(c.displayName) })
                        }
                    }
                    Text(stringResource(R.string.library_count, sections.filter { it.first != R.string.favorites }.sumOf { it.second.size }), style = MaterialTheme.typography.labelSmall)
                }
            }
            for ((title, list) in sections) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(stringResource(title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                }
                items(list, key = { "$title/" + it.id }) { s -> StrategyListCard(s, s.id in favorites, { onToggleFavorite(s.id) }) { onOpen(s) } }
            }
        }
    }
}

@Composable
private fun StrategyListCard(s: StrategyDefinition, favorite: Boolean, onFavorite: () -> Unit, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = onFavorite) { Text(if (favorite) "★" else "☆", style = MaterialTheme.typography.titleMedium) }
            }
            Text("${s.category.displayName} · ${s.verification.displayName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            Text(s.description, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                s.distributions.joinToString(" / ") { it.name } + " · " + ProgressionText.stake(s.progression),
                style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
