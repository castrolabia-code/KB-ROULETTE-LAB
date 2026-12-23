package com.castrolabs.kbrl.app

import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Simulador (fase 4) de extremo a extremo sobre la actividad real. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class SimulatorFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun waitText(text: String, ms: Long = 20_000) =
        compose.waitUntil(ms) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun wheelSpinsAndRecordsHistory() {
        compose.onNodeWithText("Simulador").performClick()
        compose.onNodeWithText("Girar").performScrollTo().performClick()
        waitText("Historial (1)")
        compose.onNodeWithText("Girar").performScrollTo().performClick()
        waitText("Historial (2)")
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/simulator_wheel.png")
    }

    @Test
    fun liveStrategyShowsTheBetBeforeTheSpin() {
        compose.onNodeWithText("Simulador").performClick()
        compose.onNodeWithText("Sin estrategia (solo tiradas)", substring = true).performClick()
        compose.onNodeWithText("Martingala clásica").performScrollTo()
        compose.waitForIdle()
        compose.onNodeWithText("Martingala clásica").performClick()
        compose.waitForIdle()
        waitText("Próxima apuesta")
        compose.onNodeWithText("Girar").performScrollTo().performClick()
        waitText("Paño: última apuesta jugada")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Paño: última apuesta jugada"))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/simulator_live_strategy.png")
        // Automático → Pausar → Finalizar (sección 12)
        compose.onNodeWithText("Automático").performScrollTo().performClick()
        waitText("Historial (4)", 60_000)
        compose.onNodeWithText("Pausar").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Finalizar").performScrollTo().performClick()
        waitText("Detenida manualmente")
        compose.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Evolución del capital"))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/simulator_live_auto.png")
    }

    @Test
    fun massSessionsFromTheStrategyCard() {
        compose.onNodeWithText("Biblioteca").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Martingala cl")
        compose.onNodeWithText("Martingala clásica").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Simular muchas sesiones…"))
        compose.onNodeWithText("Simular muchas sesiones…").performClick()
        compose.onNodeWithText("Ejecutar").performClick()
        waitText("Sesiones con ganancia", 60_000)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Sesiones con ganancia", substring = true))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/simulator_mass_results.png")
        compose.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Histograma del resultado neto por sesión"))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/simulator_mass_histogram.png")
        // Modo avanzado: mismos datos, más indicadores y gráficos (sin recalcular).
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Avanzado"))
        compose.onAllNodes(hasText("Avanzado"))[0].performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Retorno teórico frente a observado"))
        compose.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Distribución acumulada del resultado por sesión"))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/simulator_mass_advanced.png")
    }

    @Test
    fun spinFrequenciesOfTheEditorLayout() {
        compose.onNodeWithText("Editor de apuestas").performClick()
        compose.onNodeWithTag("table").performTouchInput { click(center) }
        compose.onNodeWithText("Simular").performScrollTo().performClick()
        waitText("Apuesta plana del paño del editor")
        compose.onNodeWithText("Ejecutar").performClick()
        waitText("Frecuencia por color", 60_000)
        compose.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Frecuencia observada por casilla"))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/simulator_frequencies.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-xhdpi")
class SimulatorTabletTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun wheelOnLandscapeTablet() {
        compose.onNodeWithText("Simulador").performClick()
        compose.onNodeWithText("Girar").performScrollTo().performClick()
        compose.waitUntil(20_000) { compose.onAllNodes(hasText("Historial (1)")).fetchSemanticsNodes().isNotEmpty() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/simulator_tablet.png")
    }
}
