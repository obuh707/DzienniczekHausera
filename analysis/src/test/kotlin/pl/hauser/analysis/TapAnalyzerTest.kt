package pl.hauser.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TapAnalyzerTest {
    /** Naprzemienne stuknięcia co [intervalMs] przez 10 s. */
    private fun steady(intervalMs: Long, until: Long = 10_000) =
        (0 until until step intervalMs).mapIndexed { i, t -> Tap(t, i % 2, 0f, 0f) }

    @Test
    fun steadyTapping() {
        val m = TapAnalyzer.analyze(steady(250), 10_000)
        assertEquals(4.0, m.rateHz, 0.05)
        assertEquals(100.0, m.regularityPct, 0.1)
        assertEquals(100.0, m.accuracyPct, 0.1)
        assertEquals(0.0, m.decrementPct, 5.0)
        assertEquals(0, m.hesitations)
        assertTrue(m.isReliable)
    }

    @Test
    fun doubleTapOnSameTargetAndMissesLowerAccuracy() {
        val taps = steady(300, 3_000) + listOf(
            Tap(3_100, 0, 0f, 0f),  // seria 0..2700 kończy się na polu 1, więc to poprawne
            Tap(3_150, 0, 0f, 0f),  // drugi raz to samo pole – błąd
            Tap(3_400, -1, 0f, 0f), // poza polami
        )
        val m = TapAnalyzer.analyze(taps, 10_000)
        assertEquals(11, m.validTaps)
        assertEquals(11 * 100.0 / 13, m.accuracyPct, 0.01)
    }

    @Test
    fun slowingDownGivesNegativeDecrement() {
        var t = 0L
        var interval = 200.0
        val taps = ArrayList<Tap>()
        var i = 0
        while (t < 10_000) {
            taps += Tap(t, i++ % 2, 0f, 0f)
            t += interval.toLong()
            interval *= 1.03
        }
        val m = TapAnalyzer.analyze(taps, 10_000)
        assertTrue("spadek ${m.decrementPct}", m.decrementPct < -30)
    }

    @Test
    fun pauseCountsAsHesitation() {
        val taps = steady(250, 4_000) + steady(250, 4_000).map { it.copy(tMs = it.tMs + 5_000) }
        // druga seria zaczyna się od pola 0, a pierwsza skończyła na polu 1 – naprzemienność zachowana
        val m = TapAnalyzer.analyze(taps, 10_000)
        assertEquals(1, m.hesitations)
    }

    @Test
    fun tooFewTapsNotReliable() {
        val m = TapAnalyzer.analyze(listOf(Tap(0, 0, 0f, 0f), Tap(500, 1, 0f, 0f)), 10_000)
        assertFalse(m.isReliable)
    }

    @Test
    fun baselineAndPayload() {
        val base = TapAnalyzer.analyze(steady(250), 10_000)
        val slow = TapAnalyzer.analyze(steady(333), 10_000)
        assertEquals(75.0, TapAnalyzer.percentOfBaseline(slow, listOf(base))!!.toDouble(), 2.0)
        assertNull(TapAnalyzer.percentOfBaseline(slow, emptyList()))

        val taps = steady(250, 1_000)
        assertEquals(taps, TapPayload.decode(TapPayload.encode(taps)))
        assertNull(TapPayload.decode(byteArrayOf(0, 1)))
    }
}
