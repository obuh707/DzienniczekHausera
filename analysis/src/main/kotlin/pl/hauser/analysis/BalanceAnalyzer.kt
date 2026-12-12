package pl.hauser.analysis

import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Wynik próby równowagi w staniu (jak próba Romberga): 30 s z oczami otwartymi, 30 s z zamkniętymi.
 * Kołysanie = RMS przyspieszenia w płaszczyźnie poziomej (mm/s²), zegarek przyciśnięty do mostka.
 */
data class BalanceMetrics(
    val openSway: Double,
    /** null, gdy część z zamkniętymi oczami przerwano przed czasem. */
    val closedSway: Double?,
    /** Gwałtowne ruchy korekcyjne (krok, złapanie się) w całym teście. */
    val corrections: Int,
) {
    /** Ile razy większe kołysanie przy zamkniętych oczach. */
    val rombergRatio: Double? get() = closedSway?.let { if (openSway > 0) it / openSway else null }
    val isReliable: Boolean get() = openSway > 0 && closedSway != null

    fun toMap(): Map<String, Double> = buildMap {
        put("openSway", openSway)
        closedSway?.let { put("closedSway", it) }
        put("corrections", corrections.toDouble())
    }

    companion object {
        fun fromMap(m: Map<String, Double>) =
            BalanceMetrics(m["openSway"] ?: 0.0, m["closedSway"], (m["corrections"] ?: 0.0).toInt())

        /** Mniejsze kołysanie = lepiej; porównujemy część z zamkniętymi oczami (czulszą). */
        fun percentOfBaseline(result: BalanceMetrics, baseline: List<BalanceMetrics>): Int? {
            val ok = baseline.filter { it.isReliable }
            val r = result.closedSway ?: return null
            if (ok.isEmpty() || r <= 0) return null
            return (Baseline.median(ok.map { it.closedSway!! }) / r * 100).roundToInt()
        }
    }
}

object BalanceAnalyzer {
    /** Pomijamy pierwsze sekundy każdej części – ustawienie się po sygnale. */
    private const val SETTLE_OPEN_MS = 2_000
    private const val SETTLE_CLOSED_MS = 3_000
    private const val MIN_PART_MS = 10_000
    private const val CORRECTION_MM_S2 = 1500.0

    fun analyze(rec: MotionRecording): BalanceMetrics {
        val closeAt = rec.markers.getOrNull(0) ?: Int.MAX_VALUE
        val end = rec.markers.getOrNull(1) ?: (rec.accel.lastOrNull()?.tMs ?: 0)

        val open = rec.accel.filter { it.tMs in SETTLE_OPEN_MS until closeAt }
        val closed = rec.accel.filter { it.tMs in (closeAt + SETTLE_CLOSED_MS)..end }
        val openSway = sway(open)
        val closedSway = if (closed.isNotEmpty() && closed.last().tMs - closed.first().tMs >= MIN_PART_MS) sway(closed) else null

        return BalanceMetrics(
            openSway = openSway?.first ?: 0.0,
            closedSway = closedSway?.first,
            corrections = (openSway?.second ?: 0) + (closedSway?.second ?: 0),
        )
    }

    /** RMS składowej poziomej (mm/s²) i liczba gwałtownych korekt. */
    private fun sway(s: List<MotionSample>): Pair<Double, Int>? {
        if (s.size < 20) return null
        val mx = s.sumOf { it.x.toDouble() } / s.size
        val my = s.sumOf { it.y.toDouble() } / s.size
        val mz = s.sumOf { it.z.toDouble() } / s.size
        val n = sqrt(mx * mx + my * my + mz * mz).takeIf { it > 0 } ?: return null
        val g = doubleArrayOf(mx / n, my / n, mz / n)
        // Reszta po odjęciu średniej, bez składowej pionowej.
        val hx = ArrayList<Double>(s.size)
        val hy = ArrayList<Double>(s.size)
        val hz = ArrayList<Double>(s.size)
        for (p in s) {
            val r = doubleArrayOf(p.x - mx, p.y - my, p.z - mz)
            val v = r[0] * g[0] + r[1] * g[1] + r[2] * g[2]
            hx += r[0] - v * g[0]; hy += r[1] - v * g[1]; hz += r[2] - v * g[2]
        }
        // Wygładzenie ~0,2 s usuwa szum czujnika, zostawia kołysanie (< 3 Hz).
        val dt = (s.last().tMs - s.first().tMs).toDouble() / (s.size - 1)
        val w = (200 / dt).roundToInt().coerceAtLeast(1)
        val sx = MotionMath.movingAverage(hx, w)
        val sy = MotionMath.movingAverage(hy, w)
        val sz = MotionMath.movingAverage(hz, w)
        val mag = s.indices.map { sqrt(sx[it] * sx[it] + sy[it] * sy[it] + sz[it] * sz[it]) * 1000 }
        val rms = sqrt(mag.sumOf { it * it } / mag.size)

        var corrections = 0
        var lastAt = Int.MIN_VALUE
        for (i in mag.indices) {
            if (mag[i] > CORRECTION_MM_S2 && s[i].tMs - lastAt > 1000) {
                corrections++
                lastAt = s[i].tMs
            }
        }
        return rms to corrections
    }
}
