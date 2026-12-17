package pl.hauser.dzienniczek.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ActivityCalculatorTest {
    private val d1 = LocalDate.of(2026, 12, 1)
    private val d2 = LocalDate.of(2026, 12, 2)

    private fun entry(d: LocalDate, slot: Int, s: HauserState) = DiaryEntry(d.toString(), slot, s.code, null, null, "app", 0)

    @Test
    fun averagesByState() {
        val entries = listOf(
            entry(d1, 2, HauserState.SLEEP), entry(d1, 3, HauserState.SLEEP),
            entry(d1, 20, HauserState.OFF), entry(d1, 21, HauserState.OFF),
            entry(d1, 24, HauserState.ON), entry(d1, 25, HauserState.ON),
        )
        val activity = ActivityData(
            steps = mapOf(
                SlotRef(d1, 20) to 40L, SlotRef(d1, 21) to 60L,
                SlotRef(d1, 24) to 400L, SlotRef(d1, 25) to 600L,
                SlotRef(d1, 30) to 900L, // pole bez wpisu – liczy się tylko do sumy dziennej
            ),
            heartRate = mapOf(
                SlotRef(d1, 2) to HrStat(56, 52, 60), SlotRef(d1, 3) to HrStat(58, 55, 62),
                SlotRef(d1, 24) to HrStat(80, 70, 95),
            ),
        )
        val s = ActivityCalculator.summarize(entries, activity)
        assertEquals(50.0, s.byState.getValue(HauserState.OFF).stepsPer30Min!!, 1e-9)
        assertEquals(500.0, s.byState.getValue(HauserState.ON).stepsPer30Min!!, 1e-9)
        assertEquals(80.0, s.byState.getValue(HauserState.ON).heartRateAvg!!, 1e-9)
        assertEquals(57.0, s.sleepHeartRate!!, 1e-9)
        assertNull(s.byState.getValue(HauserState.ON_TROUBLESOME_DYSK).stepsPer30Min)
        assertEquals(2000.0, s.stepsPerDay!!, 1e-9)
        assertEquals(1, s.daysWithSteps)
        // Ogólna średnia tętna liczy też pola bez wpisu w dzienniczku.
        assertEquals((56 + 58 + 80) / 3.0, s.heartRateAll!!, 1e-9)
        assertEquals(3, s.heartRateSlots)
    }

    @Test
    fun stepsPerDayIgnoresDaysWithoutData() {
        val activity = ActivityData(
            steps = mapOf(SlotRef(d1, 20) to 3000L, SlotRef(d2, 20) to 5000L),
            heartRate = emptyMap(),
        )
        val s = ActivityCalculator.summarize(emptyList(), activity)
        assertEquals(4000.0, s.stepsPerDay!!, 1e-9)
        assertNull(s.sleepHeartRate)
    }
}
