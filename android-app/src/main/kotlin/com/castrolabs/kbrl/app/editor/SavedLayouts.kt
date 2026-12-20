package com.castrolabs.kbrl.app.editor

import android.content.Context

data class SavedLayout(val name: String, val rulesId: String, val encoded: String)

/**
 * Almacén local de distribuciones guardadas. Provisional hasta la base de datos Room de la Fase 7;
 * el formato de cada distribución ([com.castrolabs.kbrl.io.LayoutCodec]) se conservará.
 */
class SavedLayoutStore(context: Context) {
    private val prefs = context.getSharedPreferences("saved_layouts", Context.MODE_PRIVATE)

    fun all(): List<SavedLayout> = prefs.getString(KEY, "").orEmpty().lineSequence()
        .filter { it.isNotBlank() }
        .mapNotNull { line -> line.split('\t').takeIf { it.size == 3 }?.let { SavedLayout(it[0], it[1], it[2]) } }
        .toList()

    fun save(layout: SavedLayout) {
        val clean = layout.copy(name = sanitize(layout.name))
        write(all().filterNot { it.name == clean.name } + clean)
    }

    fun delete(name: String) = write(all().filterNot { it.name == name })

    private fun write(list: List<SavedLayout>) {
        prefs.edit().putString(KEY, list.joinToString("\n") { "${it.name}\t${it.rulesId}\t${it.encoded}" }).apply()
    }

    companion object {
        private const val KEY = "layouts"
        fun sanitize(name: String): String = name.replace(Regex("[\\t\\r\\n]"), " ").trim().take(60).ifEmpty { "Sin nombre" }
    }
}
