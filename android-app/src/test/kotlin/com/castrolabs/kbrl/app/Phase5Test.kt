package com.castrolabs.kbrl.app

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Estadísticas (Básico/Avanzado) y comparador (fase 5) sobre la actividad real. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class Phase5Test {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun waitText(text: String, ms: Long = 30_000) =
        compose.waitUntil(ms) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun detailedSessionInBasicAndAdvancedMode() {
        compose.onNodeWithText("Estadísticas").performClick()
        compose.onNodeWithText("— ▾").performClick()
        compose.onNodeWithText("Fibonacci").performScrollTo()
        compose.waitForIdle()
        compose.onNodeWithText("Fibonacci").performClick()
        compose.onNodeWithText("Ejecutar").performScrollTo().performClick()
        waitText("Capital actual")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Capital actual", substring = true))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/stats_session_basic.png")
        // El selector solo cambia la cantidad de información: «Varianza» aparece sin volver a ejecutar.
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Avanzado"))
        compose.onNodeWithText("Avanzado").performClick()
        waitText("Varianza del resultado por ronda", 5_000)
        compose.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Evolución de las apuestas"))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/stats_session_advanced.png")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Rachas de rondas perdidas"))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/stats_session_streaks.png")
    }

    @Test
    fun comparatorRunsTenStrategiesOnTheSameSequence() {
        compose.onNodeWithText("Comparador").performClick()
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performTextReplacement("40")
        fields[1].performTextReplacement("300")
        compose.onNodeWithText("Comparar 10 estrategias").performScrollTo().performClick()
        compose.waitUntil(120_000) { compose.onAllNodes(hasText("Tabla comparativa")).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText("Tabla comparativa"))
        compose.onNodeWithTag("comparison_table").performScrollTo()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/comparator_table.png")
        compose.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText("Ninguna estrategia se declara superior", substring = true))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/comparator_chart.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-xhdpi")
class ComparatorTabletTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun comparatorOnLandscapeTablet() {
        compose.onNodeWithText("Comparador").performClick()
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performTextReplacement("30")
        fields[1].performTextReplacement("200")
        compose.onNodeWithText("Comparar 10 estrategias").performScrollTo().performClick()
        compose.waitUntil(120_000) { compose.onAllNodes(hasText("Tabla comparativa")).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText("Tabla comparativa"))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/comparator_tablet.png")
    }
}
