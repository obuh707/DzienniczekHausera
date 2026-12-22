package pl.hauser.dzienniczek.report

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import pl.hauser.analysis.BalanceMetrics
import pl.hauser.analysis.Baseline
import pl.hauser.analysis.MotionTest
import pl.hauser.analysis.TugMetrics
import pl.hauser.analysis.TapAnalyzer
import pl.hauser.dzienniczek.data.EventType
import pl.hauser.dzienniczek.data.HauserState
import pl.hauser.dzienniczek.data.SymptomSurvey
import pl.hauser.dzienniczek.data.Symptoms
import pl.hauser.dzienniczek.data.Trend
import pl.hauser.dzienniczek.data.eventType
import pl.hauser.dzienniczek.data.scoreMap
import pl.hauser.dzienniczek.data.total
import pl.hauser.dzienniczek.data.MotionResult
import pl.hauser.dzienniczek.data.balance
import pl.hauser.dzienniczek.data.tug
import pl.hauser.dzienniczek.data.PumpProfile
import pl.hauser.dzienniczek.data.ReportData
import pl.hauser.dzienniczek.data.SlotRef
import pl.hauser.dzienniczek.data.Slots
import pl.hauser.dzienniczek.data.hauserState
import pl.hauser.dzienniczek.data.toMetrics
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Karta Hausera do wydruku: A4 poziomo, jeden wiersz na dobę, 48 pól.
 * W polach są też litery, żeby karta była czytelna na czarno-białej drukarce.
 */
object HauserPdf {
    private const val W = 842
    private const val H = 595
    private const val M = 28f

    private val PL = Locale("pl", "PL")
    private val dayFmt = DateTimeFormatter.ofPattern("EEE d.MM", PL)
    private val dateFmt = DateTimeFormatter.ofPattern("d.MM.yyyy", PL)
    private val timeFmt = DateTimeFormatter.ofPattern("d.MM H:mm", PL)

    /** Litera na wydruku: S sen, O OFF, N ON, d ON z niekłopotliwymi, D ON z kłopotliwymi dyskinezami. */
    val HauserState.letter: String
        get() = when (this) {
            HauserState.SLEEP -> "S"
            HauserState.OFF -> "O"
            HauserState.ON -> "N"
            HauserState.ON_NON_TROUBLESOME_DYSK -> "d"
            HauserState.ON_TROUBLESOME_DYSK -> "D"
        }

    private val HauserState.argb: Int
        get() = when (this) {
            HauserState.SLEEP -> 0xFF3F4A5A.toInt()
            HauserState.OFF -> 0xFFE07A1F.toInt()
            HauserState.ON -> 0xFF1F6FB2.toInt()
            HauserState.ON_NON_TROUBLESOME_DYSK -> 0xFF7FB6E6.toInt()
            HauserState.ON_TROUBLESOME_DYSK -> 0xFF8B3FB8.toInt()
        }

    private val HauserState.lightText: Boolean
        get() = this != HauserState.ON_NON_TROUBLESOME_DYSK && this != HauserState.OFF

    fun write(data: ReportData, out: OutputStream) {
        val doc = PdfDocument()
        val pager = Pager(doc)
        try {
            header(pager, data)
            grid(pager, data)
            summary(pager, data)
            changes(pager, data)
            survey(pager, data)
            events(pager, data)
            activity(pager, data)
            pump(pager, data)
            infusions(pager, data)
            medications(pager, data)
            tests(pager, data)
            taps(pager, data)
            tug(pager, data)
            balance(pager, data)
            pager.finish()
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }

    // ---------- strony ----------

    private class Pager(private val doc: PdfDocument) {
        private var number = 0
        private var page: PdfDocument.Page? = null
        lateinit var canvas: Canvas
        var y = M

        init {
            newPage()
        }

        fun newPage() {
            page?.let { finishPage(it) }
            number++
            val p = doc.startPage(PdfDocument.PageInfo.Builder(W, H, number).create())
            page = p
            canvas = p.canvas
            y = M
        }

        /** Nowa strona, jeśli brakuje [needed] punktów do dołu. */
        fun ensure(needed: Number) {
            if (y + needed.toFloat() > H - M - 14) newPage()
        }

        private fun finishPage(p: PdfDocument.Page) {
            p.canvas.drawText(
                "Dzienniczek stanów on-off · strona $number · aplikacja zapisuje dane pacjenta, nie stawia diagnozy",
                M, H - M + 6, text(7f, Color.GRAY),
            )
            doc.finishPage(p)
        }

        fun finish() {
            page?.let { finishPage(it) }
            page = null
        }
    }

    private fun text(size: Float, color: Int = Color.BLACK, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun fill(color: Int) = Paint().apply { this.color = color; style = Paint.Style.FILL }

    // ---------- sekcje ----------

    private fun header(p: Pager, d: ReportData) {
        val days = ChronoUnit.DAYS.between(d.from, d.to) + 1
        p.canvas.drawText("Dzienniczek stanów on-off", M, p.y + 16, text(18f, bold = true))
        if (d.patientName.isNotBlank()) {
            val t = text(14f, bold = true)
            t.textAlign = Paint.Align.RIGHT
            p.canvas.drawText("Pacjent: ${d.patientName}", W - M, p.y + 16, t)
        }
        p.canvas.drawText(
            "${d.from.format(dateFmt)} – ${d.to.format(dateFmt)} ($days dni) · wypełnienie " +
                "${(d.summary.coverage * 100).toInt()}% pól · wygenerowano ${LocalDate.now().format(dateFmt)}",
            M, p.y + 32, text(9f, Color.DKGRAY),
        )
        p.y += 46
    }

    private fun grid(p: Pager, d: ReportData) {
        val labelW = 64f
        val cellW = (W - 2 * M - labelW) / Slots.PER_DAY
        val rowH = 20f
        val days = generateSequence(d.from) { it.plusDays(1) }.takeWhile { !it.isAfter(d.to) }.toList()
        val byDay = d.entries.groupBy { it.date }
        val zone = ZoneId.systemDefault()
        val dosesByDay = d.extraDoses.groupBy { Instant.ofEpochMilli(it.takenAt).atZone(zone).toLocalDate() }
        val medsByDay = d.intakes.groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }
        val medPaint = fill(0xFF2F7D45.toInt())
        val medRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 1f }

        val x0 = M + labelW
        val line = Paint().apply { color = 0xFFC9D1DB.toInt(); strokeWidth = 0.5f; style = Paint.Style.STROKE }
        val doseMark = fill(Color.BLACK)
        // Kroki z zegarka: słupki pod każdym dniem, skala wspólna dla okresu.
        val steps = d.activity?.steps.orEmpty()
        val stepsH = if (steps.isEmpty()) 0f else 9f
        // Zdarzenia: pas z kolorowymi literami pod dniem (tylko gdy w okresie są zdarzenia).
        val eventsByDay = d.events.groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }
        val evH = if (d.events.isEmpty()) 0f else 10f
        val maxSteps = (steps.values.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
        val stepsPaint = fill(0xFF8D99A6.toInt())

        // Godziny nad siatką – powtarzane na każdej stronie, gdy raport obejmuje wiele dni.
        fun hoursHeader() {
            for (h in 0..24 step 2) {
                p.canvas.drawText("$h", x0 + h * 2 * cellW - 3, p.y + 9, text(7f, Color.DKGRAY))
            }
            p.y += 13
        }
        p.ensure(13 + rowH * minOf(days.size, 3))
        hoursHeader()
        for (day in days) {
            if (p.y + rowH + stepsH + evH > H - M - 14) {
                p.newPage()
                hoursHeader()
            }
            val c = p.canvas
            c.drawText(day.format(dayFmt), M, p.y + 13, text(8f))
            val entries = byDay[day.toString()].orEmpty().associateBy { it.slot }
            for (slot in 0 until Slots.PER_DAY) {
                val x = x0 + slot * cellW
                val state = entries[slot]?.hauserState
                if (state != null) {
                    c.drawRect(x, p.y, x + cellW, p.y + rowH, fill(state.argb))
                    val t = text(7f, if (state.lightText) Color.WHITE else Color.BLACK, bold = true)
                    t.textAlign = Paint.Align.CENTER
                    c.drawText(state.letter, x + cellW / 2, p.y + rowH / 2 + 2.5f, t)
                }
                c.drawRect(x, p.y, x + cellW, p.y + rowH, line)
            }
            // Dawki dodatkowe: czarny trójkąt nad polem.
            dosesByDay[day].orEmpty().forEach { dose ->
                val t = Instant.ofEpochMilli(dose.takenAt).atZone(zone).toLocalTime()
                val x = x0 + (t.hour * 60 + t.minute) / 30f * cellW
                val path = Path().apply {
                    moveTo(x - 3, p.y - 1); lineTo(x + 3, p.y - 1); lineTo(x, p.y + 4); close()
                }
                c.drawPath(path, doseMark)
            }
            // Leki z listy: zielona kropka przy dolnej krawędzi pola, w którym przyjęto lek.
            medsByDay[day].orEmpty().forEach { m ->
                val t = Instant.ofEpochMilli(m.at).atZone(zone).toLocalTime()
                val x = x0 + (t.hour * 60 + t.minute) / 30f * cellW
                c.drawCircle(x, p.y + rowH - 3f, 3f, medPaint)
                c.drawCircle(x, p.y + rowH - 3f, 3f, medRing)
            }
            if (stepsH > 0) {
                val base = p.y + rowH + stepsH
                for (slot in 0 until Slots.PER_DAY) {
                    val v = steps[SlotRef(day, slot)] ?: continue
                    val h = (v / maxSteps).coerceIn(0f, 1f) * (stepsH - 1)
                    val x = x0 + slot * cellW
                    c.drawRect(x + 0.5f, base - h, x + cellW - 0.5f, base, stepsPaint)
                }
            }
            if (evH > 0) {
                val cy = p.y + rowH + stepsH + evH / 2 + 0.5f
                eventsByDay[day].orEmpty().forEach { e ->
                    val t = Instant.ofEpochMilli(e.at).atZone(zone).toLocalTime()
                    val x = x0 + (t.hour * 60 + t.minute) / 30f * cellW
                    c.drawCircle(x, cy, 4.5f, fill(e.eventType.argb.toInt()))
                    val lt = text(6f, Color.WHITE, bold = true)
                    lt.textAlign = Paint.Align.CENTER
                    c.drawText(e.eventType.letter, x, cy + 2.2f, lt)
                }
            }
            p.y += rowH + stepsH + evH + 3
        }
        p.ensure(30)
        val c = p.canvas
        // Legenda
        var x = M
        p.y += 6
        HauserState.entries.forEach { s ->
            c.drawRect(x, p.y, x + 10, p.y + 10, fill(s.argb))
            val label = "${s.letter} = ${s.label}"
            c.drawText(label, x + 14, p.y + 8.5f, text(8f))
            x += 22 + text(8f).measureText(label)
        }
        c.drawText(
            "▼ = dawka dodatkowa" +
                (if (d.intakes.isNotEmpty()) "   ● (zielona) = lek z listy" else "") +
                (if (stepsH > 0) "   szare słupki = kroki z zegarka" else "") +
                (if (evH > 0) "   zdarzenia: U upadek, Z zamrożenie, P posiłek białkowy, S skutek uboczny, I inne" else ""),
            x, p.y + 8.5f, text(8f),
        )
        p.y += 24
    }

    private fun summary(p: Pager, d: ReportData) {
        val s = d.summary
        p.ensure(110)
        val c = p.canvas
        c.drawText("Średnio na dobę", M, p.y + 12, text(11f, bold = true))
        p.y += 20
        val col = floatArrayOf(M, M + 220, M + 300)
        c.drawText("Stan", col[0], p.y + 9, text(8f, Color.DKGRAY))
        c.drawText("godz./dobę", col[1], p.y + 9, text(8f, Color.DKGRAY))
        c.drawText("% czuwania", col[2], p.y + 9, text(8f, Color.DKGRAY))
        p.y += 13
        HauserState.entries.forEach { st ->
            c.drawText(st.label, col[0], p.y + 9, text(9f))
            c.drawText(String.format(PL, "%.1f", s.hoursPerDay.getValue(st)), col[1], p.y + 9, text(9f))
            if (st.isAwake) {
                c.drawText(String.format(PL, "%.0f%%", s.shareOfAwake(st) * 100), col[2], p.y + 9, text(9f))
            }
            p.y += 12
        }
        c.drawText(
            String.format(PL, "Dobry czas ON (ON + ON z niekłopotliwymi dyskinezami): %.1f godz./dobę", s.goodOnHoursPerDay),
            col[0], p.y + 10, text(9f, bold = true),
        )
        p.y += 22
    }

    private fun pump(p: Pager, d: ReportData) {
        val cfg = d.pump
        val usedPump = d.entries.any { it.pumpRateMlH != null }
        if (!cfg.enabled && !usedPump) return
        p.ensure(50)
        val c = p.canvas
        c.drawText("Pompa", M, p.y + 12, text(11f, bold = true))
        p.y += 18
        val rates = PumpProfile.entries.joinToString(" · ") { "${it.label} ${cfg.formatRate(cfg.rates.getValue(it))}" }
        c.drawText("${cfg.drugName}: $rates · dawka dodatkowa ${String.format(PL, "%.2f", cfg.extraDoseMl)} ml", M, p.y + 9, text(9f))
        p.y += 13
        c.drawText("Dawki dodatkowe w okresie: ${d.extraDoses.size}", M, p.y + 9, text(9f))
        p.y += 13
        val zone = ZoneId.systemDefault()
        val changes = d.pumpEvents.filter { it.type == "profile" }
        if (changes.isNotEmpty()) {
            val txt = changes.takeLast(12).joinToString(", ") { e ->
                val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(e.at), zone).format(timeFmt)
                "$t → ${PumpProfile.fromCode(e.profile).shortLabel}"
            }
            c.drawText("Zmiany profilu: $txt", M, p.y + 9, text(8f, Color.DKGRAY))
            p.y += 13
        }
        p.y += 8
    }

    private fun tests(p: Pager, d: ReportData) {
        if (d.tests.isEmpty()) return
        val base = d.baseline.map { it.toMetrics() }
        val zone = ZoneId.systemDefault()
        p.ensure(40)
        p.canvas.drawText("Testy obracania dłoni (zegarek)", M, p.y + 12, text(11f, bold = true))
        p.y += 20
        val col = floatArrayOf(M, M + 90, M + 170, M + 240, M + 310, M + 380, M + 450)
        val head = listOf("kiedy", "tempo obr./s", "zakres °", "spadek %", "rytm %", "zatrzymania", "% normy")

        fun headerRow() {
            head.forEachIndexed { i, h -> p.canvas.drawText(h, col[i], p.y + 9, text(8f, Color.DKGRAY)) }
            p.y += 13
        }
        headerRow()
        d.tests.forEach { r ->
            if (p.y + 12 > H - M - 14) {
                p.newPage()
                headerRow()
            }
            val m = r.toMetrics()
            val pct = Baseline.percentOf(m, base)
            val cells = listOf(
                LocalDateTime.ofInstant(Instant.ofEpochMilli(r.takenAt), zone).format(timeFmt) + if (r.isBaseline) " (N)" else "",
                if (m.isReliable) String.format(PL, "%.1f", m.frequencyHz) else "—",
                if (m.isReliable) String.format(PL, "%.0f", m.amplitudeDeg) else "—",
                if (m.isReliable) String.format(PL, "%+.0f", m.decrementPct) else "—",
                if (m.isReliable) String.format(PL, "%.0f", m.regularityPct) else "—",
                "${m.hesitations}",
                pct?.toString() ?: "",
            )
            cells.forEachIndexed { i, v -> p.canvas.drawText(v, col[i], p.y + 9, text(9f)) }
            p.y += 12
        }
        p.canvas.drawText("(N) = test oznaczony przez pacjenta jako norma (dobry stan ON)", M, p.y + 10, text(7f, Color.GRAY))
        p.y += 16
    }

    private fun taps(p: Pager, d: ReportData) {
        if (d.taps.isEmpty()) return
        val zone = ZoneId.systemDefault()
        p.ensure(40)
        p.canvas.drawText("Testy stukania palcem (telefon, 10 s)", M, p.y + 12, text(11f, bold = true))
        p.y += 20
        val col = floatArrayOf(M, M + 90, M + 160, M + 240, M + 310, M + 380, M + 450, M + 530)
        val head = listOf("kiedy", "ręka", "tempo /s", "rytm %", "celność %", "zmiana %", "zatrzymania", "% normy")

        fun headerRow() {
            head.forEachIndexed { i, h -> p.canvas.drawText(h, col[i], p.y + 9, text(8f, Color.DKGRAY)) }
            p.y += 13
        }
        headerRow()
        d.taps.forEach { r ->
            if (p.y + 12 > H - M - 14) {
                p.newPage()
                headerRow()
            }
            val m = r.toMetrics()
            val base = d.tapBaseline.filter { it.hand == r.hand }.map { it.toMetrics() }
            val pct = TapAnalyzer.percentOfBaseline(m, base)
            val cells = listOf(
                LocalDateTime.ofInstant(Instant.ofEpochMilli(r.takenAt), zone).format(timeFmt) + if (r.isBaseline) " (N)" else "",
                if (r.hand == "left") "lewa" else "prawa",
                if (m.isReliable) String.format(PL, "%.1f", m.rateHz) else "—",
                if (m.isReliable) String.format(PL, "%.0f", m.regularityPct) else "—",
                String.format(PL, "%.0f", m.accuracyPct),
                if (m.isReliable) String.format(PL, "%+.0f", m.decrementPct) else "—",
                "${m.hesitations}",
                pct?.toString() ?: "",
            )
            cells.forEachIndexed { i, v -> p.canvas.drawText(v, col[i], p.y + 9, text(9f)) }
            p.y += 12
        }
        p.canvas.drawText("Norma liczona osobno dla każdej ręki. (N) = test oznaczony jako norma.", M, p.y + 10, text(7f, Color.GRAY))
        p.y += 16
    }

    /** Wspólny szkielet tabeli wyników z podziałem na strony. */
    private fun table(p: Pager, title: String, head: List<String>, col: FloatArray, rows: List<List<String>>, note: String) {
        if (rows.isEmpty()) return
        p.ensure(40)
        p.canvas.drawText(title, M, p.y + 12, text(11f, bold = true))
        p.y += 20
        fun headerRow() {
            head.forEachIndexed { i, h -> p.canvas.drawText(h, col[i], p.y + 9, text(8f, Color.DKGRAY)) }
            p.y += 13
        }
        headerRow()
        rows.forEach { cells ->
            if (p.y + 12 > H - M - 14) {
                p.newPage()
                headerRow()
            }
            cells.forEachIndexed { i, v -> p.canvas.drawText(v, col[i], p.y + 9, text(9f)) }
            p.y += 12
        }
        p.canvas.drawText(note, M, p.y + 10, text(7f, Color.GRAY))
        p.y += 16
    }

    private fun whenLabel(r: MotionResult): String =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(r.takenAt), ZoneId.systemDefault()).format(timeFmt) +
            if (r.isBaseline) " (N)" else ""

    private fun tug(p: Pager, d: ReportData) {
        val base = d.motionBaseline.filter { it.testType == MotionTest.TUG.key }.map { it.tug() }
        val rows = d.motion.filter { it.testType == MotionTest.TUG.key }.map { r ->
            val m = r.tug()
            listOf(
                whenLabel(r),
                String.format(PL, "%.1f", m.totalS),
                String.format(PL, "%.1f", m.standUpS),
                "${m.steps}",
                String.format(PL, "%.0f", m.cadence),
                "${m.turns}" + if (m.turns > 0) String.format(PL, " / %.1f s", m.turnS) else "",
                String.format(PL, "%.0f° (%s)", m.armSwingDeg, if (r.hand == "left") "L" else "P"),
                if (m.isReliable) TugMetrics.percentOfBaseline(m, base)?.toString() ?: "" else "niepewny",
            )
        }
        table(
            p, "Wstań i idź (zegarek)",
            listOf("kiedy", "czas s", "wstawanie s", "kroki", "kadencja/min", "obroty / śr. czas", "wymach ręki", "% normy"),
            floatArrayOf(M, M + 90, M + 150, M + 230, M + 280, M + 360, M + 460, M + 560),
            rows,
            "Czas całkowity mierzony dokładnie; fazy, kroki i obroty szacowane z czujników na nadgarstku.",
        )
    }

    private fun balance(p: Pager, d: ReportData) {
        val base = d.motionBaseline.filter { it.testType == MotionTest.BALANCE.key }.map { it.balance() }
        val rows = d.motion.filter { it.testType == MotionTest.BALANCE.key }.map { r ->
            val m = r.balance()
            listOf(
                whenLabel(r),
                String.format(PL, "%.0f", m.openSway),
                m.closedSway?.let { String.format(PL, "%.0f", it) } ?: "przerwano",
                m.rombergRatio?.let { String.format(PL, "×%.1f", it) } ?: "",
                "${m.corrections}",
                if (m.isReliable) BalanceMetrics.percentOfBaseline(m, base)?.toString() ?: "" else "",
            )
        }
        table(
            p, "Równowaga w staniu (zegarek przy mostku)",
            listOf("kiedy", "kołysanie, oczy otwarte", "oczy zamknięte", "zamkn./otw.", "korekty", "% normy"),
            floatArrayOf(M, M + 90, M + 210, M + 310, M + 390, M + 450),
            rows,
            "Kołysanie = RMS przyspieszenia poziomego w mm/s² (mniej = stabilniej). Korekty = gwałtowne ruchy (krok, złapanie się).",
        )
    }

    private fun infusions(p: Pager, d: ReportData) {
        val zone = ZoneId.systemDefault()
        val rows = d.infusionSites.map { s ->
            listOf(
                LocalDateTime.ofInstant(Instant.ofEpochMilli(s.at), zone).format(timeFmt),
                s.site,
                s.note,
            )
        }
        table(
            p, "Wkłucia pompy",
            listOf("kiedy", "miejsce", "uwagi"),
            floatArrayOf(M, M + 90, M + 260),
            rows,
            "Wpisy pacjenta: data i miejsce każdego wkłucia.",
        )
    }

    private fun activity(p: Pager, d: ReportData) {
        val a = d.activitySummary ?: return
        val rows = HauserState.entries.filter { it.isAwake }.mapNotNull { st ->
            val v = a.byState.getValue(st)
            if (v.stepsPer30Min == null && v.heartRateAvg == null) {
                null
            } else {
                listOf(
                    st.label,
                    v.stepsPer30Min?.let { String.format(PL, "%.0f", it) } ?: "—",
                    v.heartRateAvg?.let { String.format(PL, "%.0f", it) } ?: "—",
                )
            }
        }
        val extra = listOfNotNull(
            a.stepsPerDay?.let { String.format(PL, "Średnio %,.0f kroków/dobę (dni z danymi: %d)", it, a.daysWithSteps) },
            a.heartRateAll?.let { String.format(PL, "tętno: śr. %.0f/min", it) },
            a.sleepHeartRate?.let { String.format(PL, "tętno w czasie snu: śr. %.0f/min", it) },
        ).joinToString(" · ")
        if (rows.isEmpty() && extra.isEmpty()) return
        table(
            p, "Aktywność z zegarka (Health Connect)",
            listOf("stan", "kroki / 30 min", "tętno śr. /min"),
            floatArrayOf(M, M + 220, M + 320),
            rows,
            extra.ifEmpty { "Średnie z pól oznaczonych danym stanem." },
        )
    }

    private fun medications(p: Pager, d: ReportData) {
        val zone = ZoneId.systemDefault()
        val rows = d.intakes.map { i ->
            listOf(
                LocalDateTime.ofInstant(Instant.ofEpochMilli(i.at), zone).format(timeFmt),
                i.name,
                i.dose,
            )
        }
        table(
            p, "Leki przyjęte (poza pompą)",
            listOf("kiedy", "lek", "dawka"),
            floatArrayOf(M, M + 90, M + 300),
            rows,
            "Wpisy pacjenta z listy leków; na karcie Hausera oznaczone zieloną kropką.",
        )
    }

    private fun changes(p: Pager, d: ReportData) {
        val rows = d.changes.map { c ->
            listOf(
                c.label,
                String.format(PL, c.format, c.before),
                String.format(PL, c.format, c.after),
                when (c.trend) {
                    Trend.WORSE -> "gorzej"
                    Trend.BETTER -> "lepiej"
                    Trend.STABLE -> "bez wyraźnej zmiany"
                },
            )
        }
        table(
            p, "Zmiany: ostatnie 4 tygodnie wobec poprzednich 4",
            listOf("wskaźnik", "poprzednie 4 tyg.", "ostatnie 4 tyg.", "ocena"),
            floatArrayOf(M, M + 200, M + 310, M + 420),
            rows,
            "Porównanie niezależne od okresu raportu. Progi celowo wysokie; to podpowiedź do rozmowy, nie diagnoza.",
        )
    }

    private fun survey(p: Pager, d: ReportData) {
        val latest = d.surveys.lastOrNull() ?: return
        val previous = d.surveys.dropLast(1).lastOrNull() ?: d.surveyBefore
        val now = latest.scoreMap()
        val before = previous?.scoreMap().orEmpty()
        val rows = Symptoms.ranked(now, min = 1.0).map { (s, v) ->
            listOf(s.label, String.format(PL, "%.0f", v), before[s.key]?.let { String.format(PL, "%.0f", it) } ?: "")
        }
        val zone = ZoneId.systemDefault()
        fun dl(x: SymptomSurvey) = LocalDateTime.ofInstant(Instant.ofEpochMilli(x.at), zone).format(dateFmt)
        table(
            p,
            "Ankieta objawów (0–100, ostatnie 7 dni) – ${dl(latest)}, wynik łączny ${String.format(PL, "%.0f", latest.total())}" +
                (previous?.let { "; poprzednia ${dl(it)}: ${String.format(PL, "%.0f", it.total())}" } ?: ""),
            listOf("objaw (od najbardziej dokuczliwego)", "teraz", "poprzednio"),
            floatArrayOf(M, M + 260, M + 320),
            rows,
            (if (d.surveys.size > 1) "Przebieg w okresie: " + d.surveys.joinToString(", ") { "${dl(it)} ${String.format(PL, "%.0f", it.total())}" } + ". " else "") +
                "Własna lista objawów aplikacji – porównanie pacjenta z nim samym, nie skala kliniczna.",
        )
    }

    private fun events(p: Pager, d: ReportData) {
        val zone = ZoneId.systemDefault()
        val rows = d.events.map { e ->
            listOf(
                LocalDateTime.ofInstant(Instant.ofEpochMilli(e.at), zone).format(timeFmt),
                e.eventType.label,
                e.note,
            )
        }
        table(
            p, "Zdarzenia",
            listOf("kiedy", "zdarzenie", "opis"),
            floatArrayOf(M, M + 90, M + 220),
            rows,
            EventType.entries.mapNotNull { t -> d.events.count { it.eventType == t }.takeIf { it > 0 }?.let { "${t.label}: $it" } }.joinToString(" · "),
        )
    }
}
