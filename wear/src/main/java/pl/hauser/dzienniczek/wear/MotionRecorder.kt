package pl.hauser.dzienniczek.wear

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import pl.hauser.analysis.MotionPayload
import pl.hauser.analysis.MotionSample

/**
 * Równoczesny zapis akcelerometru i żyroskopu (~50 Hz) – do testów chodu i równowagi.
 * Użycie: start() … stop() → zebrane próbki z czasem w ms od startu.
 */
class MotionRecorder(context: Context) {
    private val sm = context.getSystemService(SensorManager::class.java)
    private val accelSensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroSensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    val isAvailable: Boolean get() = accelSensor != null

    private val accel = ArrayList<MotionSample>(2700)
    private val gyro = ArrayList<MotionSample>(2700)
    private var startNs = 0L
    private var lastAccelMs = Int.MIN_VALUE
    private var lastGyroMs = Int.MIN_VALUE

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            // Znaczniki czasu zdarzeń czujników liczone są od uruchomienia urządzenia, jak elapsedRealtimeNanos.
            val t = ((e.timestamp - startNs) / 1_000_000).toInt()
            if (t < 0) return
            val s = MotionSample(t, e.values[0], e.values[1], e.values[2])
            synchronized(this@MotionRecorder) {
                // System traktuje 50 Hz jako wskazówkę i bywa szybszy – przerzedzamy do ~50 Hz,
                // żeby zapis zmieścił się w jednej wiadomości do telefonu.
                if (e.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                    if (t - lastAccelMs < MIN_GAP_MS || accel.size >= MotionPayload.MAX_SAMPLES_PER_SENSOR) return
                    accel += s
                    lastAccelMs = t
                } else {
                    if (t - lastGyroMs < MIN_GAP_MS || gyro.size >= MotionPayload.MAX_SAMPLES_PER_SENSOR) return
                    gyro += s
                    lastGyroMs = t
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    /** Czas od startu w ms – ten sam zegar co próbki (do znaczników). */
    fun elapsedMs(): Int = ((SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000).toInt()

    /** [withGyro] = false w teście równowagi: żyroskop niepotrzebny, a zapis jest dłuższy. */
    fun start(withGyro: Boolean = true) {
        synchronized(this) {
            accel.clear()
            gyro.clear()
            lastAccelMs = Int.MIN_VALUE
            lastGyroMs = Int.MIN_VALUE
        }
        startNs = SystemClock.elapsedRealtimeNanos()
        accelSensor?.let { sm.registerListener(listener, it, PERIOD_US) }
        if (withGyro) gyroSensor?.let { sm.registerListener(listener, it, PERIOD_US) }
    }

    fun stop(): Pair<List<MotionSample>, List<MotionSample>> {
        sm.unregisterListener(listener)
        return synchronized(this) { accel.sortedBy { it.tMs } to gyro.sortedBy { it.tMs } }
    }

    private companion object {
        const val PERIOD_US = 20_000 // 50 Hz – wystarcza dla chodu i kołysania (< 5 Hz)
        const val MIN_GAP_MS = 18
    }
}
