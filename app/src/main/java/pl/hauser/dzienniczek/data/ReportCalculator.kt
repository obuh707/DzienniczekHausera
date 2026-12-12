package pl.hauser.dzienniczek.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Podsumowanie jak przy papierowym dzienniczku: średnia liczba godzin na dobę w każdym stanie.
 * Liczymy tylko wypełnione pola; [coverage] mówi, jaka część doby była wypełniona,
 * bo średnie z dziurawego dzienniczka trzeba czytać ostrożnie.
 */
data class DiaryReport(
    val days: Int,
    val hoursPerDay: Map<HauserState, Double>,
    /** Udział wypełnionych pól, 0..1. */
    val coverage: Double,
) {
    val awakeHoursPerDay: Double get() = hoursPerDay.filterKeys { it.isAwake }.values.sum()

    /** Odsetek czasu czuwania w danym stanie (0..1); 0, gdy brak danych z czuwania. */
    fun shareOfAwake(state: HauserState): Double =
        if (awakeHoursPerDay == 0.0) 0.0 else hoursPerDay.getValue(state) / awakeHoursPerDay

    /** „Dobry czas ON” w badaniach klinicznych: ON bez dyskinez + ON z niekłopotliwymi. */
    val goodOnHoursPerDay: Double
        get() = hoursPerDay.getValue(HauserState.ON) + hoursPerDay.getValue(HauserState.ON_NON_TROUBLESOME_DYSK)
}

object ReportCalculator {
    private const val HOURS_PER_SLOT = 0.5

    /** Wpis później niż godzinę po końcu pola traktujemy jako uzupełnienie wstecz (pompa z historii). */
    const val LATE_AFTER_MS = 60 * 60_000L

    fun summarize(
        entries: List<DiaryEntry>,
        from: LocalDate,
        to: LocalDate,
    ): DiaryReport {
        require(!to.isBefore(from)) { "Koniec okresu przed początkiem" }
        val days = ChronoUnit.DAYS.between(from, to).toInt() + 1
        val inRange = entries.filter {
            val d = LocalDate.parse(it.date)
            !d.isBefore(from) && !d.isAfter(to)
        }
        val counts = inRange.groupingBy { it.hauserState }.eachCount()
        val hours = HauserState.entries.associateWith { state ->
            (counts[state] ?: 0) * HOURS_PER_SLOT / days
        }
        return DiaryReport(
            days = days,
            hoursPerDay = hours,
            coverage = inRange.size.toDouble() / (days * Slots.PER_DAY),
        )
    }
}
