package pl.hauser.dzienniczek.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import pl.hauser.dzienniczek.data.Slots
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Przypomnienie o każdej pełnej i wpół do godziny.
 * Każde przypomnienie planuje następne (AlarmManager nie ma powtarzania „dokładnego”).
 */
object ReminderScheduler {
    private const val REQUEST_CODE = 1

    /** Cisza nocna – TODO: przenieść do ustawień albo brać z danych snu z zegarka. */
    val quietFrom: LocalTime = LocalTime.of(23, 0)
    val quietTo: LocalTime = LocalTime.of(7, 0)

    fun isQuietTime(t: LocalTime): Boolean =
        if (quietFrom > quietTo) t >= quietFrom || t < quietTo else t >= quietFrom && t < quietTo

    fun scheduleNext(context: Context, now: LocalDateTime = LocalDateTime.now()) {
        val am = context.getSystemService(AlarmManager::class.java)
        val triggerAt = Slots.nextBoundary(now).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (canExact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        } else {
            // Bez zgody na dokładne alarmy system może przesunąć przypomnienie o kilka minut.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }
}
