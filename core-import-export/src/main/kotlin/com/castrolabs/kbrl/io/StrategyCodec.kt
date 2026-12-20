package com.castrolabs.kbrl.io

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.WheelKind
import com.castrolabs.kbrl.strategies.CapitalPolicy
import com.castrolabs.kbrl.strategies.ChipDistribution
import com.castrolabs.kbrl.strategies.DistributionLeg
import com.castrolabs.kbrl.strategies.LibraryCategory
import com.castrolabs.kbrl.strategies.SessionRules
import com.castrolabs.kbrl.strategies.StrategyDefinition
import com.castrolabs.kbrl.strategies.TableLimitPolicy
import com.castrolabs.kbrl.strategies.TableLimits
import com.castrolabs.kbrl.strategies.Verification
import com.castrolabs.kbrl.strategies.progression.Action
import com.castrolabs.kbrl.strategies.progression.CapPolicy
import com.castrolabs.kbrl.strategies.progression.Condition
import com.castrolabs.kbrl.strategies.progression.ProgressionProgram
import com.castrolabs.kbrl.strategies.progression.ProgressionRule
import com.castrolabs.kbrl.strategies.progression.RoundOutcome
import com.castrolabs.kbrl.strategies.progression.StakeSource
import com.castrolabs.kbrl.io.JsonValue.Arr
import com.castrolabs.kbrl.io.JsonValue.Bool
import com.castrolabs.kbrl.io.JsonValue.Num
import com.castrolabs.kbrl.io.JsonValue.Obj
import com.castrolabs.kbrl.io.JsonValue.Str

public class StrategyFormatException(message: String) : Exception(message)

/**
 * Formato de intercambio de estrategias "kbrl-strategy" versión 1 (JSON). Importes y fracciones como texto exacto.
 * Al importar se valida todo (posiciones del catálogo, reglas, sesión) y la estrategia se marca como del usuario:
 * un archivo externo no puede declararse "documentado".
 */
public object StrategyCodec {
    public const val FORMAT: String = "kbrl-strategy"
    public const val VERSION: Int = 1

    // ---------- Escritura ----------
    private fun s(v: String) = Str(v)
    private fun n(v: Long) = Num(v.toString())
    private fun r(v: Rational) = Str(v.toString())
    private fun m(v: Money) = Str(v.toBigDecimal().toPlainString())
    private fun obj(vararg p: Pair<String, JsonValue?>) = Obj(p.filter { it.second != null }.associate { it.first to it.second!! })

    public fun encode(st: StrategyDefinition): String = Json.write(toJson(st))

    public fun encodeAll(list: List<StrategyDefinition>): String = Json.write(obj(
        "format" to s("$FORMAT-collection"), "version" to n(VERSION.toLong()), "strategies" to Arr(list.map { toJson(it) }),
    ))

    public fun toJson(st: StrategyDefinition): JsonValue = obj(
        "format" to s(FORMAT), "version" to n(VERSION.toLong()),
        "id" to s(st.id), "name" to s(st.name), "category" to s(st.category.name), "description" to s(st.description),
        "distributions" to Arr(st.distributions.map { d ->
            obj("id" to s(d.id), "name" to s(d.name), "wheel" to s(d.wheel.name), "coverage" to n(d.declaredCoverage.toLong()),
                "description" to s(d.description), "category" to s(d.category.name), "notes" to s(d.notes),
                "legs" to Arr(d.legs.map { obj("spot" to s(it.spotId), "units" to n(it.units)) }))
        }),
        "progression" to progression(st.progression),
        "session" to session(st.session),
        "card" to obj(
            "origin" to s(st.origin), "rules" to Arr(st.rulesText.map { s(it) }), "onWin" to s(st.onWin), "onLoss" to s(st.onLoss),
            "onPush" to s(st.onPush), "onHeld" to s(st.onHeld), "reset" to s(st.resetConditions), "verification" to s(st.verification.name),
            "references" to Arr(st.references.map { s(it) }), "notes" to s(st.notes),
        ),
    )

    private fun progression(p: ProgressionProgram) = obj(
        "stake" to when (val src = p.stakeSource) {
            StakeSource.Units -> obj("type" to s("units"))
            StakeSource.Sequence -> obj("type" to s("sequence"))
            StakeSource.LineEnds -> obj("type" to s("line"))
            StakeSource.Recovery -> obj("type" to s("recovery"))
            is StakeSource.BankrollFraction -> obj("type" to s("bankroll"), "fraction" to r(src.fraction))
        },
        "initialUnits" to r(p.initialUnits),
        "sequence" to Arr(p.sequence.map { n(it) }),
        "line" to Arr(p.initialLine.map { n(it) }),
        "cycleTarget" to p.cycleTargetUnits?.let { r(it) },
        "capToCycleTarget" to Bool(p.capToCycleTarget),
        "maxUnits" to p.maxUnits?.let { r(it) },
        "capPolicy" to s(p.capPolicy.name),
        "maxBankrollFraction" to p.maxBankrollFraction?.let { r(it) },
        "resetWhenSequenceCompleted" to Bool(p.resetWhenSequenceCompleted),
        "rules" to Arr(p.rules.map { obj("when" to condition(it.condition), "do" to Arr(it.actions.map { a -> action(a) })) }),
    )

    private fun condition(c: Condition): JsonValue = when (c) {
        Condition.Always -> obj("type" to s("always"))
        is Condition.OnOutcome -> obj("type" to s("outcome"), "outcome" to s(c.outcome.name), "minStreak" to n(c.minStreak.toLong()))
        is Condition.CycleNetAtLeast -> obj("type" to s("cycleNetAtLeast"), "units" to r(c.units))
        is Condition.SequenceIndexAtLeast -> obj("type" to s("sequenceIndexAtLeast"), "index" to n(c.index.toLong()))
        is Condition.UnitsAtLeast -> obj("type" to s("unitsAtLeast"), "units" to r(c.units))
        is Condition.All -> obj("type" to s("all"), "conditions" to Arr(c.conditions.map { condition(it) }))
    }

    private fun action(a: Action): JsonValue = when (a) {
        is Action.SetUnits -> obj("type" to s("setUnits"), "units" to r(a.units))
        is Action.AddUnits -> obj("type" to s("addUnits"), "units" to r(a.units))
        is Action.MultiplyUnits -> obj("type" to s("multiplyUnits"), "factor" to r(a.factor))
        is Action.ClampMinUnits -> obj("type" to s("clampMinUnits"), "units" to r(a.units))
        is Action.AdvanceSequence -> obj("type" to s("advance"), "steps" to n(a.steps.toLong()))
        is Action.RetreatSequence -> obj("type" to s("retreat"), "steps" to n(a.steps.toLong()))
        Action.LineCrossEnds -> obj("type" to s("lineCrossEnds"))
        Action.LineAppendStake -> obj("type" to s("lineAppendStake"))
        is Action.SwitchDistribution -> obj("type" to s("switchDistribution"), "index" to a.index?.let { n(it.toLong()) })
        Action.ResetCycle -> obj("type" to s("resetCycle"))
        Action.ResetStreaks -> obj("type" to s("resetStreaks"))
        Action.StopSession -> obj("type" to s("stopSession"))
    }

    private fun session(x: SessionRules) = obj(
        "initialBankroll" to m(x.initialBankroll), "baseUnit" to m(x.baseUnit), "stakeStep" to m(x.stakeStep),
        "targetProfit" to x.targetProfit?.let { m(it) }, "stopLoss" to x.stopLoss?.let { m(it) },
        "maxSpins" to x.maxSpins?.let { n(it) }, "maxRounds" to x.maxRounds?.let { n(it) },
        "limits" to obj(
            "minPerSpot" to m(x.limits.minPerSpot), "maxInsidePerSpot" to x.limits.maxInsidePerSpot?.let { m(it) },
            "maxOutsidePerSpot" to x.limits.maxOutsidePerSpot?.let { m(it) }, "maxTotalPerSpin" to x.limits.maxTotalPerSpin?.let { m(it) },
        ),
        "onTableLimit" to s(x.onTableLimit.name), "onInsufficientCapital" to s(x.onInsufficientCapital.name),
    )

    // ---------- Lectura ----------
    private class Ctx(val path: String) {
        fun fail(msg: String): Nothing = throw StrategyFormatException("$path: $msg")
    }

    private fun Obj.at(key: String, path: String): JsonValue = fields[key] ?: throw StrategyFormatException("$path.$key: falta el campo")
    private fun Obj.opt(key: String): JsonValue? = fields[key]?.takeIf { it != JsonValue.Null }
    private fun JsonValue.obj(path: String) = this as? Obj ?: throw StrategyFormatException("$path: se esperaba un objeto")
    private fun JsonValue.arr(path: String) = (this as? Arr ?: throw StrategyFormatException("$path: se esperaba una lista")).items
    private fun JsonValue.str(path: String) = (this as? Str ?: throw StrategyFormatException("$path: se esperaba texto")).value
    private fun JsonValue.bool(path: String) = (this as? Bool ?: throw StrategyFormatException("$path: se esperaba verdadero/falso")).value
    private fun JsonValue.long(path: String): Long {
        val t = (this as? Num ?: throw StrategyFormatException("$path: se esperaba un número")).text
        return t.toLongOrNull() ?: throw StrategyFormatException("$path: se esperaba un entero")
    }
    private fun JsonValue.int(path: String): Int = long(path).let { if (it in Int.MIN_VALUE..Int.MAX_VALUE) it.toInt() else throw StrategyFormatException("$path: entero fuera de rango") }
    private fun JsonValue.rational(path: String): Rational = try { Rational.parse(str(path)) } catch (e: NumberFormatException) { throw StrategyFormatException("$path: fracción inválida") } catch (e: ArithmeticException) { throw StrategyFormatException("$path: fracción inválida") }
    private fun JsonValue.money(path: String): Money = try { Money.parse(str(path)) } catch (e: NumberFormatException) { throw StrategyFormatException("$path: importe inválido") } catch (e: ArithmeticException) { throw StrategyFormatException("$path: importe no representable") }
    private inline fun <reified E : Enum<E>> JsonValue.enum(path: String): E {
        val t = str(path)
        return enumValues<E>().firstOrNull { it.name == t } ?: throw StrategyFormatException("$path: valor desconocido \"$t\"")
    }
    private fun JsonValue.text(path: String, max: Int = 4000): String = str(path).also { if (it.length > max) throw StrategyFormatException("$path: texto demasiado largo") }

    /** Decodifica y valida una estrategia. [trusted] solo para la biblioteca interna: conserva la verificación declarada. */
    public fun decode(text: String, trusted: Boolean = false): StrategyDefinition {
        val root = try { Json.parse(text) } catch (e: JsonException) { throw StrategyFormatException("JSON inválido: ${e.message}") }
        return fromJson(root, "$", trusted)
    }

    public fun decodeAll(text: String): List<StrategyDefinition> {
        val root = try { Json.parse(text) } catch (e: JsonException) { throw StrategyFormatException("JSON inválido: ${e.message}") }
        val o = root.obj("$")
        return when (o.at("format", "$").str("$.format")) {
            FORMAT -> listOf(fromJson(o, "$", false))
            "$FORMAT-collection" -> o.at("strategies", "$").arr("$.strategies").also { if (it.size > 500) throw StrategyFormatException("Demasiadas estrategias") }
                .mapIndexed { i, v -> fromJson(v, "$.strategies[$i]", false) }
            else -> throw StrategyFormatException("$.format: formato desconocido")
        }
    }

    public fun fromJson(v: JsonValue, path: String, trusted: Boolean): StrategyDefinition {
        val o = v.obj(path)
        if (o.at("format", path).str("$path.format") != FORMAT) throw StrategyFormatException("$path.format: no es una estrategia")
        val version = o.at("version", path).int("$path.version")
        if (version != VERSION) throw StrategyFormatException("$path.version: versión $version no admitida")
        val dists = o.at("distributions", path).arr("$path.distributions").mapIndexed { i, dv -> distribution(dv, "$path.distributions[$i]", trusted) }
        val card = o.opt("card")?.obj("$path.card")
        fun cardText(k: String) = card?.opt(k)?.text("$path.card.$k") ?: ""
        val declaredCategory = o.at("category", path).enum<LibraryCategory>("$path.category")
        val st = StrategyDefinition(
            id = o.at("id", path).text("$path.id", 120),
            name = o.at("name", path).text("$path.name", 200),
            category = if (trusted) declaredCategory else LibraryCategory.USER_CREATED,
            description = o.opt("description")?.text("$path.description") ?: "",
            distributions = dists,
            progression = progression(o.at("progression", path), "$path.progression"),
            session = session(o.at("session", path), "$path.session"),
            origin = cardText("origin"),
            rulesText = card?.opt("rules")?.arr("$path.card.rules")?.mapIndexed { i, t -> t.text("$path.card.rules[$i]") } ?: emptyList(),
            onWin = cardText("onWin"), onLoss = cardText("onLoss"),
            onPush = card?.opt("onPush")?.text("$path.card.onPush") ?: "Sin cambios.",
            onHeld = cardText("onHeld").ifEmpty { StrategyDefinition.DEFAULT_ON_HELD },
            resetConditions = cardText("reset"),
            verification = if (trusted) (card?.opt("verification")?.enum<Verification>("$path.card.verification") ?: Verification.USER) else Verification.USER,
            references = card?.opt("references")?.arr("$path.card.references")?.mapIndexed { i, t -> t.text("$path.card.references[$i]") } ?: emptyList(),
            notes = cardText("notes"),
        )
        val errors = st.validate()
        if (errors.isNotEmpty()) throw StrategyFormatException("$path: ${errors.joinToString("; ")}")
        return st
    }

    private fun distribution(v: JsonValue, path: String, trusted: Boolean): ChipDistribution {
        val o = v.obj(path)
        val wheel = o.at("wheel", path).enum<WheelKind>("$path.wheel")
        val catalog = BetCatalog.of(wheel)
        val legs = o.at("legs", path).arr("$path.legs").also { if (it.isEmpty() || it.size > 200) throw StrategyFormatException("$path.legs: cantidad inválida") }
            .mapIndexed { i, lv ->
                val lo = lv.obj("$path.legs[$i]")
                val spot = lo.at("spot", "$path.legs[$i]").str("$path.legs[$i].spot")
                if (runCatching { catalog.require(spot) }.isFailure) throw StrategyFormatException("$path.legs[$i].spot: posición no reglamentaria \"$spot\"")
                val units = lo.at("units", "$path.legs[$i]").long("$path.legs[$i].units")
                if (units !in 1..1_000_000) throw StrategyFormatException("$path.legs[$i].units: fuera de rango")
                DistributionLeg(spot, units)
            }
        if (legs.map { it.spotId }.toSet().size != legs.size) throw StrategyFormatException("$path.legs: posiciones repetidas")
        val coverage = legs.flatMap { catalog.require(it.spotId).pockets }.toSet().size
        val category = if (trusted) (o.opt("category")?.enum<LibraryCategory>("$path.category") ?: LibraryCategory.CHIP_DISTRIBUTION) else LibraryCategory.USER_CREATED
        return ChipDistribution(
            o.at("id", path).text("$path.id", 120), o.at("name", path).text("$path.name", 200), category,
            o.opt("description")?.text("$path.description") ?: "", wheel, legs, coverage, o.opt("notes")?.text("$path.notes") ?: "",
        )
    }

    private fun progression(v: JsonValue, path: String): ProgressionProgram {
        val o = v.obj(path)
        val stakeO = o.at("stake", path).obj("$path.stake")
        val source = when (val t = stakeO.at("type", "$path.stake").str("$path.stake.type")) {
            "units" -> StakeSource.Units
            "sequence" -> StakeSource.Sequence
            "line" -> StakeSource.LineEnds
            "recovery" -> StakeSource.Recovery
            "bankroll" -> StakeSource.BankrollFraction(stakeO.at("fraction", "$path.stake").rational("$path.stake.fraction"))
            else -> throw StrategyFormatException("$path.stake.type: tipo desconocido \"$t\"")
        }
        fun longs(k: String) = o.opt(k)?.arr("$path.$k")?.also { if (it.size > ProgressionProgram.MAX_SEQUENCE) throw StrategyFormatException("$path.$k: demasiado larga") }
            ?.mapIndexed { i, x -> x.long("$path.$k[$i]") } ?: emptyList()
        val rules = o.opt("rules")?.arr("$path.rules")?.also { if (it.size > ProgressionProgram.MAX_RULES) throw StrategyFormatException("$path.rules: demasiadas reglas") }
            ?.mapIndexed { i, rv ->
                val ro = rv.obj("$path.rules[$i]")
                val acts = ro.at("do", "$path.rules[$i]").arr("$path.rules[$i].do")
                if (acts.size > ProgressionProgram.MAX_ACTIONS) throw StrategyFormatException("$path.rules[$i].do: demasiadas acciones")
                ProgressionRule(condition(ro.at("when", "$path.rules[$i]"), "$path.rules[$i].when", 0), acts.mapIndexed { j, a -> action(a, "$path.rules[$i].do[$j]") })
            } ?: emptyList()
        return ProgressionProgram(
            stakeSource = source,
            initialUnits = o.opt("initialUnits")?.rational("$path.initialUnits") ?: Rational.ONE,
            sequence = longs("sequence"),
            initialLine = longs("line"),
            rules = rules,
            cycleTargetUnits = o.opt("cycleTarget")?.rational("$path.cycleTarget"),
            capToCycleTarget = o.opt("capToCycleTarget")?.bool("$path.capToCycleTarget") ?: false,
            maxUnits = o.opt("maxUnits")?.rational("$path.maxUnits"),
            capPolicy = o.opt("capPolicy")?.enum<CapPolicy>("$path.capPolicy") ?: CapPolicy.RESET_CYCLE,
            maxBankrollFraction = o.opt("maxBankrollFraction")?.rational("$path.maxBankrollFraction"),
            resetWhenSequenceCompleted = o.opt("resetWhenSequenceCompleted")?.bool("$path.resetWhenSequenceCompleted") ?: true,
        )
    }

    private fun condition(v: JsonValue, path: String, depth: Int): Condition {
        if (depth > 4) throw StrategyFormatException("$path: condiciones demasiado anidadas")
        val o = v.obj(path)
        return when (val t = o.at("type", path).str("$path.type")) {
            "always" -> Condition.Always
            "outcome" -> Condition.OnOutcome(o.at("outcome", path).enum<RoundOutcome>("$path.outcome"), o.opt("minStreak")?.int("$path.minStreak") ?: 1)
            "cycleNetAtLeast" -> Condition.CycleNetAtLeast(o.at("units", path).rational("$path.units"))
            "sequenceIndexAtLeast" -> Condition.SequenceIndexAtLeast(o.at("index", path).int("$path.index"))
            "unitsAtLeast" -> Condition.UnitsAtLeast(o.at("units", path).rational("$path.units"))
            "all" -> Condition.All(o.at("conditions", path).arr("$path.conditions").also { if (it.size > 8) throw StrategyFormatException("$path.conditions: demasiadas") }
                .mapIndexed { i, c -> condition(c, "$path.conditions[$i]", depth + 1) })
            else -> throw StrategyFormatException("$path.type: condición desconocida \"$t\"")
        }
    }

    private fun action(v: JsonValue, path: String): Action {
        val o = v.obj(path)
        return when (val t = o.at("type", path).str("$path.type")) {
            "setUnits" -> Action.SetUnits(o.at("units", path).rational("$path.units"))
            "addUnits" -> Action.AddUnits(o.at("units", path).rational("$path.units"))
            "multiplyUnits" -> Action.MultiplyUnits(o.at("factor", path).rational("$path.factor"))
            "clampMinUnits" -> Action.ClampMinUnits(o.at("units", path).rational("$path.units"))
            "advance" -> Action.AdvanceSequence(o.opt("steps")?.int("$path.steps") ?: 1)
            "retreat" -> Action.RetreatSequence(o.opt("steps")?.int("$path.steps") ?: 1)
            "lineCrossEnds" -> Action.LineCrossEnds
            "lineAppendStake" -> Action.LineAppendStake
            "switchDistribution" -> Action.SwitchDistribution(o.opt("index")?.int("$path.index"))
            "resetCycle" -> Action.ResetCycle
            "resetStreaks" -> Action.ResetStreaks
            "stopSession" -> Action.StopSession
            else -> throw StrategyFormatException("$path.type: acción desconocida \"$t\"")
        }
    }

    private fun session(v: JsonValue, path: String): SessionRules {
        val o = v.obj(path)
        val l = o.opt("limits")?.obj("$path.limits")
        return SessionRules(
            initialBankroll = o.at("initialBankroll", path).money("$path.initialBankroll"),
            baseUnit = o.at("baseUnit", path).money("$path.baseUnit"),
            stakeStep = o.at("stakeStep", path).money("$path.stakeStep"),
            targetProfit = o.opt("targetProfit")?.money("$path.targetProfit"),
            stopLoss = o.opt("stopLoss")?.money("$path.stopLoss"),
            maxSpins = o.opt("maxSpins")?.long("$path.maxSpins"),
            maxRounds = o.opt("maxRounds")?.long("$path.maxRounds"),
            limits = TableLimits(
                minPerSpot = l?.opt("minPerSpot")?.money("$path.limits.minPerSpot") ?: Money.ZERO,
                maxInsidePerSpot = l?.opt("maxInsidePerSpot")?.money("$path.limits.maxInsidePerSpot"),
                maxOutsidePerSpot = l?.opt("maxOutsidePerSpot")?.money("$path.limits.maxOutsidePerSpot"),
                maxTotalPerSpin = l?.opt("maxTotalPerSpin")?.money("$path.limits.maxTotalPerSpin"),
            ),
            onTableLimit = o.opt("onTableLimit")?.enum<TableLimitPolicy>("$path.onTableLimit") ?: TableLimitPolicy.STOP,
            onInsufficientCapital = o.opt("onInsufficientCapital")?.enum<CapitalPolicy>("$path.onInsufficientCapital") ?: CapitalPolicy.STOP,
        )
    }
}
