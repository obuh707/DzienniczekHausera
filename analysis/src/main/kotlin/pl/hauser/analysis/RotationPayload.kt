package pl.hauser.analysis

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

/**
 * Surowy zapis testu przesyłany z zegarka do telefonu (Wearable MessageClient, limit ~100 kB).
 * 10 s × 100 Hz × 20 B ≈ 20 kB. Telefon liczy wyniki i przechowuje surowe dane do przyszłych analiz.
 */
data class RotationRecording(
    /** Kiedy rozpoczęto test (epoch millis, zegar zegarka). */
    val startedAtMillis: Long,
    val samples: List<GyroSample>,
)

object RotationPayload {
    const val PATH = "/hauser/rotation"
    private const val MAGIC = 0x48525431 // "HRT1"
    private const val SAMPLE_BYTES = 8 + 3 * 4
    const val MAX_SAMPLES = 4000

    fun encode(rec: RotationRecording): ByteArray {
        require(rec.samples.size <= MAX_SAMPLES) { "Za długi zapis: ${rec.samples.size} próbek" }
        val buf = ByteBuffer.allocate(4 + 8 + 4 + rec.samples.size * SAMPLE_BYTES)
        buf.putInt(MAGIC).putLong(rec.startedAtMillis).putInt(rec.samples.size)
        rec.samples.forEach { buf.putLong(it.tNanos).putFloat(it.x).putFloat(it.y).putFloat(it.z) }
        return buf.array()
    }

    /** null przy uszkodzonych lub obcych danych – nigdy nie rzuca. */
    fun decode(bytes: ByteArray): RotationRecording? = try {
        val buf = ByteBuffer.wrap(bytes)
        if (buf.int != MAGIC) {
            null
        } else {
            val started = buf.long
            val n = buf.int
            if (n !in 0..MAX_SAMPLES || buf.remaining() != n * SAMPLE_BYTES) {
                null
            } else {
                RotationRecording(started, List(n) { GyroSample(buf.long, buf.float, buf.float, buf.float) })
            }
        }
    } catch (e: BufferUnderflowException) {
        null
    }
}
