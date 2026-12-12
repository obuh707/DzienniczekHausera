package pl.hauser.dzienniczek.wear

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.delay
import pl.hauser.analysis.GyroSample
import pl.hauser.analysis.RotationPayload

/** Zapis żyroskopu przez zadany czas. Prosi o ~100 Hz; system może dawać trochę więcej lub mniej. */
class GyroRecorder(context: Context) {
    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val gyro: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    val isAvailable: Boolean get() = gyro != null

    suspend fun record(durationMs: Long): List<GyroSample> {
        val sensor = gyro ?: error("Brak żyroskopu w tym zegarku")
        val samples = ArrayList<GyroSample>(1200)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                synchronized(samples) { samples.add(GyroSample(e.timestamp, e.values[0], e.values[1], e.values[2])) }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sensorManager.registerListener(listener, sensor, SAMPLING_PERIOD_US)
        try {
            delay(durationMs)
        } finally {
            sensorManager.unregisterListener(listener)
        }
        val all = synchronized(samples) { samples.toList() }
        // Gdyby czujnik dawał dużo szybciej niż 100 Hz – przerzedzamy, żeby zmieścić się w wiadomości.
        val step = (all.size + RotationPayload.MAX_SAMPLES - 1) / RotationPayload.MAX_SAMPLES
        return if (step <= 1) all else all.filterIndexed { i, _ -> i % step == 0 }
    }

    private companion object {
        const val SAMPLING_PERIOD_US = 10_000 // 100 Hz; powyżej 200 Hz Android 12+ wymaga dodatkowej zgody
    }
}
