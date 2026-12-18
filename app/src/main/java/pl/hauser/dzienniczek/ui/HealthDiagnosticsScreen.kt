package pl.hauser.dzienniczek.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import pl.hauser.dzienniczek.health.HealthConnectSleep
import pl.hauser.dzienniczek.health.HealthDiagnostics
import pl.hauser.dzienniczek.health.HealthStatus
import pl.hauser.dzienniczek.health.TypeDiagnostics
import pl.hauser.dzienniczek.ui.theme.Muted
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class HealthDiagnosticsViewModel(private val health: HealthConnectSleep) : ViewModel() {
    private val _result = MutableStateFlow<HealthDiagnostics?>(null)
    val result: StateFlow<HealthDiagnostics?> = _result

    fun run() {
        _result.value = null
        viewModelScope.launch { _result.value = health.diagnose(7) }
    }
}

private val PL = Locale("pl", "PL")
private val lastFmt = DateTimeFormatter.ofPattern("d.MM H:mm", PL)

/** Czytelne nazwy najczęstszych źródeł danych. */
private fun sourceName(pkg: String) = when (pkg) {
    "com.mi.health", "com.xiaomi.wearable" -> "Mi Fitness"
    "com.xiaomi.hm.health" -> "Zepp Life"
    "com.huami.watch.hmwatchmanager" -> "Zepp"
    "com.sec.android.app.shealth" -> "Samsung Health"
    "com.google.android.apps.fitness" -> "Google Fit / Google Health"
    "com.google.android.apps.healthdata" -> "Health Connect"
    else -> pkg
}

@Composable
fun HealthDiagnosticsScreen(
    result: HealthDiagnostics?,
    onRefresh: () -> Unit,
    onGrant: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("‹ Wróć") }
        Text("Health Connect – diagnostyka", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Co jest w Health Connect z ostatnich 7 dni i kto to zapisał.",
            style = MaterialTheme.typography.bodyMedium, color = Muted,
        )
        if (result == null) {
            Text("Sprawdzam…")
            return@Column
        }
        when (result.status) {
            HealthStatus.UNAVAILABLE -> {
                Text("Health Connect nie jest dostępny na tym telefonie.", style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            HealthStatus.NEEDS_UPDATE -> {
                Text("Zaktualizuj aplikację Health Connect w Sklepie Play.", style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            else -> Unit
        }

        result.types.forEach { TypeCard(it) }

        val hr = result.types.firstOrNull { it.label == "Tętno" }
        val steps = result.types.firstOrNull { it.label == "Kroki" }
        Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFFFFF4EA), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Wniosek", style = MaterialTheme.typography.titleMedium)
                Text(diagnosis(hr, steps), style = MaterialTheme.typography.bodyMedium)
            }
        }

        if (result.types.any { !it.permissionGranted }) {
            Button(onClick = onGrant, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Nadaj brakujące zgody")
            }
        }
        OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Sprawdź ponownie")
        }
    }
}

@Composable
private fun TypeCard(t: TypeDiagnostics) {
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(t.label, style = MaterialTheme.typography.titleMedium)
            when {
                !t.permissionGranted -> Text("Brak zgody na odczyt w Dzienniczku.", color = Color(0xFFB4530F))
                !t.hasData && t.error == null -> Text("Brak danych z ostatnich 7 dni.", color = Color(0xFFB4530F))
                else -> {
                    t.total?.takeIf { it > 0 }?.let {
                        Text(
                            String.format(PL, if (t.label == "Kroki") "Suma kroków: %,d" else "Pomiarów: %,d", it),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    t.records?.takeIf { it > 0 }?.let {
                        Text("Rekordów: $it", style = MaterialTheme.typography.bodyMedium)
                    }
                    t.last?.let {
                        Text(
                            (if (t.records == null) "Ostatnie dane (godzina): " else "Ostatni: ") +
                                it.atZone(ZoneId.systemDefault()).format(lastFmt),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (t.sources.isNotEmpty()) {
                        Text("Źródło: " + t.sources.joinToString { sourceName(it) }, style = MaterialTheme.typography.bodyMedium, color = Muted)
                    }
                    if (t.error != null) {
                        Text(
                            if (t.hasData) {
                                "Część zapisanych rekordów jest wadliwa (${t.error}) – sumy liczy Health Connect, więc raport działa."
                            } else {
                                "Błąd odczytu: ${t.error}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (t.hasData) Muted else Color(0xFFB4530F),
                        )
                    }
                }
            }
        }
    }
}

private fun diagnosis(hr: TypeDiagnostics?, steps: TypeDiagnostics?): String = when {
    hr == null -> "Nie udało się sprawdzić tętna."
    !hr.permissionGranted ->
        "Dzienniczek nie ma zgody na odczyt tętna – dotknij „Nadaj brakujące zgody” i zaznacz „Tętno”."
    hr.hasData ->
        "Tętno jest w Health Connect. W raporcie pokazujemy średnią z całego okresu i dla pól z wpisem stanu."
    steps?.hasData == true ->
        "Kroki są, a tętna nie ma – Mi Fitness nie zapisuje tętna do Health Connect. Sprawdź: " +
            "1) Ustawienia telefonu › Health Connect › Uprawnienia aplikacji › Mi Fitness – czy włączony jest zapis „Tętno”; " +
            "2) w Mi Fitness: Urządzenie › Tętno – czy włączony jest ciągły pomiar; " +
            "3) zsynchronizuj zegarek w Mi Fitness. Tętno bywa przesyłane z opóźnieniem nawet kilku dni."
    hr.error != null ->
        "Health Connect zwrócił błąd przy odczycie tętna (${hr.error}). Spróbuj ponownie za chwilę."
    else ->
        "Brak tętna i kroków w Health Connect – Mi Fitness ich nie przekazuje. Sprawdź połączenie: " +
            "Mi Fitness › Profil › Dane zewnętrzne › Health Connect."
}
