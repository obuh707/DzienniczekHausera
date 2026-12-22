package pl.hauser.dzienniczek.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SurveyAndChangesTest {
    @Test
    fun surveyTotalAndRanking() {
        val scores = mapOf("tremor" to 60.0, "constipation" to 80.0, "pain" to 0.0, "unknown" to 50.0)
        assertEquals(140.0, Symptoms.total(scores), 1e-9)
        val ranked = Symptoms.ranked(scores)
        assertEquals(listOf("constipation", "tremor"), ranked.map { it.first.key })
    }

    @Test
    fun symptomKeysUnique() {
        assertEquals(Symptoms.ALL.size, Symptoms.ALL.map { it.key }.toSet().size)
        assertTrue(Symptoms.ALL.all { it.group in Symptoms.GROUPS })
    }

    private fun w(
        coverage: Double = 0.8, off: Double? = 3.0, dysk: Double? = 0.5, rot: Double? = 90.0,
        tap: Double? = 95.0, survey: Double? = 400.0, falls: Int = 0, freezes: Int = 1,
    ) = WindowStats(coverage, off, dysk, rot, tap, survey, falls, freezes)

    private fun List<Change>.trendOf(label: String) = first { it.label.startsWith(label) }.trend

    @Test
    fun clearWorseningIsFlagged() {
        val c = ChangeDetector.compare(w(), w(off = 4.5, rot = 70.0, survey = 520.0, falls = 3))
        assertEquals(Trend.WORSE, c.trendOf("Czas OFF"))
        assertEquals(Trend.WORSE, c.trendOf("Test obracania"))
        assertEquals(Trend.WORSE, c.trendOf("Ankieta"))
        assertEquals(Trend.WORSE, c.trendOf("Upadki"))
        assertEquals(Trend.STABLE, c.trendOf("Test stukania"))
    }

    @Test
    fun smallChangesStayStable() {
        val c = ChangeDetector.compare(w(), w(off = 3.6, rot = 82.0, survey = 440.0, freezes = 2))
        assertTrue(c.all { it.trend == Trend.STABLE })
    }

    @Test
    fun improvementAndLowCoverage() {
        val c = ChangeDetector.compare(w(off = 5.0), w(off = 3.0))
        assertEquals(Trend.BETTER, c.trendOf("Czas OFF"))
        val sparse = ChangeDetector.compare(w(coverage = 0.1), w(off = 6.0))
        assertTrue(sparse.none { it.label == "Czas OFF" })
    }
}
