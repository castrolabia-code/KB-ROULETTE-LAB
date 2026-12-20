package com.castrolabs.kbrl.simulation

/**
 * Versión del motor. Misma semilla + misma versión + misma configuración ⇒ mismo experimento.
 * Cualquier cambio que altere la secuencia o la liquidación debe incrementar [CURRENT].
 */
public object EngineVersion {
    public const val CURRENT: String = "1.0.0"
    public const val RNG: String = Xoshiro256StarStar.ALGORITHM_ID
}
