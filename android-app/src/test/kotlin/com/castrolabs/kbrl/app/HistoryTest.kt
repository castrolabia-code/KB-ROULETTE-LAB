package com.castrolabs.kbrl.app

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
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
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.castrolabs.kbrl.app.history.HistoryStore
import com.castrolabs.kbrl.app.settings.SettingsRepository
import com.castrolabs.kbrl.app.settings.ThemeMode
import com.castrolabs.kbrl.app.strategies.StrategyStore
import com.castrolabs.kbrl.data.ExperimentKind
import com.castrolabs.kbrl.data.StorageMode
import com.castrolabs.kbrl.io.Experiments
import com.castrolabs.kbrl.io.StrategyCodec
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.simulation.MassConfig
import com.castrolabs.kbrl.simulation.MassSimulation
import com.castrolabs.kbrl.simulation.StatsReports
import com.castrolabs.kbrl.strategies.StrategyLibrary
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Historial, guardado con muestreo, repetición verificada e importación con fechas (fase 7) sobre la actividad real. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class HistoryTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun waitText(text: String, ms: Long = 60_000) =
        compose.waitUntil(ms) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private val vertical = hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    private fun scrollTo(text: String) = compose.onNode(vertical).performScrollToNode(hasText(text, substring = true))
    private fun back() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }

    @Test
    fun saveSampledReplayAndVerify() {
        compose.onNodeWithText("Biblioteca").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Martingala cl")
        compose.onNodeWithText("Martingala clásica").performClick()
        compose.onNode(vertical).performScrollToNode(hasText("Simular muchas sesiones…"))
        compose.onNodeWithText("Simular muchas sesiones…").performClick()
        compose.onNodeWithText("Ejecutar").performClick()
        waitText("Sesiones con ganancia")
        scrollTo("Guardar en el historial")
        compose.onNodeWithTag("save_history").assertExists()
        // Un campo de texto dentro de un diálogo no llega a reposo en Robolectric con gráficos nativos (artefacto del
        // entorno, reproducido con un AlertDialog mínimo); el diálogo se prueba en SaveDialogTest y aquí se guarda con
        // la misma llamada que hace su botón.
        compose.runOnUiThread {
            val provider = androidx.lifecycle.ViewModelProvider(compose.activity)
            val mass = provider[com.castrolabs.kbrl.app.simulator.SimulatorViewModel::class.java].mass.value
            val r = mass.result!!
            val record = Experiments.fromMass("ui-1", "Martingala clásica · ${r.sim.config.sessions} sesiones", System.currentTimeMillis(), mass.runStrategy!!,
                r.sim, r.acc, r.report, { it.toString() }, StorageMode.SAMPLED, 10, setOf("fase7"))
            provider[com.castrolabs.kbrl.app.history.HistoryViewModel::class.java].save(record)
        }
        val store = HistoryStore(compose.activity)
        compose.waitUntil(120_000) { store.list().firstOrNull()?.dataRows?.let { it > 0 } == true }
        val saved = store.list().single()
        assertEquals(StorageMode.SAMPLED, saved.record.storageMode)
        assertEquals(100L, saved.dataRows)
        assertTrue(store.dataFile(saved.record.id).length() > 0)
        // Al historial desde la portada
        back(); back(); back()
        compose.onNodeWithText("Historial").performScrollTo().performClick()
        waitText("Martingala clásica ·")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/history_list.png")
        compose.onNodeWithText("Martingala clásica ·", substring = true).performClick()
        compose.onNodeWithTag("replay").performScrollTo().performClick()
        waitText("Reproducido exactamente", 300_000)
        scrollTo("Reproducido exactamente")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/history_replay.png")
        scrollTo("Registro completo (")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/history_export.png")
    }
}

/** Importación de tiradas con fechas y ruedas desde el laboratorio. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ImportFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun waitText(text: String, ms: Long = 60_000) =
        compose.waitUntil(ms) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private val vertical = hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    private fun scrollTo(text: String) = compose.onNode(vertical).performScrollToNode(hasText(text, substring = true))

    @Test
    fun importWithDatesAndWheels() {
        compose.onNodeWithText("Laboratorio de investigación").performClick()
        compose.onNodeWithTag("lab_paste").performTextInput(
            "rueda: Mesa 1\n2026-12-24 21:00 17\n2026-12-24 21:01 0\n2026-12-24 21:02 5\nrueda: Mesa 2\n2026-12-24 21:03 00\n2026-12-24 21:04 32\n",
        )
        compose.onNodeWithText("Importar texto").performScrollTo().performClick()
        waitText("Registro de importación")
        scrollTo("Registro de importación")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/lab_import_log.png")
        // 00 se rechaza en una rueda de un cero; Mesa 1 y Mesa 2 dan dos conjuntos.
        waitText("· Mesa 1")
        waitText("· Mesa 2")
    }
}

/** Almacenamiento local sin interfaz: búsqueda, filtros, migración y configuración (sección 22). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class StorageTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private fun record(name: String, seed: Long, tags: Set<String>) = StrategyLibrary.ALL.first { it.name == "Martingala clásica" }.let { s ->
        val sim = MassSimulation(RouletteRules.EUROPEAN, s, MassConfig(sessions = 20, masterSeed = seed, spinCapPerSession = 50))
        val acc = sim.runAll()!!
        Experiments.fromMass("id-$seed", name, seed, s, sim, acc, StatsReports.mass(sim, acc), { it.toString() }, StorageMode.SUMMARY, 1, tags)
    }

    @Test
    fun searchFiltersAndDelete() {
        val store = HistoryStore(ctx)
        store.save(record("Prueba alfa", 1, setOf("Tesis")))
        store.save(record("Prueba beta", 2, setOf("otra")).copy(favorite = true))
        assertEquals(2, store.list().size)
        assertEquals(listOf("Prueba alfa"), store.list(query = "ALFA").map { it.record.name })
        assertEquals(2, store.list(query = "martingala").size)
        assertEquals(listOf("Prueba alfa"), store.list(tag = "tesis").map { it.record.name })
        assertEquals(listOf("Prueba beta"), store.list(favoritesOnly = true).map { it.record.name })
        assertEquals(0, store.list(kind = ExperimentKind.COMPARISON).size)
        assertEquals(0, store.list(query = "100%").size)
        assertEquals(listOf("otra", "Tesis"), store.tags())
        store.delete("id-1")
        assertEquals(1, store.count())
        store.clear()
        assertEquals(0, store.count())
    }

    @Test
    fun legacyStrategiesAreMigratedToTheDatabase() {
        val s = StrategyLibrary.ALL.first().copy(id = "user-legado", name = "Mi estrategia antigua")
        val dir = File(ctx.filesDir, "strategies").apply { mkdirs() }
        File(dir, "user-legado.json").writeText(StrategyCodec.encode(s))
        val all = StrategyStore(ctx).all()
        assertTrue(all.any { it.id == "user-legado" && it.name == "Mi estrategia antigua" })
        assertFalse(File(dir, "user-legado.json").exists())
    }

    @Test
    fun settingsExportAndRestore() {
        val repo = SettingsRepository(ctx)
        repo.update { it.copy(themeMode = ThemeMode.DARK, statsAdvanced = true) }
        val exported = repo.export()
        repo.update { it.copy(themeMode = ThemeMode.LIGHT, statsAdvanced = false) }
        repo.restore(exported + ("desconocida" to "x"))
        assertEquals(ThemeMode.DARK, repo.settings.value.themeMode)
        assertTrue(repo.settings.value.statsAdvanced)
    }
}

/** Diálogo de guardado: modalidades con tamaño estimado y elección de muestreo (gráficos simples de Robolectric). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class SaveDialogTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createComposeRule()

    @Test
    fun choosesSampledStorage() {
        var choice: com.castrolabs.kbrl.app.history.SaveChoice? = null
        compose.setContent { com.castrolabs.kbrl.app.history.SaveExperimentDialog(ExperimentKind.MASS_SESSIONS, 100_000, "Prueba", {}) { choice = it } }
        compose.onNodeWithText("Registro completo", substring = true).assertExists()
        compose.onNodeWithText("Muestreo", substring = true).performClick()
        compose.onNodeWithTag("save_confirm").performClick()
        assertEquals(StorageMode.SAMPLED, choice!!.mode)
        assertEquals(50L, choice!!.sampleEvery)
        assertEquals("Prueba", choice!!.name)
    }
}
