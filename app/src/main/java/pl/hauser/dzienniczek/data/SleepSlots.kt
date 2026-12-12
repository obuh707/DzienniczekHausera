package pl.hauser.dzienniczek.data

import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

data class TimeInterval(val start: Instant, val end: Instant) {
    fun overlapSeconds(a: Instant, b: Instant): Long {
        val s = maxOf(start, a)
        val e = minOf(end, b)
        return if (e.isAfter(s)) Duration.between(s, e).seconds else 0
    }
}

/** Jeden okres snu z zegarka (noc albo drzemka) i jego pola, których jeszcze nie ma w dzienniczku. */
data class SleepPeriod(val start: LocalDateTime, val end: LocalDateTime, val slots: List<SlotRef>)

/** Propozycja z zegarka: które pola wpisać jako „Sen”. Pacjent ją zatwierdza albo pomija. */
data class SleepSuggestion(val periods: List<SleepPeriod>) {
    val slots: List<SlotRef> get() = periods.flatMap { it.slots }
}

/**
 * Zamiana sesji snu (np. z Mi Fitness przez Health Connect) na pola dzienniczka.
 * Pole liczy się jako sen, gdy sen (bez faz czuwania) zajmuje w nim co najmniej 15 z 30 minut –
 * tak samo, jak pacjent zaznaczyłby stan, który „przeważał”.
 */
object SleepSlots {
    private const val MIN_SLEEP_SECONDS = 15 * 60L

    fun toSlots(sessions: List<TimeInterval>, awake: List<TimeInterval>, zone: ZoneId): List<SlotRef> {
        val result = sortedSetOf<SlotRef>(compareBy({ it.date }, { it.slot }))
        for (session in sessions) {
            val startLocal = LocalDateTime.ofInstant(session.start, zone)
            var slot = Slots.current(startLocal)
            while (true) {
                val slotStart = slot.start.atZone(zone).toInstant()
                if (!slotStart.isBefore(session.end)) break
                val slotEnd = slot.start.plusMinutes(Slots.MINUTES.toLong()).atZone(zone).toInstant()
                val asleep = sessions.sumOf { it.overlapSeconds(slotStart, slotEnd) } -
                    awake.sumOf { it.overlapSeconds(slotStart, slotEnd) }
                if (asleep >= MIN_SLEEP_SECONDS) result.add(slot)
                slot = Slots.current(slot.start.plusMinutes(Slots.MINUTES.toLong()))
            }
        }
        return result.toList()
    }

    /**
     * Okresy snu (np. z ostatnich 7 dni) z polami do wpisania. Nakładające się sesje
     * (np. ten sam sen zapisany przez dwie aplikacje) łączymy, żeby nie liczyć ich podwójnie.
     * null, gdy nie ma nic nowego do wpisania.
     */
    fun suggestion(
        sessions: List<TimeInterval>,
        awake: List<TimeInterval>,
        alreadyFilled: Set<SlotRef>,
        zone: ZoneId,
    ): SleepSuggestion? {
        val taken = alreadyFilled.toMutableSet()
        val periods = merge(sessions).mapNotNull { session ->
            val slots = toSlots(listOf(session), awake, zone).filterNot { it in taken }
            taken += slots
            if (slots.isEmpty()) {
                null
            } else {
                SleepPeriod(
                    start = LocalDateTime.ofInstant(session.start, zone),
                    end = LocalDateTime.ofInstant(session.end, zone),
                    slots = slots,
                )
            }
        }
        return if (periods.isEmpty()) null else SleepSuggestion(periods)
    }

    internal fun merge(sessions: List<TimeInterval>): List<TimeInterval> {
        val out = ArrayList<TimeInterval>()
        for (s in sessions.sortedBy { it.start }) {
            val last = out.lastOrNull()
            if (last != null && !s.start.isAfter(last.end)) {
                out[out.lastIndex] = TimeInterval(last.start, maxOf(last.end, s.end))
            } else {
                out += s
            }
        }
        return out
    }
}
