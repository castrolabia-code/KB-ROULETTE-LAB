package com.castrolabs.kbrl.app.export

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.castrolabs.kbrl.data.ExperimentRecord
import com.castrolabs.kbrl.data.StorageMode
import com.castrolabs.kbrl.io.ExperimentCodec
import com.castrolabs.kbrl.io.ExperimentRunner
import com.castrolabs.kbrl.io.ReportCsv
import java.io.File
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.GZIPInputStream

/** Avance y cancelación cooperativa de una exportación larga (sección 23: exportación progresiva). */
interface Progress {
    fun report(done: Long, total: Long)
    val cancelled: Boolean
}

class ExportCancelled : Exception("Exportación cancelada")

/** Un archivo a exportar: nombre propuesto, tipo MIME y cómo escribirlo. Devuelve un mensaje para el usuario. */
class ExportRequest(val fileName: String, val mime: String, val label: String, val write: (OutputStream, Progress) -> String)

/** Contrato del selector de documentos del sistema para crear un archivo con el tipo indicado (sin permisos). */
class CreateTypedDocument : ActivityResultContract<Pair<String, String>, Uri?>() {
    override fun createIntent(context: Context, input: Pair<String, String>): Intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
        .addCategory(Intent.CATEGORY_OPENABLE).setType(input.second).putExtra(Intent.EXTRA_TITLE, input.first)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = if (resultCode == Activity.RESULT_OK) intent?.data else null
}

/** Lanza el selector para guardar y, al elegir destino, entrega el URI y la petición a [onTarget]. */
@Composable
fun rememberExporter(onTarget: (Uri, ExportRequest) -> Unit): (ExportRequest) -> Unit {
    var pending by remember { mutableStateOf<ExportRequest?>(null) }
    val launcher = rememberLauncherForActivityResult(CreateTypedDocument()) { uri ->
        val req = pending
        pending = null
        if (uri != null && req != null) onTarget(uri, req)
    }
    return { req -> pending = req; launcher.launch(req.fileName to req.mime) }
}

object Exports {
    const val CSV = "text/csv"
    const val JSON = "application/json"
    const val PDF = "application/pdf"
    const val PNG = "image/png"

    fun stamp(): String = SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(Date())

    fun slug(name: String): String = name.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9áéíóúñü]+"), "-").trim('-').take(40).ifEmpty { "kbrl" }

    private fun writer(out: OutputStream) = OutputStreamWriter(out, Charsets.UTF_8).buffered(64 * 1024)

    fun json(r: ExperimentRecord) = ExportRequest("${slug(r.name)}-${stamp()}.json", JSON, "Experimento JSON") { out, _ ->
        writer(out).use { it.write(ExperimentCodec.encode(r)) }; "Experimento exportado (JSON)"
    }

    fun summaryCsv(r: ExperimentRecord) = ExportRequest("${slug(r.name)}-indicadores-${stamp()}.csv", CSV, "Indicadores CSV") { out, _ ->
        writer(out).use { ReportCsv.summary(r, it) }; "Indicadores exportados (CSV)"
    }

    fun pdf(r: ExperimentRecord, charts: List<ChartSpec>, advanced: Boolean, notes: List<String> = emptyList()) =
        ExportRequest("${slug(r.name)}-informe-${stamp()}.pdf", PDF, "Informe PDF") { out, _ ->
            PdfReport(r, charts, advanced, notes).write(out); "Informe exportado (PDF)"
        }

    fun png(name: String, spec: ChartSpec) = ExportRequest("${slug(name)}-${stamp()}.png", PNG, "Gráfico PNG") { out, _ ->
        out.write(ChartRenderer.png(spec)); "Gráfico exportado (PNG)"
    }

    fun bytes(fileName: String, mime: String, label: String, message: String, produce: () -> ByteArray) = ExportRequest(fileName, mime, label) { out, _ ->
        out.write(produce()); message
    }

    fun text(fileName: String, mime: String, label: String, message: String, produce: (Appendable) -> Unit) = ExportRequest(fileName, mime, label) { out, _ ->
        writer(out).use { produce(it) }; message
    }

    /**
     * Filas del experimento (muestreo o registro completo). Si ya están guardadas con esa modalidad se copian;
     * si no, se regeneran repitiendo el experimento por bloques y escribiendo a medida que se calculan.
     */
    fun rows(r: ExperimentRecord, mode: StorageMode, sampleEvery: Long, stored: File?) =
        ExportRequest("${slug(r.name)}-${if (mode == StorageMode.FULL) "registro" else "muestreo"}-${stamp()}.csv", CSV, "Filas CSV") { out, p ->
            if (stored != null && stored.exists() && r.storageMode == mode && (mode == StorageMode.FULL || r.sampleEvery == sampleEvery)) {
                GZIPInputStream(stored.inputStream().buffered()).use { it.copyTo(out, 64 * 1024) }
                "Filas exportadas (CSV)"
            } else {
                val runner = ExperimentRunner(r)
                val w = writer(out)
                val n = w.use { runner.writeRows(it, mode, sampleEvery, { p.cancelled }, { done -> p.report(done, runner.totalWork) }) }
                    ?: throw ExportCancelled()
                "${n} filas exportadas (CSV)"
            }
        }
}
