package pl.hauser.dzienniczek.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import pl.hauser.dzienniczek.data.ActivityData
import pl.hauser.dzienniczek.data.HrStat
import pl.hauser.dzienniczek.data.SlotRef
import pl.hauser.dzienniczek.data.Slots
import pl.hauser.dzienniczek.data.TimeInterval
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.reflect.KClass

enum class HealthStatus { UNAVAILABLE, NEEDS_UPDATE, NEEDS_PERMISSION, READY }

data class SleepData(val sessions: List<TimeInterval>, val awake: List<TimeInterval>)

/** Co Health Connect faktycznie zawiera dla jednego rodzaju danych – do ekranu diagnostyki. */
data class TypeDiagnostics(
    val label: String,
    val permissionGranted: Boolean,
    /** null, gdy nie dało się odczytać (brak zgody albo błąd). */
    val records: Int?,
    /** Pojedyncze pomiary (dla tętna: liczba próbek w rekordach). */
    val samples: Int?,
    /** Aplikacje, które zapisały te dane (nazwy pakietów, np. com.mi.health). */
    val sources: Set<String>,
    val last: Instant?,
    val error: String? = null,
    /** Suma z agregacji Health Connect (kroki: liczba kroków, tętno: liczba pomiarów). */
    val total: Long? = null,
) {
    /** Czy w ogóle są dane – z rekordów albo z agregacji (gdy rekordów nie da się odczytać). */
    val hasData: Boolean get() = (records ?: 0) > 0 || (total ?: 0) > 0
}

data class HealthDiagnostics(val status: HealthStatus, val days: Long, val types: List<TypeDiagnostics>)

/**
 * Odczyt danych z Health Connect – tam zapisuje je m.in. Mi Fitness (Redmi/Xiaomi), Samsung Health, Fitbit:
 * sen (do pól „Sen”) oraz kroki i tętno (do raportu). Aplikacja tylko CZYTA; niczego nie zapisuje.
 */
class HealthConnectSleep(private val context: Context) {

    fun status(): HealthStatus = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> HealthStatus.NEEDS_PERMISSION // doprecyzowuje refreshStatus()
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthStatus.NEEDS_UPDATE
        else -> HealthStatus.UNAVAILABLE
    }

    suspend fun refreshStatus(): HealthStatus {
        val s = status()
        if (s != HealthStatus.NEEDS_PERMISSION) return s
        val granted = client().permissionController.getGrantedPermissions()
        return if (granted.containsAll(PERMISSIONS)) HealthStatus.READY else HealthStatus.NEEDS_PERMISSION
    }

    suspend fun readSleep(from: Instant, to: Instant): SleepData {
        val response = client().readRecords(
            ReadRecordsRequest(SleepSessionRecord::class, timeRangeFilter = TimeRangeFilter.between(from, to)),
        )
        val sessions = response.records.map { TimeInterval(it.startTime, it.endTime) }
        val awake = response.records.flatMap { rec ->
            rec.stages
                .filter {
                    it.stage == SleepSessionRecord.STAGE_TYPE_AWAKE ||
                        it.stage == SleepSessionRecord.STAGE_TYPE_OUT_OF_BED
                }
                .map { TimeInterval(it.startTime, it.endTime) }
        }
        return SleepData(sessions, awake)
    }

    /** Czy Health Connect jest dostępny i mamy zgodę na kroki lub tętno. */
    suspend fun grantedActivity(): Set<String> {
        if (status() == HealthStatus.UNAVAILABLE || status() == HealthStatus.NEEDS_UPDATE) return emptySet()
        return client().permissionController.getGrantedPermissions().intersect(ACTIVITY_PERMISSIONS)
    }

    /**
     * Kroki i tętno w polach po 30 minut (jak w dzienniczku), dzień po dniu.
     * Health Connect sam sumuje/uśrednia dane z zegarka w każdym przedziale.
     */
    suspend fun readActivity(from: LocalDate, to: LocalDate, zone: ZoneId): ActivityData {
        val granted = grantedActivity()
        val withSteps = STEPS_PERMISSION in granted
        val withHr = HR_PERMISSION in granted
        val metrics = buildSet<AggregateMetric<*>> {
            if (withSteps) add(StepsRecord.COUNT_TOTAL)
            if (withHr) {
                add(HeartRateRecord.BPM_AVG)
                add(HeartRateRecord.BPM_MIN)
                add(HeartRateRecord.BPM_MAX)
            }
        }
        if (metrics.isEmpty()) return ActivityData(emptyMap(), emptyMap())

        val steps = HashMap<SlotRef, Long>()
        val hr = HashMap<SlotRef, HrStat>()
        var day = from
        while (!day.isAfter(to)) {
            val groups = client().aggregateGroupByDuration(
                AggregateGroupByDurationRequest(
                    metrics = metrics,
                    timeRangeFilter = TimeRangeFilter.between(
                        day.atStartOfDay(zone).toInstant(),
                        day.plusDays(1).atStartOfDay(zone).toInstant(),
                    ),
                    timeRangeSlicer = Duration.ofMinutes(Slots.MINUTES.toLong()),
                ),
            )
            for (g in groups) {
                val ref = Slots.current(LocalDateTime.ofInstant(g.startTime, zone))
                if (withSteps) g.result[StepsRecord.COUNT_TOTAL]?.let { if (it > 0) steps[ref] = it }
                if (withHr) {
                    val avg = g.result[HeartRateRecord.BPM_AVG]
                    if (avg != null) {
                        hr[ref] = HrStat(avg, g.result[HeartRateRecord.BPM_MIN] ?: avg, g.result[HeartRateRecord.BPM_MAX] ?: avg)
                    }
                }
            }
            day = day.plusDays(1)
        }
        return ActivityData(steps, hr)
    }

    /**
     * Sprawdza, co jest w Health Connect z ostatnich [days] dni: zgody, liczba rekordów,
     * które aplikacje je zapisały i kiedy był ostatni pomiar. Pozwala ustalić, czy brak tętna
     * to sprawa zgody, Mi Fitness, czy naszej aplikacji.
     */
    suspend fun diagnose(days: Long = 7): HealthDiagnostics {
        val st = status()
        if (st == HealthStatus.UNAVAILABLE || st == HealthStatus.NEEDS_UPDATE) return HealthDiagnostics(st, days, emptyList())
        val granted = runCatching { client().permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
        val to = Instant.now()
        val from = to.minus(Duration.ofDays(days))
        val filter = TimeRangeFilter.between(from, to)

        /**
         * Najpierw agregacja (liczy Health Connect – działa też, gdy pojedyncze rekordy są wadliwe,
         * np. Mi Fitness zapisuje kroki z początkiem równym końcowi), potem odczyt rekordów dla
         * daty ostatniego pomiaru. Błąd odczytu rekordów nie przekreśla wyniku agregacji.
         */
        suspend fun <T : Record> check(
            label: String,
            type: KClass<T>,
            metric: AggregateMetric<Long>?,
            samplesOf: (T) -> Int,
            endOf: (T) -> Instant,
        ): TypeDiagnostics {
            val ok = HealthPermission.getReadPermission(type) in granted
            if (!ok) return TypeDiagnostics(label, false, null, null, emptySet(), null)
            var total: Long? = null
            var aggSources: Set<String> = emptySet()
            if (metric != null) {
                runCatching { client().aggregate(AggregateRequest(setOf(metric), filter)) }.getOrNull()?.let { r ->
                    total = r[metric] ?: 0L
                    aggSources = r.dataOrigins.map { it.packageName }.toSet()
                }
            }
            return try {
                val all = ArrayList<T>()
                var token: String? = null
                var pages = 0
                do {
                    val r = client().readRecords(ReadRecordsRequest(type, filter, pageSize = 1000, pageToken = token))
                    all += r.records
                    token = r.pageToken
                    pages++
                } while (token != null && pages < 10)
                TypeDiagnostics(
                    label = label,
                    permissionGranted = true,
                    records = all.size,
                    samples = all.sumOf(samplesOf),
                    sources = all.map { it.metadata.dataOrigin.packageName }.toSet() + aggSources,
                    last = all.maxOfOrNull(endOf),
                    total = total,
                )
            } catch (e: Exception) {
                // Rekordów nie da się odczytać – godzinę ostatnich danych bierzemy z agregacji godzinowej.
                val last = metric?.let { lastHourWithData(it) }
                TypeDiagnostics(label, true, null, null, aggSources, last, e.message ?: e.javaClass.simpleName, total)
            }
        }

        return HealthDiagnostics(
            status = if (PERMISSIONS.all { it in granted }) HealthStatus.READY else HealthStatus.NEEDS_PERMISSION,
            days = days,
            types = listOf(
                check("Tętno", HeartRateRecord::class, HeartRateRecord.MEASUREMENTS_COUNT, { it.samples.size }, { it.endTime }),
                check("Kroki", StepsRecord::class, StepsRecord.COUNT_TOTAL, { 1 }, { it.endTime }),
                check("Sen", SleepSessionRecord::class, null, { 1 }, { it.endTime }),
            ),
        )
    }

    /** Koniec ostatniej godziny (z ostatnich 48 h), w której Health Connect ma dane danego rodzaju. */
    private suspend fun lastHourWithData(metric: AggregateMetric<Long>): Instant? = runCatching {
        val to = Instant.now()
        client().aggregateGroupByDuration(
            AggregateGroupByDurationRequest(
                metrics = setOf(metric),
                timeRangeFilter = TimeRangeFilter.between(to.minus(Duration.ofHours(48)), to),
                timeRangeSlicer = Duration.ofHours(1),
            ),
        ).filter { (it.result[metric] ?: 0L) > 0 }.maxOfOrNull { it.endTime }
    }.getOrNull()

    private fun client() = HealthConnectClient.getOrCreate(context)

    companion object {
        val PERMISSIONS = setOf(HealthPermission.getReadPermission(SleepSessionRecord::class))

        private val STEPS_PERMISSION = HealthPermission.getReadPermission(StepsRecord::class)
        private val HR_PERMISSION = HealthPermission.getReadPermission(HeartRateRecord::class)

        /** Kroki i tętno – do raportu; osobna zgoda, sen działa bez niej. */
        val ACTIVITY_PERMISSIONS = setOf(STEPS_PERMISSION, HR_PERMISSION)

        /** Kontrakt do rememberLauncherForActivityResult – systemowe okno zgody Health Connect. */
        fun permissionContract() = PermissionController.createRequestPermissionResultContract()
    }
}
