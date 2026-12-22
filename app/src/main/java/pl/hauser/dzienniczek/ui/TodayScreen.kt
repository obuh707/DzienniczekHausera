package pl.hauser.dzienniczek.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import pl.hauser.dzienniczek.data.Change
import pl.hauser.dzienniczek.data.DiaryEvent
import pl.hauser.dzienniczek.data.EventType
import pl.hauser.dzienniczek.data.InfusionSite
import pl.hauser.dzienniczek.data.SymptomSurvey
import pl.hauser.dzienniczek.data.Medication
import pl.hauser.dzienniczek.data.MedicationIntake
import pl.hauser.dzienniczek.data.PatientStore
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pl.hauser.dzienniczek.data.HauserState
import pl.hauser.dzienniczek.data.PumpConfig
import pl.hauser.dzienniczek.data.PumpInput
import pl.hauser.dzienniczek.data.PumpProfile
import pl.hauser.dzienniczek.data.SleepSuggestion
import pl.hauser.dzienniczek.data.Slots
import pl.hauser.dzienniczek.health.HealthStatus
import pl.hauser.dzienniczek.ui.theme.Accent
import pl.hauser.dzienniczek.ui.theme.AccentSoft
import pl.hauser.dzienniczek.ui.theme.EmptySlot
import pl.hauser.dzienniczek.ui.theme.Ink
import pl.hauser.dzienniczek.ui.theme.Line
import pl.hauser.dzienniczek.ui.theme.Muted
import pl.hauser.dzienniczek.ui.theme.Positive
import pl.hauser.dzienniczek.ui.theme.color
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PL = Locale("pl", "PL")
private val dateFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM", PL)
private val timeFormat = DateTimeFormatter.ofPattern("H:mm", PL)

@Composable
fun TodayScreen(
    state: TodayUiState,
    onPick: (HauserState) -> Unit,
    onSelectSlot: (Int) -> Unit,
    onOpenPumpSettings: () -> Unit,
    onProfile: (PumpProfile) -> Unit,
    onExtraDose: () -> Unit,
    sleep: SleepSuggestion?,
    healthStatus: HealthStatus,
    sleepInfo: String?,
    onConnectHealth: () -> Unit,
    onSyncSleep: () -> Unit,
    onApproveSleep: () -> Unit,
    onDismissSleep: () -> Unit,
    onOpenTests: () -> Unit,
    onOpenReport: () -> Unit,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onToday: () -> Unit,
    onClear: () -> Unit,
    patientName: String,
    onPatientName: (String) -> Unit,
    lastInfusion: InfusionSite?,
    onOpenInfusions: () -> Unit,
    medications: List<Medication>,
    intakes: List<MedicationIntake>,
    onRecordIntake: (Medication, String, Long) -> Unit,
    onDeleteIntake: (Long) -> Unit,
    onOpenMedications: () -> Unit,
    latestSurvey: SymptomSurvey?,
    changes: List<Change>,
    onOpenSurvey: () -> Unit,
    events: List<DiaryEvent>,
    onAddEvent: (EventType, Long, String) -> Unit,
    onDeleteEvent: (Long) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PatientLine(patientName, onPatientName)
        DayHeader(state, onPreviousDay, onNextDay, onToday)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onOpenTests, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text("Testy ruchowe")
            }
            OutlinedButton(onClick = onOpenReport, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text("Raport")
            }
        }

        if (state.isToday) {
            SurveyAndChangesCard(latestSurvey, changes, onOpenSurvey, onOpenReport)
            SleepCard(sleep, healthStatus, sleepInfo, onConnectHealth, onSyncSleep, onApproveSleep, onDismissSleep)
            PumpCard(state, lastInfusion, onOpenInfusions, onOpenPumpSettings, onProfile, onExtraDose)
        } else {
            Text(
                "Uzupełniasz wcześniejszy dzień. Po wybraniu stanu przechodzimy do następnego pola.",
                style = MaterialTheme.typography.bodyMedium, color = Muted,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        StateCard(state, onPick, onClear)
        TimelineCard(state, onSelectSlot)
        MedicationCard(
            date = state.date,
            isToday = state.isToday,
            medications = medications,
            intakes = intakes,
            onRecord = onRecordIntake,
            onDeleteIntake = onDeleteIntake,
            onOpenList = onOpenMedications,
        )
        EventsCard(
            date = state.date,
            isToday = state.isToday,
            events = events,
            onAdd = onAddEvent,
            onDelete = onDeleteEvent,
        )
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun PumpCard(
    state: TodayUiState,
    lastInfusion: InfusionSite?,
    onOpenInfusions: () -> Unit,
    onOpenPumpSettings: () -> Unit,
    onProfile: (PumpProfile) -> Unit,
    onExtraDose: () -> Unit,
) {
    val pump: PumpConfig = state.pump
    if (!pump.enabled) {
        TextButton(onClick = onOpenPumpSettings, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Używam pompy z lekiem (np. Produodopa)")
        }
        return
    }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val last = state.extraDoses.lastOrNull()
                val note = if (last != null) {
                    val t = Instant.ofEpochMilli(last.takenAt).atZone(ZoneId.systemDefault()).format(timeFormat)
                    "Pompa · dawka dodatkowa o $t"
                } else {
                    "Pompa ${pump.drugName} · teraz"
                }
                Text(note, style = MaterialTheme.typography.labelMedium, color = Muted)
                Text(
                    "${pump.formatRate()} · ${pump.currentProfile.label}",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Button(
                onClick = onExtraDose,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) { Text("+ Dawka") }
        }
        // Przełącznik profilu: trzy duże przyciski zamiast listy rozwijanej.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PumpProfile.entries.forEach { p ->
                val selected = p == pump.currentProfile
                OutlinedButton(
                    onClick = { onProfile(p) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        // Na przycisku tylko litera; czytnik ekranu dostaje pełną nazwę.
                        .semantics(mergeDescendants = true) {
                            this.selected = selected
                            contentDescription = "Profil ${p.label}, ${pump.formatRate(pump.rates.getValue(p))}"
                        },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(2.dp, if (selected) Ink else Line),
                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                        containerColor = if (selected) AccentSoft else Color.White,
                        contentColor = Ink,
                    ),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            p.shortLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        )
                        Text(
                            PumpInput.format(pump.rates.getValue(p)),
                            style = MaterialTheme.typography.labelMedium, color = Muted,
                        )
                    }
                }
            }
        }
        lastInfusion?.let {
            Text(
                "Ostatnie wkłucie: ${it.site} · ${it.ageLabel()}",
                style = MaterialTheme.typography.labelMedium, color = Muted,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onOpenInfusions, modifier = Modifier.heightIn(min = 44.dp)) { Text("Wkłucia") }
            TextButton(onClick = onOpenPumpSettings, modifier = Modifier.heightIn(min = 44.dp)) { Text("Ustawienia pompy") }
        }
    }
}

/** Imię i nazwisko pacjenta – trafia do raportu i PDF. Dotknięcie otwiera okno edycji. */
@Composable
private fun PatientLine(name: String, onSave: (String) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { editing = true }, modifier = Modifier.heightIn(min = 44.dp)) {
        Text(
            if (name.isBlank()) "Dodaj imię i nazwisko pacjenta" else "Pacjent: $name  ✎",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    if (editing) {
        var draft by rememberSaveable { mutableStateOf(name) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Pacjent") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= PatientStore.MAX_LENGTH) draft = it },
                    label = { Text("Imię i nazwisko") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onSave(draft)
                    editing = false
                }) { Text("Zapisz") }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Anuluj") } },
        )
    }
}

@Composable
private fun DayHeader(state: TodayUiState, onPrevious: () -> Unit, onNext: () -> Unit, onToday: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(
            onClick = onPrevious,
            enabled = state.canGoBack,
            modifier = Modifier.size(48.dp).semantics { contentDescription = "Poprzedni dzień" },
        ) { Text("‹", style = MaterialTheme.typography.headlineSmall) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                state.date.format(dateFormat).replaceFirstChar { it.titlecase(PL) },
                style = MaterialTheme.typography.bodyMedium, color = Muted,
            )
            Text(
                if (state.isToday) "Jak się czujesz?" else "Uzupełnij dzień",
                style = MaterialTheme.typography.headlineSmall,
            )
        }
        TextButton(
            onClick = onNext,
            enabled = !state.isToday,
            modifier = Modifier.size(48.dp).semantics { contentDescription = "Następny dzień" },
        ) { Text("›", style = MaterialTheme.typography.headlineSmall) }
    }
    if (!state.isToday) {
        Button(onClick = onToday, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Wróć do dziś") }
    }
}

private val sleepDayFmt = DateTimeFormatter.ofPattern("EEE d.MM", PL)

@Composable
private fun SleepCard(
    sleep: SleepSuggestion?,
    status: HealthStatus,
    info: String?,
    onConnect: () -> Unit,
    onSync: () -> Unit,
    onApprove: () -> Unit,
    onDismiss: () -> Unit,
) {
    when {
        sleep != null -> Card {
            Text(
                if (sleep.periods.size == 1) "Zegarek: nowy okres snu" else "Zegarek: ${sleep.periods.size} okresy snu",
                style = MaterialTheme.typography.titleMedium,
            )
            // Lista nocy i drzemek z ostatnich 7 dni, których jeszcze nie ma w dzienniczku.
            sleep.periods.takeLast(8).forEach { p ->
                Text(
                    "%s  %d:%02d–%d:%02d".format(
                        p.start.format(sleepDayFmt), p.start.hour, p.start.minute, p.end.hour, p.end.minute,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (sleep.periods.size > 8) {
                Text("…i ${sleep.periods.size - 8} wcześniejsze", style = MaterialTheme.typography.labelMedium, color = Muted)
            }
            Text(
                "Wpisać ${sleep.slots.size} pól jako „Sen”? Pola już wypełnione zostaną bez zmian.",
                style = MaterialTheme.typography.bodyMedium, color = Muted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onApprove, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Wpisz") }
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Pomiń") }
            }
        }

        status == HealthStatus.READY -> Column {
            TextButton(onClick = onSync, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Synchronizuj sen z zegarka (7 dni)")
            }
            if (info != null) {
                Text(info, style = MaterialTheme.typography.labelMedium, color = Muted, modifier = Modifier.padding(horizontal = 12.dp))
            }
        }

        status == HealthStatus.NEEDS_PERMISSION -> TextButton(onClick = onConnect, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Pobieraj sen z zegarka (Health Connect)")
        }

        status == HealthStatus.NEEDS_UPDATE -> Text(
            "Aby pobierać sen z zegarka, zaktualizuj aplikację Health Connect w Sklepie Play.",
            style = MaterialTheme.typography.labelMedium, color = Muted,
        )

        else -> Unit
    }
}

@Composable
private fun StateCard(state: TodayUiState, onPick: (HauserState) -> Unit, onClear: () -> Unit) {
    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val isCurrent = state.isToday && state.selectedSlot == state.currentSlot
            Text(
                Slots.label(state.selectedSlot) + if (isCurrent) "" else " (poprawka)",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (state.selectedState != null) {
                Text("Zapisano", style = MaterialTheme.typography.labelMedium, color = Positive)
                TextButton(onClick = onClear, modifier = Modifier.heightIn(min = 44.dp)) { Text("Wyczyść") }
            }
        }
        HauserState.entries.forEach { s ->
            StateButton(s, selected = s == state.selectedState, onClick = { onPick(s) })
        }
    }
}

@Composable
private fun StateButton(state: HauserState, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(2.dp, if (selected) Ink else Line, RoundedCornerShape(12.dp))
            .background(if (selected) AccentSoft else Color.White)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(state.color))
        Column(Modifier.weight(1f)) {
            Text(state.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(state.description, style = MaterialTheme.typography.labelMedium, color = Muted)
        }
        if (selected) Text("✓", style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun TimelineCard(state: TodayUiState, onSelectSlot: (Int) -> Unit) {
    Card {
        Row(Modifier.fillMaxWidth()) {
            Text("Twoja doba", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("dotknij pola, by poprawić", style = MaterialTheme.typography.labelMedium, color = Muted)
        }
        // 4 wiersze po 6 godzin (12 pól), jak w prototypie.
        for (row in 0 until 4) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    "${row * 6}",
                    style = MaterialTheme.typography.labelMedium, color = Muted,
                    modifier = Modifier.size(width = 22.dp, height = 18.dp),
                )
                for (col in 0 until 12) {
                    val slot = row * 12 + col
                    SlotCell(state, slot, Modifier.weight(1f), onSelectSlot)
                }
            }
        }
        Spacer(Modifier.size(2.dp))
        HauserState.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(s.color))
                        Text(" ${s.label}", style = MaterialTheme.typography.labelMedium, color = Muted)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SlotCell(state: TodayUiState, slot: Int, modifier: Modifier, onSelectSlot: (Int) -> Unit) {
    val s = state.slots[slot]
    val isFuture = slot > state.maxSlot
    val isSelected = slot == state.selectedSlot
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier = modifier
            .aspectRatio(0.8f)
            .clip(shape)
            .background(s?.color ?: if (isFuture) EmptySlot.copy(alpha = 0.5f) else EmptySlot)
            .then(if (isSelected) Modifier.border(2.dp, Ink, shape) else Modifier)
            .clickable(enabled = !isFuture, role = Role.Button) { onSelectSlot(slot) }
            .semantics { contentDescription = "${Slots.label(slot)}: ${s?.label ?: "brak wpisu"}" },
    )
}
