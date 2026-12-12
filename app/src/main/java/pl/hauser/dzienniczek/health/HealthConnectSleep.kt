package pl.hauser.dzienniczek.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import pl.hauser.dzienniczek.data.TimeInterval
import java.time.Instant

enum class HealthStatus { UNAVAILABLE, NEEDS_UPDATE, NEEDS_PERMISSION, READY }

data class SleepData(val sessions: List<TimeInterval>, val awake: List<TimeInterval>)

/**
 * Odczyt snu z Health Connect – tam zapisuje go m.in. Mi Fitness (Redmi/Xiaomi), Samsung Health, Fitbit.
 * Aplikacja tylko CZYTA sen; niczego do Health Connect nie zapisuje.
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

    private fun client() = HealthConnectClient.getOrCreate(context)

    companion object {
        val PERMISSIONS = setOf(HealthPermission.getReadPermission(SleepSessionRecord::class))

        /** Kontrakt do rememberLauncherForActivityResult – systemowe okno zgody Health Connect. */
        fun permissionContract() = PermissionController.createRequestPermissionResultContract()
    }
}
