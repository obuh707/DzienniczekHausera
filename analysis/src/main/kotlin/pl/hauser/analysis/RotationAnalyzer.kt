package pl.hauser.analysis

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

/** Jedna próbka żyroskopu: czas w nanosekundach, prędkość kątowa w rad/s w osiach zegarka. */
data class GyroSample(val tNanos: Long, val x: Float, val y: Float, val z: Float)

/** Jeden ruch w jedną stronę (pronacja albo supinacja) – między dwoma zmianami kierunku. */
data class Sweep(val startS: Double, val endS: Double, val angleDeg: Double) {
    val durationS: Double get() = endS - startS
    val midS: Double get() = (startS + endS) / 2
}

/**
 * Wynik testu obracania dłoni (pronacja–supinacja, wzorowany na MDS-UPDRS 3.6).
 * @property frequencyHz pełne obroty (tam i z powrotem) na sekundę
 * @property amplitudeDeg średni zakres jednego ruchu w stopniach
 * @property decrementPct zmiana zakresu: ostatnie 3 s względem pierwszych 3 s (ujemna = słabnie)
 * @property regularityPct 100 % = idealnie równy rytm
 * @property hesitations zatrzymania dłuższe niż 0,25 s w trakcie testu
 */
data class RotationMetrics(
    val durationS: Double,
    val sweeps: Int,
    val frequencyHz: Double,
    val amplitudeDeg: Double,
    val decrementPct: Double,
    val regularityPct: Double,
    val hesitations: Int,
) {
    /** Za mało ruchów, żeby wynikom ufać (np. ręka nie ruszała się albo test przerwano). */
    val isReliable: Boolean get() = sweeps >= MIN_SWEEPS

    companion object {
        const val MIN_SWEEPS = 6
    }
}

object RotationAnalyzer {
    /** Pomijamy początek: czas reakcji na sygnał startu. */
    private const val SKIP_START_S = 0.5
    /** Ruch mniejszy niż tyle to drganie, nie obrót. */
    private const val MIN_SWEEP_DEG = 15.0
    private const val WINDOW_S = 3.0
    private const val STILL_RAD_S = 0.5
    private const val HESITATION_S = 0.25
    private const val SMOOTH_SAMPLES = 5

    fun analyze(samples: List<GyroSample>): RotationMetrics {
        require(samples.size >= 2) { "Za mało próbek" }
        val t0 = samples.first().tNanos
        val t = samples.map { (it.tNanos - t0) / 1e9 }
        val totalS = t.last()

        // 1. Oś obrotu przedramienia = kierunek największej zmienności prędkości kątowej.
        //    Dzięki temu nie zależy od tego, jak zegarek jest założony ani na której ręce.
        val axis = principalAxis(samples)
        val raw = samples.map { it.x * axis[0] + it.y * axis[1] + it.z * axis[2] }
        val omega = movingAverage(raw, SMOOTH_SAMPLES)

        val from = t.indexOfFirst { it >= SKIP_START_S }.coerceAtLeast(1)

        // 2. Ruchy = odcinki między zmianami znaku prędkości; kąt = całka prędkości.
        val crossings = (from until omega.size).filter { i ->
            (omega[i - 1] < 0 && omega[i] >= 0) || (omega[i - 1] > 0 && omega[i] <= 0)
        }
        val sweeps = crossings.zipWithNext { a, b ->
            var angle = 0.0
            for (i in a + 1..b) angle += (omega[i] + omega[i - 1]) / 2 * (t[i] - t[i - 1])
            Sweep(t[a], t[b], abs(angle) * 180 / PI)
        }.filter { it.angleDeg >= MIN_SWEEP_DEG }

        if (sweeps.size < 2) {
            return RotationMetrics(totalS, sweeps.size, 0.0, sweeps.map { it.angleDeg }.averageOr0(), 0.0, 0.0,
                hesitations(t, omega, from))
        }

        val activeS = sweeps.last().endS - sweeps.first().startS
        val first = sweeps.filter { it.midS <= sweeps.first().startS + WINDOW_S }
        val last = sweeps.filter { it.midS >= sweeps.last().endS - WINDOW_S }
        val firstAmp = first.map { it.angleDeg }.averageOr0()
        val lastAmp = last.map { it.angleDeg }.averageOr0()

        val durations = sweeps.map { it.durationS }
        val mean = durations.average()
        val sd = sqrt(durations.sumOf { (it - mean) * (it - mean) } / durations.size)

        return RotationMetrics(
            durationS = totalS,
            sweeps = sweeps.size,
            frequencyHz = sweeps.size / 2.0 / activeS,
            amplitudeDeg = sweeps.map { it.angleDeg }.average(),
            decrementPct = if (firstAmp > 0) (lastAmp - firstAmp) / firstAmp * 100 else 0.0,
            regularityPct = ((1 - sd / mean) * 100).coerceIn(0.0, 100.0),
            hesitations = hesitations(t, omega, from),
        )
    }

    private fun hesitations(t: List<Double>, omega: List<Double>, from: Int): Int {
        var count = 0
        var stillSince: Double? = null
        for (i in from until omega.size) {
            if (abs(omega[i]) < STILL_RAD_S) {
                if (stillSince == null) stillSince = t[i]
            } else {
                if (stillSince != null && t[i] - stillSince > HESITATION_S) count++
                stillSince = null
            }
        }
        // Bezruch na samym końcu to zatrzymanie po teście, nie zawahanie – nie liczymy go.
        return count
    }

    /** Pierwszy wektor własny macierzy kowariancji (metoda potęgowa) – wystarcza dla 3×3. */
    internal fun principalAxis(samples: List<GyroSample>): DoubleArray {
        val n = samples.size.toDouble()
        val mx = samples.sumOf { it.x.toDouble() } / n
        val my = samples.sumOf { it.y.toDouble() } / n
        val mz = samples.sumOf { it.z.toDouble() } / n
        val c = Array(3) { DoubleArray(3) }
        for (s in samples) {
            val d = doubleArrayOf(s.x - mx, s.y - my, s.z - mz)
            for (i in 0..2) for (j in 0..2) c[i][j] += d[i] * d[j]
        }
        var v = doubleArrayOf(1.0, 1.0, 1.0)
        repeat(50) {
            val w = DoubleArray(3) { i -> c[i][0] * v[0] + c[i][1] * v[1] + c[i][2] * v[2] }
            val norm = sqrt(w.sumOf { it * it })
            if (norm == 0.0) return doubleArrayOf(1.0, 0.0, 0.0)
            v = DoubleArray(3) { w[it] / norm }
        }
        return v
    }

    private fun movingAverage(x: List<Double>, window: Int): List<Double> {
        val half = window / 2
        return x.indices.map { i ->
            val a = (i - half).coerceAtLeast(0)
            val b = (i + half).coerceAtMost(x.lastIndex)
            var sum = 0.0
            for (k in a..b) sum += x[k]
            sum / (b - a + 1)
        }
    }

    private fun List<Double>.averageOr0(): Double = if (isEmpty()) 0.0 else average()
}
