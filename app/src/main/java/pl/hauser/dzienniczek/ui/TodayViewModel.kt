package pl.hauser.dzienniczek.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.hauser.dzienniczek.data.DiaryRepository
import pl.hauser.dzienniczek.data.ExtraDose
import pl.hauser.dzienniczek.data.HauserState
import pl.hauser.dzienniczek.data.PumpConfig
import pl.hauser.dzienniczek.data.PumpProfile
import pl.hauser.dzienniczek.data.SlotRef
import pl.hauser.dzienniczek.data.Slots
import pl.hauser.dzienniczek.data.hauserState
import java.time.LocalDate
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import pl.hauser.dzienniczek.data.SleepSlots
import pl.hauser.dzienniczek.data.SleepSuggestion
import pl.hauser.dzienniczek.health.HealthConnectSleep
import pl.hauser.dzienniczek.health.HealthStatus

data class TodayUiState(
    /** Oglądany dzień: dziś albo dzień wcześniejszy, który pacjent uzupełnia. */
    val date: LocalDate,
    val isToday: Boolean,
    /** Pole, które właśnie trwa (ma znaczenie tylko dla dzisiaj). */
    val currentSlot: Int,
    /** Ostatnie pole, które można wypełnić: dziś – bieżące, wcześniej – 47 (cała doba). */
    val maxSlot: Int,
    /** Pole, którego dotyczy wpis. */
    val selectedSlot: Int,
    val slots: Map<Int, HauserState>,
    val pump: PumpConfig,
    val extraDoses: List<ExtraDose>,
    /** Najwcześniejszy dzień, który można jeszcze poprawiać. */
    val earliestEditable: LocalDate,
) {
    val selectedState: HauserState? get() = slots[selectedSlot]
    val canGoBack: Boolean get() = date.isAfter(earliestEditable)
}

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(
    private val repo: DiaryRepository,
    private val health: HealthConnectSleep,
) : ViewModel() {

    // --- Sen z zegarka (Health Connect) ---

    private val _healthStatus = MutableStateFlow(HealthStatus.UNAVAILABLE)
    val healthStatus: StateFlow<HealthStatus> = _healthStatus

    private val _sleep = MutableStateFlow<SleepSuggestion?>(null)
    val sleepSuggestion: StateFlow<SleepSuggestion?> = _sleep

    /** Pominięte propozycje (do końca życia ekranu), żeby nie wracały przy każdym odświeżeniu. */
    private val dismissed = mutableSetOf<SlotRef>()

    /** Komunikat po ręcznej synchronizacji (np. „brak nowych danych”). */
    private val _sleepInfo = MutableStateFlow<String?>(null)
    val sleepInfo: StateFlow<String?> = _sleepInfo

    /**
     * Pobiera sen z Health Connect z ostatnich [SLEEP_SYNC_DAYS] dni (wszystkie noce i drzemki)
     * i proponuje wpisanie pól, których jeszcze nie ma w dzienniczku.
     * Wywoływane przy każdym powrocie do aplikacji; [manual] = przycisk „Synchronizuj” –
     * wtedy wracają też wcześniej pominięte propozycje.
     */
    fun refreshSleep(manual: Boolean = false) {
        viewModelScope.launch {
            val status = runCatching { health.refreshStatus() }.getOrDefault(HealthStatus.UNAVAILABLE)
            _healthStatus.value = status
            if (status != HealthStatus.READY) {
                _sleep.value = null
                return@launch
            }
            if (manual) dismissed.clear()
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now()
            // Od południa 7 dni temu: 7 pełnych nocy plus dzisiejsze drzemki.
            val firstDay = today.minusDays(SLEEP_SYNC_DAYS)
            val from = firstDay.atTime(12, 0).atZone(zone).toInstant()
            val data = runCatching { health.readSleep(from, Instant.now()) }.getOrNull()
            if (data == null) {
                if (manual) _sleepInfo.value = "Nie udało się odczytać danych z Health Connect."
                return@launch
            }
            val filled = repo.filledSlots(firstDay, today) + dismissed
            val suggestion = SleepSlots.suggestion(data.sessions, data.awake, filled, zone)
            _sleep.value = suggestion
            _sleepInfo.value = when {
                !manual -> null
                suggestion != null -> null
                data.sessions.isEmpty() -> "Brak danych o śnie z ostatnich $SLEEP_SYNC_DAYS dni. Sprawdź, czy Mi Fitness zapisuje sen do Health Connect."
                else -> {
                    // Pokazujemy, z kiedy jest najnowszy sen w Health Connect – wtedy od razu widać,
                    // czy brakuje go w Health Connect (Mi Fitness jeszcze nie przekazał), czy tylko u nas.
                    val newest = data.sessions.maxOf { it.end }.atZone(zone)
                    "Sen z Health Connect jest już w dzienniczku. Najnowszy sen w Health Connect kończy się " +
                        "%d.%02d o %d:%02d".format(newest.dayOfMonth, newest.monthValue, newest.hour, newest.minute) +
                        " – nowszego Mi Fitness jeszcze nie przekazał."
                }
            }
        }
    }

    fun approveSleep() {
        val s = _sleep.value ?: return
        _sleep.value = null
        viewModelScope.launch {
            s.slots.forEach { repo.recordState(it, HauserState.SLEEP, source = "watch") }
        }
    }

    fun dismissSleep() {
        _sleep.value?.let { dismissed += it.slots }
        _sleep.value = null
    }


    /** Zegar co 20 s – przesuwa bieżące pole i datę o północy. */
    private val now = flow {
        while (true) {
            emit(LocalDateTime.now())
            delay(20_000)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LocalDateTime.now())

    private val today = now.map { it.toLocalDate() }.distinctUntilChanged()
    private val currentSlot = now.map { Slots.slotOf(it.toLocalTime()) }.distinctUntilChanged()

    /** Oglądany dzień; null = dziś (także po północy przechodzi sam na nowy dzień). */
    private val viewedDate = MutableStateFlow<LocalDate?>(null)

    /** Wybrane pole; null = domyślne (dziś: bieżące, wcześniej: pierwsze puste). */
    private val pickedSlot = MutableStateFlow<Int?>(null)

    private val shownDate = combine(today, viewedDate) { t, v -> v ?: t }.distinctUntilChanged()

    private val dayEntries = shownDate.flatMapLatest { date ->
        repo.observeDay(date).map { list -> list.associate { it.slot to it.hauserState } }
    }
    private val doses = shownDate.flatMapLatest { repo.observeExtraDoses(it) }

    val ui: StateFlow<TodayUiState?> = combine(
        combine(today, shownDate, currentSlot, pickedSlot) { t, d, c, p -> DayKey(t, d, c, p) },
        dayEntries,
        repo.pumpConfig,
        doses,
    ) { key, entries, pump, extra ->
        val isToday = key.date == key.today
        val maxSlot = if (isToday) key.current else Slots.PER_DAY - 1
        val default = if (isToday) key.current else (0..maxSlot).firstOrNull { it !in entries } ?: 0
        TodayUiState(
            date = key.date,
            isToday = isToday,
            currentSlot = key.current,
            maxSlot = maxSlot,
            selectedSlot = key.picked?.coerceAtMost(maxSlot) ?: default,
            slots = entries,
            pump = pump,
            extraDoses = extra,
            earliestEditable = key.today.minusDays(MAX_DAYS_BACK),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private data class DayKey(val today: LocalDate, val date: LocalDate, val current: Int, val picked: Int?)

    fun selectSlot(slot: Int) {
        val s = ui.value ?: return
        if (slot in 0..s.maxSlot) pickedSlot.value = slot
    }

    /** Przejście na inny dzień (strzałki albo dotknięcie dnia w raporcie). */
    fun goToDate(date: LocalDate) {
        val today = LocalDate.now()
        val target = when {
            date.isAfter(today) -> today
            date.isBefore(today.minusDays(MAX_DAYS_BACK)) -> today.minusDays(MAX_DAYS_BACK)
            else -> date
        }
        viewedDate.value = if (target == today) null else target
        pickedSlot.value = null
    }

    fun previousDay() = ui.value?.let { goToDate(it.date.minusDays(1)) }
    fun nextDay() = ui.value?.let { goToDate(it.date.plusDays(1)) }
    fun backToToday() = goToDate(LocalDate.now())

    /** Wejście z powiadomienia „Inny…”: zaznacz pole, o które pytało przypomnienie (także wczorajsze). */
    fun openFromReminder(date: LocalDate, slot: Int) {
        if (slot !in 0 until Slots.PER_DAY) return
        goToDate(date)
        pickedSlot.value = slot
    }

    fun pick(state: HauserState) {
        val s = ui.value ?: return
        viewModelScope.launch {
            repo.recordState(SlotRef(s.date, s.selectedSlot), state, source = "app")
            // Dziś wracamy do bieżącego pola; przy uzupełnianiu dnia przechodzimy do następnego.
            pickedSlot.value = if (s.isToday) null else (s.selectedSlot + 1).coerceAtMost(s.maxSlot)
        }
    }

    /** Wpis stanu „teraz” z innego ekranu (np. po teście stukania). */
    fun recordNow(state: HauserState) {
        viewModelScope.launch {
            repo.recordState(Slots.current(LocalDateTime.now()), state, source = "app")
        }
    }

    /** Usunięcie błędnego wpisu z wybranego pola. */
    fun clearSelected() {
        val s = ui.value ?: return
        viewModelScope.launch { repo.clearState(SlotRef(s.date, s.selectedSlot)) }
    }

    fun savePumpConfig(config: PumpConfig) {
        viewModelScope.launch { repo.savePumpConfig(config) }
    }

    fun changeProfile(profile: PumpProfile) {
        viewModelScope.launch { repo.changePumpProfile(profile) }
    }

    fun recordExtraDose() {
        viewModelScope.launch { repo.recordExtraDose() }
    }

    companion object {
        /** Jak daleko wstecz można poprawiać. Dzienniczek ma sens, gdy jest wypełniany na bieżąco. */
        const val MAX_DAYS_BACK = 7L

        /** Ile dni wstecz pobieramy sen z Health Connect (nie dalej niż da się poprawiać dzienniczek). */
        const val SLEEP_SYNC_DAYS = 7L
    }
}
