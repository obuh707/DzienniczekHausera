package pl.hauser.dzienniczek.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.hauser.dzienniczek.data.DiaryEvent
import pl.hauser.dzienniczek.data.DiaryRepository
import pl.hauser.dzienniczek.data.EventType
import pl.hauser.dzienniczek.data.eventType
import pl.hauser.dzienniczek.ui.theme.Muted
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class EventsViewModel(private val repo: DiaryRepository) : ViewModel() {
    private val date = MutableStateFlow(LocalDate.now())

    val events: StateFlow<List<DiaryEvent>> =
        date.flatMapLatest { repo.observeEvents(it) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setDate(d: LocalDate) {
        date.value = d
    }

    fun add(type: EventType, at: Long, note: String) {
        viewModelScope.launch { repo.addEvent(type, at, note) }
    }

    fun delete(id: Long) {
        viewModelScope.launch { repo.deleteEvent(id) }
    }
}

/** Kolorowe kółko z literą zdarzenia – to samo oznaczenie co na karcie Hausera i w PDF. */
@Composable
fun EventBadge(type: EventType, size: Int = 22) {
    Box(
        Modifier.size(size.dp).background(Color(type.argb), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Text(type.letter, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size * 0.55).sp) }
}

/** Karta „Zdarzenia”: upadek, zamrożenie chodu, posiłek białkowy, skutek uboczny – jednym dotknięciem. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventsCard(
    date: LocalDate,
    isToday: Boolean,
    events: List<DiaryEvent>,
    onAdd: (EventType, Long, String) -> Unit,
    onDelete: (Long) -> Unit,
) {
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var toDelete by rememberSaveable { mutableStateOf<Long?>(null) }

    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Zdarzenia", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                EventType.entries.forEach { t ->
                    OutlinedButton(onClick = { picked = t.code }, modifier = Modifier.heightIn(min = 48.dp)) {
                        EventBadge(t, 18)
                        Text("  ${t.label}")
                    }
                }
            }
            events.forEach { e ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EventBadge(e.eventType)
                    val t = Instant.ofEpochMilli(e.at).atZone(ZoneId.systemDefault()).toLocalTime()
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text("%d:%02d  %s".format(t.hour, t.minute, e.eventType.label), style = MaterialTheme.typography.bodyLarge)
                        if (e.note.isNotBlank()) Text(e.note, style = MaterialTheme.typography.bodyMedium, color = Muted)
                    }
                    TextButton(onClick = { toDelete = e.id }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Usuń") }
                }
            }
        }
    }

    picked?.let { code ->
        EventDialog(
            type = EventType.fromCode(code),
            date = date,
            isToday = isToday,
            onSave = { at, note ->
                onAdd(EventType.fromCode(code), at, note)
                picked = null
            },
            onDismiss = { picked = null },
        )
    }
    toDelete?.let { id ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Usunąć zdarzenie?") },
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EventDialog(type: EventType, date: LocalDate, isToday: Boolean, onSave: (Long, String) -> Unit, onDismiss: () -> Unit) {
    val start = if (isToday) LocalTime.now() else LocalTime.NOON
    val time = rememberTimePickerState(initialHour = start.hour, initialMinute = start.minute, is24Hour = true)
    var note by rememberSaveable { mutableStateOf("") }
    val hint = when (type) {
        EventType.SIDE_EFFECT -> "np. nudności, zawroty, senność"
        EventType.PROTEIN_MEAL -> "np. obiad z mięsem"
        EventType.FALL -> "np. w łazience, przy wstawaniu"
        else -> "opcjonalnie"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Row(verticalAlignment = Alignment.CenterVertically) { EventBadge(type); Text("  ${type.label}") } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TimePicker(state = time)
                OutlinedTextField(
                    value = note, onValueChange = { if (it.length <= 200) note = it },
                    label = { Text("Opis") }, supportingText = { Text(hint) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(date.atTime(time.hour, time.minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), note)
            }) { Text("Zapisz") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}
