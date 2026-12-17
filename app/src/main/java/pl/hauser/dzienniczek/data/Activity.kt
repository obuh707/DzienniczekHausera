package pl.hauser.dzienniczek.data

import java.time.LocalDate

/** Tętno w jednym 30-minutowym polu (uderzenia/min). */
data class HrStat(val avg: Long, val min: Long, val max: Long)

/**
 * Dane z zegarka pobrane z Health Connect, przypisane do pól dzienniczka (po 30 min).
 * Nie zapisujemy ich w bazie – Health Connect jest ich magazynem, czytamy przy otwarciu raportu.
 */
data class ActivityData(
    val steps: Map<SlotRef, Long>,
    val heartRate: Map<SlotRef, HrStat>,
) {
    val isEmpty: Boolean get() = steps.isEmpty() && heartRate.isEmpty()
}

/** Średnie dla jednego stanu Hausera. */
data class StateActivity(
    /** Pola tego stanu, dla których są dane o krokach. */
    val slotsWithSteps: Int,
    /** Średnio kroków na 30 minut; null bez danych. */
    val stepsPer30Min: Double?,
    /** Średnie tętno; null bez danych. */
    val heartRateAvg: Double?,
)

data class ActivitySummary(
    /** Średnio kroków na dobę – tylko z dni, w których zegarek zapisał kroki. */
    val stepsPerDay: Double?,
    val daysWithSteps: Int,
    val byState: Map<HauserState, StateActivity>,
    /** Średnie tętno w polach oznaczonych jako sen. */
    val sleepHeartRate: Double?,
    /** Średnie tętno ze wszystkich pól z pomiarem – także bez wpisu w dzienniczku. */
    val heartRateAll: Double? = null,
    /** Liczba pól (po 30 min) z pomiarem tętna. */
    val heartRateSlots: Int = 0,
)

object ActivityCalculator {
    fun summarize(entries: List<DiaryEntry>, activity: ActivityData): ActivitySummary {
        val stepDays = activity.steps.entries.groupBy({ it.key.date }, { it.value })
        val dailyTotals = stepDays.values.map { it.sum() }.filter { it > 0 }

        val stateOf: Map<SlotRef, HauserState> = entries.associate { SlotRef(LocalDate.parse(it.date), it.slot) to it.hauserState }
        val byState = HauserState.entries.associateWith { state ->
            val slots = stateOf.filterValues { it == state }.keys
            val steps = slots.mapNotNull { activity.steps[it] }
            val hr = slots.mapNotNull { activity.heartRate[it]?.avg }
            StateActivity(
                slotsWithSteps = steps.size,
                stepsPer30Min = if (steps.isEmpty()) null else steps.average(),
                heartRateAvg = if (hr.isEmpty()) null else hr.average(),
            )
        }
        return ActivitySummary(
            stepsPerDay = if (dailyTotals.isEmpty()) null else dailyTotals.average(),
            daysWithSteps = dailyTotals.size,
            byState = byState,
            sleepHeartRate = byState.getValue(HauserState.SLEEP).heartRateAvg,
            heartRateAll = activity.heartRate.values.map { it.avg }.takeIf { it.isNotEmpty() }?.average(),
            heartRateSlots = activity.heartRate.size,
        )
    }
}
