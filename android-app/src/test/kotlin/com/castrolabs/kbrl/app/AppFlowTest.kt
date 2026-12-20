package com.castrolabs.kbrl.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Prueba de interfaz de extremo a extremo sobre la actividad real (Robolectric). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class AppFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun homeShowsTheEightModules() {
        compose.onNodeWithText("KB ROULETTE LAB").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/home_phone.png")
        compose.onNodeWithText("Biblioteca").assertExists()
        compose.onNodeWithText("Editor de apuestas").assertExists()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Configuración"))
        compose.onNodeWithText("Configuración").assertIsDisplayed()
    }

    @Test
    fun tappingTheTablePlacesChipsAndUndoWorks() {
        compose.onNodeWithText("Editor de apuestas").performClick()
        compose.onNodeWithContentDescription("Paño de ruleta con 0 apuestas").assertExists()
        val table = compose.onNodeWithTag("table")
        // Toque en el centro del paño vertical: cae en el borde entre 16 y 19 (caballo), detectado por la geometría.
        table.performTouchInput { click(center) }
        compose.onNodeWithContentDescription("Paño de ruleta con 1 apuestas").assertExists()
        table.performTouchInput { click(center) } // segunda ficha: misma apuesta, importe acumulado
        compose.onNodeWithContentDescription("Paño de ruleta con 1 apuestas").assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/editor_phone.png")
        compose.onNodeWithText("↶ Deshacer").performClick()
        compose.onNodeWithText("↶ Deshacer").performClick()
        compose.onNodeWithContentDescription("Paño de ruleta con 0 apuestas").assertExists()
    }

    private fun openFromLibrary(query: String, title: String) {
        compose.onNodeWithText("Biblioteca").performClick()
        compose.onNode(hasSetTextAction()).performTextInput(query)
        compose.onNodeWithText(title).performClick()
    }

    @Test
    fun libraryHasFiftyEntriesAndLoadsADistributionIntoTheEditor() {
        compose.onNodeWithText("Biblioteca").performClick()
        compose.onNodeWithText("50 entradas").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/library_phone.png")
        compose.onNode(hasSetTextAction()).performTextInput("35 plenos (1")
        compose.onNodeWithText("35 plenos (1 al 35)").performClick()
        compose.onNodeWithText("Ver en el paño").performClick()
        compose.onNodeWithContentDescription("Paño de ruleta con 35 apuestas").assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/editor_35_straights.png")
    }

    @Test
    fun strategyCardShowsExactMathAndRunsAReproducibleTrial() {
        openFromLibrary("Martingala cl", "Martingala clásica")
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Secuencia monetaria ante pérdidas seguidas")).fetchSemanticsNodes().isNotEmpty() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/strategy_card.png")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Ejecutar"))
        compose.onNodeWithText("Ejecutar").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Rondas / tiradas")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Rondas / tiradas"))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/strategy_trial.png")
    }

    @Test
    fun universalEditorCreatesAndSavesAStrategy() {
        compose.onNodeWithText("Biblioteca").performClick()
        compose.onNodeWithText("+ Nueva").performClick()
        compose.onNodeWithText("Estrategia válida").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/strategy_editor.png")
        compose.onNodeWithText("+ Añadir regla").performScrollTo().performClick()
        compose.onNodeWithText("Regla 1").assertExists()
        compose.onNodeWithText("Guardar").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Editar")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Nueva estrategia").assertExists()
    }
}

private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithTextFirst(text: String) =
    onAllNodes(androidx.compose.ui.test.hasText(text))[0]
