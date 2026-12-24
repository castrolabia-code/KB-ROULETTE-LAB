package com.castrolabs.kbrl.io

import com.castrolabs.kbrl.data.ExperimentKind
import com.castrolabs.kbrl.data.StorageMode
import com.castrolabs.kbrl.math.Money
import com.castrolabs.kbrl.roulette.BetCatalog
import com.castrolabs.kbrl.roulette.BetLayout
import com.castrolabs.kbrl.roulette.BetType
import com.castrolabs.kbrl.roulette.RouletteRules
import com.castrolabs.kbrl.roulette.WheelKind
import com.castrolabs.kbrl.simulation.MassConfig
import com.castrolabs.kbrl.simulation.MassSimulation
import com.castrolabs.kbrl.simulation.PocketSampler
import com.castrolabs.kbrl.simulation.RandomSpinSource
import com.castrolabs.kbrl.simulation.SessionAnalysis
import com.castrolabs.kbrl.simulation.SpinFrequencySimulation
import com.castrolabs.kbrl.simulation.StatValue
import com.castrolabs.kbrl.simulation.StatsReports
import com.castrolabs.kbrl.simulation.StrategyComparison
import com.castrolabs.kbrl.simulation.Xoshiro256StarStar
import com.castrolabs.kbrl.roulette.WheelProbabilities
import com.castrolabs.kbrl.simulation.research.DataOrigin
import com.castrolabs.kbrl.simulation.research.WheelProfile
import com.castrolabs.kbrl.strategies.StrategyLibrary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Phase7Test {
    private val fmt: (StatValue) -> String = { it.toString() }
    private fun lib(id: String) = StrategyLibrary.ALL.first { it.id == id }

    @Test
    fun detectsTxtWithWheelDirectiveAndCsvHeaders() {
        assertEquals(SpinFileFormat.TXT, SpinFileImporter.detect(null, "rueda: Mesa 1\n2026-12-24 21:00 17\n"))
        assertEquals(SpinFileFormat.CSV, SpinFileImporter.detect(null, "fecha;numero;rueda\n2026-12-24;17;A\n"))
        assertEquals(SpinFileFormat.TXT, SpinFileImporter.detect(null, "0 32 15 7\n"))
        val imp = SpinFileImporter.import("rueda: Mesa 1\n2026-12-24 21:00 17\nrueda: Mesa 2\n2026-12-24 21:03 00\n2026-12-24 21:04 32\n", com.castrolabs.kbrl.roulette.WheelKind.SINGLE_ZERO)
        assertEquals(2, imp.records.size)
        assertEquals(1L, imp.rejected)
        assertEquals(listOf("Mesa 1", "Mesa 2"), imp.wheelIds)
    }

    @Test
    fun txtWithDatesWheelsAndComments() {
        val text = "# historial\nrueda: Mesa 1\n2026-12-24 18:30 17 0\n2026-12-24 00\n2026-12-23T10:00 5\nrueda: Mesa 2\n24/12/2026 3 07 x\n"
        val r = SpinFileImporter.import(text, WheelKind.SINGLE_ZERO, SpinFileFormat.TXT)
        // Ordenado por fecha (estable): 23 10:00, 24 00:00 (el 00 de esa línea se rechaza), 24 18:30.
        assertEquals(listOf("5", "3", "17", "0"), r.records.map { it.pocket.label })
        assertEquals(listOf("Mesa 1", "Mesa 2", "Mesa 1", "Mesa 1"), r.records.map { it.wheelId })
        assertEquals(3L, r.rejected)
        assertEquals(listOf("00", "07", "x"), r.issues.map { it.token })
        assertEquals(4, r.issues[0].line)
        assertTrue(r.notes.any { "cronológico" in it })
        assertEquals("2026-12-24T18:30", SpinFileImporter.formatDate(r.records[2].epochSecond!!))
        assertEquals("2026-12-24", SpinFileImporter.formatDate(r.records[1].epochSecond!!))
        val sets = r.toDatasets("d", "Casino", WheelKind.SINGLE_ZERO, DataOrigin.HISTORICAL)
        assertEquals(listOf("Casino · Mesa 1", "Casino · Mesa 2"), sets.map { it.name })
        assertEquals(3, sets[0].pockets.size)
        assertTrue(sets.all { it.dates != null && it.validate().isEmpty() })
        assertTrue("00" in r.log() && "Línea 4" in r.log())
    }

    @Test
    fun csvWithHeaderOrWithout() {
        val withHeader = "\uFEFFFecha;Hora;Número;Mesa\n2026-12-01;10:00;00;A\n2026-12-01;10:01;\"17\";A\n2026-12-01;bad;1;A\n"
        val a = SpinFileImporter.import(withHeader, WheelKind.DOUBLE_ZERO)
        assertEquals(SpinFileFormat.CSV, SpinFileImporter.detect(null, withHeader))
        assertEquals(listOf("00", "17"), a.records.map { it.pocket.label })
        assertEquals(1L, a.rejected)
        assertEquals("Fecha no válida", a.issues.single().message)
        val noHeader = "2026-12-01,5\n2026-12-02,0\n"
        val b = SpinFileImporter.import(noHeader, WheelKind.SINGLE_ZERO, SpinFileFormat.CSV)
        assertEquals(listOf("5", "0"), b.records.map { it.pocket.label })
        assertTrue(b.hasDates)
        val numbers = SpinFileImporter.import("1;2;3\n36;0\n", WheelKind.SINGLE_ZERO, SpinFileFormat.CSV)
        assertEquals(5, numbers.records.size)
        assertTrue(!numbers.hasDates)
    }

    @Test
    fun jsonVariantsAndExportRoundTrip() {
        val arr = SpinFileImporter.import("[0, \"00\", 17, 37, true]", WheelKind.DOUBLE_ZERO)
        assertEquals(listOf("0", "00", "17"), arr.records.map { it.pocket.label })
        assertEquals(2L, arr.rejected)
        val objs = SpinFileImporter.import("""[{"numero":"00","fecha":"2026-12-24T10:00:00Z","rueda":"T1"},{"number":5}]""", WheelKind.DOUBLE_ZERO)
        assertEquals("T1", objs.records[0].wheelId)
        assertTrue(objs.notes.any { "sin fecha" in it })
        val ds = SpinFileImporter.import("2026-12-24 1 2 3\n2026-12-25 0\n", WheelKind.SINGLE_ZERO, SpinFileFormat.TXT)
            .toDatasets("x", "X", WheelKind.SINGLE_ZERO, DataOrigin.MANUAL).single()
        val back = SpinFileImporter.import(SpinExport.json(ds), WheelKind.SINGLE_ZERO)
        assertEquals(ds.pockets, back.records.map { it.pocket })
        assertEquals(ds.dates!!.toList(), back.records.map { it.epochSecond })
        assertEquals(DataOrigin.MANUAL, back.declaredOrigin)
        val csv = StringBuilder().also { SpinExport.csv(ds, it) }.toString()
        val again = SpinFileImporter.import(csv, WheelKind.SINGLE_ZERO)
        assertEquals(ds.pockets, again.records.map { it.pocket })
        assertFailsWith<KbrlFormatException> { SpinFileImporter.import("{\"format\":\"otra\",\"spins\":[]}", WheelKind.SINGLE_ZERO) }
    }

    @Test
    fun csvIsExcelFriendlyAndSafe() {
        val sb = StringBuilder()
        CsvWriter(sb).text("=SUMA(A1)").text("a;b").text("dijo \"hola\"").dec(-1.5).dec(1.0 / 3, 4).int(-7).end()
        assertEquals("\uFEFF'=SUMA(A1);\"a;b\";\"dijo \"\"hola\"\"\";-1,5;0,3333;-7\r\n", sb.toString())
        assertEquals(listOf("a;b", "x\"y", ""), CsvWriter.split("\"a;b\";\"x\"\"y\";", ';'))
    }

    @Test
    fun massExperimentReplaysAndStreamsRows() {
        val s = lib("p02-martingala")
        val sim = MassSimulation(RouletteRules.EUROPEAN, s, MassConfig(300, 77L, 200))
        val acc = sim.runAll(blockSize = 64)!!
        val rec = Experiments.fromMass("e1", "Prueba", 1L, s, sim, acc, StatsReports.mass(sim, acc), fmt, StorageMode.SAMPLED, 10, setOf("t"))
        val decoded = ExperimentCodec.decode(ExperimentCodec.encode(rec))
        assertEquals(rec, decoded)
        val runner = ExperimentRunner(decoded)
        val out = runner.replay()!!
        assertTrue(out.matches(rec))
        val full = StringBuilder()
        assertEquals(300L, runner.writeRows(full, StorageMode.FULL))
        val lines = full.lines().filter { it.isNotBlank() }
        assertEquals(301, lines.size)
        val nets = acc.values({ it.net })
        assertEquals(Money(nets[0]).toBigDecimal().stripTrailingZeros().toPlainString().replace('.', ','), lines[1].split(';')[1])
        val sampled = StringBuilder()
        assertEquals(30L, runner.writeRows(sampled, StorageMode.SAMPLED, 10))
        assertEquals(30L, runner.rows(StorageMode.SAMPLED, 10))
        assertEquals(lines[11], sampled.lines()[2])
        // Una huella alterada no coincide.
        assertTrue(!out.matches(rec.copy(fingerprint = rec.fingerprint + "x")))
    }

    @Test
    fun sessionSpinsAndComparisonReplay() {
        val s = lib("p08-fibonacci")
        val capped = s.copy(session = s.session.copy(maxSpins = minOf(s.session.maxSpins ?: Long.MAX_VALUE, 500)))
        val a = SessionAnalysis.run(RouletteRules.EUROPEAN, capped, RandomSpinSource(PocketSampler(WheelProbabilities.balanced(WheelKind.SINGLE_ZERO), Xoshiro256StarStar(9L))))!!
        val rec = Experiments.fromSession("e2", "S", 1L, s, 9L, 500, a, StatsReports.session(a), fmt)
        val runner = ExperimentRunner(ExperimentCodec.decode(ExperimentCodec.encode(rec)))
        assertTrue(runner.replay()!!.matches(rec))
        val rows = StringBuilder()
        assertEquals(a.result.rounds, runner.writeRows(rows, StorageMode.FULL))

        for (rules in listOf(RouletteRules.EUROPEAN, RouletteRules.FRENCH_EN_PRISON)) {
            val layout = BetLayout.EMPTY.plus(BetCatalog.of(rules).ofType(BetType.RED).first(), Money.ofUnits(1))
            val fs = SpinFrequencySimulation(rules, layout, 5L)
            fs.step(20_000)
            val report = fs.report()
            val rs = Experiments.fromSpins("e3", "T", 1L, rules, layout, 5L, 20_000, report, fmt)
            val r3 = ExperimentRunner(ExperimentCodec.decode(ExperimentCodec.encode(rs)))
            assertTrue(r3.replay()!!.matches(rs))
            val spins = StringBuilder()
            assertEquals(20_000L, r3.writeRows(spins, StorageMode.FULL))
            if (rules == RouletteRules.EUROPEAN) {
                // Las casillas exportadas reproducen exactamente el conteo del informe.
                val counts = spins.lines().drop(1).filter { it.isNotBlank() }.groupingBy { it.split(';')[1] }.eachCount()
                for (p in WheelKind.SINGLE_ZERO.pockets) assertEquals(report.counts[p.index], (counts[p.label] ?: 0).toLong())
            }
        }

        val list = listOf(lib("p01-plana"), lib("p11-paroli"))
        val c = StrategyComparison(RouletteRules.EUROPEAN, list, 100, 3L, 100)
        val accs = c.runAll()!!
        val rc = Experiments.fromComparison("e4", "C", 1L, c, list, c.simulations.zip(accs).map { (x, y) -> StatsReports.mass(x, y) },
            accs.joinToString("|") { Experiments.fingerprint(it) }, fmt)
        val r4 = ExperimentRunner(ExperimentCodec.decode(ExperimentCodec.encode(rc)))
        assertTrue(r4.replay()!!.matches(rc))
        val csv = StringBuilder().also { ReportCsv.summary(rc, it) }.toString()
        assertTrue("Apuesta plana" in csv || list[0].name in csv)
        assertTrue("Semilla;3" in csv)
        assertEquals(200L, r4.writeRows(StringBuilder(), StorageMode.FULL))
        assertEquals(ExperimentKind.COMPARISON, r4.record.kind)
    }

    @Test
    fun cancelledReplayReturnsNull() {
        val s = lib("p01-plana")
        val sim = MassSimulation(RouletteRules.EUROPEAN, s, MassConfig(50, 1L, 50))
        val acc = sim.runAll()!!
        val rec = Experiments.fromMass("e", "n", 1L, s, sim, acc, StatsReports.mass(sim, acc), fmt)
        assertNull(ExperimentRunner(rec).replay(cancelled = { true }))
    }

    @Test
    fun backupRoundTrip() {
        val ds = SpinFileImporter.import("2026-12-24 0 32 15\n", WheelKind.SINGLE_ZERO).toDatasets("d1", "D", WheelKind.SINGLE_ZERO, DataOrigin.HISTORICAL).single()
        val profile = WheelProfile.fromCounts("p1", "P", WheelKind.SINGLE_ZERO, LongArray(37) { 2 }.also { it[17] = 9 }, DataOrigin.HISTORICAL)
        val s = lib("p01-plana")
        val sim = MassSimulation(RouletteRules.EUROPEAN, s, MassConfig(20, 1L, 20))
        val acc = sim.runAll()!!
        val rec = Experiments.fromMass("e", "n", 1L, s, sim, acc, StatsReports.mass(sim, acc), fmt)
        val b = Backup(5L, "0.7.0", mapOf("theme" to "DARK"), listOf(s.copy(id = "u1", name = "Mía")), setOf("p02-martingala"),
            listOf(SavedLayoutEntry("rojo", "european", "v1 RED=1")), listOf(profile), listOf(ds), listOf(rec))
        val back = BackupCodec.decode(BackupCodec.encode(b))
        assertEquals(b.settings, back.settings)
        assertEquals(b.favorites, back.favorites)
        assertEquals(b.layouts, back.layouts)
        assertEquals(b.profiles, back.profiles)
        assertEquals(ds.pockets, back.datasets.single().pockets)
        assertEquals(ds.dates!!.toList(), back.datasets.single().dates!!.toList())
        assertEquals(listOf(rec), back.experiments)
        assertEquals("Mía", back.strategies.single().name)
        assertEquals(3L, back.totalSpins)
        assertFailsWith<KbrlFormatException> { BackupCodec.decode("{\"format\":\"kbrl-backup\",\"version\":9,\"createdAt\":1}") }
    }
}
