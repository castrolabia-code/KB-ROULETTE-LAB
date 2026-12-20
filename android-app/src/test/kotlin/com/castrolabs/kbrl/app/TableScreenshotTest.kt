package com.castrolabs.kbrl.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.castrolabs.kbrl.app.settings.TableStyle
import com.castrolabs.kbrl.app.settings.ThemeMode
import com.castrolabs.kbrl.app.table.TableCanvas
import com.castrolabs.kbrl.app.ui.KbrlTheme
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.BetType
import com.castrolabs.kbrl.roulette.ExactAnalyzer
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.table.TableGeometry
import com.castrolabs.kbrl.roulette.table.TableOrientation
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Capturas de referencia de ambos paños (se guardan en android-app/build/outputs/roborazzi). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h400dp-xhdpi")
class TableScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val rules = RouletteRules.EUROPEAN
    private val cat = BetCatalog.of(rules)
    private val layout = BetLayout.of(
        cat.straight(Pocket.of(17)) to Money.ofUnits(1),
        cat.find(BetType.SPLIT, 17, 20)!! to Money.ofUnits(1),
        cat.find(BetType.CORNER, 25, 26, 28, 29)!! to Money.ofUnits(5),
        cat.find(BetType.STREET, 1, 2, 3)!! to Money.ofUnits(2),
        cat.find(BetType.SIX_LINE, 31, 32, 33, 34, 35, 36)!! to Money.ofUnits(3),
        cat.require("SPLIT:0-3") to Money.ofUnits(1),
        cat.outside(BetType.RED) to Money.ofUnits(10),
        cat.dozen(2) to Money.ofUnits(25),
        cat.column(3) to Money.parse("0.5"),
    )
    private val rows = ExactAnalyzer(rules).analyze(layout).rows.associateBy { it.pocket }

    private fun shot(name: String, style: TableStyle, theme: ThemeMode, orientation: TableOrientation, w: Int, h: Int, selected: Pocket? = null) {
        compose.setContent {
            KbrlTheme(theme) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.size(w.dp, h.dp)) {
                        TableCanvas(TableGeometry.of(cat), layout, style, Modifier.size(w.dp, h.dp),
                            forcedOrientation = orientation, selectedPocket = selected, rows = rows)
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test fun classicHorizontal() = shot("table_classic_horizontal", TableStyle.CLASSIC, ThemeMode.LIGHT, TableOrientation.HORIZONTAL, 780, 290)
    @Test fun minimalHorizontalDark() = shot("table_minimal_horizontal_dark", TableStyle.MINIMAL, ThemeMode.DARK, TableOrientation.HORIZONTAL, 780, 290)
    @Test fun classicSelected17() = shot("table_classic_selected_17", TableStyle.CLASSIC, ThemeMode.LIGHT, TableOrientation.HORIZONTAL, 780, 290, Pocket.of(17))

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    fun minimalVertical() = shot("table_minimal_vertical", TableStyle.MINIMAL, ThemeMode.LIGHT, TableOrientation.VERTICAL, 300, 780)
}
