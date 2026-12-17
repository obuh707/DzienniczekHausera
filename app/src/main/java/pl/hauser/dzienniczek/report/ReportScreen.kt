package pl.hauser.dzienniczek.report

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.hauser.dzienniczek.data.DiaryRepository
import pl.hauser.dzienniczek.data.HauserState
import pl.hauser.dzienniczek.data.ReportData
import pl.hauser.dzienniczek.data.Slots
import pl.hauser.dzienniczek.data.hauserState
import pl.hauser.dzienniczek.ui.TodayViewModel
import pl.hauser.dzienniczek.ui.theme.EmptySlot
import pl.hauser.dzienniczek.ui.theme.Muted
import pl.hauser.dzienniczek.ui.theme.color
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Okres raportu; [presetDays] = 3/7/30 dla szybkich wyborów, null = zakres wybrany z kalendarza. */
data class ReportRange(val from: LocalDate, val to: LocalDate, val presetDays: Int?) {
    val days: Long get() = ChronoUnit.DAYS.between(from, to) + 1
}

class ReportViewModel(private val repo: DiaryRepository) : ViewModel() {
    private val _range = MutableStateFlow(preset(3))
    val range: StateFlow<ReportRange> = _range

    private val _data = MutableStateFlow<ReportData?>(null)
    val data: StateFlow<ReportData?> = _data

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    init {
        load()
    }

    fun setDays(n: Int) {
        _range.value = preset(n)
        load()
    }

    /** Dowolny zakres z kalendarza; daty w przyszłości przycinamy do dziś, a długość do roku. */
    fun setRange(from: LocalDate, to: LocalDate) {
        val today = LocalDate.now()
        val end = minOf(maxOf(from, to), today)
        var start = minOf(from, to, end)
        _message.value = null
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_DAYS) {
            start = end.minusDays(MAX_DAYS - 1)
            _message.value = "Raport obejmuje najwyżej $MAX_DAYS dni – skrócono do ${start.format(rangeFmt)}–${end.format(rangeFmt)}."
        }
        _range.value = ReportRange(start, end, null)
        load()
    }

    fun load() {
        viewModelScope.launch {
            val r = _range.value
            // Szybkie wybory („ostatnie N dni”) zawsze liczymy od dziś – także po północy.
            val current = r.presetDays?.let { preset(it) } ?: r
            _range.value = current
            _data.value = repo.reportData(current.from, current.to)
        }
    }

    private fun preset(n: Int): ReportRange {
        val to = LocalDate.now()
        return ReportRange(to.minusDays(n - 1L), to, n)
    }

    companion object {
        const val MAX_DAYS = 366L
    }

    fun exportPdf(context: Context, uri: Uri) {
        val d = _data.value ?: return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { HauserPdf.write(d, it) } != null
                }.getOrDefault(false)
            }
            _message.value = if (ok) "Zapisano PDF." else "Nie udało się zapisać PDF."
        }
    }
}

private val PL = Locale("pl", "PL")
private val dayFmt = DateTimeFormatter.ofPattern("EEE d.MM", PL)
private val rangeFmt = DateTimeFormatter.ofPattern("d.MM.yyyy", PL)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(
    data: ReportData?,
    range: ReportRange,
    message: String?,
    onDays: (Int) -> Unit,
    onRange: (LocalDate, LocalDate) -> Unit,
    onExport: (Uri) -> Unit,
    onBack: () -> Unit,
    onEditDay: (LocalDate) -> Unit,
) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) onExport(uri)
    }
    var picking by remember { mutableStateOf(false) }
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
        Text("Raport dla lekarza", style = MaterialTheme.typography.headlineSmall)
        if (data != null && data.patientName.isNotBlank()) {
            Text("Pacjent: ${data.patientName}", style = MaterialTheme.typography.titleMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(3, 7, 30).forEach { n ->
                FilterChip(
                    selected = range.presetDays == n, onClick = { onDays(n) },
                    label = { Text("$n dni") },
                    modifier = Modifier.heightIn(min = 44.dp),
                )
            }
            FilterChip(
                selected = range.presetDays == null, onClick = { picking = true },
                label = { Text("Wybierz daty…") },
                modifier = Modifier.heightIn(min = 44.dp),
            )
        }
        Text(
            "${range.from.format(rangeFmt)} – ${range.to.format(rangeFmt)} (${range.days} dni)",
            style = MaterialTheme.typography.titleMedium,
        )
        if (picking) {
            RangePickerDialog(
                initial = range,
                onPick = { a, b ->
                    picking = false
                    onRange(a, b)
                },
                onDismiss = { picking = false },
            )
        }
        if (data == null) {
            Text("Wczytywanie…")
            return@Column
        }
        val s = data.summary
        Text(
            "Wypełnione ${(s.coverage * 100).toInt()}% pól" +
                if (s.coverage < 0.8) " – średnie mogą być niedokładne." else "",
            style = MaterialTheme.typography.bodyMedium, color = Muted,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Kpi("Czas OFF / dobę", s.hoursPerDay.getValue(HauserState.OFF), s.shareOfAwake(HauserState.OFF), Modifier.weight(1f))
            Kpi(
                "ON z kłopotliwymi dysk.", s.hoursPerDay.getValue(HauserState.ON_TROUBLESOME_DYSK),
                s.shareOfAwake(HauserState.ON_TROUBLESOME_DYSK), Modifier.weight(1f),
            )
        }
        Text(
            String.format(PL, "Dobry czas ON: %.1f godz./dobę · sen: %.1f godz./dobę",
                s.goodOnHoursPerDay, s.hoursPerDay.getValue(HauserState.SLEEP)),
            style = MaterialTheme.typography.bodyMedium,
        )

        // Pasek doby: proporcje stanów (tylko wypełnione pola).
        val total = s.hoursPerDay.values.sum()
        if (total > 0) {
            Row(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(6.dp))) {
                HauserState.entries.forEach { st ->
                    val h = s.hoursPerDay.getValue(st)
                    if (h > 0) Box(Modifier.weight(h.toFloat()).fillMaxSize().background(st.color))
                }
            }
        }

        Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Karta Hausera", style = MaterialTheme.typography.titleMedium)
                Text("Dotknij dnia (z ostatnich 7), aby go poprawić lub uzupełnić.", style = MaterialTheme.typography.labelMedium, color = Muted)
                val byDay = data.entries.groupBy { it.date }
                generateSequence(data.from) { it.plusDays(1) }.takeWhile { !it.isAfter(data.to) }.forEach { day ->
                    val e = byDay[day.toString()].orEmpty().associate { it.slot to it.hauserState }
                    val editable = !day.isBefore(LocalDate.now().minusDays(TodayViewModel.MAX_DAYS_BACK))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = editable, onClickLabel = "Popraw ten dzień") { onEditDay(day) }
                            .padding(vertical = 4.dp),
                    ) {
                        Text(day.format(dayFmt) + if (editable) "  ›" else "", style = MaterialTheme.typography.labelMedium, color = Muted)
                        Row(Modifier.fillMaxWidth()) {
                            for (slot in 0 until Slots.PER_DAY) {
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .aspectRatio(0.35f)
                                        .padding(horizontal = 0.5.dp)
                                        .background(e[slot]?.color ?: EmptySlot),
                                )
                            }
                        }
                    }
                }
                Text("0:00 → 24:00", style = MaterialTheme.typography.labelMedium, color = Muted)
            }
        }

        Text(
            "Dawki dodatkowe: ${data.extraDoses.size} · obracanie dłoni: ${data.tests.size} · stukanie: ${data.taps.size}" +
                " · wstań i idź: ${data.motion.count { it.testType == "tug" }}" +
                " · równowaga: ${data.motion.count { it.testType == "balance" }}" +
                " · wkłucia: ${data.infusionSites.size}",
            style = MaterialTheme.typography.bodyMedium,
        )

        Button(
            onClick = { launcher.launch("dzienniczek-hausera_${data.from}_${data.to}.pdf") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = RoundedCornerShape(14.dp),
        ) { Text("Zapisz PDF (karta Hausera)", style = MaterialTheme.typography.titleMedium) }
        if (message != null) Text(message, style = MaterialTheme.typography.bodyMedium)
        Text(
            "PDF możesz wydrukować albo wysłać lekarzowi. Dane nie opuszczają telefonu, dopóki sam ich nie udostępnisz.",
            style = MaterialTheme.typography.labelMedium, color = Muted,
        )
    }
}

@Composable
private fun Kpi(title: String, hours: Double, share: Double, modifier: Modifier) {
    Surface(shape = RoundedCornerShape(12.dp), color = Color.White, modifier = modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = Muted)
            Text(String.format(PL, "%.1f h", hours), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(String.format(PL, "%.0f%% czuwania", share * 100), style = MaterialTheme.typography.labelMedium, color = Muted)
        }
    }
}

/** Kalendarz zakresu dat (Material 3). Daty w przyszłości są nieaktywne. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RangePickerDialog(initial: ReportRange, onPick: (LocalDate, LocalDate) -> Unit, onDismiss: () -> Unit) {
    // DateRangePicker liczy dni jako północ UTC.
    fun LocalDate.utcMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    fun Long.utcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
    val todayMillis = LocalDate.now().utcMillis()
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial.from.utcMillis(),
        initialSelectedEndDateMillis = initial.to.utcMillis(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayMillis
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val a = state.selectedStartDateMillis ?: return@TextButton
                    val b = state.selectedEndDateMillis ?: a
                    onPick(a.utcDate(), b.utcDate())
                },
                enabled = state.selectedStartDateMillis != null,
            ) { Text("Pokaż raport") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    ) {
        DateRangePicker(
            state = state,
            title = { Text("Zakres raportu", modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
            modifier = Modifier.weight(1f),
        )
    }
}
