package pl.hauser.dzienniczek.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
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

enum class HealthStatus { UNAVAILABLE, NEEDS_UPDATE, NEEDS_PERMISSION, READY }

data class SleepData(val sessions: List<TimeInterval>, val awake: List<TimeInterval>)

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
