package pl.hauser.dzienniczek.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.hauser.dzienniczek.data.DiaryRepository
import pl.hauser.dzienniczek.data.InfusionSite
import pl.hauser.dzienniczek.ui.theme.Muted
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

class InfusionViewModel(private val repo: DiaryRepository) : ViewModel() {
    val sites: StateFlow<List<InfusionSite>> =
        repo.observeInfusionSites().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun add(at: Long, site: String, note: String) {
        viewModelScope.launch { repo.addInfusionSite(at, site, note) }
    }

    fun delete(id: Long) {
        viewModelScope.launch { repo.deleteInfusionSite(id) }
    }
}

/** Gotowe nazwy miejsc – dla wygody; zawsze można wpisać własne („Inne…”). */
val INFUSION_PRESETS = listOf(
    "Brzuch – lewa góra", "Brzuch – prawa góra",
    "Brzuch – lewy dół", "Brzuch – prawy dół",
    "Udo lewe", "Udo prawe",
)

private val PL = Locale("pl", "PL")
private val dateTimeFmt = DateTimeFormatter.ofPattern("EEE d.MM.yyyy, H:mm", PL)

fun InfusionSite.whenLabel(): String =
    LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault()).format(dateTimeFmt)

/** „dziś”, „wczoraj”, „3 dni temu” – do szybkiej orientacji, kiedy było ostatnie wkłucie. */
fun InfusionSite.ageLabel(now: Long = System.currentTimeMillis()): String {
    val days = Duration.ofMillis(now - at).toDays()
    return when {
        days <= 0 -> "dziś"
        days == 1L -> "wczoraj"
        else -> "$days dni temu"
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun InfusionSitesScreen(
    sites: List<InfusionSite>,
    onAdd: (Long, String, String) -> Unit,
    onDelete: (Long) -> Unit,
    onBack: () -> Unit,
) {
    var at by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var preset by rememberSaveable { mutableStateOf<String?>(null) }
    var other by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }
    var toDelete by rememberSaveable { mutableStateOf<Long?>(null) }
    var saved by rememberSaveable { mutableStateOf(false) }

    val zone = ZoneId.systemDefault()
    val atLocal = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), zone)
    val site = if (preset == OTHER) other.trim() else preset.orEmpty()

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
                Text("Wkłucia pompy", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Zapisuj datę i miejsce każdego wkłucia. Lista pomaga zmieniać miejsca, a w raporcie lekarz widzi historię.",
                    style = MaterialTheme.typography.bodyMedium, color = Muted,
                )
                sites.firstOrNull()?.let { last ->
                    Text(
                        "Poprzednie: ${last.site} · ${last.ageLabel()}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }

        item {
            Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Nowe wkłucie", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                            Text(atLocal.format(DateTimeFormatter.ofPattern("d.MM.yyyy", PL)))
                        }
                        OutlinedButton(onClick = { pickTime = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                            Text("%d:%02d".format(atLocal.hour, atLocal.minute))
                        }
                    }
                    Text("Miejsce", style = MaterialTheme.typography.labelMedium, color = Muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (INFUSION_PRESETS + OTHER).forEach { p ->
                            FilterChip(
                                selected = preset == p,
                                onClick = {
                                    preset = p
                                    saved = false
                                },
                                label = { Text(p) },
                                modifier = Modifier.heightIn(min = 44.dp),
                            )
                        }
                    }
                    if (preset == OTHER) {
                        OutlinedTextField(
                            value = other, onValueChange = { if (it.length <= 60) other = it },
                            label = { Text("Miejsce wkłucia") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    OutlinedTextField(
                        value = note, onValueChange = { if (it.length <= 200) note = it },
                        label = { Text("Uwagi (opcjonalnie)") },
                        supportingText = { Text("np. zaczerwienienie, ból, guzek") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            onAdd(at, site, note)
                            preset = null
                            other = ""
                            note = ""
                            at = System.currentTimeMillis()
                            saved = true
                        },
                        enabled = site.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) { Text("Zapisz wkłucie", style = MaterialTheme.typography.titleMedium) }
                    if (saved) Text("Zapisano.", style = MaterialTheme.typography.labelMedium, color = Color(0xFF2F5D3A))
                }
            }
        }

        if (sites.isNotEmpty()) {
            item { Text("Historia", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp)) }
        }
        items(sites, key = { it.id }) { s ->
            Surface(shape = RoundedCornerShape(12.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.whenLabel(), style = MaterialTheme.typography.labelMedium, color = Muted)
                        Text(s.site, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        if (s.note.isNotBlank()) Text(s.note, style = MaterialTheme.typography.bodyMedium)
                    }
                    TextButton(onClick = { toDelete = s.id }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Usuń") }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (pickDate) {
        fun toUtcMillis(d: java.time.LocalDate) = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val todayUtc = toUtcMillis(java.time.LocalDate.now())
        val state = rememberDatePickerState(
            initialSelectedDateMillis = toUtcMillis(atLocal.toLocalDate()),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayUtc
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        at = d.atTime(atLocal.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
                    }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Anuluj") } },
        ) { DatePicker(state = state) }
    }

    if (pickTime) {
        val state = rememberTimePickerState(initialHour = atLocal.hour, initialMinute = atLocal.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickTime = false },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    at = atLocal.toLocalDate().atTime(state.hour, state.minute).atZone(zone).toInstant().toEpochMilli()
                    pickTime = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickTime = false }) { Text("Anuluj") } },
        )
    }

    toDelete?.let { id ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Usunąć wpis?") },
            text = { Text("Wpis o wkłuciu zostanie usunięty.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(id)
                    toDelete = null
                }) { Text("Usuń") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Anuluj") } },
        )
    }
}

private const val OTHER = "Inne…"
