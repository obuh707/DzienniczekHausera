package pl.hauser.analysis

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Wynik testu „Wstań i idź” (Timed Up and Go) z zegarka na nadgarstku.
 * Fazy są szacowane z czujników – całkowity czas jest dokładny, reszta orientacyjna.
 */
data class TugMetrics(
    val totalS: Double,
    /** Od sygnału startu do pierwszego kroku. */
    val standUpS: Double,
    /** Od ostatniego kroku do zatrzymania. */
    val sitDownS: Double,
    val steps: Int,
    /** Kroki na minutę w trakcie chodu. */
    val cadence: Double,
    val turns: Int,
    /** Średni czas obrotu (s). */
    val turnS: Double,
    /** Typowy zakres wymachu ręki w jedną stronę (°). */
    val armSwingDeg: Double,
) {
    val isReliable: Boolean get() = steps >= 6 && totalS >= 3

    fun toMap() = mapOf(
        "totalS" to totalS, "standUpS" to standUpS, "sitDownS" to sitDownS, "steps" to steps.toDouble(),
        "cadence" to cadence, "turns" to turns.toDouble(), "turnS" to turnS, "armSwingDeg" to armSwingDeg,
    )

    companion object {
        fun fromMap(m: Map<String, Double>) = TugMetrics(
            m["totalS"] ?: 0.0, m["standUpS"] ?: 0.0, m["sitDownS"] ?: 0.0, (m["steps"] ?: 0.0).toInt(),
            m["cadence"] ?: 0.0, (m["turns"] ?: 0.0).toInt(), m["turnS"] ?: 0.0, m["armSwingDeg"] ?: 0.0,
        )

        /** Procent normy: krótszy czas = lepiej, więc norma / wynik. */
        fun percentOfBaseline(result: TugMetrics, baseline: List<TugMetrics>): Int? {
            val ok = baseline.filter { it.isReliable }
            if (ok.isEmpty() || !result.isReliable || result.totalS <= 0) return null
            return (Baseline.median(ok.map { it.totalS }) / result.totalS * 100).roundToInt()
        }
    }
}

object TugAnalyzer {
    private const val G = 9.81
    private const val STEP_THRESHOLD = 1.0       // m/s² ponad grawitację
    private const val MIN_STEP_GAP_MS = 300
    private const val MAX_STEP_GAP_MS = 1200
    private const val TURN_RATE = 0.6             // rad/s wokół pionu
    private const val MIN_TURN_DEG = 90.0
    private const val MIN_SWING_DEG = 5.0

    fun analyze(rec: MotionRecording): TugMetrics {
        val stopMs = rec.markers.firstOrNull() ?: rec.accel.lastOrNull()?.tMs ?: 0
        val accel = rec.accel.filter { it.tMs in 0..stopMs }
        val gyro = rec.gyro.filter { it.tMs in 0..stopMs }
        val totalS = stopMs / 1000.0
        if (accel.size < 20) return TugMetrics(totalS, 0.0, 0.0, 0, 0.0, 0, 0.0, 0.0)

        // 1. Kroki: szczyty modułu przyspieszenia (bez grawitacji), w jednej ciągłej serii.
        val mag = accel.map { sqrt((it.x * it.x + it.y * it.y + it.z * it.z).toDouble()) - G }
        val smooth = MotionMath.movingAverage(mag, samplesFor(accel, 150))
        val peaks = ArrayList<Int>()
        for (i in 1 until smooth.lastIndex) {
            if (smooth[i] > STEP_THRESHOLD && smooth[i] >= smooth[i - 1] && smooth[i] > smooth[i + 1]) {
                if (peaks.isEmpty() || accel[i].tMs - accel[peaks.last()].tMs >= MIN_STEP_GAP_MS) peaks += i
                else if (smooth[i] > smooth[peaks.last()]) peaks[peaks.lastIndex] = i
            }
        }
        val walk = longestRun(peaks.map { accel[it].tMs })
        if (walk.size < 2) return TugMetrics(totalS, 0.0, 0.0, walk.size, 0.0, 0, 0.0, 0.0)
        val walkStart = walk.first()
        val walkEnd = walk.last()

        // 2. Obroty: obrót wokół pionu = żyroskop rzutowany na kierunek grawitacji.
        val gravity = MotionMath.lowPassVectors(accel, samplesFor(accel, 1000))
        val yaw = gyro.map { s ->
            val gv = gravity[MotionMath.nearestIndex(accel, s.tMs)]
            (s.x * gv[0] + s.y * gv[1] + s.z * gv[2])
        }
        val yawSmooth = MotionMath.movingAverage(yaw, samplesFor(gyro, 500))
        val turns = segments(gyro, yawSmooth) { abs(it) > TURN_RATE }
            .map { (a, b) -> Triple(a, b, MotionMath.integrateDeg(gyro, yaw, a, b)) }
            .filter { abs(it.third) >= MIN_TURN_DEG }
        val turnMs = turns.map { (a, b, _) -> gyro[b].tMs - gyro[a].tMs }

        // 3. Wymach ręki w trakcie chodu, z pominięciem obrotów.
        val inTurn = { t: Int -> turns.any { (a, b, _) -> t in gyro[a].tMs..gyro[b].tMs } }
        val walking = gyro.filter { it.tMs in walkStart..walkEnd && !inTurn(it.tMs) }
        val swing = armSwing(walking)

        val walkMin = (walkEnd - walkStart) / 60_000.0
        return TugMetrics(
            totalS = totalS,
            standUpS = walkStart / 1000.0,
            sitDownS = (stopMs - walkEnd) / 1000.0,
            steps = walk.size,
            cadence = if (walkMin > 0) (walk.size - 1) / walkMin else 0.0,
            turns = turns.size,
            turnS = if (turnMs.isEmpty()) 0.0 else turnMs.average() / 1000.0,
            armSwingDeg = swing,
        )
    }

    /** Najdłuższa seria kroków, w której odstępy nie przekraczają [MAX_STEP_GAP_MS]. */
    private fun longestRun(times: List<Int>): List<Int> {
        var best = emptyList<Int>()
        var cur = ArrayList<Int>()
        for (t in times) {
            if (cur.isNotEmpty() && t - cur.last() > MAX_STEP_GAP_MS) cur = ArrayList()
            cur += t
            if (cur.size > best.size) best = cur.toList()
        }
        return best
    }

    /** Odcinki (indeksy od–do), w których warunek jest spełniony; bliskie (< 300 ms) łączymy. */
    private fun segments(s: List<MotionSample>, v: List<Double>, cond: (Double) -> Boolean): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var start = -1
        for (i in v.indices) {
            if (cond(v[i])) {
                if (start < 0) start = i
            } else if (start >= 0) {
                out += start to i - 1
                start = -1
            }
        }
        if (start >= 0) out += start to v.lastIndex
        val merged = ArrayList<Pair<Int, Int>>()
        for (seg in out) {
            val last = merged.lastOrNull()
            if (last != null && s[seg.first].tMs - s[last.second].tMs < 300) merged[merged.lastIndex] = last.first to seg.second
            else merged += seg
        }
        return merged
    }

    /** Mediana zakresu pojedynczego wymachu – odporna na pojedyncze nietypowe ruchy. */
    private fun armSwing(g: List<MotionSample>): Double {
        if (g.size < 20) return 0.0
        val axis = MotionMath.principalAxis(g)
        val w = MotionMath.movingAverage(g.map { it.x * axis[0] + it.y * axis[1] + it.z * axis[2] }, 3)
        val crossings = (1 until w.size).filter { (w[it - 1] < 0) != (w[it] < 0) }
        val angles = crossings.zipWithNext { a, b ->
            var ang = 0.0
            for (i in a + 1..b) {
                if (g[i].tMs - g[i - 1].tMs > 200) return@zipWithNext 0.0 // przerwa w danych (obrót) – pomijamy
                ang += (w[i] + w[i - 1]) / 2 * (g[i].tMs - g[i - 1].tMs) / 1000.0
            }
            abs(ang) * 180 / PI
        }.filter { it >= MIN_SWING_DEG }
        return if (angles.isEmpty()) 0.0 else Baseline.median(angles)
    }

    private fun samplesFor(s: List<MotionSample>, ms: Int): Int {
        if (s.size < 2) return 1
        val dt = (s.last().tMs - s.first().tMs).toDouble() / (s.size - 1)
        return (ms / dt).roundToInt().coerceAtLeast(1)
    }
}
