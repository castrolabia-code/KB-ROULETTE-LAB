package com.castrolabs.kbrl.strategies

import com.castrolabs.kbrl.roulette.WheelKind

/**
 * Distribuciones precargadas (sección 9) y apuestas de sectores del cilindro europeo.
 *
 * Criterio de importes por defecto (decisión D-010): "retorno bruto uniforme". Cada número cubierto
 * devuelve 36 unidades brutas: pleno 1, caballo 2, calle 3, cuadro 4, seisena 6, docena/columna 12.
 * Consecuencia matemática, verificada en las pruebas: todas las distribuciones con n números cubiertos
 * y este criterio son EQUIVALENTES a n plenos (misma distribución de resultados). No ofrecen ventajas
 * estadísticas distintas: solo cambia la cantidad de fichas físicas necesarias. Los importes son editables.
 */
public object DistributionCatalog {
    private val W = WheelKind.SINGLE_ZERO
    private val CAT = LibraryCategory.CHIP_DISTRIBUTION
    private const val EQUIV = "Equivalente a cubrir los mismos números con plenos de 1 unidad."

    private fun legs(vararg l: Pair<String, Long>) = l.map { DistributionLeg(it.first, it.second) }
    private fun straight(n: Int) = "STRAIGHT:$n"
    private fun split(a: Int, b: Int) = "SPLIT:$a-$b"
    private fun street(c: Int) = "STREET:${3 * c + 1}-${3 * c + 2}-${3 * c + 3}"
    private fun corner(n: Int) = "CORNER:$n-${n + 1}-${n + 3}-${n + 4}"
    private fun sixLine(c: Int) = "SIX_LINE:" + (1..6).joinToString("-") { "${3 * c + it}" }

    public val D01_35_STRAIGHTS: ChipDistribution = ChipDistribution(
        "dist-01-35-plenos", "35 plenos (1 al 35)", CAT,
        "Un pleno de 1 unidad en cada número del 1 al 35.", W,
        (1..35).map { DistributionLeg(straight(it), 1) }, 35,
    )

    /** 12 caballos verticales (n, n+1) con n ≡ 1 (mód 3) + 5 horizontales sobre la fila superior. Quedan sin cubrir 0, 33 y 36. */
    public val D02_17_SPLITS: ChipDistribution = ChipDistribution(
        "dist-02-17-caballos", "17 caballos disjuntos (34 números)", CAT,
        "Caballos 1-2, 4-5, …, 34-35 y 3-6, 9-12, 15-18, 21-24, 27-30. Sin cubrir: 0, 33, 36.", W,
        (0..11).map { DistributionLeg(split(3 * it + 1, 3 * it + 2), 2) } +
            listOf(3, 9, 15, 21, 27).map { DistributionLeg(split(it, it + 3), 2) },
        34, EQUIV,
    )

    public val D03_11_STREETS: ChipDistribution = ChipDistribution(
        "dist-03-11-calles", "Once calles (1 al 33)", CAT, "Calles 1-2-3 a 31-32-33, 3 unidades cada una.", W,
        (0..10).map { DistributionLeg(street(it), 3) }, 33, EQUIV,
    )

    public val D04_5_SIX_LINES: ChipDistribution = ChipDistribution(
        "dist-04-5-seisenas", "Cinco seisenas (1 al 30)", CAT, "Seisenas 1-6, 7-12, 13-18, 19-24, 25-30, 6 unidades cada una.", W,
        listOf(0, 2, 4, 6, 8).map { DistributionLeg(sixLine(it), 6) }, 30, EQUIV,
    )

    public val D05_2_DOZENS: ChipDistribution = ChipDistribution(
        "dist-05-2-docenas", "Dos docenas (1 al 24)", CAT, "Primera y segunda docena, 12 unidades cada una.", W,
        legs("DOZEN:1" to 12, "DOZEN:2" to 12), 24, EQUIV,
    )

    public val D06: ChipDistribution = ChipDistribution(
        "dist-06-2doc-seis-calle-caballo", "Dos docenas + seisena + calle + caballo (35 números)", CAT,
        "Docenas 1 y 2, seisena 25-30, calle 31-33, caballo 34-35. Sin cubrir: 0, 36.", W,
        legs("DOZEN:1" to 12, "DOZEN:2" to 12, sixLine(8) to 6, street(10) to 3, split(34, 35) to 2), 35, EQUIV,
    )

    public val D07: ChipDistribution = ChipDistribution(
        "dist-07-2doc-seis-cuadro", "Dos docenas + seisena + cuadro (34 números)", CAT,
        "Docenas 1 y 2, seisena 25-30, cuadro 31-32-34-35.", W,
        legs("DOZEN:1" to 12, "DOZEN:2" to 12, sixLine(8) to 6, corner(31) to 4), 34, EQUIV,
    )

    public val D08: ChipDistribution = ChipDistribution(
        "dist-08-2doc-seis-calle", "Dos docenas + seisena + calle (33 números)", CAT,
        "Docenas 1 y 2, seisena 25-30, calle 31-33.", W,
        legs("DOZEN:1" to 12, "DOZEN:2" to 12, sixLine(8) to 6, street(10) to 3), 33, EQUIV,
    )

    public val D09: ChipDistribution = ChipDistribution(
        "dist-09-2doc-seis-caballo", "Dos docenas + seisena + caballo (32 números)", CAT,
        "Docenas 1 y 2, seisena 25-30, caballo 31-32.", W,
        legs("DOZEN:1" to 12, "DOZEN:2" to 12, sixLine(8) to 6, split(31, 32) to 2), 32, EQUIV,
    )

    public val D10: ChipDistribution = ChipDistribution(
        "dist-10-2doc-seis-pleno", "Dos docenas + seisena + pleno (31 números)", CAT,
        "Docenas 1 y 2, seisena 25-30, pleno 31.", W,
        legs("DOZEN:1" to 12, "DOZEN:2" to 12, sixLine(8) to 6, straight(31) to 1), 31, EQUIV,
    )

    public val D11: ChipDistribution = ChipDistribution(
        "dist-11-2doc-seis", "Dos docenas + seisena (30 números)", CAT, "Docenas 1 y 2 y seisena 25-30.", W,
        legs("DOZEN:1" to 12, "DOZEN:2" to 12, sixLine(8) to 6), 30, EQUIV,
    )

    public val D12: ChipDistribution = ChipDistribution(
        "dist-12-2doc-cuadro", "Dos docenas + cuadro (28 números)", CAT, "Docenas 1 y 2 y cuadro 25-26-28-29.", W,
        legs("DOZEN:1" to 12, "DOZEN:2" to 12, corner(25) to 4), 28, EQUIV,
    )

    public val D13: ChipDistribution = ChipDistribution(
        "dist-13-2doc-calle", "Dos docenas + calle (27 números)", CAT, "Docenas 1 y 2 y calle 25-26-27.", W,
        legs("DOZEN:1" to 12, "DOZEN:2" to 12, street(8) to 3), 27, EQUIV,
    )

    public val D14_2_COLUMNS: ChipDistribution = ChipDistribution(
        "dist-14-2-columnas", "Dos columnas (24 números)", CAT, "Columnas 1 y 2, 12 unidades cada una.", W,
        legs("COLUMN:1" to 12, "COLUMN:2" to 12), 24, EQUIV,
    )

    public val D15_6_CORNERS: ChipDistribution = ChipDistribution(
        "dist-15-6-cuadros", "Seis cuadros disjuntos (24 números)", CAT,
        "Cuadros 1-2-4-5, 7-8-10-11, 13-14-16-17, 19-20-22-23, 25-26-28-29, 31-32-34-35.", W,
        listOf(1, 7, 13, 19, 25, 31).map { DistributionLeg(corner(it), 4) }, 24, EQUIV,
    )

    public val STUDIED_DISTRIBUTIONS: List<ChipDistribution> = listOf(
        D01_35_STRAIGHTS, D02_17_SPLITS, D03_11_STREETS, D04_5_SIX_LINES, D05_2_DOZENS, D06, D07, D08, D09,
        D10, D11, D12, D13, D14_2_COLUMNS, D15_6_CORNERS,
    )

    // ---- Sectores tradicionales del cilindro europeo (apuestas anunciadas) ----
    private val SEC = LibraryCategory.SECTOR_BET

    public val VOISINS_DU_ZERO: ChipDistribution = ChipDistribution(
        "sector-voisins", "Voisins du Zéro", SEC,
        "17 números entre 22 y 25 pasando por el cero; 9 fichas: trío 0-2-3 (2), cuadro 25-29 (2) y caballos 4-7, 12-15, 18-21, 19-22, 32-35.",
        W, legs(
            "TRIO:0-2-3" to 2, split(4, 7) to 1, split(12, 15) to 1, split(18, 21) to 1, split(19, 22) to 1,
            split(32, 35) to 1, corner(25) to 2,
        ), 17,
    )

    public val TIERS_DU_CYLINDRE: ChipDistribution = ChipDistribution(
        "sector-tiers", "Tiers du Cylindre", SEC,
        "12 números entre 27 y 33 en el lado opuesto al cero; 6 caballos: 5-8, 10-11, 13-16, 23-24, 27-30, 33-36.",
        W, legs(split(5, 8) to 1, split(10, 11) to 1, split(13, 16) to 1, split(23, 24) to 1, split(27, 30) to 1, split(33, 36) to 1),
        12,
    )

    public val ORPHELINS: ChipDistribution = ChipDistribution(
        "sector-orphelins", "Orphelins", SEC,
        "8 números de los dos arcos restantes; 5 fichas: pleno 1 y caballos 6-9, 14-17, 17-20, 31-34.",
        W, legs(straight(1) to 1, split(6, 9) to 1, split(14, 17) to 1, split(17, 20) to 1, split(31, 34) to 1), 8,
        "El 17 queda cubierto por dos caballos: su retorno es mayor que el del resto.",
    )

    public val JEU_ZERO: ChipDistribution = ChipDistribution(
        "sector-jeu-zero", "Jeu Zéro", SEC,
        "7 números alrededor del cero (12, 35, 3, 26, 0, 32, 15); 4 fichas: caballos 0-3, 12-15, 32-35 y pleno 26.",
        W, legs(split(0, 3) to 1, split(12, 15) to 1, split(32, 35) to 1, straight(26) to 1), 7,
    )

    public val SECTORS: List<ChipDistribution> = listOf(VOISINS_DU_ZERO, TIERS_DU_CYLINDRE, ORPHELINS, JEU_ZERO)

    /** "Vecinos": el número y [radius] vecinos a cada lado en el cilindro, un pleno por número. */
    public fun neighbours(center: Int, radius: Int = 2, wheel: WheelKind = W): ChipDistribution {
        val center0 = com.castrolabs.kbrl.roulette.Pocket.of(center)
        val pockets = wheel.neighbours(center0, radius)
        return ChipDistribution(
            "sector-vecinos-$center-$radius", "Vecinos del $center (±$radius)", SEC,
            "Plenos en el $center y sus $radius vecinos a cada lado del cilindro.", wheel,
            pockets.map { DistributionLeg("STRAIGHT:${it.label}", 1) }, pockets.size,
        )
    }
}
