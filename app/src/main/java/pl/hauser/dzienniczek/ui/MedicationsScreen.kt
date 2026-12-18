package pl.hauser.dzienniczek.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.hauser.dzienniczek.data.DiaryRepository
import pl.hauser.dzienniczek.data.Medication
import pl.hauser.dzienniczek.data.MedicationIntake
import pl.hauser.dzienniczek.data.label
import pl.hauser.dzienniczek.ui.theme.Muted
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class MedicationsViewModel(private val repo: DiaryRepository) : ViewModel() {
    val medications: StateFlow<List<Medication>> =
        repo.observeMedications().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Dzień pokazywany na ekranie „Dziś” (także wcześniejszy, gdy pacjent go uzupełnia). */
    private val date = MutableStateFlow(LocalDate.now())

    val intakes: StateFlow<List<MedicationIntake>> =
        date.flatMapLatest { repo.observeIntakes(it) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setDate(d: LocalDate) {
        date.value = d
    }

    fun add(name: String, dose: String) {
        viewModelScope.launch { repo.addMedication(name, dose) }
    }

    fun remove(id: Long) {
        viewModelScope.launch { repo.removeMedication(id) }
    }

    fun record(med: Medication, dose: String, at: Long) {
        viewModelScope.launch { repo.recordIntake(med, dose, at) }
    }

    fun deleteIntake(id: Long) {
        viewModelScope.launch { repo.deleteIntake(id) }
    }
}

private fun timeOf(ms: Long): String {
    val t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime()
    return "%d:%02d".format(t.hour, t.minute)
}

/** Karta „Leki” na ekranie „Dziś”: przyjęcie jednym dotknięciem (z potwierdzeniem godziny i dawki). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MedicationCard(
    date: LocalDate,
    isToday: Boolean,
    medications: List<Medication>,
    intakes: List<MedicationIntake>,
    onRecord: (Medication, String, Long) -> Unit,
    onDeleteIntake: (Long) -> Unit,
    onOpenList: () -> Unit,
) {
    var picked by rememberSaveable { mutableStateOf<Long?>(null) }
    var toDelete by rememberSaveable { mutableStateOf<Long?>(null) }

    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Leki", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onOpenList, modifier = Modifier.heightIn(min = 44.dp)) { Text("Lista leków") }
            }
            if (medications.isEmpty()) {
                Text(
                    "Dodaj leki do listy (np. tabletki na noc), a potem zapisuj ich przyjęcie jednym dotknięciem.",
                    style = MaterialTheme.typography.bodyMedium, color = Muted,
                )
            } else {
                Text("Dotknij leku, aby zapisać przyjęcie:", style = MaterialTheme.typography.labelMedium, color = Muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    medications.forEach { m ->
                        AssistChip(
                            onClick = { picked = m.id },
                            label = { Text(m.label) },
                            modifier = Modifier.heightIn(min = 44.dp),
                        )
                    }
                }
            }
            if (intakes.isNotEmpty()) {
                Text(if (isToday) "Przyjęte dziś" else "Przyjęte tego dnia", style = MaterialTheme.typography.labelMedium, color = Muted)
                intakes.forEach { i ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(timeOf(i.at), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 10.dp))
                        Text(i.label, modifier = Modifier.weight(1f))
                        TextButton(onClick = { toDelete = i.id }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Usuń") }
                    }
                }
            }
        }
    }

    medications.firstOrNull { it.id == picked }?.let { med ->
        IntakeDialog(
            med = med,
            date = date,
            isToday = isToday,
            onSave = { dose, at ->
                onRecord(med, dose, at)
                picked = null
            },
            onDismiss = { picked = null },
        )
    }
    toDelete?.let { id ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Usunąć przyjęcie leku?") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteIntake(id)
                    toDelete = null
                }) { Text("Usuń") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Anuluj") } },
        )
    }
}

/** Potwierdzenie przyjęcia: godzina (domyślnie teraz) i dawka (domyślnie z listy). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IntakeDialog(
    med: Medication,
    date: LocalDate,
    isToday: Boolean,
    onSave: (String, Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val start = if (isToday) LocalTime.now() else LocalTime.NOON
    val time = rememberTimePickerState(initialHour = start.hour, initialMinute = start.minute, is24Hour = true)
    var dose by rememberSaveable { mutableStateOf(med.dose) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(med.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TimePicker(state = time)
                OutlinedTextField(
                    value = dose, onValueChange = { if (it.length <= 40) dose = it },
                    label = { Text("Dawka") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val at = date.atTime(time.hour, time.minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                onSave(dose, at)
            }) { Text("Zapisz") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

/** Lista leków pacjenta: dodawanie i usuwanie (historia przyjęć zostaje). */
@Composable
fun MedicationsScreen(
    medications: List<Medication>,
    onAdd: (String, String) -> Unit,
    onRemove: (Long) -> Unit,
    onBack: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var dose by rememberSaveable { mutableStateOf("") }
    var toRemove by rememberSaveable { mutableStateOf<Long?>(null) }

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
                Text("Lista leków", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Leki przyjmowane oprócz pompy. Przyjęcia zapisujesz na ekranie „Dziś”; widać je na karcie Hausera i w PDF.",
                    style = MaterialTheme.typography.bodyMedium, color = Muted,
                )
            }
        }
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Nowy lek", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = name, onValueChange = { if (it.length <= 60) name = it },
                        label = { Text("Nazwa") }, singleLine = true,
                        supportingText = { Text("np. Madopar HBS, Amantadyna") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = dose, onValueChange = { if (it.length <= 40) dose = it },
                        label = { Text("Typowa dawka (opcjonalnie)") }, singleLine = true,
                        supportingText = { Text("np. 125 mg, 1 tabl.") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            onAdd(name, dose)
                            name = ""
                            dose = ""
                        },
                        enabled = name.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) { Text("Dodaj do listy") }
                }
            }
        }
        if (medications.isNotEmpty()) {
            item { Text("Na liście", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp)) }
        }
        items(medications, key = { it.id }) { m ->
            Surface(shape = RoundedCornerShape(12.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start = 14.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        if (m.dose.isNotBlank()) Text(m.dose, style = MaterialTheme.typography.bodyMedium, color = Muted)
                    }
                    TextButton(onClick = { toRemove = m.id }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Usuń") }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    toRemove?.let { id ->
        AlertDialog(
            onDismissRequest = { toRemove = null },
            title = { Text("Usunąć lek z listy?") },
            text = { Text("Wcześniejsze przyjęcia tego leku zostaną w raportach.") },
            confirmButton = {
                TextButton(onClick = {
                    onRemove(id)
                    toRemove = null
                }) { Text("Usuń") }
            },
            dismissButton = { TextButton(onClick = { toRemove = null }) { Text("Anuluj") } },
        )
    }
}
