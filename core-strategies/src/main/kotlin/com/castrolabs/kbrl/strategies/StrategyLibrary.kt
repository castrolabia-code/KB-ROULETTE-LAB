package com.castrolabs.kbrl.strategies

import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.math.Rational
import com.castrolabs.kbrl.roulette.WheelKind
import com.castrolabs.kbrl.strategies.progression.Action
import com.castrolabs.kbrl.strategies.progression.CapPolicy
import com.castrolabs.kbrl.strategies.progression.Condition
import com.castrolabs.kbrl.strategies.progression.ProgressionProgram
import com.castrolabs.kbrl.strategies.progression.ProgressionRule
import com.castrolabs.kbrl.strategies.progression.RoundOutcome
import com.castrolabs.kbrl.strategies.progression.StakeSource

/**
 * Biblioteca precargada: exactamente 50 entradas (sección 8). Las reglas históricas se contrastaron con las fuentes
 * listadas en docs/BIBLIOGRAFIA.md (resúmenes de búsqueda, sobre todo de sitios comerciales). Donde las fuentes no
 * coinciden o no existe autor documentado, la entrada se marca como variante.
 *
 * Ninguna progresión cambia el valor esperado por unidad apostada: lo fija la regla de la ruleta.
 */
public object StrategyLibrary {
    private val W = WheelKind.SINGLE_ZERO
    private fun r(n: Long, d: Long = 1) = Rational.of(n, d)
    private fun win(minStreak: Int = 1) = Condition.OnOutcome(RoundOutcome.WIN, minStreak)
    private fun loss(minStreak: Int = 1) = Condition.OnOutcome(RoundOutcome.LOSS, minStreak)
    private fun rule(c: Condition, vararg a: Action) = ProgressionRule(c, a.toList())

    private const val REF_SEARCH = "Resúmenes de búsqueda web consultados el 2026-12-20 (ver BIBLIOGRAFIA.md)"
    private const val REF_CASINO_ORG = "casino.org — guías de estrategia de ruleta (sitio comercial)"
    private const val REF_CASINOS_COM = "casinos.com — guías de sistemas de apuestas (sitio comercial)"
    private const val REF_POKERNEWS = "pokernews.com — guías de sistemas de ruleta (sitio comercial)"

    // ----- Distribuciones simples usadas por los sistemas -----
    private fun simple(id: String, name: String, spot: String, coverage: Int) = ChipDistribution(
        id, name, LibraryCategory.CHIP_DISTRIBUTION, "1 unidad en $name.", W, listOf(DistributionLeg(spot, 1)), coverage,
    )

    public val RED: ChipDistribution = simple("simple-rojo", "Rojo", "RED:RED", 18)
    public val BLACK: ChipDistribution = simple("simple-negro", "Negro", "BLACK:BLACK", 18)
    public val DOZEN_1: ChipDistribution = simple("simple-docena-1", "Primera docena", "DOZEN:1", 12)
    public val TWO_DOZENS: ChipDistribution = ChipDistribution(
        "simple-dos-docenas", "Docenas 1 y 2", LibraryCategory.CHIP_DISTRIBUTION, "1 unidad en cada una de las docenas 1 y 2.", W,
        listOf(DistributionLeg("DOZEN:1", 1), DistributionLeg("DOZEN:2", 1)), 24,
    )
    public val RED_PLUS_ZERO: ChipDistribution = ChipDistribution(
        "simple-rojo-cero", "Rojo + pleno al 0", LibraryCategory.CHIP_DISTRIBUTION,
        "10 unidades a rojo y 1 unidad al pleno 0 (cobertura del cero).", W,
        listOf(DistributionLeg("RED:RED", 10), DistributionLeg("STRAIGHT:0", 1)), 19,
    )

    // ----- Progresiones -----
    public val FLAT: ProgressionProgram = ProgressionProgram()

    private fun martingale(factor: Rational = r(2), add: Rational? = null, maxUnits: Rational? = null) = ProgressionProgram(
        rules = listOf(
            rule(win(), Action.ResetCycle),
            ProgressionRule(loss(), listOfNotNull(Action.MultiplyUnits(factor), add?.let { Action.AddUnits(it) })),
        ),
        maxUnits = maxUnits,
    )

    private fun winProgression(wins: Int) = ProgressionProgram(
        rules = listOf(
            rule(win(wins), Action.ResetCycle, Action.ResetStreaks),
            rule(win(), Action.MultiplyUnits(r(2))),
            rule(loss(), Action.ResetCycle),
        ),
    )

    private val DALEMBERT = ProgressionProgram(
        rules = listOf(
            rule(loss(), Action.AddUnits(r(1))),
            rule(win(), Action.AddUnits(r(-1)), Action.ClampMinUnits(r(1))),
        ),
    )
    private val FIB_SEQ = listOf(1L, 1, 2, 3, 5, 8, 13, 21, 34, 55, 89, 144, 233, 377, 610)
    private val FIBONACCI = ProgressionProgram(
        stakeSource = StakeSource.Sequence, sequence = FIB_SEQ,
        rules = listOf(rule(loss(), Action.AdvanceSequence(1)), rule(win(), Action.RetreatSequence(2))),
        resetWhenSequenceCompleted = false,
    )
    private fun labouchere(line: List<Long>) = ProgressionProgram(
        stakeSource = StakeSource.LineEnds, initialLine = line,
        rules = listOf(rule(win(), Action.LineCrossEnds), rule(loss(), Action.LineAppendStake)),
    )
    private val OSCAR = ProgressionProgram(
        cycleTargetUnits = r(1), capToCycleTarget = true,
        rules = listOf(
            rule(Condition.All(listOf(win(), Condition.CycleNetAtLeast(r(1)))), Action.ResetCycle),
            rule(win(), Action.AddUnits(r(1))),
        ),
    )
    private fun sequenceOnWins(seq: List<Long>) = ProgressionProgram(
        stakeSource = StakeSource.Sequence, sequence = seq,
        rules = listOf(rule(win(), Action.AdvanceSequence(1)), rule(loss(), Action.ResetCycle)),
    )
    private val RECOVERY = ProgressionProgram(
        stakeSource = StakeSource.Recovery, cycleTargetUnits = r(1),
        rules = listOf(rule(Condition.CycleNetAtLeast(r(1)), Action.ResetCycle)),
        maxUnits = r(200), capPolicy = CapPolicy.RESET_CYCLE,
    )

    // ----- Fábrica de entradas -----
    private fun entry(
        id: String, name: String, cat: LibraryCategory, desc: String, dist: List<ChipDistribution>, prog: ProgressionProgram,
        verification: Verification, origin: String, rules: List<String>, onWin: String, onLoss: String, reset: String,
        refs: List<String> = emptyList(), notes: String = "", session: SessionRules = SessionRules.DEFAULT,
    ) = StrategyDefinition(
        id = id, name = name, category = cat, description = desc, distributions = dist, progression = prog, session = session,
        origin = origin, rulesText = rules, onWin = onWin, onLoss = onLoss, resetConditions = reset, verification = verification,
        references = refs, notes = notes,
    )

    private fun distributionEntry(d: ChipDistribution, cat: LibraryCategory) = entry(
        d.id, d.name, cat, d.description, listOf(d), FLAT, Verification.MATHEMATICAL,
        if (cat == LibraryCategory.SECTOR_BET) "Apuesta de sector tradicional de la ruleta francesa; se registra la composición usada en esta app."
        else "Distribución de fichas estudiada; sin autor atribuible.",
        listOf("Se repite la misma distribución en cada ronda con importe fijo."), "Sin cambios.", "Sin cambios.", "No aplica.",
        notes = d.notes,
    )

    private val distributionEntries: List<StrategyDefinition> =
        DistributionCatalog.STUDIED_DISTRIBUTIONS.map { distributionEntry(it, LibraryCategory.CHIP_DISTRIBUTION) } +
            (DistributionCatalog.SECTORS + DistributionCatalog.neighbours(0, 2)).map { distributionEntry(it, LibraryCategory.SECTOR_BET) }

    private val H = LibraryCategory.HISTORICAL_MARTINGALE
    private val M = LibraryCategory.MONETARY_PROGRESSION
    private val C = LibraryCategory.COMBINED_SYSTEM
    private val X = LibraryCategory.EXPERIMENTAL_VARIANT

    private val progressionEntries: List<StrategyDefinition> = listOf(
        entry("p01-plana", "Apuesta plana", M, "Mismo importe en cada ronda sobre rojo.", listOf(RED), FLAT,
            Verification.MATHEMATICAL, "Referencia matemática: sin progresión.",
            listOf("Apostar siempre 1 unidad."), "Sin cambios.", "Sin cambios.", "No aplica."),
        entry("p02-martingala", "Martingala clásica", H, "Duplicar tras cada pérdida y volver a 1 tras ganar.", listOf(RED), martingale(),
            Verification.DOCUMENTED, "Sistema tradicional del siglo XVIII asociado a Francia; sin autor documentado.",
            listOf("Empezar con 1 unidad.", "Tras perder, duplicar.", "Tras ganar, volver a 1."), "Volver a 1 unidad.", "Multiplicar por 2.",
            "Cada acierto cierra el ciclo con +1 unidad.", listOf(REF_SEARCH)),
        entry("p03-gran-martingala", "Gran martingala", H, "Tras perder, duplicar y sumar 1 unidad.", listOf(RED), martingale(add = r(1)),
            Verification.DOCUMENTED, "Variante tradicional de la martingala; sin autor documentado.",
            listOf("Empezar con 1.", "Tras perder: doble + 1.", "Tras ganar: volver a 1."), "Volver a 1.", "×2 y +1 unidad.",
            "Cada acierto cierra el ciclo.", listOf(REF_SEARCH)),
        entry("p04-martingala-limitada", "Martingala limitada (máx. 32 u)", M, "Martingala que se reinicia al superar 32 unidades.",
            listOf(RED), martingale(maxUnits = r(32)), Verification.VARIANT, "Variante con tope propio definida en esta app.",
            listOf("Como la martingala, pero si el siguiente importe supera 32 unidades se acepta la pérdida y se vuelve a 1."),
            "Volver a 1.", "×2 hasta el tope.", "Acierto o superar el tope."),
        entry("p05-martingala-inversa", "Martingala inversa (4 aciertos)", H, "Duplicar tras ganar; volver a 1 tras perder o tras 4 aciertos seguidos.",
            listOf(RED), winProgression(4), Verification.DOCUMENTED, "Conocida también como anti-martingala; sin autor documentado. El tope de 4 aciertos es un parámetro de esta app.",
            listOf("Tras ganar, duplicar.", "Tras perder, volver a 1.", "Tras 4 aciertos seguidos, cobrar y volver a 1."), "×2 (o reinicio al 4.º acierto).", "Volver a 1.",
            "Pérdida o 4 aciertos.", listOf(REF_SEARCH)),
        entry("p06-dalembert", "D'Alembert", H, "+1 unidad tras perder, −1 tras ganar (mínimo 1).", listOf(RED), DALEMBERT,
            Verification.DOCUMENTED, "Lleva el nombre de Jean le Rond d'Alembert; la atribución de autoría no está documentada en las fuentes consultadas.",
            listOf("Empezar con 1.", "Tras perder, +1.", "Tras ganar, −1, sin bajar de 1."), "−1 unidad (mínimo 1).", "+1 unidad.", "No tiene reinicio propio.",
            listOf(REF_SEARCH, REF_CASINOS_COM, REF_POKERNEWS)),
        entry("p07-dalembert-inverso", "D'Alembert inverso", M, "+1 unidad tras ganar, −1 tras perder (mínimo 1).", listOf(RED),
            ProgressionProgram(rules = listOf(rule(win(), Action.AddUnits(r(1))), rule(loss(), Action.AddUnits(r(-1)), Action.ClampMinUnits(r(1))))),
            Verification.DOCUMENTED, "Inversión del D'Alembert (contra-D'Alembert); sin autor documentado.",
            listOf("Tras ganar, +1.", "Tras perder, −1, sin bajar de 1."), "+1 unidad.", "−1 unidad (mínimo 1).", "No tiene reinicio propio.", listOf(REF_SEARCH)),
        entry("p08-fibonacci", "Fibonacci", H, "Avanzar un término tras perder y retroceder dos tras ganar.", listOf(RED), FIBONACCI,
            Verification.DOCUMENTED, "Usa la sucesión de Fibonacci (Leonardo de Pisa, s. XIII); no hay autor documentado del sistema de apuestas.",
            listOf("Secuencia 1, 1, 2, 3, 5, 8…", "Tras perder, avanzar 1 término.", "Tras ganar, retroceder 2 (o volver al inicio)."),
            "Retroceder 2 términos.", "Avanzar 1 término (se mantiene en el último, 610).", "Al volver al primer término.",
            listOf(REF_SEARCH, REF_CASINO_ORG, REF_POKERNEWS)),
        entry("p09-labouchere", "Labouchère 1-2-3-4", H, "Apostar primero + último de la línea; tachar al ganar, anotar al perder.", listOf(RED), labouchere(listOf(1, 2, 3, 4)),
            Verification.DOCUMENTED, "Atribuido a Henry Labouchère, periodista y político británico del siglo XIX. También llamado sistema de cancelación.",
            listOf("Línea inicial 1-2-3-4 (objetivo +10 unidades).", "Apostar primero + último.", "Al ganar, tachar ambos.", "Al perder, añadir lo apostado al final."),
            "Tachar los extremos.", "Añadir lo apostado.", "Línea vacía: ciclo completo con +10 unidades.", listOf(REF_SEARCH, REF_CASINO_ORG)),
        entry("p10-labouchere-inverso", "Labouchère inverso (variante)", X, "Anotar al ganar y tachar al perder; reinicio al superar 50 unidades.",
            listOf(RED), labouchere(listOf(1, 2, 3, 4)).copy(
                rules = listOf(rule(win(), Action.LineAppendStake), rule(loss(), Action.LineCrossEnds)), maxUnits = r(50),
            ),
            Verification.VARIANT, "Las fuentes consultadas describen el Labouchère inverso de forma inconsistente; esta app define su propia regla y la marca como variante.",
            listOf("Línea 1-2-3-4.", "Al ganar, añadir lo apostado.", "Al perder, tachar los extremos.", "Si la línea se vacía o la apuesta supera 50 u, reiniciar."),
            "Añadir lo apostado.", "Tachar extremos.", "Línea vacía o apuesta > 50 u.", listOf(REF_SEARCH)),
        entry("p11-paroli", "Paroli (3 aciertos)", H, "Duplicar tras ganar hasta 3 aciertos seguidos; volver a 1 al perder.", listOf(RED), winProgression(3),
            Verification.DOCUMENTED, "Sistema tradicional de progresión positiva; sin autor documentado en las fuentes consultadas.",
            listOf("1 → 2 → 4 tras aciertos.", "Tras el 3.er acierto o cualquier pérdida, volver a 1."), "×2 (reinicio tras el 3.er acierto).", "Volver a 1.",
            "3 aciertos o una pérdida.", listOf(REF_SEARCH, REF_CASINOS_COM, REF_POKERNEWS)),
        entry("p12-oscars-grind", "Oscar's Grind", H, "Buscar +1 unidad por ciclo: +1 tras ganar, igual tras perder, sin pasarse del objetivo.",
            listOf(RED), OSCAR, Verification.DOCUMENTED,
            "Descrito por Allan Wilson en The Casino Gambler's Guide (1965), según fuentes secundarias consultadas; no se leyó el libro.",
            listOf("Ciclo con objetivo +1 unidad.", "Tras ganar, +1 unidad.", "Tras perder, mismo importe.", "Nunca apostar más de lo necesario para cerrar el ciclo con +1."),
            "+1 unidad (limitada por el objetivo).", "Sin cambios.", "Al alcanzar +1 unidad en el ciclo.", listOf(REF_SEARCH, REF_CASINOS_COM)),
        entry("p13-1326", "1-3-2-6", M, "Secuencia 1, 3, 2, 6 avanzando al ganar.", listOf(RED), sequenceOnWins(listOf(1, 3, 2, 6)),
            Verification.DOCUMENTED, "Sistema de progresión positiva difundido en guías de juego; sin autor documentado.",
            listOf("Avanzar en 1-3-2-6 tras cada acierto.", "Volver a 1 al perder o al completar la secuencia."), "Avanzar.", "Volver a 1.",
            "Pérdida o secuencia completa.", listOf(REF_SEARCH, REF_CASINOS_COM)),
        entry("p14-1235", "1-2-3-5 (variante)", X, "Secuencia 1, 2, 3, 5 avanzando al ganar.", listOf(RED), sequenceOnWins(listOf(1, 2, 3, 5)),
            Verification.VARIANT, "No se encontró documentación de origen; se incluye como variante del 1-3-2-6.",
            listOf("Avanzar en 1-2-3-5 tras cada acierto.", "Volver a 1 al perder o al completar."), "Avanzar.", "Volver a 1.", "Pérdida o secuencia completa."),
        entry("p15-aritmetica", "Progresión aritmética", M, "+1 unidad tras cada pérdida; volver a 1 al ganar.", listOf(RED),
            ProgressionProgram(rules = listOf(rule(win(), Action.ResetCycle), rule(loss(), Action.AddUnits(r(1))))),
            Verification.MATHEMATICAL, "Definición matemática.", listOf("Importe 1, 2, 3, … tras pérdidas consecutivas.", "Volver a 1 al ganar."),
            "Volver a 1.", "+1 unidad.", "Cada acierto."),
        entry("p16-geometrica", "Progresión geométrica ×1,5", M, "Multiplicar por 1,5 tras perder (redondeo al paso de ficha); volver a 1 al ganar.",
            listOf(RED), martingale(factor = r(3, 2)), Verification.MATHEMATICAL, "Definición matemática.",
            listOf("Tras perder, ×1,5 (el multiplicador es exacto; el importe se redondea al paso de ficha, mitad hacia arriba).", "Al ganar, volver a 1."),
            "Volver a 1.", "×1,5.", "Cada acierto.", notes = "Un acierto puede no recuperar todo lo perdido en el ciclo."),
        entry("p17-porcentual", "Porcentaje del capital (2 %)", M, "Apostar el 2 % del capital disponible, redondeado hacia abajo.", listOf(RED),
            ProgressionProgram(stakeSource = StakeSource.BankrollFraction(r(1, 50))), Verification.MATHEMATICAL, "Definición matemática (apuesta proporcional).",
            listOf("Importe = 2 % del capital, redondeado hacia abajo al paso de ficha."), "Se recalcula.", "Se recalcula.", "No aplica."),
        entry("p18-escalonada", "Apuestas fijas escalonadas (variante)", X, "Escalones 1, 1, 2, 2, 4, 4 avanzando al perder.", listOf(RED),
            ProgressionProgram(stakeSource = StakeSource.Sequence, sequence = listOf(1, 1, 2, 2, 4, 4),
                rules = listOf(rule(win(), Action.ResetCycle), rule(loss(), Action.AdvanceSequence(1)))),
            Verification.VARIANT, "Variante definida en esta app.",
            listOf("Avanzar un escalón tras cada pérdida.", "Volver al inicio al ganar o tras perder el último escalón."),
            "Volver al inicio.", "Avanzar un escalón.", "Acierto o fin de la escalera."),
        entry("p19-martingala-capital", "Martingala limitada por capital (25 %)", M, "Martingala que se reinicia si la apuesta superaría el 25 % del capital disponible.",
            listOf(RED), martingale().copy(maxBankrollFraction = r(1, 4)), Verification.VARIANT, "Variante con límite de exposición definida en esta app.",
            listOf("Como la martingala, pero si el importe supera el 25 % del capital disponible se vuelve a 1."),
            "Volver a 1.", "×2 mientras no supere el 25 % del capital.", "Acierto o límite de capital."),
        entry("p20-recuperacion-docena", "Recuperación en una docena", M, "Apostar en la docena el mínimo que, si acierta, recupera lo perdido en el ciclo +1 unidad.",
            listOf(DOZEN_1), RECOVERY, Verification.MATHEMATICAL, "Regla de recuperación genérica; sin autor atribuible.",
            listOf("Importe = mínimo entero que, cobrando 2:1, deja el ciclo en +1 unidad.", "Tope 200 unidades: si se supera, se acepta la pérdida y se reinicia."),
            "Cierra el ciclo.", "Se recalcula el importe.", "Ciclo en +1 o tope superado."),
        entry("p21-recuperacion-dos-docenas", "Recuperación en dos docenas", M, "Recuperación con docenas 1 y 2 (gana 1 por cada 2 apostadas).",
            listOf(TWO_DOZENS), RECOVERY, Verification.MATHEMATICAL, "Regla de recuperación genérica; sin autor atribuible.",
            listOf("Importe por docena = mínimo entero que, si acierta una de las dos, deja el ciclo en +1.", "Tope 200 unidades por docena."),
            "Cierra el ciclo.", "Se recalcula el importe.", "Ciclo en +1 o tope superado."),
        entry("p22-recuperacion-35-plenos", "Recuperación con 35 plenos", C, "35 plenos con importe de recuperación (gana 1 por cada 35 apostadas).",
            listOf(DistributionCatalog.D01_35_STRAIGHTS), RECOVERY.copy(maxUnits = r(30)), Verification.MATHEMATICAL, "Combinación de la distribución D01 con la regla de recuperación.",
            listOf("Importe por pleno = mínimo entero que, si acierta, deja el ciclo en +1.", "Tope 30 unidades por pleno."),
            "Cierra el ciclo.", "Se recalcula el importe.", "Ciclo en +1 o tope superado."),
        entry("p23-fibonacci-docena", "Fibonacci en una docena", C, "Fibonacci aplicado a la primera docena.", listOf(DOZEN_1), FIBONACCI,
            Verification.VARIANT, "Combinación de Fibonacci con una apuesta 2:1.", listOf("Igual que Fibonacci, sobre una docena."),
            "Retroceder 2 términos.", "Avanzar 1 término.", "Al volver al inicio.",
            notes = "Con pago 2:1 la regla de retroceder 2 no está pensada para este pago; se incluye para comparar."),
        entry("p24-dalembert-docena", "D'Alembert en una docena", C, "D'Alembert aplicado a la primera docena.", listOf(DOZEN_1), DALEMBERT,
            Verification.VARIANT, "Combinación de D'Alembert con una apuesta 2:1.", listOf("+1 tras perder, −1 tras ganar (mínimo 1)."),
            "−1 unidad.", "+1 unidad.", "No tiene reinicio propio."),
        entry("p25-paroli-docena", "Paroli en una docena (2 aciertos)", C, "Duplicar tras ganar en docena hasta 2 aciertos seguidos.", listOf(DOZEN_1), winProgression(2),
            Verification.VARIANT, "Combinación de Paroli con una apuesta 2:1.", listOf("1 → 2 tras acierto; reinicio tras 2 aciertos o una pérdida."),
            "×2 (reinicio tras el 2.º acierto).", "Volver a 1.", "2 aciertos o una pérdida."),
        entry("p26-gran-martingala-limitada", "Gran martingala limitada (máx. 63 u)", M, "Gran martingala que se reinicia al superar 63 unidades.",
            listOf(RED), martingale(add = r(1), maxUnits = r(63)), Verification.VARIANT, "Variante con tope propio definida en esta app.",
            listOf("Como la gran martingala; si el importe superaría 63 u, se acepta la pérdida y se vuelve a 1."), "Volver a 1.", "×2 + 1.", "Acierto o tope."),
        entry("p27-labouchere-larga", "Labouchère línea larga (1 a 6)", C, "Labouchère con línea 1-2-3-4-5-6 (objetivo +21 unidades).", listOf(RED),
            labouchere(listOf(1, 2, 3, 4, 5, 6)), Verification.VARIANT, "Mismo sistema Labouchère con otra línea inicial (parámetro).",
            listOf("Línea 1-2-3-4-5-6.", "Apostar extremos; tachar al ganar; anotar al perder."), "Tachar extremos.", "Añadir lo apostado.", "Línea vacía."),
        entry("p28-rojo-cero-martingala", "Rojo + cero con martingala", C, "Martingala sobre la combinación 10 u a rojo + 1 u al pleno 0.",
            listOf(RED_PLUS_ZERO), martingale(maxUnits = r(16)), Verification.VARIANT, "Combinación definida en esta app.",
            listOf("Distribución 10 rojo + 1 al cero.", "Duplicar ambas tras una ronda con pérdida neta; volver a 1 tras ganancia neta.", "Tope ×16."),
            "Volver a 1.", "×2.", "Ganancia neta o tope.", notes = "Cubrir el cero no elimina la ventaja de la casa: también se paga con el valor esperado negativo del pleno."),
        entry("p29-alternancia-color", "Alternar color tras perder (experimental)", X, "Apuesta plana que cambia entre rojo y negro después de cada pérdida.",
            listOf(RED, BLACK), ProgressionProgram(rules = listOf(rule(loss(), Action.SwitchDistribution(null)))), Verification.VARIANT,
            "Variante experimental para estudiar la falacia del jugador.", listOf("Empezar en rojo.", "Tras cada pérdida, cambiar al otro color."),
            "Sin cambios.", "Cambiar de color.", "No aplica.", notes = "Las tiradas son independientes: elegir color según resultados anteriores no cambia la probabilidad."),
        entry("p30-oscars-grind-docena", "Oscar's Grind en una docena", C, "Oscar's Grind aplicado a la primera docena (pago 2:1).", listOf(DOZEN_1), OSCAR,
            Verification.VARIANT, "Combinación de Oscar's Grind con una apuesta 2:1.", listOf("Objetivo +1 por ciclo; +1 tras ganar; igual tras perder; sin pasarse del objetivo."),
            "+1 unidad (limitada por el objetivo).", "Sin cambios.", "Ciclo en +1."),
    )

    /** Las 50 entradas, en orden. */
    public val ALL: List<StrategyDefinition> = distributionEntries + progressionEntries

    public fun byId(id: String): StrategyDefinition? = ALL.firstOrNull { it.id == id }
}
