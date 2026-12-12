package pl.hauser.dzienniczek.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.hauser.analysis.Baseline
import pl.hauser.analysis.BalanceMetrics
import pl.hauser.analysis.MotionTest
import pl.hauser.analysis.TugMetrics
import pl.hauser.analysis.TapAnalyzer
import pl.hauser.dzienniczek.data.DiaryRepository
import pl.hauser.dzienniczek.data.MotionResult
import pl.hauser.dzienniczek.data.TapResult
import pl.hauser.dzienniczek.data.balance
import pl.hauser.dzienniczek.data.tug
import pl.hauser.dzienniczek.data.TestResult
import pl.hauser.dzienniczek.data.handLabel
import pl.hauser.dzienniczek.data.toMetrics
import pl.hauser.dzienniczek.ui.theme.Muted
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pozycja listy: test z zegarka albo test stukania, z procentem osobistej normy. */
sealed interface TestItem {
    val takenAt: Long
    val key: String

    data class Rotation(val result: TestResult, val percentOfBaseline: Int?) : TestItem {
        override val takenAt get() = result.takenAt
        override val key get() = "r${result.id}"
    }

    data class Tapping(val result: TapResult, val percentOfBaseline: Int?) : TestItem {
        override val takenAt get() = result.takenAt
        override val key get() = "t${result.id}"
    }

    /** „Wstań i idź” albo równowaga – rozróżnia [MotionResult.testType]. */
    data class Motion(val result: MotionResult, val percentOfBaseline: Int?) : TestItem {
        override val takenAt get() = result.takenAt
        override val key get() = "m${result.id}"
    }
}

class TestsViewModel(private val repo: DiaryRepository) : ViewModel() {
    val items: StateFlow<List<TestItem>> = combine(
        repo.observeTestResults(LocalDate.now().minusDays(6), LocalDate.now()),
        repo.observeBaseline(),
        repo.observeTapResults(LocalDate.now().minusDays(6), LocalDate.now()),
        repo.observeTapBaseline(),
        combine(repo.observeMotionResults(LocalDate.now().minusDays(6), LocalDate.now()), repo.observeMotionBaseline()) { a, b -> a to b },
    ) { results, baseline, taps, tapBaseline, (motion, motionBase) ->
        val base = baseline.map { it.toMetrics() }
        val rotation = results.map { TestItem.Rotation(it, Baseline.percentOf(it.toMetrics(), base)) }
        val tapping = taps.map { t ->
            val handBase = tapBaseline.filter { it.hand == t.hand }.map { it.toMetrics() }
            TestItem.Tapping(t, TapAnalyzer.percentOfBaseline(t.toMetrics(), handBase))
        }
        val tugBase = motionBase.filter { it.testType == MotionTest.TUG.key }.map { it.tug() }
        val balBase = motionBase.filter { it.testType == MotionTest.BALANCE.key }.map { it.balance() }
        val moves = motion.map { r ->
            val pct = when (r.testType) {
                MotionTest.TUG.key -> TugMetrics.percentOfBaseline(r.tug(), tugBase)
                MotionTest.BALANCE.key -> BalanceMetrics.percentOfBaseline(r.balance(), balBase)
                else -> null
            }
            TestItem.Motion(r, pct)
        }
        (rotation + tapping + moves).sortedByDescending { it.takenAt }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun toggleBaseline(r: TestResult) {
        viewModelScope.launch { repo.setBaseline(r.id, !r.isBaseline) }
    }

    fun toggleTapBaseline(r: TapResult) {
        viewModelScope.launch { repo.setTapBaseline(r.id, !r.isBaseline) }
    }

    fun toggleMotionBaseline(r: MotionResult) {
        viewModelScope.launch { repo.setMotionBaseline(r.id, !r.isBaseline) }
    }
}

private val PL = Locale("pl", "PL")
private val whenFormat = DateTimeFormatter.ofPattern("EEE d.MM, H:mm", PL)

@Composable
fun TestsScreen(
    items: List<TestItem>,
    onToggleBaseline: (TestResult) -> Unit,
    onToggleTapBaseline: (TapResult) -> Unit,
    onToggleMotionBaseline: (MotionResult) -> Unit,
    onStartTapTest: () -> Unit,
    onBack: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("‹ Wróć") }
                Text("Testy ruchowe", style = MaterialTheme.typography.headlineSmall)
                Button(
                    onClick = onStartTapTest,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("Stukanie palcem (telefon, 10 s)", style = MaterialTheme.typography.titleMedium) }
                Text(
                    "Obracanie dłoni, „Wstań i idź” i równowagę uruchamiasz na zegarku (aplikacja „Test dłoni”) – " +
                        "wynik pojawi się tu sam. " +
                        "Oznacz kilka testów z dobrego stanu ON jako „normę”; kolejne wyniki pokażą się jako procent normy.",
                    style = MaterialTheme.typography.bodyMedium, color = Muted,
                )
            }
        }
        if (items.isEmpty()) {
            item {
                Text(
                    "Brak testów z ostatnich 7 dni.",
                    style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        }
        items(items, key = { it.key }) { item ->
            when (item) {
                is TestItem.Rotation -> TestCard(item, onToggleBaseline)
                is TestItem.Tapping -> TapCard(item, onToggleTapBaseline)
                is TestItem.Motion -> MotionCard(item, onToggleMotionBaseline)
            }
        }
    }
}

@Composable
private fun TestCard(item: TestItem.Rotation, onToggleBaseline: (TestResult) -> Unit) {
    val r = item.result
    val reliable = r.toMetrics().isReliable
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        Instant.ofEpochMilli(r.takenAt).atZone(ZoneId.systemDefault()).format(whenFormat),
                        style = MaterialTheme.typography.labelMedium, color = Muted,
                    )
                    Text("Obracanie dłoni (zegarek)", style = MaterialTheme.typography.titleMedium)
                }
                val pct = item.percentOfBaseline
                Text(
                    when {
                        !reliable -> "—"
                        pct != null -> "$pct%"
                        else -> ""
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (pct != null && pct < 85) Color(0xFFB4530F) else MaterialTheme.colorScheme.onSurface,
                )
            }
            if (reliable) {
                Text(
                    String.format(
                        PL, "Tempo %.1f obr./s · zakres %.0f° · spadek %+.0f%% · rytm %.0f%%",
                        r.frequencyHz, r.amplitudeDeg, r.decrementPct, r.regularityPct,
                    ) + if (r.hesitations > 0) " · zatrzymania: ${r.hesitations}" else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Text("Za mało ruchów – wynik niewiarygodny.", style = MaterialTheme.typography.bodyMedium, color = Muted)
            }
            FilterChip(
                selected = r.isBaseline,
                onClick = { onToggleBaseline(r) },
                enabled = reliable,
                label = { Text(if (r.isBaseline) "Norma (dobry stan ON) ✓" else "Oznacz jako normę") },
                modifier = Modifier.heightIn(min = 44.dp),
            )
        }
    }
}

@Composable
private fun TapCard(item: TestItem.Tapping, onToggleBaseline: (TapResult) -> Unit) {
    val r = item.result
    val m = r.toMetrics()
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        Instant.ofEpochMilli(r.takenAt).atZone(ZoneId.systemDefault()).format(whenFormat),
                        style = MaterialTheme.typography.labelMedium, color = Muted,
                    )
                    Text("Stukanie palcem · ${r.handLabel()}", style = MaterialTheme.typography.titleMedium)
                }
                val pct = item.percentOfBaseline
                Text(
                    when {
                        !m.isReliable -> "—"
                        pct != null -> "$pct%"
                        else -> ""
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (pct != null && pct < 85) Color(0xFFB4530F) else MaterialTheme.colorScheme.onSurface,
                )
            }
            if (m.isReliable) {
                Text(
                    String.format(
                        PL, "Tempo %.1f/s · rytm %.0f%% · celność %.0f%% · zmiana %+.0f%%",
                        m.rateHz, m.regularityPct, m.accuracyPct, m.decrementPct,
                    ) + if (m.hesitations > 0) " · zatrzymania: ${m.hesitations}" else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Text("Za mało poprawnych stuknięć – wynik niewiarygodny.", style = MaterialTheme.typography.bodyMedium, color = Muted)
            }
            FilterChip(
                selected = r.isBaseline,
                onClick = { onToggleBaseline(r) },
                enabled = m.isReliable,
                label = { Text(if (r.isBaseline) "Norma (dobry stan ON) ✓" else "Oznacz jako normę") },
                modifier = Modifier.heightIn(min = 44.dp),
            )
        }
    }
}

@Composable
private fun MotionCard(item: TestItem.Motion, onToggleBaseline: (MotionResult) -> Unit) {
    val r = item.result
    val isTug = r.testType == MotionTest.TUG.key
    val reliable: Boolean
    val lines: List<String>
    if (isTug) {
        val m = r.tug()
        reliable = m.isReliable
        lines = listOf(
            String.format(PL, "Czas: %.1f s · wstawanie %.1f s · siadanie %.1f s", m.totalS, m.standUpS, m.sitDownS),
            String.format(PL, "Kroki %d · kadencja %.0f/min · obroty %d (śr. %.1f s)", m.steps, m.cadence, m.turns, m.turnS),
            String.format(PL, "Wymach ręki (%s): %.0f°", if (r.hand == "left") "lewa" else "prawa", m.armSwingDeg),
        )
    } else {
        val m = r.balance()
        reliable = m.isReliable
        lines = listOfNotNull(
            String.format(PL, "Kołysanie – oczy otwarte: %.0f mm/s²", m.openSway),
            m.closedSway?.let { String.format(PL, "Kołysanie – oczy zamknięte: %.0f mm/s²", it) }
                ?: "Część z zamkniętymi oczami przerwana",
            m.rombergRatio?.let { String.format(PL, "Zamknięte / otwarte: ×%.1f", it) },
            if (m.corrections > 0) "Ruchy korekcyjne (krok, złapanie się): ${m.corrections}" else null,
        )
    }
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        Instant.ofEpochMilli(r.takenAt).atZone(ZoneId.systemDefault()).format(whenFormat),
                        style = MaterialTheme.typography.labelMedium, color = Muted,
                    )
                    Text(if (isTug) "Wstań i idź (zegarek)" else "Równowaga (zegarek)", style = MaterialTheme.typography.titleMedium)
                }
                val pct = item.percentOfBaseline
                Text(
                    when {
                        !reliable -> "—"
                        pct != null -> "$pct%"
                        else -> ""
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (pct != null && pct < 85) Color(0xFFB4530F) else MaterialTheme.colorScheme.onSurface,
                )
            }
            lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (!reliable) {
                Text("Wynik niepewny – warto powtórzyć test.", style = MaterialTheme.typography.labelMedium, color = Muted)
            }
            FilterChip(
                selected = r.isBaseline,
                onClick = { onToggleBaseline(r) },
                enabled = reliable,
                label = { Text(if (r.isBaseline) "Norma (dobry stan ON) ✓" else "Oznacz jako normę") },
                modifier = Modifier.heightIn(min = 44.dp),
            )
        }
    }
}
