package app.habitfocus2027

import android.app.Application
import app.habitfocus2027.data.AppDatabase
import app.habitfocus2027.data.PrefsStore
import app.habitfocus2027.reminders.ReminderScheduler

class HabitFocusApp : Application() {
    lateinit var database: AppDatabase
        private set
    lateinit var prefs: PrefsStore
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = PrefsStore(this)
        database = AppDatabase.getInstance(this)
        ReminderScheduler.ensureChannel(this)
    }
}
