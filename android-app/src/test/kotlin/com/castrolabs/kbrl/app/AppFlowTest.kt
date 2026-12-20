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

    @Test
    fun libraryLoadsADistributionIntoTheEditor() {
        compose.onNodeWithText("Biblioteca").performClick()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/library_phone.png")
        compose.onAllNodesWithTextFirst("Cargar en el editor").performClick()
        compose.onNodeWithContentDescription("Paño de ruleta con 35 apuestas").assertExists()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/editor_35_straights.png")
    }
}

private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithTextFirst(text: String) =
    onAllNodes(androidx.compose.ui.test.hasText(text))[0]
