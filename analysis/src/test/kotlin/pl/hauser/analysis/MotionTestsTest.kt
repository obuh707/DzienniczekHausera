package pl.hauser.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class MotionTestsTest {
    private val hz = 50

    /**
     * Sztuczny „Wstań i idź”, grawitacja wzdłuż osi z zegarka:
     * 0–1,5 s siedzenie, 1,5–2,5 wstawanie (jeden impuls), 2,5–13,5 chód 1,8 kroku/s
     * z wymachem ręki ±20°, obroty 180° w 6,5–8,0 i 12,0–13,5 s, 13,5–14,5 siadanie, stop 15,5 s.
     */
    private fun syntheticTug(): MotionRecording {
        val rnd = Random(1)
        val accel = ArrayList<MotionSample>()
        val gyro = ArrayList<MotionSample>()
        val n = (15.5 * hz).toInt()
        for (i in 0..n) {
            val t = i.toDouble() / hz
            fun nz() = ((rnd.nextDouble() - 0.5) * 0.1).toFloat()
            var az = 9.81
            var gx = 0.0
            var gz = 0.0
            if (t in 1.5..2.5) az += 3.0 * sin(PI * (t - 1.5))
            if (t in 13.5..14.5) az += 3.0 * sin(PI * (t - 13.5))
            if (t in 2.5..13.5) {
                az += 2.5 * sin(2 * PI * 1.8 * (t - 2.5))
                gx = 20 * PI / 180 * 2 * PI * 0.9 * cos(2 * PI * 0.9 * t)
            }
            if (t in 6.5..8.0 || t in 12.0..13.5) gz = PI / 1.5
            val ms = (t * 1000).toInt()
            accel += MotionSample(ms, nz(), nz(), (az + nz()).toFloat())
            gyro += MotionSample(ms, (gx + nz()).toFloat(), nz(), (gz + nz()).toFloat())
        }
        return MotionRecording(MotionTest.TUG, 0, true, listOf(15_500), accel, gyro)
    }

    @Test
    fun tugPhases() {
        val m = TugAnalyzer.analyze(syntheticTug())
        assertEquals(15.5, m.totalS, 0.01)
        assertTrue("wstawanie ${m.standUpS}", m.standUpS in 1.5..3.0)
        assertTrue("siadanie ${m.sitDownS}", m.sitDownS in 1.0..2.5)
        assertTrue("kroki ${m.steps}", m.steps in 18..23)
        assertEquals(108.0, m.cadence, 10.0)
        assertEquals(2, m.turns)
        assertEquals(1.5, m.turnS, 0.4)
        assertEquals(40.0, m.armSwingDeg, 8.0)
        assertTrue(m.isReliable)
    }

    @Test
    fun tugBaselineAndCodec() {
        val m = TugAnalyzer.analyze(syntheticTug())
        assertEquals(m, TugMetrics.fromMap(MetricsCodec.decode(MetricsCodec.encode(m.toMap()))))
        val slower = m.copy(totalS = m.totalS * 1.25)
        assertEquals(80.0, TugMetrics.percentOfBaseline(slower, listOf(m))!!.toDouble(), 1.0)
    }

    /** Kołysanie: sinus 0,5 Hz w osi x (grawitacja w z), zamknięte oczy – większa amplituda. */
    private fun syntheticBalance(openAmp: Double, closedAmp: Double, closedUntilMs: Int = 63_000): MotionRecording {
        val rnd = Random(2)
        val accel = ArrayList<MotionSample>()
        var ms = 0
        while (ms <= closedUntilMs) {
            val t = ms / 1000.0
            val amp = if (ms < 30_000) openAmp else closedAmp
            val ax = amp * sin(2 * PI * 0.5 * t) + (rnd.nextDouble() - 0.5) * 0.02
            accel += MotionSample(ms, ax.toFloat(), ((rnd.nextDouble() - 0.5) * 0.02).toFloat(), 9.81f)
            ms += 20
        }
        return MotionRecording(MotionTest.BALANCE, 0, true, listOf(30_000, closedUntilMs), accel, emptyList())
    }

    @Test
    fun balanceRomberg() {
        val m = BalanceAnalyzer.analyze(syntheticBalance(0.05, 0.15))
        assertNotNull(m.closedSway)
        // RMS sinusa = amplituda / √2 → ~35 i ~106 mm/s²
        assertEquals(35.0, m.openSway, 6.0)
        assertEquals(3.0, m.rombergRatio!!, 0.4)
        assertEquals(0, m.corrections)
        assertTrue(m.isReliable)
    }

    @Test
    fun balanceStoppedEarly() {
        val m = BalanceAnalyzer.analyze(syntheticBalance(0.05, 0.15, closedUntilMs = 36_000))
        assertNull(m.closedSway)
        assertNull(m.rombergRatio)
    }

    @Test
    fun motionPayloadRoundTrip() {
        val rec = syntheticTug()
        assertEquals(rec, MotionPayload.decode(MotionPayload.encode(rec)))
        assertTrue(MotionPayload.encode(rec).size < 100_000)
        assertNull(MotionPayload.decode(byteArrayOf(9, 9, 9)))
    }
}
