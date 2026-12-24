package com.castrolabs.kbrl.app.editor

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.castrolabs.kbrl.app.data.KbrlDatabase
import com.castrolabs.kbrl.app.data.mapRows

data class SavedLayout(val name: String, val rulesId: String, val encoded: String)

/** Distribuciones guardadas en la base de datos local (formato [com.castrolabs.kbrl.io.LayoutCodec] v1). */
class SavedLayoutStore(context: Context) {
    private val db = KbrlDatabase.get(context)

    fun all(): List<SavedLayout> = db.readableDatabase.rawQuery("SELECT name, rules_id, encoded FROM layouts ORDER BY position, name", null)
        .mapRows { SavedLayout(it.getString(0), it.getString(1), it.getString(2)) }

    fun save(layout: SavedLayout) {
        val clean = layout.copy(name = sanitize(layout.name))
        val position = db.readableDatabase.rawQuery("SELECT COALESCE(MAX(position), -1) + 1 FROM layouts", null).use { it.moveToFirst(); it.getInt(0) }
        db.writableDatabase.replaceOrThrow("layouts", null, ContentValues().apply {
            put("name", clean.name); put("rules_id", clean.rulesId); put("encoded", clean.encoded); put("position", position)
        })
    }

    fun delete(name: String) { db.writableDatabase.delete("layouts", "name = ?", arrayOf(name)) }

    companion object {
        fun sanitize(name: String): String = name.replace(Regex("[\\t\\r\\n]"), " ").trim().take(60).ifEmpty { "Sin nombre" }
    }
}
