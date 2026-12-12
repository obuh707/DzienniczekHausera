package pl.hauser.dzienniczek.reminders

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import pl.hauser.dzienniczek.R
import pl.hauser.dzienniczek.data.HauserState
import pl.hauser.dzienniczek.data.PumpConfig
import pl.hauser.dzienniczek.data.SlotRef
import pl.hauser.dzienniczek.ui.MainActivity

object Notifications {
    const val CHANNEL_ID = "reminders"
    const val NOTIFICATION_ID = 100

    fun createChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.channel_reminders),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply { description = context.getString(R.string.channel_reminders_desc) }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /**
     * Android pokazuje najwyżej 3 przyciski w powiadomieniu, więc dajemy dwa najczęstsze
     * stany (OFF, ON) i „Inny…”, który otwiera aplikację na tym polu.
     * Sen zwykle przychodzi z zegarka, a dyskinezy wymagają chwili namysłu.
     */
    @SuppressLint("MissingPermission") // sprawdzone przez areNotificationsEnabled()
    fun showReminder(context: Context, ref: SlotRef, pump: PumpConfig) {
        // Działa na wszystkich wersjach: na Androidzie 13+ zwraca false także przy braku zgody POST_NOTIFICATIONS.
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        val text = if (pump.enabled) {
            context.getString(R.string.reminder_text, "${pump.formatRate()} · ${pump.currentProfile.label}")
        } else {
            context.getString(R.string.reminder_text_no_pump)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.reminder_title, ref.label))
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context, ref))
            .addAction(0, HauserState.OFF.label, stateIntent(context, ref, HauserState.OFF))
            .addAction(0, HauserState.ON.label, stateIntent(context, ref, HauserState.ON))
            .addAction(0, context.getString(R.string.action_other), openAppIntent(context, ref))
            .build()

        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }

    fun dismiss(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)

    private fun stateIntent(context: Context, ref: SlotRef, state: HauserState): PendingIntent {
        val intent = Intent(context, EntryActionReceiver::class.java).apply {
            putExtra(EntryActionReceiver.EXTRA_DATE, ref.date.toString())
            putExtra(EntryActionReceiver.EXTRA_SLOT, ref.slot)
            putExtra(EntryActionReceiver.EXTRA_STATE, state.code)
        }
        // Osobny requestCode na stan, żeby PendingIntenty się nie nadpisywały.
        return PendingIntent.getBroadcast(
            context, 1000 + state.ordinal, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun openAppIntent(context: Context, ref: SlotRef): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_DATE, ref.date.toString())
            putExtra(MainActivity.EXTRA_SLOT, ref.slot)
        }
        return PendingIntent.getActivity(
            context, 2000, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
