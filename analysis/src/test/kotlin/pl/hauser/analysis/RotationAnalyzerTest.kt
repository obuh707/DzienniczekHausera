package pl.hauser.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.random.Random

class RotationAnalyzerTest {

    /**
     * Sztuczny test: kąt θ(t) = A(t)·sin(2πft), prędkość ω = dθ/dt, nałożona na oś
     * ukośną względem zegarka (0,8; 0,6; 0) plus szum. Częstotliwość próbkowania 100 Hz.
     */
    private fun synthetic(
        freqHz: Double,
        ampDeg: Double,
        seconds: Double = 10.0,
        decayPerS: Double = 0.0,
        noise: Double = 0.2,
    ): List<GyroSample> {
        val rnd = Random(42)
        val n = (seconds * 100).toInt()
        return List(n) { i ->
            val t = i / 100.0
            val a = ampDeg * PI / 180 * (1 - decayPerS * t)
            val w = a * 2 * PI * freqHz * cos(2 * PI * freqHz * t)
            fun nz() = (rnd.nextDouble() - 0.5) * noise
            GyroSample((t * 1e9).toLong(), (0.8 * w + nz()).toFloat(), (0.6 * w + nz()).toFloat(), nz().toFloat())
        }
    }

    @Test
    fun steadyRotation() {
        val m = RotationAnalyzer.analyze(synthetic(freqHz = 3.0, ampDeg = 60.0))
        assertEquals(3.0, m.frequencyHz, 0.15)
        // Jeden ruch to przejście od −A do +A, czyli 2A = 120°.
        assertEquals(120.0, m.amplitudeDeg, 12.0)
        assertEquals(0.0, m.decrementPct, 5.0)
        assertTrue("regularność ${m.regularityPct}", m.regularityPct > 90)
        assertEquals(0, m.hesitations)
        assertTrue(m.isReliable)
    }

    @Test
    fun decliningAmplitudeGivesNegativeDecrement() {
        val m = RotationAnalyzer.analyze(synthetic(freqHz = 2.5, ampDeg = 70.0, decayPerS = 0.04))
        assertTrue("spadek ${m.decrementPct}", m.decrementPct < -15)
    }

    @Test
    fun stillHandIsNotReliable() {
        val m = RotationAnalyzer.analyze(synthetic(freqHz = 3.0, ampDeg = 0.0))
        assertFalse(m.isReliable)
        assertEquals(0.0, m.frequencyHz, 1e-9)
    }

    @Test
    fun pauseIsCountedAsHesitation() {
        val moving = synthetic(freqHz = 3.0, ampDeg = 60.0, seconds = 4.0)
        // 1 s bezruchu w środku, potem dalszy ruch.
        val pause = List(100) { i -> GyroSample(((4.0 + i / 100.0) * 1e9).toLong(), 0f, 0f, 0f) }
        val again = synthetic(freqHz = 3.0, ampDeg = 60.0, seconds = 4.0)
            .map { it.copy(tNanos = it.tNanos + 5_000_000_000L) }
        val m = RotationAnalyzer.analyze(moving + pause + again)
        assertEquals(1, m.hesitations)
    }

    @Test
    fun payloadRoundTrip() {
        val rec = RotationRecording(1_765_000_000_000L, synthetic(3.0, 60.0, seconds = 1.0))
        val back = RotationPayload.decode(RotationPayload.encode(rec))
        assertEquals(rec, back)
        assertNull(RotationPayload.decode(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun baselinePercent() {
        val base = RotationAnalyzer.analyze(synthetic(freqHz = 3.0, ampDeg = 60.0))
        val slower = RotationAnalyzer.analyze(synthetic(freqHz = 2.4, ampDeg = 48.0))
        val pct = Baseline.percentOf(slower, listOf(base))
        assertNotNull(pct)
        assertEquals(80.0, pct!!.toDouble(), 6.0)
        assertNull(Baseline.percentOf(slower, emptyList()))
    }
}
