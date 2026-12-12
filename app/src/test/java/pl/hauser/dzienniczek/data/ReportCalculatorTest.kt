package pl.hauser.dzienniczek.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReportCalculatorTest {
    private fun entry(date: String, slot: Int, state: HauserState) =
        DiaryEntry(date, slot, state.code, null, null, "app", 0L)

    @Test
    fun fullDay() {
        // 16 pól snu (8 h), 8 OFF (4 h), 20 ON (10 h), 4 ON z kłopotliwymi (2 h)
        val states = List(16) { HauserState.SLEEP } + List(8) { HauserState.OFF } +
            List(20) { HauserState.ON } + List(4) { HauserState.ON_TROUBLESOME_DYSK }
        val entries = states.mapIndexed { i, s -> entry("2026-12-05", i, s) }
        val day = LocalDate.of(2026, 12, 5)

        val r = ReportCalculator.summarize(entries, day, day)

        assertEquals(8.0, r.hoursPerDay.getValue(HauserState.SLEEP), 1e-9)
        assertEquals(4.0, r.hoursPerDay.getValue(HauserState.OFF), 1e-9)
        assertEquals(16.0, r.awakeHoursPerDay, 1e-9)
        assertEquals(0.25, r.shareOfAwake(HauserState.OFF), 1e-9)
        assertEquals(10.0, r.goodOnHoursPerDay, 1e-9)
        assertEquals(1.0, r.coverage, 1e-9)
    }

    @Test
    fun averagesOverDaysAndIgnoresOutOfRange() {
        val entries = listOf(
            entry("2026-12-04", 20, HauserState.OFF),
            entry("2026-12-05", 20, HauserState.OFF),
            entry("2026-12-06", 20, HauserState.OFF), // poza zakresem
        )
        val r = ReportCalculator.summarize(entries, LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 5))

        assertEquals(2, r.days)
        assertEquals(0.5, r.hoursPerDay.getValue(HauserState.OFF), 1e-9)
        assertEquals(2.0 / 96, r.coverage, 1e-9)
    }

    @Test
    fun noAwakeDataGivesZeroShare() {
        val day = LocalDate.of(2026, 12, 5)
        val r = ReportCalculator.summarize(listOf(entry("2026-12-05", 0, HauserState.SLEEP)), day, day)
        assertEquals(0.0, r.shareOfAwake(HauserState.OFF), 1e-9)
    }
}
