package com.castrolabs.kbrl.data

/**
 * Modalidad de almacenamiento de un experimento (sección 22). Por defecto [SUMMARY]:
 * nunca se guardan millones de filas individuales sin que el usuario lo pida.
 */
public enum class StorageMode(public val displayName: String, public val description: String) {
    SUMMARY("Resumen", "Parámetros, semilla e indicadores. Ocupa pocos kilobytes."),
    SAMPLED("Muestreo", "Además, una fila de cada N (sesiones, rondas o tiradas)."),
    FULL("Registro completo", "Todas las filas. Puede ocupar mucho: se informa antes del tamaño aproximado."),
}

/** Tipo de experimento reproducible guardado en el historial. */
public enum class ExperimentKind(public val displayName: String, public val rowName: String) {
    MASS_SESSIONS("Sesiones masivas", "sesiones"),
    SESSION("Sesión detallada", "rondas"),
    MASS_SPINS("Tiradas masivas", "tiradas"),
    COMPARISON("Comparación", "sesiones"),
}

/** Un indicador resumido, ya formateado para mostrarse y exportarse sin recalcular. */
public data class SummaryEntry(
    /** Índice de la estrategia en [ExperimentRecord.strategiesJson] (comparaciones), o 0. */
    val group: Int,
    val id: String,
    val label: String,
    val text: String,
    /** Valor numérico (para ordenar, comparar y exportar), si lo hay. */
    val value: Double?,
    val advanced: Boolean = false,
)

/**
 * Experimento guardado: todo lo necesario para repetirlo de forma reproducible (sección 22) y para exportarlo
 * con estrategia, parámetros, semilla, versión del motor y reglas aplicadas (sección 21).
 */
public data class ExperimentRecord(
    val id: String,
    val kind: ExperimentKind,
    val name: String,
    val createdAtEpochMillis: Long,
    val engineVersion: String,
    val rngAlgorithm: String,
    val rulesId: String,
    /** Descripción legible de las reglas aplicadas (cilindro y regla del cero). */
    val rulesDescription: String,
    val seed: Long,
    /** Estrategias en formato kbrl-strategy v1 (vacío en tiradas masivas). */
    val strategiesJson: List<String> = emptyList(),
    /** Distribución del paño en formato LayoutCodec (tiradas masivas). */
    val layout: String? = null,
    val sessions: Long = 0,
    /** Tope de tiradas por sesión, o tiradas totales en tiradas masivas. */
    val spins: Long = 0,
    /** Comparación controlada (misma semilla maestra para todas las estrategias). */
    val controlled: Boolean = true,
    /** Pesos del modelo de rueda (null = rueda equilibrada). */
    val wheelWeights: List<Long>? = null,
    val wheelName: String = "",
    val storageMode: StorageMode = StorageMode.SUMMARY,
    /** Una fila de cada [sampleEvery] en muestreo. */
    val sampleEvery: Long = 1,
    val summary: List<SummaryEntry> = emptyList(),
    val tags: Set<String> = emptySet(),
    val favorite: Boolean = false,
    val notes: String = "",
    /** Huella del resultado (neto total y apostado en micras, filas): permite verificar una repetición. */
    val fingerprint: String = "",
    /** Nombres de las estrategias (para listar y buscar sin decodificar). */
    val strategyNames: List<String> = emptyList(),
) {
    public fun validate(): List<String> = buildList {
        if (id.isBlank()) add("Identificador vacío")
        if (name.isBlank()) add("Nombre vacío")
        if (name.length > MAX_NAME) add("Nombre demasiado largo")
        if (tags.size > MAX_TAGS) add("Demasiadas etiquetas (máximo $MAX_TAGS)")
        if (tags.any { it.isBlank() || it.length > MAX_TAG }) add("Etiqueta vacía o demasiado larga")
        if (sampleEvery < 1) add("Intervalo de muestreo inválido")
        when (kind) {
            ExperimentKind.MASS_SPINS -> { if (layout.isNullOrBlank()) add("Falta la distribución"); if (spins < 1) add("Tiradas inválidas") }
            ExperimentKind.COMPARISON -> { if (strategiesJson.size < 2) add("Una comparación necesita al menos dos estrategias"); if (sessions < 1) add("Sesiones inválidas") }
            ExperimentKind.MASS_SESSIONS -> { if (strategiesJson.size != 1) add("Falta la estrategia"); if (sessions < 1) add("Sesiones inválidas") }
            ExperimentKind.SESSION -> { if (strategiesJson.size != 1) add("Falta la estrategia"); if (spins < 1) add("Tiradas inválidas") }
        }
    }

    /** Filas que genera el registro completo (sesiones, rondas o tiradas; las rondas son como mucho las tiradas). */
    public val fullRows: Long get() = when (kind) {
        ExperimentKind.MASS_SESSIONS -> sessions
        ExperimentKind.COMPARISON -> Math.multiplyExact(sessions, strategiesJson.size.toLong())
        ExperimentKind.SESSION, ExperimentKind.MASS_SPINS -> spins
    }

    public companion object {
        public const val MAX_NAME: Int = 120
        public const val MAX_TAGS: Int = 12
        public const val MAX_TAG: Int = 32

        /** Etiquetas desde texto libre: separadas por comas, sin repetir ni distinguir mayúsculas. */
        public fun parseTags(text: String): Set<String> =
            text.split(',', ';').map { it.trim().take(MAX_TAG) }.filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }.take(MAX_TAGS).toSet()
    }
}

/** Estimación del espacio de almacenamiento, informada antes de activar el registro completo. */
public object StorageEstimator {
    /** Bytes de los metadatos y el resumen. */
    public const val BASE_BYTES: Long = 4_096L

    /** Bytes aproximados por fila guardada (texto CSV comprimido de forma conservadora). */
    public fun bytesPerRow(kind: ExperimentKind): Long = when (kind) {
        ExperimentKind.MASS_SESSIONS, ExperimentKind.COMPARISON -> 40L
        ExperimentKind.SESSION -> 48L
        ExperimentKind.MASS_SPINS -> 8L
    }

    public fun rows(mode: StorageMode, totalRows: Long, sampleEvery: Long): Long = when (mode) {
        StorageMode.SUMMARY -> 0L
        StorageMode.SAMPLED -> (totalRows + sampleEvery.coerceAtLeast(1) - 1) / sampleEvery.coerceAtLeast(1)
        StorageMode.FULL -> totalRows
    }

    public fun estimateBytes(kind: ExperimentKind, mode: StorageMode, totalRows: Long, sampleEvery: Long = 1000L): Long =
        BASE_BYTES + Math.multiplyExact(rows(mode, totalRows, sampleEvery), bytesPerRow(kind))

    /** Intervalo de muestreo por defecto: unas 2 000 filas como mucho y al menos una de cada 10. */
    public fun defaultSampleEvery(totalRows: Long): Long = ((totalRows + 1999) / 2000).coerceAtLeast(10)

    /** Límite del registro completo en el dispositivo (filas). Más allá se exige muestreo. */
    public const val MAX_FULL_ROWS: Long = 20_000_000L
}
