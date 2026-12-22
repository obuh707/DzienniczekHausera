package pl.hauser.dzienniczek.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface DiaryDao {
    @Upsert
    suspend fun upsertEntry(entry: DiaryEntry)

    @Query("DELETE FROM diary_entries WHERE date = :date AND slot = :slot")
    suspend fun deleteEntry(date: String, slot: Int)

    @Query("SELECT * FROM diary_entries WHERE date = :date AND slot = :slot")
    suspend fun getEntry(date: String, slot: Int): DiaryEntry?

    @Query("SELECT * FROM diary_entries WHERE date = :date ORDER BY slot")
    fun observeDay(date: String): Flow<List<DiaryEntry>>

    @Query("SELECT * FROM diary_entries WHERE date BETWEEN :from AND :to ORDER BY date, slot")
    suspend fun entriesBetween(from: String, to: String): List<DiaryEntry>

    @Insert
    suspend fun insertExtraDose(dose: ExtraDose): Long

    @Query("SELECT * FROM extra_doses WHERE takenAt BETWEEN :from AND :to ORDER BY takenAt")
    fun observeExtraDoses(from: Long, to: Long): Flow<List<ExtraDose>>

    @Insert
    suspend fun insertPumpEvent(event: PumpEvent): Long

    @Query("SELECT * FROM pump_events WHERE at BETWEEN :from AND :to ORDER BY at")
    suspend fun pumpEventsBetween(from: Long, to: Long): List<PumpEvent>

    @Query("SELECT * FROM extra_doses WHERE takenAt BETWEEN :from AND :to ORDER BY takenAt")
    suspend fun extraDosesBetween(from: Long, to: Long): List<ExtraDose>

    @Insert
    suspend fun insertTestResult(result: TestResult): Long

    @Query("SELECT * FROM test_results WHERE takenAt BETWEEN :from AND :to ORDER BY takenAt DESC")
    fun observeTestResults(from: Long, to: Long): Flow<List<TestResult>>

    @Query("SELECT * FROM test_results WHERE takenAt BETWEEN :from AND :to ORDER BY takenAt")
    suspend fun testResultsBetween(from: Long, to: Long): List<TestResult>

    /** Ostatnie testy bazowe – starsze tracą aktualność, gdy choroba postępuje. */
    @Query("SELECT * FROM test_results WHERE isBaseline = 1 ORDER BY takenAt DESC LIMIT 10")
    fun observeBaseline(): Flow<List<TestResult>>

    @Query("SELECT * FROM test_results WHERE isBaseline = 1 ORDER BY takenAt DESC LIMIT 10")
    suspend fun baseline(): List<TestResult>

    @Query("UPDATE test_results SET isBaseline = :baseline WHERE id = :id")
    suspend fun setBaseline(id: Long, baseline: Boolean)

    @Query("DELETE FROM test_results WHERE id = :id")
    suspend fun deleteTestResult(id: Long)

    @Insert
    suspend fun insertTapResult(result: TapResult): Long

    @Query("SELECT * FROM tap_results WHERE takenAt BETWEEN :from AND :to ORDER BY takenAt DESC")
    fun observeTapResults(from: Long, to: Long): Flow<List<TapResult>>

    @Query("SELECT * FROM tap_results WHERE takenAt BETWEEN :from AND :to ORDER BY takenAt")
    suspend fun tapResultsBetween(from: Long, to: Long): List<TapResult>

    @Query("SELECT * FROM tap_results WHERE isBaseline = 1 ORDER BY takenAt DESC LIMIT 20")
    fun observeTapBaseline(): Flow<List<TapResult>>

    @Query("SELECT * FROM tap_results WHERE isBaseline = 1 ORDER BY takenAt DESC LIMIT 20")
    suspend fun tapBaseline(): List<TapResult>

    @Query("UPDATE tap_results SET isBaseline = :baseline WHERE id = :id")
    suspend fun setTapBaseline(id: Long, baseline: Boolean)

    @Insert
    suspend fun insertMotionResult(result: MotionResult): Long

    @Query("SELECT * FROM motion_results WHERE takenAt BETWEEN :from AND :to ORDER BY takenAt DESC")
    fun observeMotionResults(from: Long, to: Long): Flow<List<MotionResult>>

    @Query("SELECT * FROM motion_results WHERE takenAt BETWEEN :from AND :to ORDER BY takenAt")
    suspend fun motionResultsBetween(from: Long, to: Long): List<MotionResult>

    @Query("SELECT * FROM motion_results WHERE isBaseline = 1 ORDER BY takenAt DESC LIMIT 40")
    fun observeMotionBaseline(): Flow<List<MotionResult>>

    @Query("SELECT * FROM motion_results WHERE isBaseline = 1 ORDER BY takenAt DESC LIMIT 40")
    suspend fun motionBaseline(): List<MotionResult>

    @Query("UPDATE motion_results SET isBaseline = :baseline WHERE id = :id")
    suspend fun setMotionBaseline(id: Long, baseline: Boolean)

    @Insert
    suspend fun insertInfusionSite(site: InfusionSite): Long

    @Query("DELETE FROM infusion_sites WHERE id = :id")
    suspend fun deleteInfusionSite(id: Long)

    @Query("SELECT * FROM infusion_sites ORDER BY at DESC LIMIT 200")
    fun observeInfusionSites(): Flow<List<InfusionSite>>

    @Query("SELECT * FROM infusion_sites WHERE at BETWEEN :from AND :to ORDER BY at")
    suspend fun infusionSitesBetween(from: Long, to: Long): List<InfusionSite>

    @Insert
    suspend fun insertMedication(m: Medication): Long

    @Query("UPDATE medications SET active = 0 WHERE id = :id")
    suspend fun deactivateMedication(id: Long)

    @Query("SELECT * FROM medications WHERE active = 1 ORDER BY name COLLATE NOCASE")
    fun observeMedications(): Flow<List<Medication>>

    @Insert
    suspend fun insertIntake(i: MedicationIntake): Long

    @Query("DELETE FROM medication_intakes WHERE id = :id")
    suspend fun deleteIntake(id: Long)

    @Query("SELECT * FROM medication_intakes WHERE at BETWEEN :from AND :to ORDER BY at")
    fun observeIntakes(from: Long, to: Long): Flow<List<MedicationIntake>>

    @Query("SELECT * FROM medication_intakes WHERE at BETWEEN :from AND :to ORDER BY at")
    suspend fun intakesBetween(from: Long, to: Long): List<MedicationIntake>

    @Insert
    suspend fun insertSurvey(s: SymptomSurvey): Long

    @Query("DELETE FROM symptom_surveys WHERE id = :id")
    suspend fun deleteSurvey(id: Long)

    @Query("SELECT * FROM symptom_surveys ORDER BY at DESC LIMIT 1")
    fun observeLatestSurvey(): Flow<SymptomSurvey?>

    @Query("SELECT * FROM symptom_surveys WHERE at BETWEEN :from AND :to ORDER BY at")
    suspend fun surveysBetween(from: Long, to: Long): List<SymptomSurvey>

    @Query("SELECT * FROM symptom_surveys WHERE at < :before ORDER BY at DESC LIMIT 1")
    suspend fun surveyBefore(before: Long): SymptomSurvey?

    @Insert
    suspend fun insertEvent(e: DiaryEvent): Long

    @Query("DELETE FROM diary_events WHERE id = :id")
    suspend fun deleteEvent(id: Long)

    @Query("SELECT * FROM diary_events WHERE at BETWEEN :from AND :to ORDER BY at")
    fun observeEvents(from: Long, to: Long): Flow<List<DiaryEvent>>

    @Query("SELECT * FROM diary_events WHERE at BETWEEN :from AND :to ORDER BY at")
    suspend fun eventsBetween(from: Long, to: Long): List<DiaryEvent>
}
