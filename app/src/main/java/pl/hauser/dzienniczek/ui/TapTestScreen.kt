package pl.hauser.dzienniczek.ui

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pl.hauser.analysis.Tap
import pl.hauser.analysis.TapAnalyzer
import pl.hauser.dzienniczek.data.DiaryRepository
import pl.hauser.dzienniczek.data.HauserState
import pl.hauser.dzienniczek.data.TapResult
import pl.hauser.dzienniczek.data.toMetrics
import pl.hauser.dzienniczek.ui.theme.Accent
import pl.hauser.dzienniczek.ui.theme.Muted
import java.util.Locale
import kotlin.math.hypot

sealed interface TapPhase {
    data object Intro : TapPhase
    data class Countdown(val n: Int) : TapPhase
    data class Running(val msLeft: Long) : TapPhase
    data object Saving : TapPhase
    data class Done(val result: TapResult, val percentOfBaseline: Int?) : TapPhase
}

class TapTestViewModel(private val repo: DiaryRepository) : ViewModel() {
    private val _phase = MutableStateFlow<TapPhase>(TapPhase.Intro)
    val phase: StateFlow<TapPhase> = _phase.asStateFlow()

    private val _hand = MutableStateFlow("right")
    val hand: StateFlow<String> = _hand.asStateFlow()

    private val taps = ArrayList<Tap>()
    private var startUptime = 0L
    private var job: Job? = null

    fun setHand(h: String) {
        _hand.value = h
    }

    fun start() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            for (n in 3 downTo 1) {
                _phase.value = TapPhase.Countdown(n)
                delay(1000)
            }
            synchronized(taps) { taps.clear() }
            startUptime = SystemClock.uptimeMillis()
            val startedAt = System.currentTimeMillis()
            while (true) {
                val left = DURATION_MS - (SystemClock.uptimeMillis() - startUptime)
                if (left <= 0) break
                _phase.value = TapPhase.Running(left)
                delay(50)
            }
            _phase.value = TapPhase.Saving
            val recorded = synchronized(taps) { taps.toList() }
            val result = repo.saveTapTest(recorded, DURATION_MS, startedAt, _hand.value)
            val base = repo.tapBaseline().filter { it.hand == result.hand }.map { it.toMetrics() }
            _phase.value = TapPhase.Done(result, TapAnalyzer.percentOfBaseline(result.toMetrics(), base))
        }
    }

    /** Wywoływane przy każdym dotknięciu w trakcie testu; czas z tego samego zegara co [startUptime]. */
    fun onTouch(uptimeMs: Long, target: Int, x: Float, y: Float) {
        if (_phase.value !is TapPhase.Running) return
        synchronized(taps) { taps += Tap(uptimeMs - startUptime, target, x, y) }
    }

    fun reset() {
        job?.cancel()
        _phase.value = TapPhase.Intro
    }

    companion object {
        const val DURATION_MS = 10_000L
    }
}

private val PL = Locale("pl", "PL")

@Composable
fun TapTestScreen(
    phase: TapPhase,
    hand: String,
    onHand: (String) -> Unit,
    onStart: () -> Unit,
    onTouch: (Long, Int, Float, Float) -> Unit,
    onAgain: () -> Unit,
    onRecordState: (HauserState) -> Unit,
    onOpenDiary: () -> Unit,
    onBack: () -> Unit,
) {
    val view = LocalView.current
    // Wyczuwalny sygnał startu i końca – nie trzeba patrzeć na odliczanie.
    LaunchedEffect(phase is TapPhase.Running, phase is TapPhase.Saving) {
        if (phase is TapPhase.Running || phase is TapPhase.Saving) {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (phase !is TapPhase.Running && phase !is TapPhase.Countdown) {
            TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("‹ Wróć") }
        }
        when (phase) {
            TapPhase.Intro -> Intro(hand, onHand, onStart)
            is TapPhase.Countdown -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Przygotuj palec wskazujący", color = Muted)
                    Text("${phase.n}", fontSize = 96.sp, fontWeight = FontWeight.Bold)
                }
            }
            is TapPhase.Running -> Running(phase, onTouch)
            TapPhase.Saving -> Text("Liczę wynik…")
            is TapPhase.Done -> Done(phase, onAgain, onRecordState, onOpenDiary, onBack)
        }
    }
}

@Composable
private fun ColumnScope.Intro(hand: String, onHand: (String) -> Unit, onStart: () -> Unit) {
    Text("Stukanie palcem", style = MaterialTheme.typography.headlineSmall)
    Text(
        "Połóż telefon płasko na stole. Stukaj palcem wskazującym na zmianę w lewe i prawe kółko – " +
            "jak najszybciej, ale trafiając. Test trwa 10 sekund.",
        style = MaterialTheme.typography.bodyLarge,
    )
    Text("Którą ręką?", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("left" to "Lewa", "right" to "Prawa").forEach { (code, label) ->
            FilterChip(
                selected = hand == code, onClick = { onHand(code) },
                label = { Text(label, style = MaterialTheme.typography.titleMedium) },
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            )
        }
    }
    Text(
        "Norma liczona jest osobno dla każdej ręki.",
        style = MaterialTheme.typography.labelMedium, color = Muted,
    )
    Spacer(Modifier.weight(1f))
    Button(
        onClick = onStart,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = RoundedCornerShape(14.dp),
    ) { Text("Start", style = MaterialTheme.typography.titleMedium) }
}

@Composable
private fun ColumnScope.Running(phase: TapPhase.Running, onTouch: (Long, Int, Float, Float) -> Unit) {
    val secondsLeft = ((phase.msLeft + 999) / 1000).toInt()
    Text("$secondsLeft s", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    LinearProgressIndicator(
        progress = { 1f - phase.msLeft / TapTestViewModel.DURATION_MS.toFloat() },
        modifier = Modifier.fillMaxWidth(),
    )
    // Pozycje kółek w układzie ekranu – do sprawdzania trafień.
    val centers = remember { mutableStateMapOf<Int, Pair<Offset, Float>>() }
    val origin = remember { mutableStateMapOf<Int, Offset>() }
    Box(
        Modifier
            .fillMaxWidth()
            .weight(1f)
            .onGloballyPositioned { origin[0] = it.positionInRoot() }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.filter { it.changedToDown() }.forEach { change ->
                            val p = (origin[0] ?: Offset.Zero) + change.position
                            val target = centers.entries.firstOrNull { (_, c) ->
                                hypot(p.x - c.first.x, p.y - c.first.y) <= c.second
                            }?.key ?: -1
                            onTouch(change.uptimeMillis, target, p.x, p.y)
                            change.consume()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf(0, 1).forEach { i ->
                Box(
                    Modifier
                        .size(120.dp)
                        .background(Accent, CircleShape)
                        .onGloballyPositioned {
                            val b = it.boundsInRoot()
                            centers[i] = b.center to b.width / 2
                        },
                )
            }
        }
    }
    Text(
        "Na zmianę: lewe – prawe – lewe…",
        style = MaterialTheme.typography.bodyMedium, color = Muted,
        modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
    )
}

@Composable
private fun ColumnScope.Done(
    phase: TapPhase.Done,
    onAgain: () -> Unit,
    onRecordState: (HauserState) -> Unit,
    onOpenDiary: () -> Unit,
    onBack: () -> Unit,
) {
    val r = phase.result
    val m = r.toMetrics()
    Text("Wynik · ${if (r.hand == "left") "lewa" else "prawa"} ręka", style = MaterialTheme.typography.headlineSmall)
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!m.isReliable) {
                Text("Za mało poprawnych stuknięć (${m.validTaps}). Spróbuj jeszcze raz.", style = MaterialTheme.typography.bodyLarge)
            } else {
                phase.percentOfBaseline?.let {
                    Text("$it% Twojej normy", fontSize = 40.sp, fontWeight = FontWeight.Bold,
                        color = if (it < 85) Color(0xFFB4530F) else MaterialTheme.colorScheme.onSurface)
                } ?: Text("Brak normy dla tej ręki – oznacz kilka testów z dobrego stanu ON.", color = Muted)
                Text(String.format(PL, "Tempo: %.1f stuknięcia/s (%d poprawnych)", m.rateHz, m.validTaps))
                Text(String.format(PL, "Rytm: %.0f%% · celność: %.0f%%", m.regularityPct, m.accuracyPct))
                Text(String.format(PL, "Zmiana tempa w trakcie: %+.0f%%", m.decrementPct) +
                    if (m.hesitations > 0) " · zatrzymania: ${m.hesitations}" else "")
            }
        }
    }
    Text("Jak się teraz czujesz? (zapisze bieżące pole w dzienniczku)", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { onRecordState(HauserState.OFF) }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("OFF") }
        OutlinedButton(onClick = { onRecordState(HauserState.ON) }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("ON") }
        OutlinedButton(onClick = onOpenDiary, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("Inny…") }
    }
    Spacer(Modifier.weight(1f))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onAgain, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text("Jeszcze raz") }
        Button(onClick = onBack, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text("Gotowe") }
    }
}
