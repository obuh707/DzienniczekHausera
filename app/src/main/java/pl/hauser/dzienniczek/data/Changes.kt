package pl.hauser.dzienniczek.data

import kotlin.math.abs

/** Podsumowanie jednego okresu (np. 4 tygodni) do porównania z poprzednim. */
data class WindowStats(
    /** Udział wypełnionych pól dzienniczka 0..1 – przy małym nie porównujemy godzin OFF. */
    val coverage: Double,
    val offHoursPerDay: Double?,
    val troublesomeDyskHoursPerDay: Double?,
    /** Mediana wyniku testu obracania dłoni w % normy. */
    val rotationPct: Double?,
    /** Mediana wyniku stukania w % normy. */
    val tapPct: Double?,
    /** Średni wynik łączny ankiety objawów. */
    val surveyTotal: Double?,
    val falls: Int,
    val freezes: Int,
)

enum class Trend { WORSE, BETTER, STABLE }

data class Change(
    val label: String,
    val before: Double,
    val after: Double,
    /** Jak wyświetlić wartość, np. "%.1f h/dobę". */
    val format: String,
    val trend: Trend,
)

/**
 * Wykrywanie wyraźnych zmian między dwoma okresami. Progi celowo dość wysokie,
 * żeby nie alarmować przy codziennych wahaniach. To tylko podpowiedź do rozmowy
 * z lekarzem – aplikacja niczego nie diagnozuje.
 */
object ChangeDetector {
    const val MIN_COVERAGE = 0.25

    fun compare(before: WindowStats, after: WindowStats): List<Change> {
        val out = ArrayList<Change>()
        val diaryOk = before.coverage >= MIN_COVERAGE && after.coverage >= MIN_COVERAGE

        fun hours(label: String, b: Double?, a: Double?, minDiff: Double) {
            if (!diaryOk || b == null || a == null) return
            val d = a - b
            val relative = if (b > 0) abs(d) / b else if (a > 0) 1.0 else 0.0
            val trend = when {
                abs(d) >= minDiff && relative >= 0.25 -> if (d > 0) Trend.WORSE else Trend.BETTER
                else -> Trend.STABLE
            }
            out += Change(label, b, a, "%.1f h/dobę", trend)
        }
        hours("Czas OFF", before.offHoursPerDay, after.offHoursPerDay, 1.0)
        hours("ON z kłopotliwymi dyskinezami", before.troublesomeDyskHoursPerDay, after.troublesomeDyskHoursPerDay, 0.5)

        fun pct(label: String, b: Double?, a: Double?) {
            if (b == null || a == null) return
            val d = a - b
            val trend = when {
                d <= -15 -> Trend.WORSE
                d >= 15 -> Trend.BETTER
                else -> Trend.STABLE
            }
            out += Change(label, b, a, "%.0f%% normy", trend)
        }
        pct("Test obracania dłoni", before.rotationPct, after.rotationPct)
        pct("Test stukania palcem", before.tapPct, after.tapPct)

        if (before.surveyTotal != null && after.surveyTotal != null) {
            val b = before.surveyTotal
            val a = after.surveyTotal
            val d = a - b
            val relative = if (b > 0) abs(d) / b else if (a > 0) 1.0 else 0.0
            val trend = when {
                abs(d) >= 50 && relative >= 0.15 -> if (d > 0) Trend.WORSE else Trend.BETTER
                else -> Trend.STABLE
            }
            out += Change("Ankieta objawów (wynik łączny)", b, a, "%.0f pkt", trend)
        }

        fun count(label: String, b: Int, a: Int, minAfter: Int) {
            if (a == 0 && b == 0) return
            val trend = when {
                a >= minAfter && a >= b * 1.5 && a > b -> Trend.WORSE
                b >= minAfter && b >= a * 1.5 && b > a -> Trend.BETTER
                else -> Trend.STABLE
            }
            out += Change(label, b.toDouble(), a.toDouble(), "%.0f", trend)
        }
        count("Upadki", before.falls, after.falls, 2)
        count("Zamrożenia chodu", before.freezes, after.freezes, 3)
        return out
    }
}
