package pl.hauser.analysis

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

/** Próbka czujnika w testach ruchu: czas od startu w ms, wartości w osiach zegarka. */
data class MotionSample(val tMs: Int, val x: Float, val y: Float, val z: Float)

enum class MotionTest(val code: Int, val key: String) {
    TUG(1, "tug"),
    BALANCE(2, "balance");

    companion object {
        fun fromCode(c: Int) = entries.firstOrNull { it.code == c }
        fun fromKey(k: String) = entries.firstOrNull { it.key == k }
    }
}

/**
 * Zapis testu ruchu z zegarka.
 * @property markers znaczniki czasu w ms od startu:
 *  - TUG: [stop]
 *  - równowaga: [zamknięcie oczu, koniec]
 * @property leftHand zegarek na lewej ręce
 */
data class MotionRecording(
    val test: MotionTest,
    val startedAtMillis: Long,
    val leftHand: Boolean,
    val markers: List<Int>,
    val accel: List<MotionSample>,
    val gyro: List<MotionSample>,
)

/**
 * Format przesyłu zegarek → telefon. 16 B na próbkę, ~50 Hz:
 * „Wstań i idź” (do 45 s, dwa czujniki) ≈ 72 kB, równowaga (63 s, sam akcelerometr) ≈ 50 kB –
 * oba mieszczą się w limicie wiadomości Wearable (~100 kB).
 */
object MotionPayload {
    const val PATH = "/hauser/motion"
    private const val MAGIC = 0x484D5231 // "HMR1"
    private const val SAMPLE_BYTES = 16
    const val MAX_SAMPLES_PER_SENSOR = 3300

    fun encode(r: MotionRecording): ByteArray {
        val a = r.accel.take(MAX_SAMPLES_PER_SENSOR)
        val g = r.gyro.take(MAX_SAMPLES_PER_SENSOR)
        val buf = ByteBuffer.allocate(4 + 4 + 8 + 1 + 4 + r.markers.size * 4 + 8 + (a.size + g.size) * SAMPLE_BYTES)
        buf.putInt(MAGIC).putInt(r.test.code).putLong(r.startedAtMillis).put(if (r.leftHand) 1 else 0)
        buf.putInt(r.markers.size)
        r.markers.forEach { buf.putInt(it) }
        buf.putInt(a.size).putInt(g.size)
        (a + g).forEach { buf.putInt(it.tMs).putFloat(it.x).putFloat(it.y).putFloat(it.z) }
        return buf.array()
    }

    /** null przy uszkodzonych danych – nigdy nie rzuca. */
    fun decode(bytes: ByteArray): MotionRecording? {
        try {
            val buf = ByteBuffer.wrap(bytes)
            if (buf.int != MAGIC) return null
            val test = MotionTest.fromCode(buf.int) ?: return null
            val started = buf.long
            val left = buf.get() == 1.toByte()
            val nm = buf.int
            if (nm !in 0..16) return null
            val markers = List(nm) { buf.int }
            val na = buf.int
            val ng = buf.int
            if (na !in 0..MAX_SAMPLES_PER_SENSOR || ng !in 0..MAX_SAMPLES_PER_SENSOR) return null
            if (buf.remaining() != (na + ng) * SAMPLE_BYTES) return null
            fun read() = MotionSample(buf.int, buf.float, buf.float, buf.float)
            val accel = List(na) { read() }
            val gyro = List(ng) { read() }
            return MotionRecording(test, started, left, markers, accel, gyro)
        } catch (e: BufferUnderflowException) {
            return null
        }
    }
}

/** Zapis wyników jako "klucz=wartość;…" – jedna kolumna w bazie na wszystkie rodzaje testów. */
object MetricsCodec {
    fun encode(m: Map<String, Double>): String = m.entries.joinToString(";") { "${it.key}=${it.value}" }

    fun decode(s: String): Map<String, Double> = s.split(';').mapNotNull { part ->
        val i = part.indexOf('=')
        if (i <= 0) null else part.substring(i + 1).toDoubleOrNull()?.let { part.substring(0, i) to it }
    }.toMap()
}
