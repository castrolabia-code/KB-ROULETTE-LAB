package com.castrolabs.kbrl.data

/**
 * Modalidad de almacenamiento de un experimento (sección 22). Por defecto [SUMMARY]:
 * nunca se guardan millones de tiradas individuales sin que el usuario lo pida.
 */
public enum class StorageMode(public val displayName: String) {
    SUMMARY("Resumen"),
    SAMPLED("Muestreo"),
    FULL("Registro completo"),
}

/**
 * Metadatos mínimos para reproducir un experimento: misma estrategia, reglas, semilla,
 * versión del motor y del generador ⇒ mismos resultados.
 */
public data class ExperimentDescriptor(
    val id: String,
    val name: String,
    val strategyId: String,
    val rulesId: String,
    val wheelModelName: String,
    val wheelBalanced: Boolean,
    val seed: Long,
    val rngAlgorithm: String,
    val engineVersion: String,
    val spinsPerSession: Long,
    val sessions: Long,
    val storageMode: StorageMode = StorageMode.SUMMARY,
    val createdAtEpochMillis: Long,
    val tags: Set<String> = emptySet(),
) {
    init {
        require(spinsPerSession > 0 && sessions > 0) { "Tiradas y sesiones deben ser positivas" }
    }

    public val totalSpins: Long get() = Math.multiplyExact(spinsPerSession, sessions)
}

/** Estimación del espacio de almacenamiento, informada antes de activar el registro completo. */
public object StorageEstimator {
    /** Bytes por tirada en registro completo: casilla (1) + importe apostado (8) + capital (8) + estado (1). */
    public const val BYTES_PER_SPIN_FULL: Long = 18L

    public fun estimateBytes(mode: StorageMode, totalSpins: Long, sampleEvery: Long = 1000L): Long = when (mode) {
        StorageMode.SUMMARY -> 4_096L
        StorageMode.SAMPLED -> 4_096L + Math.multiplyExact(totalSpins / sampleEvery.coerceAtLeast(1), BYTES_PER_SPIN_FULL)
        StorageMode.FULL -> 4_096L + Math.multiplyExact(totalSpins, BYTES_PER_SPIN_FULL)
    }
}
