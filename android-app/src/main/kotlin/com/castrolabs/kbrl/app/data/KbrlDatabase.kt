package com.castrolabs.kbrl.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.castrolabs.kbrl.io.Json
import com.castrolabs.kbrl.io.JsonValue
import com.castrolabs.kbrl.io.SpinSequenceParser
import com.castrolabs.kbrl.io.StrategyCodec
import com.castrolabs.kbrl.roulette.WheelKind
import com.castrolabs.kbrl.simulation.research.DataOrigin
import com.castrolabs.kbrl.simulation.research.SpinDataset
import com.castrolabs.kbrl.simulation.research.WheelProfile
import java.io.File

/**
 * Base de datos local (SQLite del sistema, sin bibliotecas adicionales: D-059). Guarda biblioteca de usuario,
 * favoritos, distribuciones, perfiles de rueda, metadatos de conjuntos de tiradas y el historial de experimentos.
 * Los datos voluminosos (tiradas y filas de experimentos) van en archivos privados referenciados desde aquí.
 */
class KbrlDatabase private constructor(private val context: Context) : SQLiteOpenHelper(context, NAME, null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        db.execSQL("CREATE TABLE strategies (id TEXT PRIMARY KEY, name TEXT NOT NULL, json TEXT NOT NULL)")
        db.execSQL("CREATE TABLE favorites (strategy_id TEXT PRIMARY KEY, created INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE layouts (name TEXT PRIMARY KEY, rules_id TEXT NOT NULL, encoded TEXT NOT NULL, position INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE profiles (id TEXT PRIMARY KEY, name TEXT NOT NULL, json TEXT NOT NULL)")
        db.execSQL(
            "CREATE TABLE datasets (id TEXT PRIMARY KEY, name TEXT NOT NULL, wheel TEXT NOT NULL, origin TEXT NOT NULL, notes TEXT NOT NULL, " +
                "wheel_id TEXT NOT NULL, size INTEGER NOT NULL, first_date INTEGER, last_date INTEGER, import_log TEXT NOT NULL, created INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE experiments (id TEXT PRIMARY KEY, kind TEXT NOT NULL, name TEXT NOT NULL, created INTEGER NOT NULL, favorite INTEGER NOT NULL, " +
                "tags TEXT NOT NULL, search TEXT NOT NULL, storage TEXT NOT NULL, data_rows INTEGER NOT NULL, data_bytes INTEGER NOT NULL, json TEXT NOT NULL)",
        )
        db.execSQL("CREATE INDEX experiments_created ON experiments(created DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    /** Importa una sola vez los almacenes provisionales de las fases 3 a 6 (archivos y preferencias). */
    private fun migrateLegacy() {
        val db = writableDatabase
        if (meta(db, "legacy_migrated") != null) return
        db.beginTransaction()
        try {
            val strategiesDir = File(context.filesDir, "strategies")
            strategiesDir.listFiles { f -> f.extension == "json" }.orEmpty().forEach { f ->
                runCatching { StrategyCodec.decode(f.readText()) }.getOrNull()?.let { s ->
                    db.replaceOrThrow("strategies", null, ContentValues().apply { put("id", s.id); put("name", s.name); put("json", StrategyCodec.encode(s)) })
                }
            }
            val prefs = context.getSharedPreferences("saved_layouts", Context.MODE_PRIVATE)
            prefs.getString("layouts", "").orEmpty().lineSequence().filter { it.isNotBlank() }.forEachIndexed { i, line ->
                val f = line.split('\t')
                if (f.size == 3) db.replaceOrThrow("layouts", null, ContentValues().apply { put("name", f[0]); put("rules_id", f[1]); put("encoded", f[2]); put("position", i) })
            }
            val datasetsDir = File(context.filesDir, "datasets")
            datasetsDir.listFiles { f -> f.extension == "json" }.orEmpty().forEach { f ->
                runCatching {
                    val o = (Json.parse(f.readText()) as JsonValue.Obj).fields
                    fun str(k: String) = (o[k] as? JsonValue.Str)?.value
                    val wheel = WheelKind.valueOf(str("wheel")!!)
                    val parsed = SpinSequenceParser.parse(File(datasetsDir, f.nameWithoutExtension + ".txt").readText(), wheel)
                    SpinDataset(str("id")!!, str("name")!!, wheel, DataOrigin.valueOf(str("origin")!!), parsed.pockets, str("notes").orEmpty())
                }.getOrNull()?.let { d -> SpinFiles.write(context, d); insertDataset(db, d, "") }
            }
            File(context.filesDir, "wheel-profiles").listFiles { f -> f.extension == "json" }.orEmpty().forEach { f ->
                runCatching {
                    val o = (Json.parse(f.readText()) as JsonValue.Obj).fields
                    fun str(k: String) = (o[k] as? JsonValue.Str)?.value
                    val w = (o["weights"] as JsonValue.Arr).items.map { (it as JsonValue.Num).text.toLong() }
                    WheelProfile(str("id")!!, str("name")!!, WheelKind.valueOf(str("wheel")!!), w, DataOrigin.valueOf(str("origin")!!), str("notes").orEmpty(),
                        (o["sourceSpins"] as? JsonValue.Num)?.text?.toLongOrNull() ?: 0)
                }.getOrNull()?.takeIf { it.validate().isEmpty() }?.let { p -> db.replaceOrThrow("profiles", null, Profiles.values(p)) }
            }
            setMeta(db, "legacy_migrated", "1")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        // Solo se borran los almacenes antiguos cuando la importación quedó confirmada.
        File(context.filesDir, "strategies").deleteRecursively()
        File(context.filesDir, "datasets").deleteRecursively()
        File(context.filesDir, "wheel-profiles").deleteRecursively()
        context.getSharedPreferences("saved_layouts", Context.MODE_PRIVATE).edit().clear().apply()
    }

    internal fun insertDataset(db: SQLiteDatabase, d: SpinDataset, log: String) {
        db.replaceOrThrow("datasets", null, ContentValues().apply {
            put("id", d.id); put("name", d.name); put("wheel", d.wheel.name); put("origin", d.origin.name); put("notes", d.notes)
            put("wheel_id", d.wheelId); put("size", d.pockets.size)
            d.dates?.takeIf { it.isNotEmpty() }?.let { put("first_date", it.first()); put("last_date", it.last()) }
            put("import_log", log.take(200_000)); put("created", System.currentTimeMillis())
        })
    }

    private fun meta(db: SQLiteDatabase, key: String): String? =
        db.rawQuery("SELECT value FROM meta WHERE key = ?", arrayOf(key)).use { if (it.moveToFirst()) it.getString(0) else null }

    private fun setMeta(db: SQLiteDatabase, key: String, value: String) {
        db.replaceOrThrow("meta", null, ContentValues().apply { put("key", key); put("value", value) })
    }

    /** Tamaño en disco de la base de datos y de los archivos de datos. */
    fun usageBytes(): Long = context.getDatabasePath(NAME).length() + listOf("spins", "experiments").sumOf { dir ->
        File(context.filesDir, dir).listFiles().orEmpty().sumOf { it.length() }
    }

    companion object {
        const val NAME = "kbrl.db"
        const val VERSION = 1

        private val instances = java.util.WeakHashMap<Context, KbrlDatabase>()

        /**
         * Una instancia por aplicación. En la app hay una sola; en las pruebas cada caso crea una aplicación nueva y
         * las tareas que sigan vivas de un caso anterior usan la suya sin afectar a las demás.
         */
        fun get(context: Context): KbrlDatabase {
            val app = context.applicationContext
            return synchronized(instances) {
                instances[app] ?: KbrlDatabase(app).also { it.migrateLegacy(); instances[app] = it }
            }
        }
    }
}

internal inline fun <T> Cursor.mapRows(block: (Cursor) -> T): List<T> = use { c -> buildList { while (c.moveToNext()) add(block(c)) } }

internal object Profiles {
    fun values(p: WheelProfile) = ContentValues().apply {
        put("id", p.id); put("name", p.name)
        put("json", Json.write(JsonValue.Obj(linkedMapOf(
            "id" to JsonValue.Str(p.id), "name" to JsonValue.Str(p.name), "wheel" to JsonValue.Str(p.wheel.name),
            "origin" to JsonValue.Str(p.origin.name), "notes" to JsonValue.Str(p.notes), "sourceSpins" to JsonValue.Num(p.sourceSpins.toString()),
            "weights" to JsonValue.Arr(p.weights.map { JsonValue.Num(it.toString()) }),
        )), ""))
    }

    fun parse(json: String): WheelProfile? = runCatching {
        val o = (Json.parse(json) as JsonValue.Obj).fields
        fun str(k: String) = (o[k] as? JsonValue.Str)?.value
        WheelProfile(str("id")!!, str("name")!!, WheelKind.valueOf(str("wheel")!!), (o["weights"] as JsonValue.Arr).items.map { (it as JsonValue.Num).text.toLong() },
            DataOrigin.valueOf(str("origin")!!), str("notes").orEmpty(), (o["sourceSpins"] as? JsonValue.Num)?.text?.toLongOrNull() ?: 0)
    }.getOrNull()?.takeIf { it.validate().isEmpty() }
}

/** Tiradas en binario compacto: un byte por casilla (índice 0..37) y, si hay fechas, 8 bytes por fecha. */
internal object SpinFiles {
    private fun dir(context: Context) = File(context.filesDir, "spins").apply { mkdirs() }
    fun safe(id: String) = id.replace(Regex("[^A-Za-z0-9_-]"), "_")

    fun write(context: Context, d: SpinDataset) {
        val base = safe(d.id)
        atomic(File(dir(context), "$base.bin")) { f -> f.writeBytes(ByteArray(d.pockets.size) { d.pockets[it].index.toByte() }) }
        val datesFile = File(dir(context), "$base.dates")
        val dates = d.dates
        if (dates == null) datesFile.delete()
        else atomic(datesFile) { f ->
            java.io.DataOutputStream(f.outputStream().buffered()).use { out -> for (x in dates) out.writeLong(x) }
        }
    }

    fun readPockets(context: Context, id: String): ByteArray? = File(dir(context), safe(id) + ".bin").takeIf { it.exists() }?.readBytes()

    fun readDates(context: Context, id: String, size: Int): LongArray? {
        val f = File(dir(context), safe(id) + ".dates")
        if (!f.exists() || f.length() != size * 8L) return null
        return java.io.DataInputStream(f.inputStream().buffered()).use { inp -> LongArray(size) { inp.readLong() } }
    }

    fun delete(context: Context, id: String) {
        File(dir(context), safe(id) + ".bin").delete()
        File(dir(context), safe(id) + ".dates").delete()
    }

    private fun atomic(target: File, write: (File) -> Unit) {
        val tmp = File(target.parentFile, "tmp-${System.nanoTime()}")
        write(tmp)
        if (!tmp.renameTo(target)) { target.delete(); check(tmp.renameTo(target)) { "No se pudo guardar ${target.name}" } }
    }
}
