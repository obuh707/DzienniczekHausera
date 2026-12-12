package pl.hauser.analysis

import kotlin.math.PI
import kotlin.math.sqrt

/** Wspólne narzędzia do sygnałów z czujników ruchu. */
internal object MotionMath {
    fun movingAverage(x: List<Double>, window: Int): List<Double> {
        if (window <= 1 || x.isEmpty()) return x
        val half = window / 2
        val prefix = DoubleArray(x.size + 1)
        for (i in x.indices) prefix[i + 1] = prefix[i] + x[i]
        return x.indices.map { i ->
            val a = (i - half).coerceAtLeast(0)
            val b = (i + half).coerceAtMost(x.lastIndex)
            (prefix[b + 1] - prefix[a]) / (b - a + 1)
        }
    }

    /** Wolnozmienny kierunek grawitacji (wektor jednostkowy) dla każdej próbki. */
    fun lowPassVectors(s: List<MotionSample>, window: Int): List<DoubleArray> {
        val x = movingAverage(s.map { it.x.toDouble() }, window)
        val y = movingAverage(s.map { it.y.toDouble() }, window)
        val z = movingAverage(s.map { it.z.toDouble() }, window)
        return s.indices.map { i ->
            val n = sqrt(x[i] * x[i] + y[i] * y[i] + z[i] * z[i]).takeIf { it > 0 } ?: 1.0
            doubleArrayOf(x[i] / n, y[i] / n, z[i] / n)
        }
    }

    /** Indeks próbki najbliższej czasowo (wyszukiwanie binarne; próbki rosnąco wg czasu). */
    fun nearestIndex(s: List<MotionSample>, tMs: Int): Int {
        var lo = 0
        var hi = s.lastIndex
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (s[mid].tMs < tMs) lo = mid + 1 else hi = mid
        }
        return if (lo > 0 && tMs - s[lo - 1].tMs < s[lo].tMs - tMs) lo - 1 else lo
    }

    /** Całka prędkości kątowej [w] (rad/s) między indeksami, w stopniach. */
    fun integrateDeg(s: List<MotionSample>, w: List<Double>, from: Int, to: Int): Double {
        var a = 0.0
        for (i in from + 1..to) a += (w[i] + w[i - 1]) / 2 * (s[i].tMs - s[i - 1].tMs) / 1000.0
        return a * 180 / PI
    }

    fun principalAxis(s: List<MotionSample>): DoubleArray =
        RotationAnalyzer.principalAxis(s.map { GyroSample(it.tMs.toLong(), it.x, it.y, it.z) })
}
