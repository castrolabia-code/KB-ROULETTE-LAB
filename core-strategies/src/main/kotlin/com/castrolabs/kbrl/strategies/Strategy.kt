package com.castrolabs.kbrl.strategies

import com.castrolabs.kbrl.strategies.progression.ProgressionProgram

/** Nivel de verificación de la documentación de un sistema (sección 26: no inventar). */
public enum class Verification(public val displayName: String) {
    DOCUMENTED("Regla documentada en varias fuentes consultadas"),
    VARIANT("Variante: regla definida en esta app, no atribuida a un autor"),
    MATHEMATICAL("Definición matemática, sin origen histórico atribuible"),
    USER("Creada por el usuario"),
}

/**
 * Estrategia completa del editor universal: A (una o más distribuciones), B (progresión) y C (reglas de sesión).
 * Es solo datos validados: nunca contiene código ejecutable.
 */
public data class StrategyDefinition(
    val id: String,
    val name: String,
    val category: LibraryCategory,
    val description: String,
    val distributions: List<ChipDistribution>,
    val progression: ProgressionProgram,
    val session: SessionRules = SessionRules.DEFAULT,
    val origin: String = "",
    val rulesText: List<String> = emptyList(),
    val onWin: String = "",
    val onLoss: String = "",
    val onPush: String = "Sin cambios.",
    val onHeld: String = DEFAULT_ON_HELD,
    val resetConditions: String = "",
    val verification: Verification = Verification.USER,
    val references: List<String> = emptyList(),
    val notes: String = "",
    val formatVersion: Int = FORMAT_VERSION,
) {
    public fun validate(): List<String> = buildList {
        if (id.isBlank()) add("Identificador vacío")
        if (name.isBlank()) add("Nombre vacío")
        if (distributions.isEmpty()) add("Se necesita al menos una distribución")
        if (distributions.size > MAX_DISTRIBUTIONS) add("Demasiadas distribuciones (máximo $MAX_DISTRIBUTIONS)")
        if (distributions.map { it.wheel }.toSet().size > 1) add("Todas las distribuciones deben ser del mismo cilindro")
        addAll(progression.validate(distributions.size))
        addAll(session.validate())
    }

    public companion object {
        public const val FORMAT_VERSION: Int = 1
        public const val DEFAULT_ON_HELD: String =
            "Las fichas en prisión se resuelven antes de la siguiente apuesta; la ronda se clasifica por su resultado neto total."
        public const val MAX_DISTRIBUTIONS: Int = 8
    }
}
