package com.castrolabs.kbrl.io

import com.castrolabs.kbrl.data.ExperimentKind
import com.castrolabs.kbrl.data.ExperimentRecord
import com.castrolabs.kbrl.data.StorageEstimator
import com.castrolabs.kbrl.data.StorageMode
import com.castrolabs.kbrl.data.SummaryEntry
import com.castrolabs.kbrl.io.J.arr
import com.castrolabs.kbrl.io.J.at
import com.castrolabs.kbrl.io.J.bool
import com.castrolabs.kbrl.io.J.double
import com.castrolabs.kbrl.io.J.enum
import com.castrolabs.kbrl.io.J.long
import com.castrolabs.kbrl.io.J.obj
import com.castrolabs.kbrl.io.J.opt
import com.castrolabs.kbrl.io.J.str
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.PrisonZeroRule
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelKind
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.roulette.ZeroRule
import com.castrolabs.kbrl.simulation.EngineVersion
import com.castrolabs.kbrl.simulation.FrequencyReport
import com.castrolabs.kbrl.simulation.MassAccumulator
import com.castrolabs.kbrl.simulation.MassSimulation
import com.castrolabs.kbrl.simulation.NextStep
import com.castrolabs.kbrl.simulation.PocketSampler
import com.castrolabs.kbrl.simulation.RandomSpinSource
import com.castrolabs.kbrl.simulation.SessionAnalysis
import com.castrolabs.kbrl.simulation.SessionRunner
import com.castrolabs.kbrl.simulation.SpinFrequencySimulation
import com.castrolabs.kbrl.simulation.StatLevel
import com.castrolabs.kbrl.simulation.StatValue
import com.castrolabs.kbrl.simulation.StatsReport
import com.castrolabs.kbrl.simulation.StatsReports
import com.castrolabs.kbrl.simulation.StrategyComparison
import com.castrolabs.kbrl.simulation.Xoshiro256StarStar
import com.castrolabs.kbrl.statistics.Interval
import com.castrolabs.kbrl.strategies.StopReason
import com.castrolabs.kbrl.strategies.StrategyDefinition
import java.math.BigDecimal

/** Creación de registros de experimento a partir de resultados ya calculados (sin recalcular nada). */
public object Experiments {
    public fun rulesDescription(r: RouletteRules): String {
        val wheel = if (r.wheel == WheelKind.SINGLE_ZERO) "cilindro de un cero (37 casillas)" else "cilindro de doble cero (38 casillas)"
        val zero = when (val z = r.zeroRule) {
            ZeroRule.Standard -> "apuestas sencillas pierden con el cero"
            ZeroRule.LaPartage -> "La Partage (se devuelve la mitad de las sencillas)"
            is ZeroRule.EnPrison -> "En Prison (" + when (val p = z.onConsecutiveZero) {
                PrisonZeroRule.LoseOnNextZero -> "pierde con un segundo cero"
                PrisonZeroRule.StayImprisoned -> "permanece retenida con otro cero"
                is PrisonZeroRule.MultiLevel -> "por niveles, máximo ${p.maxLevels}"
            } + ")"
        }
        return "${r.displayName} · $wheel · $zero" + if (r.allowTopLine) " · apuesta de cinco números (6:1)" else ""
    }

    /** Indicadores del informe como entradas de resumen; [format] da el texto mostrado (moneda del usuario). */
    public fun summary(report: StatsReport, group: Int, format: (StatValue) -> String): List<SummaryEntry> =
        report.indicators.map { SummaryEntry(group, it.id, it.label, format(it.value), it.value.sortKey, it.level == StatLevel.ADVANCED) }

    public fun fingerprint(acc: MassAccumulator): String = "net=${acc.sumNetMicros};staked=${acc.sumStakedMicros};sessions=${acc.sessions};spins=${acc.spins}"
    public fun fingerprint(a: SessionAnalysis): String = a.result.let { "net=${(it.finalBankroll - it.initialBankroll).micros};staked=${it.totalStaked.micros};spins=${it.spins};rounds=${it.rounds}" }
    public fun fingerprint(r: FrequencyReport): String = "net=${r.totalNet.micros};staked=${r.totalStaked.micros};spins=${r.spins};counts=${r.counts.joinToString(",")}"

    private fun wheel(model: WheelProbabilities?): Pair<List<Long>?, String> =
        if (model == null || model.isBalanced) null to "" else model.weights().toList() to model.name

    public fun fromMass(
        id: String, name: String, now: Long, original: StrategyDefinition, sim: MassSimulation, acc: MassAccumulator, report: StatsReport,
        format: (StatValue) -> String, mode: StorageMode = StorageMode.SUMMARY, sampleEvery: Long = 1, tags: Set<String> = emptySet(),
    ): ExperimentRecord {
        val (w, wn) = wheel(sim.config.wheelModel)
        return ExperimentRecord(
            id, ExperimentKind.MASS_SESSIONS, name, now, EngineVersion.CURRENT, EngineVersion.RNG, sim.rules.id, rulesDescription(sim.rules),
            sim.config.masterSeed, listOf(StrategyCodec.encode(original)), sessions = sim.config.sessions, spins = sim.config.spinCapPerSession,
            wheelWeights = w, wheelName = wn, storageMode = mode, sampleEvery = sampleEvery, summary = summary(report, 0, format), tags = tags,
            fingerprint = fingerprint(acc), strategyNames = listOf(original.name),
        )
    }

    public fun fromSession(
        id: String, name: String, now: Long, original: StrategyDefinition, seed: Long, spinCap: Long, a: SessionAnalysis, report: StatsReport,
        format: (StatValue) -> String, mode: StorageMode = StorageMode.SUMMARY, sampleEvery: Long = 1, tags: Set<String> = emptySet(),
    ): ExperimentRecord {
        val (w, wn) = wheel(a.model)
        return ExperimentRecord(
            id, ExperimentKind.SESSION, name, now, EngineVersion.CURRENT, EngineVersion.RNG, a.rules.id, rulesDescription(a.rules), seed,
            listOf(StrategyCodec.encode(original)), sessions = 1, spins = spinCap, wheelWeights = w, wheelName = wn, storageMode = mode,
            sampleEvery = sampleEvery, summary = summary(report, 0, format), tags = tags, fingerprint = fingerprint(a), strategyNames = listOf(original.name),
        )
    }

    public fun spinsSummary(r: FrequencyReport, format: (StatValue) -> String): List<SummaryEntry> {
        fun e(id: String, label: String, v: StatValue, adv: Boolean = false) = SummaryEntry(0, id, label, format(v), v.sortKey, adv)
        return listOf(
            e("spins", "Tiradas", StatValue.Count(r.spins)),
            e("rounds", "Rondas", StatValue.Count(r.rounds)),
            e("total_staked", "Total apostado", StatValue.Amount(r.totalStaked.micros / 1e6, r.totalStaked)),
            e("total_net", "Resultado neto total", StatValue.Amount(r.totalNet.micros / 1e6, r.totalNet)),
            e("mean_net_round", "Resultado medio por ronda", StatValue.Amount(r.meanNetPerRound, interval = Interval(r.meanNetPerRound - 1.96 * r.standardError, r.meanNetPerRound + 1.96 * r.standardError, 0.95))),
            e("exact_net_round", "Valor esperado exacto por ronda", StatValue.Number(r.exactExpectedNet, decimals = 6)),
            e("z", "Desviación tipificada (z)", StatValue.Number(r.zScore), true),
            e("chi2", "χ² de frecuencias por casilla", StatValue.Number(r.chiSquare.statistic), true),
            e("chi2_p", "Valor p del χ²", StatValue.Number(r.chiSquare.pValue, decimals = 4), true),
        )
    }

    public fun fromSpins(
        id: String, name: String, now: Long, rules: RouletteRules, layout: BetLayout, seed: Long, spins: Long, r: FrequencyReport,
        format: (StatValue) -> String, mode: StorageMode = StorageMode.SUMMARY, sampleEvery: Long = 1, tags: Set<String> = emptySet(),
    ): ExperimentRecord = ExperimentRecord(
        id, ExperimentKind.MASS_SPINS, name, now, EngineVersion.CURRENT, EngineVersion.RNG, rules.id, rulesDescription(rules), seed,
        layout = LayoutCodec.encode(layout), spins = spins, storageMode = mode, sampleEvery = sampleEvery,
        summary = spinsSummary(r, format), tags = tags, fingerprint = fingerprint(r),
    )

    public fun fromComparison(
        id: String, name: String, now: Long, c: StrategyComparison, originals: List<StrategyDefinition>, reports: List<StatsReport>, fingerprint: String,
        format: (StatValue) -> String, mode: StorageMode = StorageMode.SUMMARY, sampleEvery: Long = 1, tags: Set<String> = emptySet(),
    ): ExperimentRecord {
        val (w, wn) = wheel(c.simulations.first().config.wheelModel)
        return ExperimentRecord(
            id, ExperimentKind.COMPARISON, name, now, EngineVersion.CURRENT, EngineVersion.RNG, c.rules.id, rulesDescription(c.rules), c.masterSeed,
            originals.map { StrategyCodec.encode(it) }, sessions = c.sessions, spins = c.spinCapPerSession, controlled = c.controlled,
            wheelWeights = w, wheelName = wn, storageMode = mode, sampleEvery = sampleEvery,
            summary = reports.flatMapIndexed { k, r -> summary(r, k, format) }, tags = tags, fingerprint = fingerprint,
            strategyNames = originals.map { it.name },
        )
    }
}

/** Formato kbrl-experiment v1 (exportación e historial): todo lo necesario para repetir el experimento. */
public object ExperimentCodec {
    public const val FORMAT: String = "kbrl-experiment"
    public const val VERSION: Int = 1
    public const val MAX_TEXT: Int = 8_000_000

    public fun toJson(e: ExperimentRecord): JsonValue = J.obj(
        "format" to J.s(FORMAT), "version" to J.n(VERSION.toLong()),
        "id" to J.s(e.id), "kind" to J.s(e.kind.name), "name" to J.s(e.name), "createdAt" to J.n(e.createdAtEpochMillis),
        "engineVersion" to J.s(e.engineVersion), "rng" to J.s(e.rngAlgorithm),
        "rules" to J.obj("id" to J.s(e.rulesId), "description" to J.s(e.rulesDescription)),
        "seed" to J.n(e.seed),
        "strategies" to J.arr(e.strategiesJson.map { Json.parse(it) }),
        "layout" to e.layout?.let { J.s(it) },
        "parameters" to J.obj("sessions" to J.n(e.sessions), "spins" to J.n(e.spins), "controlled" to J.b(e.controlled)),
        "wheel" to e.wheelWeights?.let { w -> J.obj("name" to J.s(e.wheelName), "weights" to J.arr(w.map { J.n(it) })) },
        "storage" to J.obj("mode" to J.s(e.storageMode.name), "sampleEvery" to J.n(e.sampleEvery)),
        "summary" to J.arr(e.summary.map { s ->
            J.obj("group" to J.n(s.group.toLong()), "id" to J.s(s.id), "label" to J.s(s.label), "text" to J.s(s.text),
                "value" to s.value?.let { J.d(it) }, "advanced" to J.b(s.advanced))
        }),
        "tags" to J.arr(e.tags.map { J.s(it) }), "favorite" to J.b(e.favorite), "notes" to J.s(e.notes),
        "fingerprint" to J.s(e.fingerprint), "strategyNames" to J.arr(e.strategyNames.map { J.s(it) }),
    )

    public fun encode(e: ExperimentRecord, pretty: Boolean = true): String = Json.write(toJson(e), if (pretty) "  " else "")

    public fun decode(text: String): ExperimentRecord {
        val v = try { Json.parse(text, MAX_TEXT) } catch (e: JsonException) { throw KbrlFormatException("JSON inválido: ${e.message}") }
        return fromJson(v, "$")
    }

    public fun fromJson(v: JsonValue, path: String): ExperimentRecord {
        val o = v.obj(path)
        if (o.at("format", path).str("$path.format") != FORMAT) J.fail("$path.format: no es un experimento")
        val version = o.at("version", path).long("$path.version")
        if (version != VERSION.toLong()) J.fail("$path.version: versión $version no admitida")
        val rules = o.at("rules", path).obj("$path.rules")
        val params = o.at("parameters", path).obj("$path.parameters")
        val storage = o.at("storage", path).obj("$path.storage")
        val wheel = o.opt("wheel")?.obj("$path.wheel")
        val strategies = o.at("strategies", path).arr("$path.strategies", StrategyComparison.MAX).mapIndexed { i, s ->
            // Se valida cada estrategia completa y se conserva tal cual (la repetición usa la misma definición).
            try { StrategyCodec.fromJson(s, "$path.strategies[$i]", trusted = false) } catch (e: StrategyFormatException) { J.fail(e.message ?: "Estrategia inválida") }
            Json.write(s)
        }
        val rec = ExperimentRecord(
            id = o.at("id", path).str("$path.id", 80),
            kind = o.at("kind", path).enum("$path.kind"),
            name = o.at("name", path).str("$path.name", ExperimentRecord.MAX_NAME),
            createdAtEpochMillis = o.at("createdAt", path).long("$path.createdAt"),
            engineVersion = o.at("engineVersion", path).str("$path.engineVersion", 20),
            rngAlgorithm = o.at("rng", path).str("$path.rng", 60),
            rulesId = rules.at("id", "$path.rules").str("$path.rules.id", 60),
            rulesDescription = rules.opt("description")?.str("$path.rules.description", 400) ?: "",
            seed = o.at("seed", path).long("$path.seed"),
            strategiesJson = strategies,
            layout = o.opt("layout")?.str("$path.layout", 20_000),
            sessions = params.at("sessions", "$path.parameters").long("$path.parameters.sessions"),
            spins = params.at("spins", "$path.parameters").long("$path.parameters.spins"),
            controlled = params.opt("controlled")?.bool("$path.parameters.controlled") ?: true,
            wheelWeights = wheel?.at("weights", "$path.wheel")?.arr("$path.wheel.weights", 38)?.mapIndexed { i, x -> x.long("$path.wheel.weights[$i]") },
            wheelName = wheel?.opt("name")?.str("$path.wheel.name", 80) ?: "",
            storageMode = storage.at("mode", "$path.storage").enum("$path.storage.mode"),
            sampleEvery = storage.opt("sampleEvery")?.long("$path.storage.sampleEvery") ?: 1,
            summary = o.opt("summary")?.arr("$path.summary", 2000)?.mapIndexed { i, x ->
                val p = "$path.summary[$i]"
                val s = x.obj(p)
                SummaryEntry(
                    s.opt("group")?.long("$p.group")?.toInt() ?: 0, s.at("id", p).str("$p.id", 80), s.at("label", p).str("$p.label", 200),
                    s.at("text", p).str("$p.text", 400), s.opt("value")?.double("$p.value"), s.opt("advanced")?.bool("$p.advanced") ?: false,
                )
            }.orEmpty(),
            tags = o.opt("tags")?.arr("$path.tags", ExperimentRecord.MAX_TAGS)?.mapIndexed { i, x -> x.str("$path.tags[$i]", ExperimentRecord.MAX_TAG) }?.toSet().orEmpty(),
            favorite = o.opt("favorite")?.bool("$path.favorite") ?: false,
            notes = o.opt("notes")?.str("$path.notes", 4000) ?: "",
            fingerprint = o.opt("fingerprint")?.str("$path.fingerprint", 20_000) ?: "",
            strategyNames = o.opt("strategyNames")?.arr("$path.strategyNames", StrategyComparison.MAX)?.mapIndexed { i, x -> x.str("$path.strategyNames[$i]", 200) }.orEmpty(),
        )
        val errors = rec.validate()
        if (errors.isNotEmpty()) J.fail("$path: ${errors.joinToString("; ")}")
        return rec
    }

    /** Historial completo en un archivo (colección). */
    public fun encodeAll(list: List<ExperimentRecord>): String =
        Json.write(J.obj("format" to J.s("$FORMAT-collection"), "version" to J.n(VERSION.toLong()), "experiments" to J.arr(list.map { toJson(it) })), "")

    public fun decodeAll(text: String): List<ExperimentRecord> {
        val v = try { Json.parse(text, 64_000_000) } catch (e: JsonException) { throw KbrlFormatException("JSON inválido: ${e.message}") }
        val o = v.obj("$")
        return when (o.at("format", "$").str("$.format")) {
            FORMAT -> listOf(fromJson(o, "$"))
            "$FORMAT-collection" -> o.at("experiments", "$").arr("$.experiments", 100_000).mapIndexed { i, x -> fromJson(x, "$.experiments[$i]") }
            else -> J.fail("$.format: no es un experimento")
        }
    }
}

/** Resultado de repetir un experimento. */
public data class ReplayOutcome(
    val fingerprint: String,
    /** Informe por estrategia (sesiones masivas, sesión y comparación). */
    val reports: List<StatsReport>,
    val frequency: FrequencyReport? = null,
) {
    public fun matches(e: ExperimentRecord): Boolean = e.fingerprint.isNotEmpty() && e.fingerprint == fingerprint
}

/**
 * Repite un experimento guardado (sección 22) y genera sus filas de forma progresiva para el muestreo, el
 * registro completo y la exportación CSV (sección 23: nunca guarda millones de filas en memoria).
 */
public class ExperimentRunner(public val record: ExperimentRecord) {
    public val rules: RouletteRules = RouletteRules.PRESETS.firstOrNull { it.id == record.rulesId }
        ?: throw KbrlFormatException("Reglas desconocidas «${record.rulesId}»")
    public val strategies: List<StrategyDefinition> = record.strategiesJson.map {
        try { StrategyCodec.decode(it, trusted = true) } catch (e: StrategyFormatException) { throw KbrlFormatException(e.message ?: "Estrategia inválida") }
    }
    private val model: WheelProbabilities? = record.wheelWeights?.let {
        if (it.size != rules.wheel.size) throw KbrlFormatException("El modelo de rueda no corresponde a las reglas")
        WheelProbabilities.experimental(rules.wheel, record.wheelName, it.toLongArray())
    }
    private val balanced = model ?: WheelProbabilities.balanced(rules.wheel)

    /** Versión del motor distinta de la actual: la repetición puede no coincidir. */
    public val engineChanged: Boolean get() = record.engineVersion != EngineVersion.CURRENT || record.rngAlgorithm != EngineVersion.RNG

    private fun mass(s: StrategyDefinition, seed: Long): MassSimulation =
        MassSimulation(rules, s, com.castrolabs.kbrl.simulation.MassConfig(record.sessions, seed, record.spins, model))

    private fun comparison() = StrategyComparison(rules, strategies, record.sessions, record.seed, record.spins, record.controlled, model)

    private fun sessionStrategy(): StrategyDefinition = strategies.single().let { s ->
        s.copy(session = s.session.copy(maxSpins = minOf(s.session.maxSpins ?: Long.MAX_VALUE, record.spins)))
    }

    /** Total de pasos para el progreso de [replay] y [writeRows]. */
    public val totalWork: Long get() = when (record.kind) {
        ExperimentKind.MASS_SESSIONS -> record.sessions
        ExperimentKind.COMPARISON -> record.sessions * strategies.size
        ExperimentKind.SESSION, ExperimentKind.MASS_SPINS -> record.spins
    }

    /** Repite el experimento. Devuelve null si se canceló. */
    public fun replay(cancelled: () -> Boolean = { false }, progress: (Long) -> Unit = {}): ReplayOutcome? {
        return when (record.kind) {
            ExperimentKind.MASS_SESSIONS -> {
                val sim = mass(strategies.single(), record.seed)
                val acc = runBlocks(sim, 0L, cancelled, progress) ?: return null
                ReplayOutcome(Experiments.fingerprint(acc), listOf(StatsReports.mass(sim, acc)))
            }
            ExperimentKind.COMPARISON -> {
                val c = comparison()
                val accs = c.simulations.mapIndexed { k, sim -> runBlocks(sim, k * record.sessions, cancelled, progress) ?: return null }
                ReplayOutcome(accs.joinToString("|") { Experiments.fingerprint(it) }, c.simulations.zip(accs).map { (s, a) -> StatsReports.mass(s, a) })
            }
            ExperimentKind.SESSION -> {
                val a = SessionAnalysis.run(rules, sessionStrategy(), RandomSpinSource(PocketSampler(balanced, Xoshiro256StarStar(record.seed))), model = balanced, cancelled = cancelled)
                    ?: return null
                progress(record.spins)
                ReplayOutcome(Experiments.fingerprint(a), listOf(StatsReports.session(a)))
            }
            ExperimentKind.MASS_SPINS -> {
                val layout = LayoutCodec.decode(record.layout!!, BetCatalog.of(rules))
                val sim = SpinFrequencySimulation(rules, layout, record.seed, model)
                while (sim.spins < record.spins) {
                    if (!sim.step(minOf(1_000_000L, record.spins - sim.spins), cancelled)) return null
                    progress(sim.spins)
                }
                val r = sim.report()
                ReplayOutcome(Experiments.fingerprint(r), emptyList(), r)
            }
        }
    }

    private fun runBlocks(sim: MassSimulation, offset: Long, cancelled: () -> Boolean, progress: (Long) -> Unit, sink: ((MassAccumulator) -> Unit)? = null): MassAccumulator? {
        var total: MassAccumulator? = null
        var from = 0L
        val block = (record.sessions / 200).coerceIn(1, 1000)
        while (from < sim.config.sessions) {
            val until = minOf(sim.config.sessions, from + block)
            val b = sim.simulateBlock(from, until, cancelled) ?: return null
            sink?.invoke(b)
            total = if (sink != null) null else total?.merge(b) ?: b
            from = until
            progress(offset + until)
        }
        return total ?: if (sink != null) MassAccumulator(0, 0, false) else null
    }

    /** Filas que se escribirían con la modalidad dada. */
    public fun rows(mode: StorageMode, sampleEvery: Long): Long = StorageEstimator.rows(mode, totalWork, sampleEvery)

    /**
     * Escribe las filas del experimento en CSV (cabecera incluida) con la modalidad [mode]: en muestreo, una de cada
     * [sampleEvery] empezando por la primera. Las filas se generan repitiendo el experimento por bloques, así que el
     * consumo de memoria no depende del número de filas. Devuelve las filas escritas, o null si se canceló.
     */
    public fun writeRows(out: Appendable, mode: StorageMode, sampleEvery: Long = 1, cancelled: () -> Boolean = { false }, progress: (Long) -> Unit = {}, bom: Boolean = true): Long? {
        require(mode != StorageMode.SUMMARY) { "El resumen no tiene filas" }
        val every = if (mode == StorageMode.FULL) 1L else sampleEvery.coerceAtLeast(1)
        val w = CsvWriter(out, bom)
        var written = 0L
        fun money(micros: Long) = BigDecimal.valueOf(micros, 6)
        when (record.kind) {
            ExperimentKind.MASS_SESSIONS, ExperimentKind.COMPARISON -> {
                val multi = record.kind == ExperimentKind.COMPARISON
                if (multi) w.text("estrategia")
                w.row("sesión", "resultado neto", "drawdown máximo", "caída desde el capital inicial", "rondas", "motivo de fin")
                val sims = if (multi) comparison().simulations else listOf(mass(strategies.single(), record.seed))
                for ((k, sim) in sims.withIndex()) {
                    runBlocks(sim, k * record.sessions, cancelled, progress) { b ->
                        var i = b.from
                        for (c in b.columns) for (j in c.net.indices) {
                            if (i % every == 0L) {
                                if (multi) w.text(strategies[k].name)
                                w.int(i + 1).dec(money(c.net[j])).dec(money(c.maxDrawdown[j])).dec(money(c.drop[j])).int(c.rounds[j])
                                    .text(StopReason.entries[c.reason[j].toInt()].displayName).end()
                                written++
                            }
                            i++
                        }
                    } ?: return null
                }
            }
            ExperimentKind.SESSION -> {
                w.row("ronda", "casillas", "distribución", "unidades", "valor de la unidad", "apostado", "resultado neto", "capital después")
                val live = SessionRunner(rules, sessionStrategy()).start(reportRounds = true)
                val sampler = PocketSampler(balanced, Xoshiro256StarStar(record.seed))
                var n = 0L
                while (live.next() !is NextStep.Finished) {
                    if ((++n and 0xFFF) == 0L) { if (cancelled()) return null; progress(live.spins) }
                    val r = live.spin(sampler.next()).completedRound ?: continue
                    if ((r.round - 1) % every == 0L) {
                        w.int(r.round).text(r.pockets.joinToString(" ") { it.label }).int(r.distributionIndex + 1L).text(r.units.toString())
                            .dec(r.unitValue.toBigDecimal()).dec(r.staked.toBigDecimal()).dec(r.net.toBigDecimal()).dec(r.bankrollAfter.toBigDecimal()).end()
                        written++
                    }
                }
                progress(record.spins)
            }
            ExperimentKind.MASS_SPINS -> {
                w.row("tirada", "casilla")
                val sampler = PocketSampler(balanced, Xoshiro256StarStar(record.seed))
                for (i in 0 until record.spins) {
                    val p = sampler.next()
                    if ((i and 0xFFFF) == 0L) { if (cancelled()) return null; progress(i) }
                    if (i % every == 0L) { w.int(i + 1).text(p.label).end(); written++ }
                }
                progress(record.spins)
            }
        }
        return written
    }
}

/** Exportaciones CSV compatibles con Excel de informes, comparaciones e historial (sección 21). */
public object ReportCsv {
    /** Metadatos del experimento: estrategia, parámetros, semilla, versión del motor y reglas. */
    public fun metadata(w: CsvWriter, e: ExperimentRecord) {
        w.row("KB ROULETTE LAB — ${e.kind.displayName}", e.name)
        w.row("Fecha", java.time.Instant.ofEpochMilli(e.createdAtEpochMillis).toString())
        w.row("Estrategias", e.strategyNames.joinToString(", ").ifEmpty { "—" })
        w.row("Reglas", e.rulesDescription)
        w.text("Semilla").int(e.seed).end()
        w.row("Versión del motor", "${e.engineVersion} (${e.rngAlgorithm})")
        when (e.kind) {
            ExperimentKind.MASS_SESSIONS, ExperimentKind.COMPARISON -> { w.text("Sesiones").int(e.sessions).end(); w.text("Tope de tiradas por sesión").int(e.spins).end() }
            ExperimentKind.SESSION -> w.text("Tope de tiradas").int(e.spins).end()
            ExperimentKind.MASS_SPINS -> { w.text("Tiradas").int(e.spins).end(); w.row("Distribución", e.layout) }
        }
        if (e.kind == ExperimentKind.COMPARISON) w.row("Comparación controlada", if (e.controlled) "sí (misma semilla)" else "no")
        w.row("Modelo de rueda", if (e.wheelWeights == null) "equilibrada" else "experimental: ${e.wheelName}")
        w.row("Aviso", "Simulación estadística: los resultados pasados no garantizan resultados futuros.")
        w.end()
    }

    /** Indicadores de un experimento (una columna por estrategia en comparaciones). */
    public fun summary(e: ExperimentRecord, out: Appendable) {
        val w = CsvWriter(out)
        metadata(w, e)
        val groups = e.summary.groupBy { it.group }
        if (groups.size <= 1) {
            w.row("indicador", "valor", "valor numérico", "nivel")
            for (s in e.summary) w.text(s.label).text(s.text).dec(s.value).text(if (s.advanced) "Avanzado" else "Básico").end()
        } else {
            val keys = groups.getValue(0).map { it.id to it.label }
            w.text("indicador"); for (k in groups.keys.sorted()) w.text(e.strategyNames.getOrNull(k) ?: "Estrategia ${k + 1}"); w.end()
            for ((id, label) in keys) {
                w.text(label)
                for (k in groups.keys.sorted()) w.dec(groups.getValue(k).firstOrNull { it.id == id }?.value)
                w.end()
            }
        }
    }

    /** Historial de experimentos: una fila por experimento. */
    public fun history(list: List<ExperimentRecord>, out: Appendable) {
        val w = CsvWriter(out)
        w.row("fecha", "nombre", "tipo", "estrategias", "reglas", "semilla", "sesiones", "tiradas", "almacenamiento", "etiquetas", "favorito",
            "versión del motor", "resultado neto total", "resultado medio por sesión")
        for (e in list) {
            fun v(id: String) = e.summary.firstOrNull { it.group == 0 && it.id == id }?.value
            w.text(java.time.Instant.ofEpochMilli(e.createdAtEpochMillis).toString()).text(e.name).text(e.kind.displayName)
                .text(e.strategyNames.joinToString(", ")).text(e.rulesId).int(e.seed).int(e.sessions).int(e.spins).text(e.storageMode.displayName)
                .text(e.tags.joinToString(", ")).text(if (e.favorite) "sí" else "no").text(e.engineVersion)
                .dec(v("total_net")).dec(v("mean_net")).end()
        }
    }
}
