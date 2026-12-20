package com.castrolabs.kbrl.app

import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.castrolabs.kbrl.app.editor.EditorScreen
import com.castrolabs.kbrl.app.editor.EditorViewModel
import com.castrolabs.kbrl.app.home.HomeScreen
import com.castrolabs.kbrl.app.home.MODULES
import com.castrolabs.kbrl.app.home.PlaceholderScreen
import com.castrolabs.kbrl.app.library.LibraryScreen
import com.castrolabs.kbrl.app.settings.SettingsScreen
import com.castrolabs.kbrl.app.ui.KbrlTheme
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.RouletteRules

enum class Screen { HOME, LIBRARY, EDITOR, SIMULATOR, STATISTICS, COMPARATOR, LAB, HISTORY, SETTINGS }

@Composable
fun KbrlApp(vm: EditorViewModel, versionName: String) {
    val settings by vm.settingsRepository.settings.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    LaunchedEffect(settings.currency) { vm.onCurrencyChanged() }

    KbrlTheme(settings.themeMode) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BackHandler(enabled = screen != Screen.HOME) { screen = Screen.HOME }
            val home = { screen = Screen.HOME }
            when (screen) {
                Screen.HOME -> HomeScreen(onOpen = { screen = it })
                Screen.EDITOR -> EditorScreen(vm, settings, onBack = home)
                Screen.LIBRARY -> LibraryScreen(onBack = home, onLoad = { d ->
                    val unit = settings.currency.chipDenominations.firstOrNull { it == Money.ofUnits(1) }
                        ?: settings.currency.chipDenominations.first()
                    val rules = if (vm.state.value.rules.wheel == d.wheel) vm.state.value.rules else RouletteRules.EUROPEAN
                    vm.loadLayout(rules, d.toLayout(unit))
                    screen = Screen.EDITOR
                })
                Screen.SETTINGS -> SettingsScreen(settings, versionName, onChange = vm.settingsRepository::update, onBack = home)
                else -> PlaceholderScreen(MODULES.first { it.screen == screen }, onBack = home)
            }
        }
    }
}
