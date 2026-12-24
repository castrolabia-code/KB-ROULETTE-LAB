package com.castrolabs.kbrl.io

import com.castrolabs.kbrl.data.ExperimentRecord
import com.castrolabs.kbrl.io.J.arr
import com.castrolabs.kbrl.io.J.at
import com.castrolabs.kbrl.io.J.enum
import com.castrolabs.kbrl.io.J.long
import com.castrolabs.kbrl.io.J.obj
import com.castrolabs.kbrl.io.J.opt
import com.castrolabs.kbrl.io.J.str
import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.WheelKind
import com.castrolabs.kbrl.simulation.research.DataOrigin
import com.castrolabs.kbrl.simulation.research.SpinDataset
import com.castrolabs.kbrl.simulation.research.WheelProfile
import com.castrolabs.kbrl.strategies.StrategyDefinition

public data class SavedLayoutEntry(val name: String, val rulesId: String, val encoded: String)

/** Copia de seguridad local completa (sección 27, Fase 7): configuración y todos los datos del usuario. */
public data class Backup(
    val createdAtEpochMillis: Long,
    val appVersion: String,
    /** Configuración como pares clave/valor (la interpreta la aplicación). */
    val settings: Map<String, String> = emptyMap(),
    val strategies: List<StrategyDefinition> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val layouts: List<SavedLayoutEntry> = emptyList(),
    val profiles: List<WheelProfile> = emptyList(),
    val datasets: List<SpinDataset> = emptyList(),
    val experiments: List<ExperimentRecord> = emptyList(),
) {
    val totalSpins: Long get() = datasets.sumOf { it.pockets.size.toLong() }
}

/**
 * Formato kbrl-backup v1. Las filas de muestreo y de registro completo de los experimentos no se copian: se
 * regeneran repitiendo el experimento (misma semilla y versión del motor). Las estrategias importadas se validan
 * igual que en kbrl-strategy y siempre quedan como del usuario.
 */
public object BackupCodec {
    public const val FORMAT: String = "kbrl-backup"
    public const val VERSION: Int = 1
    public const val MAX_TEXT: Int = 120_000_000
    private const val MAX_ITEMS = 10_000

    public fun encode(b: Backup, out: Appendable) {
        // Se escribe por partes para no construir una sola cadena con millones de tiradas.
        out.append("{\"format\":\"$FORMAT\",\"version\":$VERSION,\"createdAt\":${b.createdAtEpochMillis},\"appVersion\":")
        out.append(Json.write(J.s(b.appVersion), ""))
        out.append(",\"settings\":").append(Json.write(J.obj(*b.settings.entries.sortedBy { it.key }.map { it.key to J.s(it.value) }.toTypedArray()), ""))
        out.append(",\"strategies\":").append(Json.write(J.arr(b.strategies.map { StrategyCodec.toJson(it) }), ""))
        out.append(",\"favorites\":").append(Json.write(J.arr(b.favorites.sorted().map { J.s(it) }), ""))
        out.append(",\"layouts\":").append(Json.write(J.arr(b.layouts.map { J.obj("name" to J.s(it.name), "rulesId" to J.s(it.rulesId), "encoded" to J.s(it.encoded)) }), ""))
        out.append(",\"profiles\":").append(Json.write(J.arr(b.profiles.map { profile(it) }), ""))
        out.append(",\"datasets\":[")
        b.datasets.forEachIndexed { i, d ->
            if (i > 0) out.append(',')
            out.append(Json.write(J.obj(
                "id" to J.s(d.id), "name" to J.s(d.name), "wheel" to J.s(d.wheel.name), "origin" to J.s(d.origin.name),
                "notes" to J.s(d.notes), "wheelId" to J.s(d.wheelId),
                "spins" to J.s(d.pockets.joinToString(" ") { it.label }),
                "dates" to d.dates?.let { ds -> J.arr(ds.map { J.n(it) }) },
            ), ""))
        }
        out.append("],\"experiments\":").append(Json.write(J.arr(b.experiments.map { ExperimentCodec.toJson(it) }), ""))
        out.append('}')
    }

    public fun encode(b: Backup): String = StringBuilder().also { encode(b, it) }.toString()

    private fun profile(p: WheelProfile) = J.obj(
        "id" to J.s(p.id), "name" to J.s(p.name), "wheel" to J.s(p.wheel.name), "weights" to J.arr(p.weights.map { J.n(it) }),
        "origin" to J.s(p.origin.name), "notes" to J.s(p.notes), "sourceSpins" to J.n(p.sourceSpins),
    )

    public fun decode(text: String): Backup {
        val v = try { Json.parse(text, MAX_TEXT) } catch (e: JsonException) { throw KbrlFormatException("JSON inválido: ${e.message}") }
        val o = v.obj("$")
        if (o.at("format", "$").str("$.format") != FORMAT) J.fail("$.format: no es una copia de seguridad de KB ROULETTE LAB")
        val version = o.at("version", "$").long("$.version")
        if (version != VERSION.toLong()) J.fail("$.version: versión $version no admitida")
        val settings = o.opt("settings")?.obj("$.settings")?.fields?.mapValues { (k, x) -> x.str("$.settings.$k", 2000) }.orEmpty()
        if (settings.size > 200) J.fail("$.settings: demasiadas claves")
        val strategies = o.opt("strategies")?.arr("$.strategies", 500)?.mapIndexed { i, x ->
            try { StrategyCodec.fromJson(x, "$.strategies[$i]", trusted = false) } catch (e: StrategyFormatException) { J.fail(e.message ?: "Estrategia inválida") }
        }.orEmpty()
        val favorites = o.opt("favorites")?.arr("$.favorites", MAX_ITEMS)?.mapIndexed { i, x -> x.str("$.favorites[$i]", 120) }?.toSet().orEmpty()
        val layouts = o.opt("layouts")?.arr("$.layouts", MAX_ITEMS)?.mapIndexed { i, x ->
            val p = "$.layouts[$i]"; val l = x.obj(p)
            SavedLayoutEntry(l.at("name", p).str("$p.name", 60), l.at("rulesId", p).str("$p.rulesId", 60), l.at("encoded", p).str("$p.encoded", 20_000))
        }.orEmpty()
        val profiles = o.opt("profiles")?.arr("$.profiles", MAX_ITEMS)?.mapIndexed { i, x ->
            val p = "$.profiles[$i]"; val f = x.obj(p)
            WheelProfile(
                f.at("id", p).str("$p.id", 120), f.at("name", p).str("$p.name", 120), f.at("wheel", p).enum<WheelKind>("$p.wheel"),
                f.at("weights", p).arr("$p.weights", 38).mapIndexed { k, w -> w.long("$p.weights[$k]") },
                f.at("origin", p).enum<DataOrigin>("$p.origin"), f.opt("notes")?.str("$p.notes", 4000) ?: "", f.opt("sourceSpins")?.long("$p.sourceSpins") ?: 0,
            ).also { pr -> pr.validate().takeIf { it.isNotEmpty() }?.let { J.fail("$p: ${it.joinToString("; ")}") } }
        }.orEmpty()
        val datasets = o.opt("datasets")?.arr("$.datasets", 1000)?.mapIndexed { i, x ->
            val p = "$.datasets[$i]"; val f = x.obj(p)
            val wheel = f.at("wheel", p).enum<WheelKind>("$p.wheel")
            val spins = f.at("spins", p).str("$p.spins", 8_000_000).split(' ').filter { it.isNotEmpty() }.mapIndexed { k, t ->
                Pocket.parseOrNull(t)?.takeIf { wheel.contains(it) } ?: J.fail("$p.spins: valor ${k + 1} inválido («${t.take(10)}»)")
            }
            val dates = f.opt("dates")?.arr("$p.dates", SpinDataset.MAX_SPINS)?.let { ds -> LongArray(ds.size) { k -> ds[k].long("$p.dates[$k]") } }
            SpinDataset(
                f.at("id", p).str("$p.id", 120), f.at("name", p).str("$p.name", 120), wheel, f.at("origin", p).enum<DataOrigin>("$p.origin"), spins,
                f.opt("notes")?.str("$p.notes", 4000) ?: "", dates, f.opt("wheelId")?.str("$p.wheelId", 40) ?: "",
            ).also { d -> d.validate().takeIf { it.isNotEmpty() }?.let { J.fail("$p: ${it.joinToString("; ")}") } }
        }.orEmpty()
        val experiments = o.opt("experiments")?.arr("$.experiments", 100_000)?.mapIndexed { i, x -> ExperimentCodec.fromJson(x, "$.experiments[$i]") }.orEmpty()
        return Backup(
            o.at("createdAt", "$").long("$.createdAt"), o.opt("appVersion")?.str("$.appVersion", 40) ?: "",
            settings, strategies, favorites, layouts, profiles, datasets, experiments,
        )
    }
}
