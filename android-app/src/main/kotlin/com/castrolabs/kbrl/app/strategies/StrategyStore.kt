package com.castrolabs.kbrl.app.strategies

import android.content.Context
import com.castrolabs.kbrl.io.StrategyCodec
import com.castrolabs.kbrl.io.StrategyFormatException
import com.castrolabs.kbrl.strategies.StrategyDefinition
import java.io.File

/**
 * Estrategias creadas por el usuario: un archivo JSON (formato kbrl-strategy v1) por estrategia en el
 * almacenamiento privado de la app. Provisional hasta Room (Fase 7); el formato de archivo es el mismo que el de exportación.
 */
class StrategyStore(context: Context) {
    private val dir = File(context.filesDir, "strategies").apply { mkdirs() }

    private fun fileFor(id: String) = File(dir, id.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    fun all(): List<StrategyDefinition> = dir.listFiles { f -> f.extension == "json" }.orEmpty()
        .mapNotNull { f -> try { StrategyCodec.decode(f.readText()) } catch (_: StrategyFormatException) { null } }
        .sortedBy { it.name.lowercase() }

    fun save(s: StrategyDefinition) {
        val tmp = File(dir, "tmp-${System.nanoTime()}")
        tmp.writeText(StrategyCodec.encode(s))
        if (!tmp.renameTo(fileFor(s.id))) { fileFor(s.id).writeText(tmp.readText()); tmp.delete() }
    }

    fun delete(id: String) { fileFor(id).delete() }
}
