package app.habitfocus2027.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import java.time.LocalDate
import java.util.UUID

@Database(
    entities = [
        HabitEntity::class,
        HabitCompletionLogEntity::class,
        FocusSessionEntity::class,
        DailyWinEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun habitDao(): HabitDao
    abstract fun completionLogDao(): CompletionLogDao
    abstract fun focusSessionDao(): FocusSessionDao
    abstract fun dailyWinDao(): DailyWinDao

    /**
     * Atomically appends an immutable completion/undo event and recomputes
     * the habit's cached streak counters inside a single SQLite transaction.
     */
    suspend fun toggleHabitCompletion(
        habitId: String,
        dateIso: String,
        todayIso: String = LocalDate.now().toString()
    ): Boolean = withTransaction {
        val logs = completionLogDao().getLogsForHabit(habitId)
        val completedDates = StreakCalculator.resolveCompletedDates(logs)
        val isNowCompleted = !completedDates.contains(dateIso)
        val action = if (isNowCompleted) StreakCalculator.ACTION_COMPLETE else StreakCalculator.ACTION_UNDO

        completionLogDao().appendLog(
            HabitCompletionLogEntity(
                habitId = habitId,
                dateIso = dateIso,
                action = action,
                completedAtMs = System.currentTimeMillis()
            )
        )

        val updatedDates = completedDates.toMutableSet().apply {
            if (isNowCompleted) add(dateIso) else remove(dateIso)
        }
        val stats = StreakCalculator.computeStats(updatedDates, todayIso)
        val habit = habitDao().getHabitById(habitId)
        if (habit != null) {
            habitDao().updateHabit(
                habit.copy(
                    currentStreak = stats.currentStreak,
                    bestStreak = stats.bestStreak,
                    totalCompletions = stats.totalCompletions,
                    lastCompletedDate = stats.lastCompletedDate
                )
            )
        }
        isNowCompleted
    }

    suspend fun swapHabitOrder(first: HabitEntity, second: HabitEntity) = withTransaction {
        habitDao().updateSortOrder(first.id, second.sortOrder)
        habitDao().updateSortOrder(second.id, first.sortOrder)
    }

    suspend fun addStarterHabits() = withTransaction {
        val starters = listOf("Drink Water", "Read 15 Minutes", "Evening Walk")
        var order = habitDao().nextSortOrder()
        for (title in starters) {
            habitDao().insertHabit(
                HabitEntity(
                    id = UUID.randomUUID().toString(),
                    title = title,
                    sortOrder = order++,
                    createdAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun clearAllLocalData() = withTransaction {
        completionLogDao().deleteAllLogs()
        focusSessionDao().deleteAllSessions()
        dailyWinDao().deleteAllWins()
        habitDao().deleteAllHabits()
    }

    companion object {
        const val DB_NAME = "habit_focus_2027.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DB_NAME
                )
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
