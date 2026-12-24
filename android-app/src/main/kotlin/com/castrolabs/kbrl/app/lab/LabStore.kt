package com.castrolabs.kbrl.app.lab

import android.content.Context
import com.castrolabs.kbrl.app.data.KbrlDatabase
import com.castrolabs.kbrl.app.data.Profiles
import com.castrolabs.kbrl.app.data.SpinFiles
import com.castrolabs.kbrl.app.data.mapRows
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.WheelKind
import com.castrolabs.kbrl.simulation.research.DataOrigin
import com.castrolabs.kbrl.simulation.research.SpinDataset
import com.castrolabs.kbrl.simulation.research.WheelProfile

data class DatasetInfo(
    val id: String,
    val name: String,
    val wheel: WheelKind,
    val origin: DataOrigin,
    val notes: String,
    val size: Int,
    val wheelId: String = "",
    val firstDate: Long? = null,
    val lastDate: Long? = null,
    val importLog: String = "",
)

/** Conjuntos de tiradas (metadatos en SQLite, tiradas en binario compacto) y perfiles de rueda. */
class LabStore(context: Context) {
    private val ctx = context.applicationContext
    private val db = KbrlDatabase.get(context)

    fun datasets(): List<DatasetInfo> = db.readableDatabase.rawQuery(
        "SELECT id, name, wheel, origin, notes, size, wheel_id, first_date, last_date, import_log FROM datasets ORDER BY name COLLATE NOCASE", null,
    ).mapRows { c ->
        runCatching {
            DatasetInfo(c.getString(0), c.getString(1), WheelKind.valueOf(c.getString(2)), DataOrigin.valueOf(c.getString(3)), c.getString(4), c.getInt(5),
                c.getString(6), if (c.isNull(7)) null else c.getLong(7), if (c.isNull(8)) null else c.getLong(8), c.getString(9))
        }.getOrNull()
    }.filterNotNull()

    fun loadDataset(info: DatasetInfo): SpinDataset? = runCatching {
        val bytes = SpinFiles.readPockets(ctx, info.id) ?: return null
        val pockets = List(bytes.size) { Pocket(bytes[it].toInt()) }
        SpinDataset(info.id, info.name, info.wheel, info.origin, pockets, info.notes, SpinFiles.readDates(ctx, info.id, bytes.size), info.wheelId)
            .takeIf { it.validate().isEmpty() }
    }.getOrNull()

    fun saveDataset(d: SpinDataset, importLog: String = "") {
        val errors = d.validate()
        require(errors.isEmpty()) { errors.joinToString("; ") }
        SpinFiles.write(ctx, d)
        db.insertDataset(db.writableDatabase, d, importLog)
    }

    fun deleteDataset(id: String) {
        db.writableDatabase.delete("datasets", "id = ?", arrayOf(id))
        SpinFiles.delete(ctx, id)
    }

    fun profiles(): List<WheelProfile> = db.readableDatabase.rawQuery("SELECT json FROM profiles ORDER BY name COLLATE NOCASE", null)
        .mapRows { Profiles.parse(it.getString(0)) }.filterNotNull()

    fun saveProfile(p: WheelProfile) {
        val errors = p.validate()
        require(errors.isEmpty()) { errors.joinToString("; ") }
        db.writableDatabase.replaceOrThrow("profiles", null, Profiles.values(p))
    }

    fun deleteProfile(id: String) { db.writableDatabase.delete("profiles", "id = ?", arrayOf(id)) }
}
