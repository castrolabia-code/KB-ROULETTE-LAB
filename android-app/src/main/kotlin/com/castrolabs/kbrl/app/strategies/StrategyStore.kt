package com.castrolabs.kbrl.app.strategies

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.castrolabs.kbrl.app.data.KbrlDatabase
import com.castrolabs.kbrl.app.data.mapRows
import com.castrolabs.kbrl.io.StrategyCodec
import com.castrolabs.kbrl.io.StrategyFormatException
import com.castrolabs.kbrl.strategies.StrategyDefinition

/** Estrategias creadas por el usuario en la base de datos local (formato kbrl-strategy v1, el mismo de la exportación). */
class StrategyStore(context: Context) {
    private val db = KbrlDatabase.get(context)

    fun all(): List<StrategyDefinition> = db.readableDatabase.rawQuery("SELECT json FROM strategies", null)
        .mapRows { c -> try { StrategyCodec.decode(c.getString(0)) } catch (_: StrategyFormatException) { null } }
        .filterNotNull().sortedBy { it.name.lowercase() }

    fun save(s: StrategyDefinition) {
        db.writableDatabase.replaceOrThrow("strategies", null, ContentValues().apply {
            put("id", s.id); put("name", s.name); put("json", StrategyCodec.encode(s))
        })
    }

    fun delete(id: String) { db.writableDatabase.delete("strategies", "id = ?", arrayOf(id)) }
}

/** Favoritos de la biblioteca (entradas predefinidas y del usuario). */
class FavoritesStore(context: Context) {
    private val db = KbrlDatabase.get(context)

    fun all(): Set<String> = db.readableDatabase.rawQuery("SELECT strategy_id FROM favorites", null).mapRows { it.getString(0) }.toSet()

    fun set(id: String, favorite: Boolean) {
        if (favorite) db.writableDatabase.replaceOrThrow("favorites", null, ContentValues().apply {
            put("strategy_id", id); put("created", System.currentTimeMillis())
        })
        else db.writableDatabase.delete("favorites", "strategy_id = ?", arrayOf(id))
    }
}
