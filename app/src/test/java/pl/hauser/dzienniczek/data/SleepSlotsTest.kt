package pl.hauser.dzienniczek.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class SleepSlotsTest {
    private val zone = ZoneId.of("Europe/Warsaw")
    private fun at(d: Int, h: Int, m: Int) = LocalDateTime.of(2026, 12, d, h, m).atZone(zone).toInstant()
    private fun iv(d1: Int, h1: Int, m1: Int, d2: Int, h2: Int, m2: Int) = TimeInterval(at(d1, h1, m1), at(d2, h2, m2))

    @Test
    fun nightAcrossMidnight() {
        // Sen 23:10–6:35: pole 23:00–23:30 ma 20 min snu (liczy się), 6:30–7:00 tylko 5 min (nie).
        val slots = SleepSlots.toSlots(listOf(iv(5, 23, 10, 6, 6, 35)), emptyList(), zone)
        assertEquals(SlotRef(LocalDate.of(2026, 12, 5), 46), slots.first())
        assertEquals(SlotRef(LocalDate.of(2026, 12, 6), 12), slots.last()) // 6:00–6:30
        assertEquals(2 + 13, slots.size)
    }

    @Test
    fun awakePhaseRemovesSlot() {
        val night = iv(5, 23, 0, 6, 6, 0)
        val awake = iv(6, 2, 0, 6, 2, 30) // całe pole 2:00–2:30 bez snu
        val slots = SleepSlots.toSlots(listOf(night), listOf(awake), zone)
        assertTrue(SlotRef(LocalDate.of(2026, 12, 6), 4) !in slots)
        assertTrue(SlotRef(LocalDate.of(2026, 12, 6), 5) in slots)
    }

    @Test
    fun shortNapBelowThresholdIgnored() {
        assertTrue(SleepSlots.toSlots(listOf(iv(6, 14, 5, 6, 14, 15)), emptyList(), zone).isEmpty())
    }

    @Test
    fun suggestionSkipsFilledSlots() {
        val night = listOf(iv(5, 23, 0, 6, 0, 0)) // pola 46 i 47
        val filled = setOf(SlotRef(LocalDate.of(2026, 12, 5), 46))
        val s = SleepSlots.suggestion(night, emptyList(), filled, zone)!!
        assertEquals(listOf(SlotRef(LocalDate.of(2026, 12, 5), 47)), s.slots)

        val all = filled + SlotRef(LocalDate.of(2026, 12, 5), 47)
        assertNull(SleepSlots.suggestion(night, emptyList(), all, zone))
    }

    @Test
    fun severalNightsAndDuplicateSources() {
        val nights = listOf(
            iv(3, 23, 0, 4, 7, 0),
            iv(4, 22, 30, 5, 6, 30),
            iv(4, 22, 40, 5, 6, 20), // ten sam sen z innej aplikacji – nakłada się
            iv(5, 14, 0, 5, 14, 45), // drzemka
        )
        val s = SleepSlots.suggestion(nights, emptyList(), emptySet(), zone)!!
        assertEquals(3, s.periods.size)
        assertEquals(16 + 16 + 2, s.slots.size) // drzemka 14:00–14:45 zajmuje 2 pola (30 i 15 min)
        assertEquals(s.slots.size, s.slots.toSet().size)
    }
}
