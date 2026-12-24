package com.castrolabs.kbrl.simulation.research

import com.castrolabs.kbrl.roulette.Pocket
import com.castrolabs.kbrl.roulette.PocketColor
import com.castrolabs.kbrl.roulette.WheelKind
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.statistics.Inference
import com.castrolabs.kbrl.statistics.Interval
import com.castrolabs.kbrl.statistics.RunLengthHistogram
import com.castrolabs.kbrl.statistics.SpecialFunctions
import kotlin.math.exp

import kotlin.math.pow
import kotlin.math.sqrt

/** Procedencia de unos datos: los históricos y los simulados nunca se mezclan sin indicarlo (sección 20). */
public enum class DataOrigin(public val displayName: String) {
    HISTORICAL("Histórico"),
    SIMULATED("Simulado"),
    MANUAL("Introducido a mano"),
}

public data class Category(val id: String, val label: String, val pockets: List<Pocket>)

/** Partición del cilindro en categorías (cada casilla pertenece a exactamente una). */
public data class CategoryGroup(val id: String, val label: String, val categories: List<Category>)

/** Agrupaciones habituales: color, paridad, mitades, docenas, columnas y sectores del cilindro. */
public object WheelCategories {
    public fun groups(wheel: WheelKind): List<CategoryGroup> = listOfNotNull(
        color(wheel), parity(wheel), halves(wheel), dozens(wheel), columns(wheel), classicSectors(wheel), sixths(wheel),
    )

    private fun zeros(wheel: WheelKind) = Category("zero", if (wheel.zeroPockets.size > 1) "Ceros (0, 00)" else "Cero", wheel.zeroPockets)

    private fun numbers(wheel: WheelKind, f: (Int) -> Boolean) = wheel.pockets.filter { p -> p.number?.let(f) == true }

    public fun color(wheel: WheelKind): CategoryGroup = CategoryGroup(
        "color", "Color",
        listOf(
            Category("red", "Rojo", wheel.pockets.filter { it.color == PocketColor.RED }),
            Category("black", "Negro", wheel.pockets.filter { it.color == PocketColor.BLACK }),
            Category("green", "Verde", wheel.pockets.filter { it.color == PocketColor.GREEN }),
        ),
    )

    public fun parity(wheel: WheelKind): CategoryGroup = CategoryGroup(
        "parity", "Par / impar",
        listOf(Category("even", "Par", numbers(wheel) { it % 2 == 0 }), Category("odd", "Impar", numbers(wheel) { it % 2 == 1 }), zeros(wheel)),
    )

    public fun halves(wheel: WheelKind): CategoryGroup = CategoryGroup(
        "half", "Falta / pasa",
        listOf(Category("low", "1-18", numbers(wheel) { it <= 18 }), Category("high", "19-36", numbers(wheel) { it >= 19 }), zeros(wheel)),
    )

    public fun dozens(wheel: WheelKind): CategoryGroup = CategoryGroup(
        "dozen", "Docenas",
        (0..2).map { d -> Category("d${d + 1}", "${d + 1}.ª docena", numbers(wheel) { (it - 1) / 12 == d }) } + zeros(wheel),
    )

    public fun columns(wheel: WheelKind): CategoryGroup = CategoryGroup(
        "column", "Columnas",
        (0..2).map { c -> Category("c${c + 1}", "${c + 1}.ª columna", numbers(wheel) { (it - 1) % 3 == c }) } + zeros(wheel),
    )

    /** Voisins du Zéro, Tiers du Cylindre y Orphelins: solo en el cilindro de un cero. */
    public fun classicSectors(wheel: WheelKind): CategoryGroup? {
        if (wheel != WheelKind.SINGLE_ZERO) return null
        val voisins = wheel.arc(Pocket.of(22), Pocket.of(25))
        val tiers = wheel.arc(Pocket.of(27), Pocket.of(33))
        val orphelins = wheel.physicalOrder.filter { it !in voisins && it !in tiers }
        return CategoryGroup(
            "sector", "Sectores clásicos",
            listOf(Category("voisins", "Voisins du Zéro", voisins), Category("tiers", "Tiers du Cylindre", tiers), Category("orphelins", "Orphelins", orphelins)),
        )
    }

    /** Seis arcos contiguos del cilindro, empezando en el cero. */
    public fun sixths(wheel: WheelKind): CategoryGroup {
        val order = wheel.physicalOrder
        val cats = ArrayList<Category>()
        var start = 0
        for (k in 0 until 6) {
            val len = order.size / 6 + if (k < order.size % 6) 1 else 0
            val arc = order.subList(start, start + len)
            cats += Category("sixth${k + 1}", "Arco ${k + 1} (${arc.first().label}…${arc.last().label})", arc)
            start += len
        }
        return CategoryGroup("sixth", "Sextos del cilindro", cats)
    }
}

/** Fila de frecuencias: observada, relativa, esperada, intervalo de Wilson y desviación tipificada. */
public data class FrequencyRow(
    val label: String,
    val pockets: List<Pocket>,
    val observed: Long,
    val relative: Double,
    val expectedProbability: Double,
    val expected: Double,
    val interval: Interval?,
    /** (observado − esperado) / desviación binomial. */
    val z: Double,
)

public data class FrequencyTable(
    val id: String,
    val label: String,
    val rows: List<FrequencyRow>,
    val chiSquare: Inference.ChiSquareResult?,
    /** Menor frecuencia esperada: por debajo de 5 la aproximación χ² no es fiable. */
    val minExpected: Double,
)

/** Retraso de aparición de una casilla o categoría. */
public data class DelayRow(
    val label: String,
    val probability: Double,
    val appearances: Long,
    /** Tiradas desde la última aparición (0 = salió en la última). Si nunca salió, el total de tiradas. */
    val currentDelay: Long,
    /** Mayor tramo sin aparecer (incluido el inicial y el actual). */
    val maxGap: Long,
    val expectedGap: Double,
    /** Probabilidad de un retraso igual o mayor que el actual si la rueda es la del modelo: (1 − p)^retraso. */
    val pAtLeastCurrent: Double,
)

/** Rachas de un atributo binario (A/B); las casillas que no son ni A ni B (p. ej. el cero) cortan la racha. */
public data class RunAnalysis(
    val label: String,
    val nameA: String,
    val nameB: String,
    val runsA: RunLengthHistogram,
    val runsB: RunLengthHistogram,
    val probabilityA: Double,
    val probabilityB: Double,
    /** Prueba de rachas de Wald–Wolfowitz sobre la subsecuencia sin cortes. */
    val runsObserved: Long,
    val runsExpected: Double,
    val z: Double,
    val pValue: Double,
    /** Probabilidad aproximada (Poisson) de ver al menos una racha tan larga como la máxima observada. */
    val pLongestA: Double,
    val pLongestB: Double,
)

public data class TransitionMatrix(
    val label: String,
    val categories: List<String>,
    /** counts[i][j]: veces que a la categoría i le siguió la j. */
    val counts: List<LongArray>,
    /** Prueba χ² de independencia (tabla de contingencia de pares consecutivos). */
    val chiSquare: Inference.ChiSquareResult?,
)

public data class Autocorrelation(
    val label: String,
    /** r(1), r(2), …: autocorrelaciones del indicador. */
    val values: DoubleArray,
    /** Banda aproximada del 95 % bajo independencia: ±1,96/√n. */
    val band: Double,
    val ljungBox: Inference.ChiSquareResult,
)

public data class BiasCandidate(
    val pocket: Pocket,
    val explorationCount: Long,
    val explorationZ: Double,
    val validationCount: Long,
    val validationExpected: Double,
    val validationZ: Double,
    /** p unilateral (exceso de apariciones) en el tramo de validación, aproximación normal con corrección de continuidad. */
    val validationP: Double,
    val significant: Boolean,
)

/** Estudio de sesgo con división cronológica: se eligen candidatos en exploración y se contrastan en validación. */
public data class BiasStudy(
    val explorationSize: Int,
    val validationSize: Int,
    val candidates: List<BiasCandidate>,
    val alpha: Double,
    /** α corregido por Bonferroni según el número de candidatos contrastados. */
    val correctedAlpha: Double,
    /** Menor p (sin corregir) entre todas las casillas en el tramo de exploración. */
    val explorationMinP: Double,
    /** Probabilidad de encontrar al menos una casilla con p < α en exploración aunque la rueda sea equilibrada. */
    val chanceOfFalsePositive: Double,
    /** Tiradas necesarias para detectar en una casilla un exceso relativo dado (potencia 80 %, α corregido). */
    val requiredSpins: List<Pair<Double, Long>>,
    val conclusion: String,
)

/** Comparación de dos distribuciones de frecuencias (tramos o conjuntos de datos): χ² de homogeneidad. */
public data class DistributionComparison(val labelA: String, val labelB: String, val sizeA: Int, val sizeB: Int, val chiSquare: Inference.ChiSquareResult?, val group: String)

/**
 * Análisis de una secuencia de tiradas. Las probabilidades esperadas vienen del [model] (rueda equilibrada por
 * defecto, o un perfil experimental). Nada de lo calculado aquí predice la tirada siguiente.
 */
public class SequenceAnalysis(
    public val wheel: WheelKind,
    pockets: List<Pocket>,
    public val model: WheelProbabilities = WheelProbabilities.balanced(wheel),
    public val origin: DataOrigin = DataOrigin.HISTORICAL,
) {
    init {
        require(model.wheel == wheel) { "El modelo no corresponde al cilindro" }
        require(pockets.all { wheel.contains(it) }) { "La secuencia contiene casillas que no existen en este cilindro" }
    }

    /** Secuencia compacta (índice de casilla por tirada). */
    private val seq: ByteArray = ByteArray(pockets.size) { pockets[it].index.toByte() }
    public val size: Int get() = seq.size
    public fun pocketAt(i: Int): Pocket = Pocket(seq[i].toInt())

    private val prob = DoubleArray(Pocket.DOUBLE_ZERO_INDEX + 1).also { a -> for (p in wheel.pockets) a[p.index] = model.probability(p).toDouble() }
    public val counts: LongArray = LongArray(Pocket.DOUBLE_ZERO_INDEX + 1).also { c -> for (b in seq) c[b.toInt()]++ }

    private fun probOf(pockets: List<Pocket>) = pockets.sumOf { prob[it.index] }

    private fun table(id: String, label: String, items: List<Pair<String, List<Pocket>>>, from: Int = 0, until: Int = size): FrequencyTable {
        val n = (until - from).toLong()
        val c = if (from == 0 && until == size) counts else LongArray(counts.size).also { a -> for (i in from until until) a[seq[i].toInt()]++ }
        val rows = items.map { (lab, ps) ->
            val o = ps.sumOf { c[it.index] }
            val p = probOf(ps)
            val e = n * p
            val sd = sqrt(n * p * (1 - p))
            FrequencyRow(lab, ps, o, if (n > 0) o.toDouble() / n else 0.0, p, e, if (n > 0) Inference.wilson(o, n) else null, if (sd > 0) (o - e) / sd else 0.0)
        }
        val usable = rows.filter { it.expectedProbability > 0 }
        val chi = if (n > 0 && usable.size >= 2) {
            val total = usable.sumOf { it.expectedProbability }
            Inference.chiSquareGoodnessOfFit(LongArray(usable.size) { usable[it].observed }, DoubleArray(usable.size) { usable[it].expectedProbability / total })
        } else null
        return FrequencyTable(id, label, rows, chi, rows.minOfOrNull { it.expected } ?: 0.0)
    }

    /** Frecuencia absoluta, relativa y esperada por casilla (orden del paño). */
    public fun pocketFrequencies(from: Int = 0, until: Int = size): FrequencyTable =
        table("pocket", "Por número", wheel.pockets.map { it.label to listOf(it) }, from, until)

    /** Frecuencias por color, paridad, mitades, docenas, columnas y sectores. */
    public fun groupFrequencies(from: Int = 0, until: Int = size): List<FrequencyTable> =
        WheelCategories.groups(wheel).map { g -> table(g.id, g.label, g.categories.map { it.label to it.pockets }, from, until) }

    private fun delay(label: String, member: BooleanArray, p: Double): DelayRow {
        var last = -1
        var maxGap = 0L
        var appearances = 0L
        for (i in seq.indices) if (member[seq[i].toInt()]) {
            maxGap = maxOf(maxGap, (i - last - 1).toLong())
            last = i
            appearances++
        }
        val current = (size - 1 - last).toLong()
        maxGap = maxOf(maxGap, current)
        return DelayRow(label, p, appearances, current, maxGap, if (p > 0) 1 / p else Double.POSITIVE_INFINITY, if (p >= 1) 0.0 else (1 - p).pow(current.toDouble()))
    }

    private fun membership(ps: List<Pocket>) = BooleanArray(counts.size).also { m -> for (p in ps) m[p.index] = true }

    /** Retrasos de aparición por casilla. */
    public fun pocketDelays(): List<DelayRow> = wheel.pockets.map { delay(it.label, membership(listOf(it)), prob[it.index]) }

    /** Retrasos de aparición por categorías (docenas, columnas, colores…). */
    public fun groupDelays(group: CategoryGroup): List<DelayRow> = group.categories.map { delay(it.label, membership(it.pockets), probOf(it.pockets)) }

    /** Rachas de un atributo binario; [classify] devuelve 1 (A), −1 (B) o 0 (corta la racha). */
    public fun runs(label: String, nameA: String, nameB: String, classify: (Pocket) -> Int, pA: Double, pB: Double): RunAnalysis {
        val ha = RunLengthHistogram()
        val hb = RunLengthHistogram()
        var cur = 0
        var len = 0
        fun flush() { if (len > 0) { if (cur > 0) ha.add(len) else hb.add(len) }; len = 0 }
        // Wald–Wolfowitz sobre la subsecuencia sin cortes
        var n1 = 0L; var n2 = 0L; var wwRuns = 0L; var prevWw = 0
        for (b in seq) {
            val k = classify(Pocket(b.toInt()))
            if (k == 0) { flush(); cur = 0; continue }
            if (k == cur) len++ else { flush(); cur = k; len = 1 }
            if (k > 0) n1++ else n2++
            if (k != prevWw) { wwRuns++; prevWw = k }
        }
        flush()
        val n = (n1 + n2).toDouble()
        val (expected, z) = if (n1 > 0 && n2 > 0 && n > 1) {
            val e = 2.0 * n1 * n2 / n + 1
            val v = 2.0 * n1 * n2 * (2.0 * n1 * n2 - n) / (n * n * (n - 1))
            e to if (v > 0) (wwRuns - e) / sqrt(v) else 0.0
        } else Double.NaN to Double.NaN
        val pValue = if (z.isNaN()) Double.NaN else 2 * (1 - SpecialFunctions.normalCdf(kotlin.math.abs(z)))
        return RunAnalysis(label, nameA, nameB, ha, hb, pA, pB, wwRuns, expected, z, pValue, pLongest(ha.longest, pA), pLongest(hb.longest, pB))
    }

    /** P(al menos una racha ≥ L en n tiradas) ≈ 1 − exp(−p^L·((n − L)(1 − p) + 1)). */
    private fun pLongest(longest: Int, p: Double): Double {
        if (longest <= 0 || p <= 0) return 1.0
        if (longest > size) return 0.0
        val lambda = p.pow(longest) * ((size - longest) * (1 - p) + 1)
        return 1 - exp(-lambda)
    }

    private fun binary(group: CategoryGroup, a: String, b: String): RunAnalysis {
        val ca = group.categories.first { it.id == a }
        val cb = group.categories.first { it.id == b }
        val ma = membership(ca.pockets)
        val mb = membership(cb.pockets)
        return runs(group.label, ca.label, cb.label, { p -> if (ma[p.index]) 1 else if (mb[p.index]) -1 else 0 }, probOf(ca.pockets), probOf(cb.pockets))
    }

    /** Rachas de color, paridad y mitades (el cero corta la racha). */
    public fun standardRuns(): List<RunAnalysis> = listOf(
        binary(WheelCategories.color(wheel), "red", "black"),
        binary(WheelCategories.parity(wheel), "even", "odd"),
        binary(WheelCategories.halves(wheel), "low", "high"),
    )

    /** Matriz de transiciones entre categorías consecutivas y prueba χ² de independencia. */
    public fun transitions(group: CategoryGroup): TransitionMatrix {
        val k = group.categories.size
        val of = IntArray(counts.size) { -1 }.also { a -> group.categories.forEachIndexed { i, c -> for (p in c.pockets) a[p.index] = i } }
        val m = List(k) { LongArray(k) }
        for (i in 1 until size) m[of[seq[i - 1].toInt()]][of[seq[i].toInt()]]++
        return TransitionMatrix(group.label, group.categories.map { it.label }, m, contingency(m))
    }

    /** Autocorrelación de indicadores (rojo, par, pasa, docena 1) hasta [maxLag] y prueba de Ljung–Box. */
    public fun autocorrelations(maxLag: Int = 20): List<Autocorrelation> {
        if (size < 8) return emptyList()
        val h = minOf(maxLag, size / 4).coerceAtLeast(1)
        val indicators = listOf(
            "Rojo" to WheelCategories.color(wheel).categories[0].pockets,
            "Par" to WheelCategories.parity(wheel).categories[0].pockets,
            "Pasa (19-36)" to WheelCategories.halves(wheel).categories[1].pockets,
            "1.ª docena" to WheelCategories.dozens(wheel).categories[0].pockets,
        )
        return indicators.mapNotNull { (label, ps) ->
            val m = membership(ps)
            val x = DoubleArray(size) { if (m[seq[it].toInt()]) 1.0 else 0.0 }
            val mean = x.average()
            var denom = 0.0
            for (v in x) denom += (v - mean) * (v - mean)
            if (denom == 0.0) return@mapNotNull null
            val r = DoubleArray(h) { k ->
                val lag = k + 1
                var s = 0.0
                for (t in 0 until size - lag) s += (x[t] - mean) * (x[t + lag] - mean)
                s / denom
            }
            var q = 0.0
            for (k in r.indices) q += r[k] * r[k] / (size - k - 1)
            q *= size.toDouble() * (size + 2)
            Autocorrelation(label, r, 1.96 / sqrt(size.toDouble()), Inference.ChiSquareResult(q, h, SpecialFunctions.chiSquareSurvival(q, h)))
        }
    }

    /** Compara la distribución de dos tramos cronológicos (antes y después de [split]). */
    public fun compareSegments(split: Int, group: CategoryGroup? = null): DistributionComparison {
        require(split in 1 until size) { "El punto de corte debe dejar datos en ambos tramos" }
        val cats = group?.categories?.map { it.pockets } ?: wheel.pockets.map { listOf(it) }
        val of = IntArray(counts.size) { -1 }.also { a -> cats.forEachIndexed { i, ps -> for (p in ps) a[p.index] = i } }
        val t = List(2) { LongArray(cats.size) }
        for (i in seq.indices) t[if (i < split) 0 else 1][of[seq[i].toInt()]]++
        return DistributionComparison("Tiradas 1–$split", "Tiradas ${split + 1}–$size", split, size - split, contingency(t), group?.label ?: "Por número")
    }

    /**
     * Estudio de sesgo: la primera parte ([explorationFraction]) se usa solo para elegir las [candidates] casillas
     * más frecuentes; la validación contrasta únicamente esas casillas en los datos posteriores, con α corregido.
     */
    public fun biasStudy(explorationFraction: Double = 0.5, candidates: Int = 3, alpha: Double = 0.05): BiasStudy {
        require(explorationFraction > 0 && explorationFraction < 1) { "La fracción de exploración debe estar entre 0 y 1" }
        require(candidates in 1..wheel.size)
        val split = (size * explorationFraction).toInt()
        require(split >= 1 && size - split >= 1) { "No hay datos suficientes para dividir en exploración y validación" }
        val exp = pocketFrequencies(0, split)
        val ranked = exp.rows.sortedByDescending { it.z }
        val chosen = ranked.take(candidates)
        val validation = pocketFrequencies(split, size).rows.associateBy { it.label }
        val corrected = alpha / candidates
        val nv = (size - split).toDouble()
        val list = chosen.map { e ->
            val v = validation.getValue(e.label)
            val p = v.expectedProbability
            val sd = sqrt(nv * p * (1 - p))
            val zc = if (sd > 0) (v.observed - v.expected - 0.5) / sd else 0.0
            val pv = 1 - SpecialFunctions.normalCdf(zc)
            BiasCandidate(e.pockets.first(), e.observed, e.z, v.observed, v.expected, v.z, pv, pv < corrected)
        }
        val minP = 1 - SpecialFunctions.normalCdf(ranked.first().z)
        val falsePositive = 1 - (1 - alpha).pow(wheel.size)
        val p0 = 1.0 / wheel.size
        val required = listOf(0.05, 0.1, 0.25, 0.5).map { r -> r to requiredSpins(p0, p0 * (1 + r), alpha / wheel.size) }
        val small = nv * p0 < 50
        val conclusion = when {
            list.any { it.significant } ->
                "Evidencia experimental de exceso en ${list.filter { it.significant }.joinToString { it.pocket.label }} en el tramo de validación " +
                    "(p < ${fmt(corrected)}). No prueba un sesgo físico: repita con datos nuevos e independientes antes de sacar conclusiones."
            small -> "Sin evidencia de sesgo. La validación tiene pocos datos: solo se detectarían sesgos muy grandes."
            else -> "Sin evidencia de sesgo: las casillas más frecuentes en exploración no mantienen un exceso significativo en validación."
        }
        return BiasStudy(split, size - split, list, alpha, corrected, minP, falsePositive, required, conclusion)
    }

    /** Advertencias sobre el tamaño de muestra y la interpretación. */
    public fun warnings(): List<String> = buildList {
        val minExpected = size * wheel.pockets.minOf { prob[it.index] }
        if (size == 0) add("No hay tiradas.")
        else if (minExpected < 5) add("Muestra pequeña: la frecuencia esperada por número es ${fmt(minExpected)} (< 5); las pruebas χ² por número no son fiables.")
        if (size in 1 until 1000) add("Con menos de 1000 tiradas solo pueden detectarse desviaciones muy grandes.")
        if (origin == DataOrigin.SIMULATED) add("Datos simulados: reflejan el modelo de rueda usado, no una rueda real.")
        add("Las frecuencias pasadas no predicen la tirada siguiente: en una rueda equilibrada cada tirada es independiente.")
        add("Al revisar muchas casillas, rachas o pruebas, algunas saldrán «significativas» por azar (comparaciones múltiples).")
    }

    public companion object {
        /** χ² de independencia/homogeneidad sobre una tabla de contingencia (filas y columnas vacías excluidas). */
        public fun contingency(table: List<LongArray>): Inference.ChiSquareResult? {
            val rows = table.filter { r -> r.sum() > 0 }
            if (rows.size < 2) return null
            val cols = rows[0].indices.filter { j -> rows.sumOf { it[j] } > 0 }
            if (cols.size < 2) return null
            val n = rows.sumOf { r -> cols.sumOf { r[it] } }.toDouble()
            val rowTot = rows.map { r -> cols.sumOf { r[it] }.toDouble() }
            val colTot = cols.map { j -> rows.sumOf { it[j] }.toDouble() }
            var stat = 0.0
            for (i in rows.indices) for ((jj, j) in cols.withIndex()) {
                val e = rowTot[i] * colTot[jj] / n
                val d = rows[i][j] - e
                stat += d * d / e
            }
            val df = (rows.size - 1) * (cols.size - 1)
            return Inference.ChiSquareResult(stat, df, SpecialFunctions.chiSquareSurvival(stat, df))
        }

        /** Tamaño de muestra para un contraste unilateral de proporción p0 frente a p1 (potencia 80 %). */
        public fun requiredSpins(p0: Double, p1: Double, alpha: Double, power: Double = 0.8): Long {
            val za = SpecialFunctions.normalQuantile(1 - alpha)
            val zb = SpecialFunctions.normalQuantile(power)
            val num = za * sqrt(p0 * (1 - p0)) + zb * sqrt(p1 * (1 - p1))
            return kotlin.math.ceil((num / (p1 - p0)).pow(2)).toLong()
        }

        private fun fmt(d: Double): String = if (d < 0.001) String.format(java.util.Locale.ROOT, "%.1e", d) else String.format(java.util.Locale.ROOT, "%.4f", d).trimEnd('0').trimEnd('.')

    }
}
