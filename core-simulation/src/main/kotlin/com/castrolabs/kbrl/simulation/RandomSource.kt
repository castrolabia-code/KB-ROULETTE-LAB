package com.castrolabs.kbrl.simulation

/**
 * Fuente pseudoaleatoria reproducible. Las implementaciones no deben depender del historial de
 * resultados de la ruleta: los números anteriores nunca modifican las probabilidades futuras.
 */
public interface RandomSource {
    /** Identificador versionado del algoritmo (se guarda con cada experimento). */
    public val algorithmId: String

    public fun nextLong(): Long

    /** Entero uniforme en [0, bound) sin sesgo de módulo (método de Lemire con rechazo). */
    public fun nextInt(bound: Int): Int {
        require(bound > 0) { "bound debe ser positivo" }
        val b = bound.toLong()
        var m = (nextLong() ushr 32) * b
        var low = m and 0xFFFF_FFFFL
        if (low < b) {
            val threshold = ((1L shl 32) - b) % b
            while (low < threshold) {
                m = (nextLong() ushr 32) * b
                low = m and 0xFFFF_FFFFL
            }
        }
        return (m ushr 32).toInt()
    }

    /** Entero uniforme en [0, bound) sin sesgo (rechazo sobre 63 bits). */
    public fun nextLong(bound: Long): Long {
        require(bound > 0) { "bound debe ser positivo" }
        while (true) {
            val u = nextLong() ushr 1
            val r = u % bound
            if (u - r + (bound - 1) >= 0) return r
        }
    }

    /** Real uniforme en [0, 1) con 53 bits de precisión. */
    public fun nextDouble(): Double = (nextLong() ushr 11) * (1.0 / (1L shl 53))
}

/** SplitMix64 (Steele, Lea y Flood, 2014). Se usa para expandir la semilla de 64 bits. */
public class SplitMix64(seed: Long) : RandomSource {
    private var state = seed
    override val algorithmId: String = "splitmix64/v1"

    override fun nextLong(): Long {
        state += GOLDEN_GAMMA
        var z = state
        z = (z xor (z ushr 30)) * MIX_1
        z = (z xor (z ushr 27)) * MIX_2
        return z xor (z ushr 31)
    }

    private companion object {
        val GOLDEN_GAMMA = 0x9E3779B97F4A7C15uL.toLong()
        val MIX_1 = 0xBF58476D1CE4E5B9uL.toLong()
        val MIX_2 = 0x94D049BB133111EBuL.toLong()
    }
}

/**
 * xoshiro256** 1.0 (Blackman y Vigna, 2018). Periodo 2²⁵⁶ − 1, supera las baterías BigCrush y PractRand
 * según sus autores. Estado inicial derivado de una semilla de 64 bits mediante [SplitMix64], como
 * recomiendan los autores. El estado es exportable para reanudar experimentos.
 */
public class Xoshiro256StarStar private constructor(private val s: LongArray) : RandomSource {

    public constructor(seed: Long) : this(SplitMix64(seed).let { sm -> LongArray(4) { sm.nextLong() } })

    init {
        require(s.size == 4 && s.any { it != 0L }) { "Estado inválido (no puede ser todo ceros)" }
    }

    override val algorithmId: String = ALGORITHM_ID

    override fun nextLong(): Long {
        val result = java.lang.Long.rotateLeft(s[1] * 5, 7) * 9
        val t = s[1] shl 17
        s[2] = s[2] xor s[0]
        s[3] = s[3] xor s[1]
        s[1] = s[1] xor s[2]
        s[0] = s[0] xor s[3]
        s[2] = s[2] xor t
        s[3] = java.lang.Long.rotateLeft(s[3], 45)
        return result
    }

    /** Copia del estado interno, para guardar puntos de reanudación. */
    public fun snapshot(): LongArray = s.copyOf()

    public companion object {
        public const val ALGORITHM_ID: String = "xoshiro256**-1.0/splitmix64-seed/lemire-bounded/v1"

        public fun restore(state: LongArray): Xoshiro256StarStar = Xoshiro256StarStar(state.copyOf())
    }
}

public object Seeds {
    /** Semilla automática a partir de una fuente criptográfica del sistema. */
    public fun automatic(): Long = java.security.SecureRandom().nextLong()

    /**
     * Semilla de la sesión [index] de un experimento con semilla maestra [master]: finalizador de SplitMix64 sobre
     * master + (index + 1)·φ. Determinista e independiente del orden o del número de hilos (decisión D-032).
     */
    public fun derive(master: Long, index: Long): Long {
        var z = master + (index + 1) * -7046029254386353131L // 0x9E3779B97F4A7C15
        z = (z xor (z ushr 30)) * -4658895280553007687L
        z = (z xor (z ushr 27)) * -7723592293110705685L
        return z xor (z ushr 31)
    }
}
