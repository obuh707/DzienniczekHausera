package pl.hauser.analysis

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Jedno dotknięcie ekranu w teście stukania.
 * @property tMs czas od początku testu w ms
 * @property target 0 = lewe pole, 1 = prawe pole, -1 = poza polami
 */
data class Tap(val tMs: Long, val target: Int, val x: Float, val y: Float)

/**
 * Wynik testu stukania naprzemiennie w dwa pola (alternate finger tapping).
 * @property validTaps trafienia we właściwe pole, naprzemiennie
 * @property rateHz poprawne stuknięcia na sekundę
 * @property regularityPct 100 % = idealnie równe odstępy
 * @property decrementPct tempo w ostatnich 3 s względem pierwszych 3 s (ujemne = zwalnia)
 * @property accuracyPct udział poprawnych stuknięć wśród wszystkich dotknięć
 * @property hesitations przerwy wyraźnie dłuższe niż typowy odstęp
 */
data class TapMetrics(
    val durationS: Double,
    val validTaps: Int,
    val rateHz: Double,
    val regularityPct: Double,
    val decrementPct: Double,
    val accuracyPct: Double,
    val hesitations: Int,
) {
    val isReliable: Boolean get() = validTaps >= MIN_TAPS

    companion object {
        const val MIN_TAPS = 8
    }
}

object TapAnalyzer {
    private const val WINDOW_MS = 3_000L
    private const val MIN_HESITATION_MS = 500L

    fun analyze(taps: List<Tap>, durationMs: Long): TapMetrics {
        val sorted = taps.sortedBy { it.tMs }
        // Poprawne = trafione w pole i naprzemiennie (dwa razy w to samo pole to błąd).
        val valid = ArrayList<Tap>()
        for (t in sorted) {
            if (t.target !in 0..1) continue
            if (valid.isNotEmpty() && valid.last().target == t.target) continue
            valid.add(t)
        }
        val accuracy = if (sorted.isEmpty()) 0.0 else valid.size * 100.0 / sorted.size
        if (valid.size < 2) {
            return TapMetrics(durationMs / 1000.0, valid.size, 0.0, 0.0, 0.0, accuracy, 0)
        }

        val intervals = valid.zipWithNext { a, b -> (b.tMs - a.tMs).toDouble() }
        val span = valid.last().tMs - valid.first().tMs
        val mean = intervals.average()
        val sd = sqrt(intervals.sumOf { (it - mean) * (it - mean) } / intervals.size)
        val median = intervals.sorted()[intervals.size / 2]
        val pauseLimit = maxOf(MIN_HESITATION_MS.toDouble(), 2 * median)

        val t0 = valid.first().tMs
        val tEnd = valid.last().tMs
        val first = valid.count { it.tMs < t0 + WINDOW_MS }
        val last = valid.count { it.tMs > tEnd - WINDOW_MS }

        return TapMetrics(
            durationS = durationMs / 1000.0,
            validTaps = valid.size,
            rateHz = if (span > 0) (valid.size - 1) * 1000.0 / span else 0.0,
            regularityPct = ((1 - sd / mean) * 100).coerceIn(0.0, 100.0),
            decrementPct = if (span >= 2 * WINDOW_MS && first > 0) (last - first) * 100.0 / first else 0.0,
            accuracyPct = accuracy,
            hesitations = intervals.count { it > pauseLimit },
        )
    }

    /** Procent osobistej normy: tempo względem mediany testów bazowych (tej samej ręki). */
    fun percentOfBaseline(result: TapMetrics, baseline: List<TapMetrics>): Int? {
        val ok = baseline.filter { it.isReliable }
        if (ok.isEmpty() || !result.isReliable) return null
        val ref = Baseline.median(ok.map { it.rateHz })
        if (ref <= 0) return null
        return (result.rateHz / ref * 100).roundToInt()
    }
}

/** Surowy zapis testu stukania – przechowywany w bazie, żeby dało się go kiedyś przeliczyć. */
object TapPayload {
    private const val MAGIC = 0x48545031 // "HTP1"
    private const val TAP_BYTES = 8 + 4 + 4 + 4
    const val MAX_TAPS = 2000

    fun encode(taps: List<Tap>): ByteArray {
        val list = taps.take(MAX_TAPS)
        val buf = ByteBuffer.allocate(8 + list.size * TAP_BYTES)
        buf.putInt(MAGIC).putInt(list.size)
        list.forEach { buf.putLong(it.tMs).putInt(it.target).putFloat(it.x).putFloat(it.y) }
        return buf.array()
    }

    fun decode(bytes: ByteArray): List<Tap>? = try {
        val buf = ByteBuffer.wrap(bytes)
        if (buf.int != MAGIC) {
            null
        } else {
            val n = buf.int
            if (n !in 0..MAX_TAPS || buf.remaining() != n * TAP_BYTES) null
            else List(n) { Tap(buf.long, buf.int, buf.float, buf.float) }
        }
    } catch (e: BufferUnderflowException) {
        null
    }
}
