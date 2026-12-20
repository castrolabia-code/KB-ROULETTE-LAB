package com.castrolabs.kbrl.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.castrolabs.kbrl.app.settings.ThemeMode

/** Paleta de marca: gris oscuro, verde, rojo y negro, dorado para fichas. */
object Brand {
    val Charcoal = Color(0xFF1E2124)
    val CharcoalSurface = Color(0xFF2A2E33)
    val Green = Color(0xFF2E7D32)
    val GreenLight = Color(0xFF66BB6A)
    val Red = Color(0xFFC62828)
    val RedLight = Color(0xFFEF5350)
    val Black = Color(0xFF1C1C1C)
    val Gold = Color(0xFFD4AF37)
    val GoldDark = Color(0xFF8C6D1F)
}

/** Colores semánticos de resultados (siempre acompañados de signo y etiqueta). */
@Immutable
data class OutcomeColors(val gain: Color, val loss: Color, val push: Color, val held: Color)

val LocalOutcomeColors = staticCompositionLocalOf { OutcomeColors(Brand.Green, Brand.Red, Color.Gray, Color(0xFFF9A825)) }

private val LightScheme: ColorScheme = lightColorScheme(
    primary = Brand.Green, onPrimary = Color.White,
    primaryContainer = Color(0xFFC8E6C9), onPrimaryContainer = Color(0xFF0B2E0F),
    secondary = Brand.GoldDark, onSecondary = Color.White,
    secondaryContainer = Color(0xFFF3E3B0), onSecondaryContainer = Color(0xFF2B2000),
    tertiary = Brand.Red,
    background = Color(0xFFF4F5F6), surface = Color.White, surfaceVariant = Color(0xFFE6E8EA),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF9FAFA), surfaceContainer = Color(0xFFF1F2F3),
    surfaceContainerHigh = Color(0xFFEBEDEE), surfaceContainerHighest = Color(0xFFE6E8EA), outline = Color(0xFF8A9096),
    onBackground = Brand.Charcoal, onSurface = Brand.Charcoal,
    error = Brand.Red,
)

private val DarkScheme: ColorScheme = darkColorScheme(
    primary = Brand.GreenLight, onPrimary = Color(0xFF0B2E0F),
    primaryContainer = Color(0xFF1B4D20), onPrimaryContainer = Color(0xFFC8E6C9),
    secondary = Brand.Gold, onSecondary = Color(0xFF2B2000),
    secondaryContainer = Color(0xFF4A3B10), onSecondaryContainer = Color(0xFFF3E3B0),
    tertiary = Brand.RedLight,
    background = Brand.Charcoal, surface = Brand.CharcoalSurface, surfaceVariant = Color(0xFF383D43),
    surfaceContainerLowest = Color(0xFF191B1E), surfaceContainerLow = Color(0xFF24272B), surfaceContainer = Color(0xFF2A2E33),
    surfaceContainerHigh = Color(0xFF31353A), surfaceContainerHighest = Color(0xFF383D43), outline = Color(0xFF8A9096),
    onBackground = Color(0xFFE8EAED), onSurface = Color(0xFFE8EAED),
    error = Brand.RedLight,
)

@Composable
fun KbrlTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val outcome = if (dark) OutcomeColors(Brand.GreenLight, Brand.RedLight, Color(0xFFB0B4B8), Color(0xFFFFCA28))
    else OutcomeColors(Brand.Green, Brand.Red, Color(0xFF6B7075), Color(0xFFB26A00))
    androidx.compose.runtime.CompositionLocalProvider(LocalOutcomeColors provides outcome) {
        MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, content = content)
    }
}
