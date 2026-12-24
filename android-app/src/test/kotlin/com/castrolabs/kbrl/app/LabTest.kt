package com.castrolabs.kbrl.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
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
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Laboratorio de investigación (fase 6) sobre la actividad real. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class LabTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun waitText(text: String, ms: Long = 60_000) =
        compose.waitUntil(ms) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private val vertical = hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    private fun scrollTo(text: String) = compose.onNode(vertical).performScrollToNode(hasText(text, substring = true))

    private fun tab(name: String) { compose.onNodeWithText(name).performScrollTo().performClick(); compose.waitForIdle() }

    @Test
    fun importAnalyseAndReplay() {
        compose.onNodeWithText("Laboratorio de investigación").performClick()
        // Importación con un valor inválido: se informa y se conserva el resto.
        compose.onNodeWithTag("lab_paste").performTextInput("0 32 15 7 abc 17 2 2 1 25")
        compose.onNodeWithText("Importar texto").performScrollTo().performClick()
        waitText("9 tiradas")
        // Datos simulados para los análisis
        scrollTo("Generar")
        compose.onNodeWithText("Generar").performScrollTo().performClick()
        waitText("10.000 tiradas")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/lab_data.png")
        tab("Frecuencias")
        waitText("Datos simulados")
        compose.onNode(vertical).performScrollToNode(hasContentDescription("Frecuencia por número"))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/lab_frequencies.png")
        tab("Rachas y retrasos")
        scrollTo("Retrasos: Docenas")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/lab_runs.png")
        tab("Independencia")
        scrollTo("Transiciones: Docenas")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/lab_independence.png")
        tab("Sesgos")
        compose.onNodeWithText("Analizar sesgos").performScrollTo().performClick()
        waitText("Probabilidad de algún p")
        scrollTo("Comparaciones múltiples")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/lab_bias.png")
        tab("Máquina del tiempo")
        compose.onNodeWithText("— ▾").performScrollTo().performClick()
        compose.onNodeWithText("Martingala clásica").performScrollTo()
        compose.waitForIdle()
        compose.onNodeWithText("Martingala clásica").performClick()
        compose.onNodeWithText("Reproducir").performScrollTo().performClick()
        waitText("Tiradas usadas")
        scrollTo("Tiradas usadas")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/lab_time_machine.png")
    }

    @Test
    fun stressAndSensitivity() {
        compose.onNodeWithText("Laboratorio de investigación").performClick()
        tab("Resistencia")
        compose.onNodeWithText("— ▾").performClick()
        compose.onNodeWithText("Martingala clásica").performScrollTo()
        compose.waitForIdle()
        compose.onNodeWithText("Martingala clásica").performClick()
        compose.onNodeWithText("Ejecutar pruebas").performScrollTo().performClick()
        waitText("Resultados (toque")
        scrollTo("Resultados (toque")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/lab_stress.png")
        tab("Sensibilidad")
        compose.onNodeWithText("— ▾").performClick()
        compose.onNodeWithText("Martingala clásica").performScrollTo()
        compose.waitForIdle()
        compose.onNodeWithText("Martingala clásica").performClick()
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[1].performTextReplacement("100")
        fields[2].performTextReplacement("200")
        compose.onNodeWithText("Comparar valores").performScrollTo().performClick()
        waitText("Resultados por Capital inicial", 120_000)
        scrollTo("Detector de falsas estrategias")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/lab_sensitivity.png")
    }
}
