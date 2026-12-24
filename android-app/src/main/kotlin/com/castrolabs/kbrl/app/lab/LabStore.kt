package com.castrolabs.kbrl.app.lab

import android.content.Context
import com.castrolabs.kbrl.io.Json
import com.castrolabs.kbrl.io.JsonValue
import com.castrolabs.kbrl.io.SpinSequenceParser
import com.castrolabs.kbrl.roulette.WheelKind
import com.castrolabs.kbrl.simulation.research.DataOrigin
import com.castrolabs.kbrl.simulation.research.SpinDataset
import com.castrolabs.kbrl.simulation.research.WheelProfile
import java.io.File

data class DatasetInfo(val id: String, val name: String, val wheel: WheelKind, val origin: DataOrigin, val notes: String, val size: Int)

/**
 * Conjuntos de tiradas y perfiles de rueda en el almacenamiento privado de la app (provisional hasta Room, Fase 7).
 * Cada conjunto: metadatos JSON + secuencia de texto (una casilla por línea, conserva 0 y 00).
 */
class LabStore(context: Context) {
    private val datasets = File(context.filesDir, "datasets").apply { mkdirs() }
    private val profiles = File(context.filesDir, "wheel-profiles").apply { mkdirs() }

    private fun safe(id: String) = id.replace(Regex("[^A-Za-z0-9_-]"), "_")

    private fun writeAtomically(target: File, text: String) {
        val tmp = File(target.parentFile, "tmp-${System.nanoTime()}")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) { target.writeText(text); tmp.delete() }
    }

    private fun str(o: Map<String, JsonValue>, k: String) = (o[k] as? JsonValue.Str)?.value
    private fun num(o: Map<String, JsonValue>, k: String) = (o[k] as? JsonValue.Num)?.text?.toLongOrNull()

    fun datasets(): List<DatasetInfo> = datasets.listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull { f ->
        runCatching {
            val o = (Json.parse(f.readText()) as JsonValue.Obj).fields
            require(str(o, "format") == "kbrl-dataset")
            DatasetInfo(str(o, "id")!!, str(o, "name")!!, WheelKind.valueOf(str(o, "wheel")!!), DataOrigin.valueOf(str(o, "origin")!!), str(o, "notes").orEmpty(), num(o, "size")!!.toInt())
        }.getOrNull()
    }.sortedBy { it.name.lowercase() }

    fun loadDataset(info: DatasetInfo): SpinDataset? = runCatching {
        val parsed = SpinSequenceParser.parse(File(datasets, safe(info.id) + ".txt").readText(), info.wheel)
        require(parsed.isClean)
        SpinDataset(info.id, info.name, info.wheel, info.origin, parsed.pockets, info.notes)
    }.getOrNull()

    fun saveDataset(d: SpinDataset) {
        val errors = d.validate()
        require(errors.isEmpty()) { errors.joinToString("; ") }
        writeAtomically(File(datasets, safe(d.id) + ".txt"), SpinSequenceParser.format(d.pockets))
        val meta = JsonValue.Obj(linkedMapOf(
            "format" to JsonValue.Str("kbrl-dataset"), "version" to JsonValue.Num("1"),
            "id" to JsonValue.Str(d.id), "name" to JsonValue.Str(d.name), "wheel" to JsonValue.Str(d.wheel.name),
            "origin" to JsonValue.Str(d.origin.name), "notes" to JsonValue.Str(d.notes), "size" to JsonValue.Num(d.pockets.size.toString()),
        ))
        writeAtomically(File(datasets, safe(d.id) + ".json"), Json.write(meta))
    }

    fun deleteDataset(id: String) {
        File(datasets, safe(id) + ".json").delete()
        File(datasets, safe(id) + ".txt").delete()
    }

    fun profiles(): List<WheelProfile> = profiles.listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull { f ->
        runCatching {
            val o = (Json.parse(f.readText()) as JsonValue.Obj).fields
            require(str(o, "format") == "kbrl-wheel-profile")
            val w = (o["weights"] as JsonValue.Arr).items.map { (it as JsonValue.Num).text.toLong() }
            WheelProfile(str(o, "id")!!, str(o, "name")!!, WheelKind.valueOf(str(o, "wheel")!!), w, DataOrigin.valueOf(str(o, "origin")!!),
                str(o, "notes").orEmpty(), num(o, "sourceSpins") ?: 0).takeIf { it.validate().isEmpty() }
        }.getOrNull()
    }.sortedBy { it.name.lowercase() }

    fun saveProfile(p: WheelProfile) {
        val errors = p.validate()
        require(errors.isEmpty()) { errors.joinToString("; ") }
        val v = JsonValue.Obj(linkedMapOf(
            "format" to JsonValue.Str("kbrl-wheel-profile"), "version" to JsonValue.Num("1"),
            "id" to JsonValue.Str(p.id), "name" to JsonValue.Str(p.name), "wheel" to JsonValue.Str(p.wheel.name),
            "origin" to JsonValue.Str(p.origin.name), "notes" to JsonValue.Str(p.notes), "sourceSpins" to JsonValue.Num(p.sourceSpins.toString()),
            "weights" to JsonValue.Arr(p.weights.map { JsonValue.Num(it.toString()) }),
        ))
        writeAtomically(File(profiles, safe(p.id) + ".json"), Json.write(v))
    }

    fun deleteProfile(id: String) { File(profiles, safe(id) + ".json").delete() }
}
