package pl.hauser.dzienniczek.data

import kotlinx.coroutines.flow.Flow
import pl.hauser.analysis.BalanceAnalyzer
import pl.hauser.analysis.Baseline
import pl.hauser.analysis.MetricsCodec
import pl.hauser.analysis.MotionPayload
import pl.hauser.analysis.MotionRecording
import pl.hauser.analysis.MotionTest
import pl.hauser.analysis.RotationAnalyzer
import pl.hauser.analysis.TugAnalyzer
import pl.hauser.analysis.RotationPayload
import pl.hauser.analysis.RotationRecording
import pl.hauser.analysis.Tap
import pl.hauser.analysis.TapAnalyzer
import pl.hauser.analysis.TapPayload
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate
import java.time.ZoneId

private val PUMP_STATE_EVENTS = setOf("profile", "config", "disabled")

class DiaryRepository(
    private val dao: DiaryDao,
    private val pump: PumpSettingsStore,
    private val patient: PatientStore,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    val pumpConfig: StateFlow<PumpConfig> get() = pump.config

    val patientName: StateFlow<String> get() = patient.name

    fun setPatientName(name: String) = patient.setName(name)

    fun observeDay(date: LocalDate): Flow<List<DiaryEntry>> = dao.observeDay(date.toString())

    /**
     * Zapisuje stan pola z ustawieniem pompy z TAMTEJ chwili: przy wpisie bieżącym – aktualne,
     * przy uzupełnianiu wstecz – ostatnia zapisana zmiana profilu sprzed tego pola.
     */
    suspend fun recordState(ref: SlotRef, state: HauserState, source: String) {
        val now = System.currentTimeMillis()
        val slotStart = ref.start.atZone(zone).toInstant().toEpochMilli()
        val slotEnd = slotStart + Slots.MINUTES * 60_000L
        val (profile, rate) = if (now - slotEnd <= ReportCalculator.LATE_AFTER_MS) {
            currentPump()
        } else {
            val ev = dao.pumpEventsBetween(0, slotStart).lastOrNull { it.type in PUMP_STATE_EVENTS }
            when {
                ev == null -> currentPump()
                ev.type == "disabled" -> null to null
                else -> ev.profile to ev.rateMlH
            }
        }
        dao.upsertEntry(
            DiaryEntry(
                date = ref.date.toString(),
                slot = ref.slot,
                state = state.code,
                pumpProfile = profile,
                pumpRateMlH = rate,
                source = source,
                recordedAt = now,
            ),
        )
    }

    private fun currentPump(): Pair<String?, Double?> {
        val cfg = pump.config.value
        return if (cfg.enabled) cfg.currentProfile.code to cfg.currentRate else null to null
    }

    /** Pola już wypełnione w podanych dniach – żeby propozycje snu ich nie nadpisywały. */
    suspend fun filledSlots(from: LocalDate, to: LocalDate): Set<SlotRef> =
        dao.entriesBetween(from.toString(), to.toString())
            .map { SlotRef(LocalDate.parse(it.date), it.slot) }
            .toSet()

    suspend fun isFilled(ref: SlotRef): Boolean = dao.getEntry(ref.date.toString(), ref.slot) != null

    suspend fun clearState(ref: SlotRef) = dao.deleteEntry(ref.date.toString(), ref.slot)

    /** Zapis ustawień z ekranu „Pompa”; zmiana trafia też na oś zdarzeń do raportu. */
    suspend fun savePumpConfig(config: PumpConfig) {
        pump.update { config }
        dao.insertPumpEvent(
            PumpEvent(
                at = System.currentTimeMillis(),
                type = if (config.enabled) "config" else "disabled",
                profile = config.currentProfile.code,
                rateMlH = if (config.enabled) config.currentRate else null,
            ),
        )
    }

    suspend fun changePumpProfile(profile: PumpProfile) {
        pump.update { it.copy(currentProfile = profile) }
        val cfg = pump.config.value
        dao.insertPumpEvent(
            PumpEvent(at = System.currentTimeMillis(), type = "profile", profile = profile.code, rateMlH = cfg.currentRate),
        )
    }

    suspend fun recordExtraDose() {
        dao.insertExtraDose(ExtraDose(takenAt = System.currentTimeMillis(), volumeMl = pump.config.value.extraDoseMl))
    }

    fun observeExtraDoses(date: LocalDate): Flow<List<ExtraDose>> {
        val from = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
        return dao.observeExtraDoses(from, to)
    }

    suspend fun report(from: LocalDate, to: LocalDate): DiaryReport =
        ReportCalculator.summarize(dao.entriesBetween(from.toString(), to.toString()), from, to)

    // --- Testy ruchowe z zegarka ---

    suspend fun saveRotation(rec: RotationRecording): TestResult {
        val m = RotationAnalyzer.analyze(rec.samples)
        val result = TestResult(
            takenAt = rec.startedAtMillis,
            testType = "rotation",
            durationS = m.durationS,
            sweeps = m.sweeps,
            frequencyHz = m.frequencyHz,
            amplitudeDeg = m.amplitudeDeg,
            decrementPct = m.decrementPct,
            regularityPct = m.regularityPct,
            hesitations = m.hesitations,
            isBaseline = false,
            raw = RotationPayload.encode(rec),
        )
        return result.copy(id = dao.insertTestResult(result))
    }

    fun observeTestResults(from: LocalDate, to: LocalDate): Flow<List<TestResult>> =
        dao.observeTestResults(startMillis(from), endMillis(to))

    fun observeBaseline(): Flow<List<TestResult>> = dao.observeBaseline()

    suspend fun setBaseline(id: Long, baseline: Boolean) = dao.setBaseline(id, baseline)

    suspend fun deleteTestResult(id: Long) = dao.deleteTestResult(id)

    // --- Test stukania palcem (telefon) ---

    suspend fun saveTapTest(taps: List<Tap>, durationMs: Long, startedAt: Long, hand: String): TapResult {
        val m = TapAnalyzer.analyze(taps, durationMs)
        val result = TapResult(
            takenAt = startedAt,
            hand = hand,
            durationS = m.durationS,
            validTaps = m.validTaps,
            rateHz = m.rateHz,
            regularityPct = m.regularityPct,
            decrementPct = m.decrementPct,
            accuracyPct = m.accuracyPct,
            hesitations = m.hesitations,
            isBaseline = false,
            raw = TapPayload.encode(taps),
        )
        return result.copy(id = dao.insertTapResult(result))
    }

    fun observeTapResults(from: LocalDate, to: LocalDate): Flow<List<TapResult>> =
        dao.observeTapResults(startMillis(from), endMillis(to))

    fun observeTapBaseline(): Flow<List<TapResult>> = dao.observeTapBaseline()

    suspend fun tapBaseline(): List<TapResult> = dao.tapBaseline()

    suspend fun setTapBaseline(id: Long, baseline: Boolean) = dao.setTapBaseline(id, baseline)

    // --- Testy ruchu z zegarka: „Wstań i idź”, równowaga ---

    suspend fun saveMotion(rec: MotionRecording): MotionResult {
        val metrics = when (rec.test) {
            MotionTest.TUG -> TugAnalyzer.analyze(rec).toMap()
            MotionTest.BALANCE -> BalanceAnalyzer.analyze(rec).toMap()
        }
        val result = MotionResult(
            takenAt = rec.startedAtMillis,
            testType = rec.test.key,
            hand = if (rec.leftHand) "left" else "right",
            metrics = MetricsCodec.encode(metrics),
            isBaseline = false,
            raw = MotionPayload.encode(rec),
        )
        return result.copy(id = dao.insertMotionResult(result))
    }

    fun observeMotionResults(from: LocalDate, to: LocalDate): Flow<List<MotionResult>> =
        dao.observeMotionResults(startMillis(from), endMillis(to))

    fun observeMotionBaseline(): Flow<List<MotionResult>> = dao.observeMotionBaseline()

    suspend fun setMotionBaseline(id: Long, baseline: Boolean) = dao.setMotionBaseline(id, baseline)

    // --- Wkłucia pompy ---

    fun observeInfusionSites(): Flow<List<InfusionSite>> = dao.observeInfusionSites()

    suspend fun addInfusionSite(at: Long, site: String, note: String) {
        dao.insertInfusionSite(InfusionSite(at = at, site = site.trim(), note = note.trim()))
    }

    suspend fun deleteInfusionSite(id: Long) = dao.deleteInfusionSite(id)

    // --- Leki (lista i przyjęcia) ---

    fun observeMedications(): Flow<List<Medication>> = dao.observeMedications()

    suspend fun addMedication(name: String, dose: String) {
        dao.insertMedication(Medication(name = name.trim(), dose = dose.trim()))
    }

    suspend fun removeMedication(id: Long) = dao.deactivateMedication(id)

    suspend fun recordIntake(med: Medication, dose: String, at: Long) {
        dao.insertIntake(MedicationIntake(medicationId = med.id, name = med.name, dose = dose.trim(), at = at))
    }

    suspend fun deleteIntake(id: Long) = dao.deleteIntake(id)

    fun observeIntakes(date: LocalDate): Flow<List<MedicationIntake>> = dao.observeIntakes(startMillis(date), endMillis(date))

    // --- Ankieta objawów ---

    fun observeLatestSurvey(): Flow<SymptomSurvey?> = dao.observeLatestSurvey()

    suspend fun saveSurvey(scores: Map<String, Double>, note: String) {
        dao.insertSurvey(SymptomSurvey(at = System.currentTimeMillis(), scores = MetricsCodec.encode(scores), note = note.trim()))
    }

    suspend fun deleteSurvey(id: Long) = dao.deleteSurvey(id)

    // --- Szybkie zdarzenia ---

    suspend fun addEvent(type: EventType, at: Long, note: String) {
        dao.insertEvent(DiaryEvent(at = at, type = type.code, note = note.trim()))
    }

    suspend fun deleteEvent(id: Long) = dao.deleteEvent(id)

    fun observeEvents(date: LocalDate): Flow<List<DiaryEvent>> = dao.observeEvents(startMillis(date), endMillis(date))

    // --- Zmiany: ostatnie 4 tygodnie wobec poprzednich 4 ---

    suspend fun windowStats(from: LocalDate, to: LocalDate): WindowStats {
        val a = startMillis(from)
        val b = endMillis(to)
        val summary = ReportCalculator.summarize(dao.entriesBetween(from.toString(), to.toString()), from, to)
        val rotBase = dao.baseline().map { it.toMetrics() }
        val rot = dao.testResultsBetween(a, b).mapNotNull { Baseline.percentOf(it.toMetrics(), rotBase)?.toDouble() }
        val tapBase = dao.tapBaseline()
        val tap = dao.tapResultsBetween(a, b).mapNotNull { t ->
            TapAnalyzer.percentOfBaseline(t.toMetrics(), tapBase.filter { it.hand == t.hand }.map { it.toMetrics() })?.toDouble()
        }
        val surveys = dao.surveysBetween(a, b).map { it.total() }
        val events = dao.eventsBetween(a, b)
        return WindowStats(
            coverage = summary.coverage,
            offHoursPerDay = summary.hoursPerDay[HauserState.OFF],
            troublesomeDyskHoursPerDay = summary.hoursPerDay[HauserState.ON_TROUBLESOME_DYSK],
            rotationPct = median(rot),
            tapPct = median(tap),
            surveyTotal = surveys.takeIf { it.isNotEmpty() }?.average(),
            falls = events.count { it.eventType == EventType.FALL },
            freezes = events.count { it.eventType == EventType.FREEZE },
        )
    }

    private fun median(x: List<Double>): Double? {
        if (x.isEmpty()) return null
        val s = x.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    /** Porównanie ostatnich 28 dni z 28 dniami wcześniej. */
    suspend fun recentChanges(today: LocalDate = LocalDate.now()): List<Change> {
        val before = windowStats(today.minusDays(55), today.minusDays(28))
        val after = windowStats(today.minusDays(27), today)
        return ChangeDetector.compare(before, after)
    }

    // --- Dane do raportu ---

    suspend fun reportData(from: LocalDate, to: LocalDate): ReportData {
        val entries = dao.entriesBetween(from.toString(), to.toString())
        return ReportData(
            patientName = patient.name.value,
            from = from,
            to = to,
            entries = entries,
            summary = ReportCalculator.summarize(entries, from, to),
            extraDoses = dao.extraDosesBetween(startMillis(from), endMillis(to)),
            pumpEvents = dao.pumpEventsBetween(startMillis(from), endMillis(to)),
            pump = pump.config.value,
            tests = dao.testResultsBetween(startMillis(from), endMillis(to)),
            baseline = dao.baseline(),
            taps = dao.tapResultsBetween(startMillis(from), endMillis(to)),
            tapBaseline = dao.tapBaseline(),
            motion = dao.motionResultsBetween(startMillis(from), endMillis(to)),
            motionBaseline = dao.motionBaseline(),
            infusionSites = dao.infusionSitesBetween(startMillis(from), endMillis(to)),
            intakes = dao.intakesBetween(startMillis(from), endMillis(to)),
            surveys = dao.surveysBetween(startMillis(from), endMillis(to)),
            surveyBefore = dao.surveyBefore(startMillis(from)),
            events = dao.eventsBetween(startMillis(from), endMillis(to)),
            changes = recentChanges(),
        )
    }

    private fun startMillis(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    private fun endMillis(d: LocalDate) = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
}

/** Wszystko, czego potrzebuje ekran raportu i PDF – pobrane jednym wywołaniem. */
data class ReportData(
    val patientName: String,
    val from: LocalDate,
    val to: LocalDate,
    val entries: List<DiaryEntry>,
    val summary: DiaryReport,
    val extraDoses: List<ExtraDose>,
    val pumpEvents: List<PumpEvent>,
    val pump: PumpConfig,
    val tests: List<TestResult>,
    val baseline: List<TestResult>,
    val taps: List<TapResult> = emptyList(),
    val tapBaseline: List<TapResult> = emptyList(),
    val motion: List<MotionResult> = emptyList(),
    val motionBaseline: List<MotionResult> = emptyList(),
    val infusionSites: List<InfusionSite> = emptyList(),
    val intakes: List<MedicationIntake> = emptyList(),
    val surveys: List<SymptomSurvey> = emptyList(),
    /** Ostatnia ankieta sprzed okresu raportu – do porównania. */
    val surveyBefore: SymptomSurvey? = null,
    val events: List<DiaryEvent> = emptyList(),
    /** Ostatnie 4 tygodnie wobec poprzednich 4 (niezależnie od wybranego okresu). */
    val changes: List<Change> = emptyList(),
    /** Kroki i tętno z Health Connect; null = niedostępne (brak zgody, za długi okres). */
    val activity: ActivityData? = null,
) {
    val activitySummary: ActivitySummary? by lazy { activity?.let { ActivityCalculator.summarize(entries, it) } }
}
