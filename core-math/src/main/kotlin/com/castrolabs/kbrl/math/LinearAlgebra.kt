package com.castrolabs.kbrl.math

/**
 * Resolución exacta de sistemas lineales A·X = B con racionales (eliminación de Gauss-Jordan
 * con pivoteo por el primer elemento no nulo). Pensado para sistemas pequeños (cadenas de Markov
 * absorbentes de los estados de En Prison, programación dinámica de sesiones cortas).
 */
public object ExactLinearSolver {

    /**
     * @param a matriz cuadrada n×n.
     * @param b matriz n×m.
     * @return X (n×m). Lanza [ArithmeticException] si A es singular.
     */
    public fun solve(a: List<List<Rational>>, b: List<List<Rational>>): List<List<Rational>> {
        val n = a.size
        require(a.all { it.size == n }) { "A debe ser cuadrada" }
        require(b.size == n) { "Dimensiones incompatibles" }
        val m = if (n == 0) 0 else b[0].size
        val aug = Array(n) { i -> Array(n + m) { j -> if (j < n) a[i][j] else b[i][j - n] } }
        for (col in 0 until n) {
            val pivot = (col until n).firstOrNull { !aug[it][col].isZero }
                ?: throw ArithmeticException("Sistema singular")
            if (pivot != col) {
                val tmp = aug[pivot]; aug[pivot] = aug[col]; aug[col] = tmp
            }
            val p = aug[col][col]
            for (j in col until n + m) aug[col][j] = aug[col][j] / p
            for (i in 0 until n) {
                if (i == col) continue
                val f = aug[i][col]
                if (f.isZero) continue
                for (j in col until n + m) aug[i][j] = aug[i][j] - f * aug[col][j]
            }
        }
        return List(n) { i -> List(m) { j -> aug[i][n + j] } }
    }
}
