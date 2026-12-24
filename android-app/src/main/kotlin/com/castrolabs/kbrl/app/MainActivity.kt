package com.castrolabs.kbrl.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.castrolabs.kbrl.app.comparator.ComparatorViewModel
import com.castrolabs.kbrl.app.editor.EditorViewModel
import com.castrolabs.kbrl.app.history.HistoryViewModel
import com.castrolabs.kbrl.app.lab.LabViewModel
import com.castrolabs.kbrl.app.simulator.SimulatorViewModel
import com.castrolabs.kbrl.app.strategies.StrategiesViewModel

class MainActivity : ComponentActivity() {
    private val editorViewModel: EditorViewModel by viewModels()
    private val strategiesViewModel: StrategiesViewModel by viewModels()
    private val simulatorViewModel: SimulatorViewModel by viewModels()
    private val comparatorViewModel: ComparatorViewModel by viewModels()
    private val labViewModel: LabViewModel by viewModels()
    private val historyViewModel: HistoryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
        setContent { KbrlApp(editorViewModel, strategiesViewModel, simulatorViewModel, comparatorViewModel, labViewModel, historyViewModel, version) }
    }
}
