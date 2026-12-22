package pl.hauser.dzienniczek.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Jeden wpis = jedno pole 30-minutowe. Klucz (date, slot) sprawia,
 * że ponowny wpis tego samego pola nadpisuje poprzedni (poprawka pacjenta).
 */
@Entity(tableName = "diary_entries", primaryKeys = ["date", "slot"])
data class DiaryEntry(
    /** Data w formacie ISO, np. "2026-12-05". */
    val date: String,
    /** 0..47, patrz [Slots]. */
    val slot: Int,
    /** [HauserState.code]. */
    val state: String,
    /** Profil pompy w chwili wpisu ([PumpProfile.code]) albo null, gdy brak pompy. */
    val pumpProfile: String?,
    /** Prędkość pompy w ml/h w chwili wpisu albo null. */
    val pumpRateMlH: Double?,
    /** Skąd wpis: "app", "notification", "watch". */
    val source: String,
    /** Kiedy faktycznie zapisano (epoch millis) – pozwala odróżnić wpisy bieżące od uzupełnianych z pamięci. */
    val recordedAt: Long,
)

/** Poza klasą encji, żeby Room nie próbował traktować tego jako kolumny. */
val DiaryEntry.hauserState: HauserState get() = HauserState.fromCode(state)

@Entity(tableName = "extra_doses")
data class ExtraDose(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Chwila podania (epoch millis). */
    val takenAt: Long,
    val volumeMl: Double,
)

/** Zmiana profilu pompy lub przerwa w infuzji – do osi czasu w raporcie. */
@Entity(tableName = "pump_events")
data class PumpEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    /** "profile" (zmiana profilu), "config" / "disabled" (zmiana ustawień), "pause", "resume" (przerwa w infuzji). */
    val type: String,
    val profile: String?,
    val rateMlH: Double?,
)

/**
 * Wynik testu ruchowego z zegarka. Surowe dane ([raw], format [pl.hauser.analysis.RotationPayload])
 * zostają w bazie, żeby dało się je kiedyś przeliczyć lepszym algorytmem.
 */
@Entity(tableName = "test_results")
data class TestResult(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Początek testu (epoch millis). */
    val takenAt: Long,
    /** Na razie tylko "rotation" (obracanie dłoni). */
    val testType: String,
    val durationS: Double,
    val sweeps: Int,
    val frequencyHz: Double,
    val amplitudeDeg: Double,
    val decrementPct: Double,
    val regularityPct: Double,
    val hesitations: Int,
    /** Pacjent oznaczył: test w dobrym stanie ON – wchodzi do osobistej normy. */
    val isBaseline: Boolean,
    val raw: ByteArray?,
)

fun TestResult.toMetrics() = pl.hauser.analysis.RotationMetrics(
    durationS, sweeps, frequencyHz, amplitudeDeg, decrementPct, regularityPct, hesitations,
)

/** Wynik testu stukania palcem na telefonie. Surowe dotknięcia w [raw] ([pl.hauser.analysis.TapPayload]). */
@Entity(tableName = "tap_results")
data class TapResult(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val takenAt: Long,
    /** "left" / "right" – objawy bywają asymetryczne, więc normę liczymy osobno dla każdej ręki. */
    val hand: String,
    val durationS: Double,
    val validTaps: Int,
    val rateHz: Double,
    val regularityPct: Double,
    val decrementPct: Double,
    val accuracyPct: Double,
    val hesitations: Int,
    val isBaseline: Boolean,
    val raw: ByteArray?,
)

fun TapResult.toMetrics() = pl.hauser.analysis.TapMetrics(
    durationS, validTaps, rateHz, regularityPct, decrementPct, accuracyPct, hesitations,
)

fun TapResult.handLabel(): String = if (hand == "left") "lewa ręka" else "prawa ręka"

/**
 * Wynik testu ruchu z zegarka („Wstań i idź”, równowaga). Wskaźniki zapisane w [metrics]
 * ([pl.hauser.analysis.MetricsCodec]) – jedna tabela na kolejne rodzaje testów bez migracji.
 */
@Entity(tableName = "motion_results")
data class MotionResult(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val takenAt: Long,
    /** [pl.hauser.analysis.MotionTest.key]: "tug" / "balance". */
    val testType: String,
    /** "left" / "right" – ręka z zegarkiem. */
    val hand: String,
    val metrics: String,
    val isBaseline: Boolean,
    val raw: ByteArray?,
)

fun MotionResult.tug() = pl.hauser.analysis.TugMetrics.fromMap(pl.hauser.analysis.MetricsCodec.decode(metrics))
fun MotionResult.balance() = pl.hauser.analysis.BalanceMetrics.fromMap(pl.hauser.analysis.MetricsCodec.decode(metrics))

/** Wkłucie pompy (założenie nowej kaniuli): kiedy i w którym miejscu. Pomaga zmieniać miejsca i pokazać je lekarzowi. */
@Entity(tableName = "infusion_sites")
data class InfusionSite(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Chwila wkłucia (epoch millis). */
    val at: Long,
    /** Miejsce, np. „Brzuch – lewa góra”. */
    val site: String,
    val note: String = "",
)

/** Lek z listy pacjenta (np. tabletki obok pompy). Usunięty z listy = [active] false, żeby historia przyjęć została. */
@Entity(tableName = "medications")
data class Medication(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Typowa dawka, np. „125 mg” albo „1 tabl.”. */
    val dose: String,
    val active: Boolean = true,
)

/** Przyjęcie leku. Nazwa i dawka zapisane wprost – raport zostaje poprawny po zmianie listy leków. */
@Entity(tableName = "medication_intakes")
data class MedicationIntake(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicationId: Long,
    val name: String,
    val dose: String,
    /** Chwila przyjęcia (epoch millis). */
    val at: Long,
)

/** „Madopar 125 mg” – poza klasą encji, żeby Room nie brał tego za kolumnę. */
val MedicationIntake.label: String get() = if (dose.isBlank()) name else "$name $dose"
val Medication.label: String get() = if (dose.isBlank()) name else "$name $dose"

/** Wypełniona ankieta objawów: oceny 0–100 zapisane jako „klucz=wartość;…” ([pl.hauser.analysis.MetricsCodec]). */
@Entity(tableName = "symptom_surveys")
data class SymptomSurvey(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val scores: String,
    val note: String = "",
)

fun SymptomSurvey.scoreMap(): Map<String, Double> = pl.hauser.analysis.MetricsCodec.decode(scores)
fun SymptomSurvey.total(): Double = Symptoms.total(scoreMap())

/** Szybkie zdarzenie: upadek, zamrożenie chodu, posiłek białkowy, skutek uboczny, inne ([EventType.code]). */
@Entity(tableName = "diary_events")
data class DiaryEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val type: String,
    val note: String = "",
)

val DiaryEvent.eventType: EventType get() = EventType.fromCode(type)
