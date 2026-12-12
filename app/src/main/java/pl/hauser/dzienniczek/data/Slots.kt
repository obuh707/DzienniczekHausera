package pl.hauser.dzienniczek.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Doba podzielona na 48 pól po 30 minut, jak w papierowym dzienniczku. */
data class SlotRef(val date: LocalDate, val slot: Int) {
    init {
        require(slot in 0 until Slots.PER_DAY) { "Pole poza zakresem: $slot" }
    }

    val start: LocalDateTime get() = date.atTime(Slots.startTime(slot))
    val label: String get() = Slots.label(slot)
}

object Slots {
    const val PER_DAY = 48
    const val MINUTES = 30

    fun slotOf(time: LocalTime): Int = time.hour * 2 + time.minute / MINUTES

    fun startTime(slot: Int): LocalTime = LocalTime.of(slot / 2, (slot % 2) * MINUTES)

    /** Np. "14:00–14:30"; ostatnie pole kończy się o "24:00". */
    fun label(slot: Int): String {
        val start = startTime(slot)
        val endMinutes = (slot + 1) * MINUTES
        val end = "%d:%02d".format(endMinutes / 60, endMinutes % 60)
        return "%d:%02d–%s".format(start.hour, start.minute, end)
    }

    /** Pole, które właśnie trwa – do wpisu „teraz” w aplikacji. */
    fun current(now: LocalDateTime): SlotRef =
        SlotRef(now.toLocalDate(), slotOf(now.toLocalTime()))

    /**
     * Ostatnie ZAKOŃCZONE pole – o nie pyta przypomnienie.
     * O 14:30 (i do 14:59) chodzi o 14:00–14:30. Działa też przez północ.
     */
    fun lastCompleted(now: LocalDateTime): SlotRef = current(now.minusMinutes(MINUTES.toLong()))

    /** Najbliższa pełna lub wpół do godziny, ściśle po [now] – termin kolejnego przypomnienia. */
    fun nextBoundary(now: LocalDateTime): LocalDateTime {
        val slotStart = now.toLocalDate().atTime(startTime(slotOf(now.toLocalTime())))
        return slotStart.plusMinutes(MINUTES.toLong())
    }
}
