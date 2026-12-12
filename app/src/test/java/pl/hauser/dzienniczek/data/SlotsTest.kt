package pl.hauser.dzienniczek.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class SlotsTest {
    @Test
    fun slotOfTime() {
        assertEquals(0, Slots.slotOf(LocalTime.of(0, 0)))
        assertEquals(28, Slots.slotOf(LocalTime.of(14, 12)))
        assertEquals(29, Slots.slotOf(LocalTime.of(14, 30)))
        assertEquals(47, Slots.slotOf(LocalTime.of(23, 59)))
    }

    @Test
    fun labels() {
        assertEquals("14:00–14:30", Slots.label(28))
        assertEquals("23:30–24:00", Slots.label(47))
    }

    @Test
    fun lastCompletedAsksAboutPreviousHalfHour() {
        val ref = Slots.lastCompleted(LocalDateTime.of(2026, 12, 5, 14, 30))
        assertEquals(SlotRef(LocalDate.of(2026, 12, 5), 28), ref)
    }

    @Test
    fun lastCompletedCrossesMidnight() {
        val ref = Slots.lastCompleted(LocalDateTime.of(2026, 12, 6, 0, 5))
        assertEquals(SlotRef(LocalDate.of(2026, 12, 5), 47), ref)
    }

    @Test
    fun nextBoundary() {
        assertEquals(
            LocalDateTime.of(2026, 12, 5, 14, 30),
            Slots.nextBoundary(LocalDateTime.of(2026, 12, 5, 14, 12, 40)),
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 5, 15, 0),
            Slots.nextBoundary(LocalDateTime.of(2026, 12, 5, 14, 30)),
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 6, 0, 0),
            Slots.nextBoundary(LocalDateTime.of(2026, 12, 5, 23, 45)),
        )
    }
}
