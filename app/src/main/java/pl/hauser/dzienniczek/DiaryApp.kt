package pl.hauser.dzienniczek

import android.app.Application
import pl.hauser.dzienniczek.data.AppDatabase
import pl.hauser.dzienniczek.data.DiaryRepository
import pl.hauser.dzienniczek.data.PatientStore
import pl.hauser.dzienniczek.data.PumpSettingsStore
import pl.hauser.dzienniczek.reminders.Notifications
import pl.hauser.dzienniczek.reminders.ReminderScheduler

/** Prosty ręczny „kontener zależności” – na tym etapie bez Hilta. */
class DiaryApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.build(this) }
    val pumpSettings: PumpSettingsStore by lazy { PumpSettingsStore(this) }
    val patient: PatientStore by lazy { PatientStore(this) }
    val repository: DiaryRepository by lazy { DiaryRepository(database.diaryDao(), pumpSettings, patient) }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannel(this)
        ReminderScheduler.scheduleNext(this)
    }
}
