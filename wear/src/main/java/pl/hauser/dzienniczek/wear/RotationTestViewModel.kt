package pl.hauser.dzienniczek.wear

import android.app.Application
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pl.hauser.analysis.RotationAnalyzer
import pl.hauser.analysis.RotationMetrics
import pl.hauser.analysis.RotationPayload
import pl.hauser.analysis.RotationRecording

sealed interface TestPhase {
    data object Ready : TestPhase
    data class Countdown(val n: Int) : TestPhase
    data class Recording(val secondsLeft: Int, val progress: Float) : TestPhase
    data object Sending : TestPhase
    data class Done(val metrics: RotationMetrics, val sent: Boolean) : TestPhase
    data class Failed(val message: String) : TestPhase
}

class RotationTestViewModel(app: Application) : AndroidViewModel(app) {
    private val recorder = GyroRecorder(app)
    private val _phase = MutableStateFlow<TestPhase>(TestPhase.Ready)
    val phase: StateFlow<TestPhase> = _phase.asStateFlow()

    private var job: Job? = null
    private var lastPayload: ByteArray? = null

    fun start() {
        if (job?.isActive == true) return
        if (!recorder.isAvailable) {
            _phase.value = TestPhase.Failed("Ten zegarek nie ma żyroskopu")
            return
        }
        job = viewModelScope.launch {
            for (n in 3 downTo 1) {
                _phase.value = TestPhase.Countdown(n)
                delay(1000)
            }
            vibrate(300)
            val startedAt = System.currentTimeMillis()
            // Odliczanie na ekranie równolegle z zapisem.
            val ticker = launch {
                val steps = (DURATION_MS / 100).toInt()
                for (i in 0..steps) {
                    val left = DURATION_MS - i * 100L
                    _phase.value = TestPhase.Recording(((left + 999) / 1000).toInt(), i / steps.toFloat())
                    delay(100)
                }
            }
            val samples = recorder.record(DURATION_MS)
            ticker.cancel()
            vibrate(600)

            if (samples.size < 50) {
                _phase.value = TestPhase.Failed("Czujnik nie zwrócił danych. Spróbuj ponownie.")
                return@launch
            }
            val metrics = RotationAnalyzer.analyze(samples)
            val payload = RotationPayload.encode(RotationRecording(startedAt, samples))
            lastPayload = payload
            _phase.value = TestPhase.Sending
            _phase.value = TestPhase.Done(metrics, PhoneLink.send(getApplication(), payload))
        }
    }

    fun retrySend() {
        val done = _phase.value as? TestPhase.Done ?: return
        val payload = lastPayload ?: return
        viewModelScope.launch {
            _phase.value = TestPhase.Sending
            _phase.value = done.copy(sent = PhoneLink.send(getApplication(), payload))
        }
    }

    fun reset() {
        job?.cancel()
        _phase.value = TestPhase.Ready
    }

    private fun vibrate(ms: Long) {
        val ctx = getApplication<Application>()
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Vibrator::class.java)
        }
        vibrator?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    companion object {
        const val DURATION_MS = 10_000L
    }
}
