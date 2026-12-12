package pl.hauser.analysis

import kotlin.math.roundToInt

/**
 * Wynik jako procent osobistej normy: porównanie z testami, które pacjent oznaczył
 * jako wykonane w dobrym stanie ON. Bierzemy medianę, bo jeden nieudany test bazowy
 * nie powinien przesuwać normy.
 */
object Baseline {
    fun percentOf(result: RotationMetrics, baseline: List<RotationMetrics>): Int? {
        val ok = baseline.filter { it.isReliable }
        if (ok.isEmpty() || !result.isReliable) return null
        val f = median(ok.map { it.frequencyHz })
        val a = median(ok.map { it.amplitudeDeg })
        if (f <= 0 || a <= 0) return null
        return ((result.frequencyHz / f + result.amplitudeDeg / a) / 2 * 100).roundToInt()
    }

    internal fun median(x: List<Double>): Double {
        val s = x.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }
}
