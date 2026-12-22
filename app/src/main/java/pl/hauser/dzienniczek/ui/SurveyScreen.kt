package pl.hauser.dzienniczek.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.hauser.dzienniczek.data.Change
import pl.hauser.dzienniczek.data.DiaryRepository
import pl.hauser.dzienniczek.data.SymptomSurvey
import pl.hauser.dzienniczek.data.Symptoms
import pl.hauser.dzienniczek.data.Trend
import pl.hauser.dzienniczek.data.scoreMap
import pl.hauser.dzienniczek.data.total
import pl.hauser.dzienniczek.ui.theme.Muted
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

class SurveyViewModel(private val repo: DiaryRepository) : ViewModel() {
    val latest: StateFlow<SymptomSurvey?> =
        repo.observeLatestSurvey().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Wyraźne zmiany z ostatnich 4 tygodni – do komunikatu na ekranie „Dziś”. */
    private val _changes = MutableStateFlow<List<Change>>(emptyList())
    val changes: StateFlow<List<Change>> = _changes

    fun refreshChanges() {
        viewModelScope.launch { _changes.value = runCatching { repo.recentChanges() }.getOrDefault(emptyList()) }
    }

    fun save(scores: Map<String, Double>, note: String) {
        viewModelScope.launch {
            repo.saveSurvey(scores, note)
            refreshChanges()
        }
    }
}

private val PL = Locale("pl", "PL")
private val dateFmt = DateTimeFormatter.ofPattern("d.MM.yyyy", PL)

fun SymptomSurvey.dateLabel(): String = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(dateFmt)

fun SymptomSurvey.daysAgo(now: Long = System.currentTimeMillis()): Long = Duration.ofMillis(now - at).toDays()

private fun severityLabel(v: Int) = when {
    v == 0 -> "brak"
    v < 25 -> "lekko"
    v < 50 -> "umiarkowanie"
    v < 75 -> "mocno"
    else -> "bardzo mocno"
}

/**
 * Ankieta objawów: suwaki 0–100 dla objawów z ostatnich 7 dni. Startuje od ocen z poprzedniej
 * ankiety, więc wystarczy poprawić to, co się zmieniło.
 */
@Composable
fun SurveyScreen(latest: SymptomSurvey?, onSave: (Map<String, Double>, String) -> Unit, onBack: () -> Unit) {
    val previous = remember(latest?.id) { latest?.scoreMap().orEmpty() }
    val values = remember(latest?.id) {
        mutableStateMapOf<String, Float>().apply { Symptoms.ALL.forEach { put(it.key, (previous[it.key] ?: 0.0).toFloat()) } }
    }
    var note by rememberSaveable { mutableStateOf("") }
    var saved by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .imePadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("‹ Wróć") }
                Text("Ankieta objawów", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Jak bardzo dokuczał każdy objaw średnio w ostatnich 7 dniach? 0 = wcale, 100 = bardzo mocno. " +
                        "Wypełniaj raz w tygodniu, najlepiej o podobnej porze.",
                    style = MaterialTheme.typography.bodyMedium, color = Muted,
                )
                latest?.let {
                    Text(
                        "Suwaki ustawione jak w ankiecie z ${it.dateLabel()} – popraw tylko to, co się zmieniło.",
                        style = MaterialTheme.typography.labelMedium, color = Muted,
                    )
                }
            }
        }
        Symptoms.GROUPS.forEach { group ->
            item(key = "g_$group") {
                Text(group, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
            }
            items(Symptoms.ALL.filter { it.group == group }, key = { it.key }) { s ->
                val v = values[s.key] ?: 0f
                Surface(shape = RoundedCornerShape(12.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(s.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text(
                                "${v.roundToInt()} · ${severityLabel(v.roundToInt())}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (v >= 50) Color(0xFFB4530F) else Muted,
                            )
                        }
                        Slider(
                            value = v,
                            onValueChange = {
                                values[s.key] = it
                                saved = false
                            },
                            valueRange = 0f..100f,
                            steps = 9,
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .semantics { contentDescription = "${s.label}: ${v.roundToInt()} na 100" },
                        )
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                value = note, onValueChange = { if (it.length <= 300) note = it },
                label = { Text("Uwagi (opcjonalnie)") },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
        item {
            val total = Symptoms.total(values.mapValues { it.value.toDouble() })
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Wynik łączny: ${total.roundToInt()}" +
                        (latest?.let { " (poprzednio ${it.total().roundToInt()})" } ?: ""),
                    style = MaterialTheme.typography.titleMedium,
                )
                Button(
                    onClick = {
                        onSave(values.mapValues { it.value.toDouble() }, note)
                        saved = true
                    },
                    enabled = !saved,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    shape = RoundedCornerShape(14.dp),
                ) { Text(if (saved) "Zapisano" else "Zapisz ankietę", style = MaterialTheme.typography.titleMedium) }
                if (saved) {
                    OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Wróć do dzienniczka") }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** Karta na ekranie „Dziś”: przypomnienie o ankiecie i sygnał wyraźnych zmian. */
@Composable
fun SurveyAndChangesCard(
    latest: SymptomSurvey?,
    changes: List<Change>,
    onOpenSurvey: () -> Unit,
    onOpenReport: () -> Unit,
) {
    val due = latest == null || latest.daysAgo() >= 7
    val worse = changes.filter { it.trend == Trend.WORSE }
    if (worse.isNotEmpty()) {
        Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFFFFF4EA), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Wyraźne zmiany w ostatnich 4 tygodniach", style = MaterialTheme.typography.titleMedium)
                worse.forEach { Text("• ${it.label}", style = MaterialTheme.typography.bodyMedium) }
                Text("Warto porozmawiać o tym z lekarzem.", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onOpenReport, modifier = Modifier.heightIn(min = 44.dp)) { Text("Zobacz raport") }
            }
        }
    }
    if (due) {
        Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Ankieta objawów", style = MaterialTheme.typography.titleMedium)
                    Text(
                        latest?.let { "Ostatnia ${it.daysAgo()} dni temu – czas na nową (ok. 2 min)." }
                            ?: "Raz w tygodniu, ok. 2 minuty.",
                        style = MaterialTheme.typography.bodyMedium, color = Muted,
                    )
                }
                Button(onClick = onOpenSurvey, modifier = Modifier.heightIn(min = 48.dp)) { Text("Wypełnij") }
            }
        }
    } else {
        TextButton(onClick = onOpenSurvey, modifier = Modifier.heightIn(min = 44.dp)) {
            Text("Ankieta objawów (ostatnia ${latest?.dateLabel()})")
        }
    }
}
