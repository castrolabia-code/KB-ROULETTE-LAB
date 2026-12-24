package com.castrolabs.kbrl.app.history

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.castrolabs.kbrl.app.data.KbrlDatabase
import com.castrolabs.kbrl.app.data.SpinFiles
import com.castrolabs.kbrl.app.data.mapRows
import com.castrolabs.kbrl.data.ExperimentKind
import com.castrolabs.kbrl.data.ExperimentRecord
import com.castrolabs.kbrl.io.ExperimentCodec
import com.castrolabs.kbrl.io.KbrlFormatException
import java.io.File

/** Experimento guardado con el tamaño de sus filas (muestreo o registro completo) en disco. */
data class HistoryEntry(val record: ExperimentRecord, val dataRows: Long, val dataBytes: Long)

/** Historial de experimentos (sección 22): búsqueda, tipos, etiquetas, favoritos y filas en archivos comprimidos. */
class HistoryStore(context: Context) {
    private val ctx = context.applicationContext
    private val db = KbrlDatabase.get(context)
    private val dir = File(ctx.filesDir, "experiments").apply { mkdirs() }

    fun dataFile(id: String): File = File(dir, SpinFiles.safe(id) + ".csv.gz")

    private fun search(r: ExperimentRecord) = listOf(r.name, r.kind.displayName, r.rulesDescription, r.notes, r.seed.toString())
        .plus(r.strategyNames).plus(r.tags).joinToString(" ").lowercase()

    private fun tagsColumn(tags: Set<String>) = tags.joinToString("\t", "\t", "\t") { it.lowercase() }

    fun save(r: ExperimentRecord, dataRows: Long = 0, dataBytes: Long = 0) {
        val errors = r.validate()
        require(errors.isEmpty()) { errors.joinToString("; ") }
        db.writableDatabase.replaceOrThrow("experiments", null, ContentValues().apply {
            put("id", r.id); put("kind", r.kind.name); put("name", r.name); put("created", r.createdAtEpochMillis); put("favorite", if (r.favorite) 1 else 0)
            put("tags", tagsColumn(r.tags)); put("search", search(r)); put("storage", r.storageMode.name); put("data_rows", dataRows); put("data_bytes", dataBytes)
            put("json", ExperimentCodec.encode(r, pretty = false))
        })
    }

    /** Cambia nombre, etiquetas, favorito o notas conservando las filas guardadas. */
    fun update(r: ExperimentRecord) {
        val old = get(r.id) ?: return
        save(r, old.dataRows, old.dataBytes)
    }

    fun get(id: String): HistoryEntry? = db.readableDatabase.rawQuery("SELECT json, data_rows, data_bytes FROM experiments WHERE id = ?", arrayOf(id))
        .mapRows { c -> decode(c.getString(0))?.let { HistoryEntry(it, c.getLong(1), c.getLong(2)) } }.firstOrNull()

    fun list(query: String = "", kind: ExperimentKind? = null, favoritesOnly: Boolean = false, tag: String? = null, limit: Int = 500): List<HistoryEntry> {
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        for (word in query.lowercase().split(' ').filter { it.isNotBlank() }) { where += "search LIKE ? ESCAPE '\\'"; args += "%" + escape(word) + "%" }
        kind?.let { where += "kind = ?"; args += it.name }
        if (favoritesOnly) where += "favorite = 1"
        tag?.let { where += "tags LIKE ? ESCAPE '\\'"; args += "%\t" + escape(it.lowercase()) + "\t%" }
        val sql = "SELECT json, data_rows, data_bytes FROM experiments" + (if (where.isEmpty()) "" else " WHERE " + where.joinToString(" AND ")) +
            " ORDER BY created DESC LIMIT $limit"
        return db.readableDatabase.rawQuery(sql, args.toTypedArray()).mapRows { c -> decode(c.getString(0))?.let { HistoryEntry(it, c.getLong(1), c.getLong(2)) } }.filterNotNull()
    }

    fun count(): Long = db.readableDatabase.rawQuery("SELECT COUNT(*) FROM experiments", null).use { it.moveToFirst(); it.getLong(0) }

    fun all(): List<ExperimentRecord> = db.readableDatabase.rawQuery("SELECT json FROM experiments ORDER BY created DESC", null).mapRows { decode(it.getString(0)) }.filterNotNull()

    /** Etiquetas usadas (tal como se escribieron), ordenadas. */
    fun tags(): List<String> = all().flatMap { it.tags }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

    fun delete(id: String) {
        db.writableDatabase.delete("experiments", "id = ?", arrayOf(id))
        dataFile(id).delete()
    }

    fun clear() {
        db.writableDatabase.delete("experiments", null, null)
        dir.listFiles().orEmpty().forEach { it.delete() }
    }

    private fun escape(s: String) = s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    private fun decode(json: String): ExperimentRecord? = try { ExperimentCodec.decode(json) } catch (_: KbrlFormatException) { null }
}
