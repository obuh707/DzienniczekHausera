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
import pl.hauser.analysis.BalanceAnalyzer
import pl.hauser.analysis.MotionPayload
import pl.hauser.analysis.MotionRecording
import pl.hauser.analysis.MotionTest
import pl.hauser.analysis.TugAnalyzer

sealed interface MotionPhase {
    data object Intro : MotionPhase
    data class Countdown(val n: Int) : MotionPhase
    /** TUG: trwa test, [seconds] od startu. */
    data class Walking(val seconds: Int) : MotionPhase
    /** Równowaga: [eyesClosed] – druga część; [secondsLeft] do końca części. */
    data class Standing(val eyesClosed: Boolean, val secondsLeft: Int) : MotionPhase
    data object Sending : MotionPhase
    /** [summary] – krótki opis wyniku na ekran zegarka. */
    data class Done(val title: String, val summary: String, val reliable: Boolean, val sent: Boolean) : MotionPhase
    data class Failed(val message: String) : MotionPhase
}

/** Testy „Wstań i idź” i „Równowaga” – zapis, sygnały wibracją, wysyłka do telefonu. */
class MotionTestViewModel(app: Application) : AndroidViewModel(app) {
    private val recorder = MotionRecorder(app)
    private val prefs = WatchPrefs(app)

    private val _phase = MutableStateFlow<MotionPhase>(MotionPhase.Intro)
    val phase: StateFlow<MotionPhase> = _phase.asStateFlow()

    var test: MotionTest = MotionTest.TUG
        private set

    private var job: Job? = null
    private var stopRequested = false
    private var lastPayload: ByteArray? = null

    fun select(t: MotionTest) {
        job?.cancel()
        test = t
        _phase.value = MotionPhase.Intro
    }

    fun start() {
        if (job?.isActive == true) return
        if (!recorder.isAvailable) {
            _phase.value = MotionPhase.Failed("Brak akcelerometru")
            return
        }
        stopRequested = false
        job = viewModelScope.launch {
            for (n in 3 downTo 1) {
                _phase.value = MotionPhase.Countdown(n)
                delay(1000)
            }
            val startedAt = System.currentTimeMillis()
            recorder.start(withGyro = test == MotionTest.TUG)
            vibrate(longArrayOf(0, 400))
            val markers = when (test) {
                MotionTest.TUG -> runTug()
                MotionTest.BALANCE -> runBalance()
            }
            val (accel, gyro) = recorder.stop()
            vibrate(longArrayOf(0, 800))
            if (accel.size < 50) {
                _phase.value = MotionPhase.Failed("Czujnik nie zwrócił danych. Spróbuj ponownie.")
                return@launch
            }
            val rec = MotionRecording(test, startedAt, prefs.leftHand, markers, accel, gyro)
            val payload = MotionPayload.encode(rec)
            lastPayload = payload
            _phase.value = MotionPhase.Sending
            val sent = PhoneLink.send(getApplication(), payload, MotionPayload.PATH)
            _phase.value = summarize(rec, sent)
        }
    }

    /** Do STOP (dotknięcie) albo 45 s. Znacznik: chwila zatrzymania. */
    private suspend fun runTug(): List<Int> {
        while (!stopRequested && recorder.elapsedMs() < TUG_MAX_MS) {
            _phase.value = MotionPhase.Walking(recorder.elapsedMs() / 1000)
            delay(200)
        }
        return listOf(recorder.elapsedMs().coerceAtMost(TUG_MAX_MS))
    }

    /** 30 s oczy otwarte → podwójna wibracja → 33 s oczy zamknięte (3 s na ustabilizowanie). */
    private suspend fun runBalance(): List<Int> {
        while (!stopRequested && recorder.elapsedMs() < OPEN_MS) {
            _phase.value = MotionPhase.Standing(false, (OPEN_MS - recorder.elapsedMs() + 999) / 1000)
            delay(200)
        }
        val closeAt = recorder.elapsedMs()
        if (stopRequested) return listOf(closeAt, closeAt)
        vibrate(longArrayOf(0, 250, 200, 250))
        val endAt = closeAt + CLOSED_MS
        while (!stopRequested && recorder.elapsedMs() < endAt) {
            _phase.value = MotionPhase.Standing(true, (endAt - recorder.elapsedMs() + 999) / 1000)
            delay(200)
        }
        return listOf(closeAt, recorder.elapsedMs().coerceAtMost(endAt))
    }

    fun stop() {
        stopRequested = true
    }

    fun retrySend() {
        val done = _phase.value as? MotionPhase.Done ?: return
        val payload = lastPayload ?: return
        viewModelScope.launch {
            _phase.value = MotionPhase.Sending
            _phase.value = done.copy(sent = PhoneLink.send(getApplication(), payload, MotionPayload.PATH))
        }
    }

    fun reset() {
        job?.cancel()
        runCatching { recorder.stop() }
        _phase.value = MotionPhase.Intro
    }

    private fun summarize(rec: MotionRecording, sent: Boolean): MotionPhase.Done = when (rec.test) {
        MotionTest.TUG -> {
            val m = TugAnalyzer.analyze(rec)
            MotionPhase.Done(
                title = String.format(PL, "%.1f s", m.totalS),
                summary = "kroki ${m.steps} · obroty ${m.turns}",
                reliable = m.isReliable, sent = sent,
            )
        }

        MotionTest.BALANCE -> {
            val m = BalanceAnalyzer.analyze(rec)
            val ratio = m.rombergRatio
            MotionPhase.Done(
                title = if (ratio != null) String.format(PL, "×%.1f", ratio) else "przerwano",
                summary = if (ratio != null) "kołysanie z zamkniętymi oczami" else "zbyt krótka część z zamkniętymi oczami",
                reliable = m.isReliable, sent = sent,
            )
        }
    }

    private fun vibrate(pattern: LongArray) {
        val ctx = getApplication<Application>()
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Vibrator::class.java)
        }
        vibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    companion object {
        const val TUG_MAX_MS = 45_000
        const val OPEN_MS = 30_000
        const val CLOSED_MS = 33_000
        private val PL = java.util.Locale("pl", "PL")
    }
}
