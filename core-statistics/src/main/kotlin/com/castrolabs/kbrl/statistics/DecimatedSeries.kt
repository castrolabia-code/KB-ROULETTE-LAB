package com.castrolabs.kbrl.statistics

/**
 * Serie para gráficos con memoria acotada. Agrupa observaciones consecutivas en bloques de igual anchura y guarda de
 * cada bloque el primero, el último, el mínimo y el máximo; cuando hay demasiados bloques, fusiona los vecinos y
 * duplica la anchura. Así un gráfico de millones de puntos conserva picos y caídas (envolvente mín.–máx.).
 *
 * Solo sirve para dibujar: ninguna estadística se calcula a partir de esta serie (sección 18).
 */
public class DecimatedSeries(public val maxBuckets: Int = 1024) {
    init { require(maxBuckets >= 16 && maxBuckets % 2 == 0) }

    public var count: Long = 0L; private set
    /** Observaciones por bloque (potencia de 2). */
    public var bucketWidth: Long = 1L; private set
    private var size = 0
    private val first = DoubleArray(maxBuckets)
    private val last = DoubleArray(maxBuckets)
    private val lo = DoubleArray(maxBuckets)
    private val hi = DoubleArray(maxBuckets)
    private var inBucket = 0L

    public fun add(x: Double) {
        require(!x.isNaN())
        if (size == 0 || inBucket == bucketWidth) {
            if (size == maxBuckets) compact()
            first[size] = x; last[size] = x; lo[size] = x; hi[size] = x
            size++
            inBucket = 1
        } else {
            val i = size - 1
            last[i] = x
            if (x < lo[i]) lo[i] = x
            if (x > hi[i]) hi[i] = x
            inBucket++
        }
        count++
    }

    private fun compact() {
        val half = size / 2
        for (k in 0 until half) {
            val a = 2 * k
            val b = a + 1
            first[k] = first[a]; last[k] = last[b]
            lo[k] = minOf(lo[a], lo[b]); hi[k] = maxOf(hi[a], hi[b])
        }
        size = half
        bucketWidth *= 2
    }

    /** Bloques actuales. El bloque i abarca las observaciones [i·anchura, min((i+1)·anchura, count)). */
    public fun buckets(): List<Bucket> = List(size) { i ->
        val start = i * bucketWidth
        Bucket(start, minOf(start + bucketWidth, count), first[i], last[i], lo[i], hi[i])
    }

    public data class Bucket(val from: Long, val until: Long, val first: Double, val last: Double, val min: Double, val max: Double)
}

/** Recuento de rachas por longitud (1..[maxLength]; las más largas se agrupan en la última celda). */
public class RunLengthHistogram(public val maxLength: Int = 64) {
    public val counts: LongArray = LongArray(maxLength + 1)
    public var longest: Int = 0; private set

    public fun add(length: Int) {
        if (length <= 0) return
        counts[minOf(length, maxLength)]++
        if (length > longest) longest = length
    }

    /** Añade [times] rachas de longitud [length]; [longestOfThese] es la mayor de ellas (para la celda agrupada). */
    public fun addMany(length: Int, times: Long, longestOfThese: Int = length) {
        if (length <= 0 || times <= 0) return
        counts[minOf(length, maxLength)] += times
        if (longestOfThese > longest) longest = longestOfThese
    }

    public val total: Long get() = counts.sum()
}
