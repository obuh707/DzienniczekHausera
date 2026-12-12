package pl.hauser.dzienniczek.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import pl.hauser.dzienniczek.DiaryApp
import pl.hauser.dzienniczek.data.HauserState
import pl.hauser.dzienniczek.data.SlotRef
import pl.hauser.dzienniczek.data.Slots
import java.time.LocalDate
import java.time.LocalDateTime

/** Uruchamia krótką pracę w tle z receivera i kończy ją poprawnie (goAsync). */
private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        try {
            block()
        } finally {
            pending.finish()
        }
    }
}

/** Co 30 minut: zaplanuj następne przypomnienie i zapytaj o pole, które właśnie minęło. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReminderScheduler.scheduleNext(context)
        val now = LocalDateTime.now()
        if (ReminderScheduler.isQuietTime(now.toLocalTime())) return

        val app = context.applicationContext as DiaryApp
        val ref = Slots.lastCompleted(now)
        runAsync {
            // Pacjent mógł już wpisać ten stan w aplikacji – wtedy nie przeszkadzamy.
            if (!app.repository.isFilled(ref)) {
                Notifications.showReminder(context, ref, app.repository.pumpConfig.value)
            }
        }
    }
}

/** Kliknięcie OFF / ON w powiadomieniu – zapis bez otwierania aplikacji. */
class EntryActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val date = intent.getStringExtra(EXTRA_DATE) ?: return
        val slot = intent.getIntExtra(EXTRA_SLOT, -1).takeIf { it in 0 until Slots.PER_DAY } ?: return
        val state = intent.getStringExtra(EXTRA_STATE)?.let { HauserState.fromCode(it) } ?: return

        val app = context.applicationContext as DiaryApp
        runAsync {
            app.repository.recordState(SlotRef(LocalDate.parse(date), slot), state, source = "notification")
            Notifications.dismiss(context)
        }
    }

    companion object {
        const val EXTRA_DATE = "date"
        const val EXTRA_SLOT = "slot"
        const val EXTRA_STATE = "state"
    }
}

/** Po restarcie telefonu lub aktualizacji aplikacji alarmy znikają – planujemy je od nowa. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReminderScheduler.scheduleNext(context)
    }
}
