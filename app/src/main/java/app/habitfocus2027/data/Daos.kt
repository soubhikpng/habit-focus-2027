package app.habitfocus2027.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits WHERE archived = 0 ORDER BY sortOrder ASC, createdAtMs ASC")
    suspend fun getActiveHabits(): List<HabitEntity>

    @Query("SELECT * FROM habits WHERE archived = 1 ORDER BY sortOrder ASC, createdAtMs ASC")
    suspend fun getArchivedHabits(): List<HabitEntity>

    @Query("SELECT * FROM habits ORDER BY sortOrder ASC, createdAtMs ASC")
    suspend fun getAllHabits(): List<HabitEntity>

    @Query("SELECT * FROM habits WHERE id = :id LIMIT 1")
    suspend fun getHabitById(id: String): HabitEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM habits")
    suspend fun nextSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertHabit(habit: HabitEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHabit(habit: HabitEntity)

    @Update
    suspend fun updateHabit(habit: HabitEntity)

    @Query("UPDATE habits SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: String, archived: Boolean)

    @Query("UPDATE habits SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateSortOrder(id: String, sortOrder: Int)

    @Query("SELECT * FROM habits WHERE reminderEnabled = 1 AND archived = 0")
    suspend fun getReminderHabits(): List<HabitEntity>

    @Query("DELETE FROM habits")
    suspend fun deleteAllHabits()
}

@Dao
interface CompletionLogDao {
    @Insert
    suspend fun appendLog(entry: HabitCompletionLogEntity)

    @Query("SELECT * FROM habit_completion_log ORDER BY id ASC")
    suspend fun getAllLogs(): List<HabitCompletionLogEntity>

    @Query("SELECT * FROM habit_completion_log WHERE habitId = :habitId ORDER BY id ASC")
    suspend fun getLogsForHabit(habitId: String): List<HabitCompletionLogEntity>

    @Query("SELECT * FROM habit_completion_log WHERE dateIso = :dateIso ORDER BY id ASC")
    suspend fun getLogsForDate(dateIso: String): List<HabitCompletionLogEntity>

    @Query("DELETE FROM habit_completion_log")
    suspend fun deleteAllLogs()
}

@Dao
interface FocusSessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: FocusSessionEntity)

    @Query("SELECT * FROM focus_sessions WHERE dateIso = :dateIso ORDER BY completedAtMs DESC")
    suspend fun getSessionsForDate(dateIso: String): List<FocusSessionEntity>

    @Query("SELECT * FROM focus_sessions ORDER BY completedAtMs DESC")
    suspend fun getAllSessions(): List<FocusSessionEntity>

    @Query("DELETE FROM focus_sessions")
    suspend fun deleteAllSessions()
}

@Dao
interface DailyWinDao {
    @Query("SELECT * FROM daily_wins WHERE dateIso = :dateIso LIMIT 1")
    suspend fun getWinForDate(dateIso: String): DailyWinEntity?

    @Query("SELECT * FROM daily_wins ORDER BY dateIso DESC")
    suspend fun getAllWins(): List<DailyWinEntity>

    @Query("SELECT * FROM daily_wins WHERE dateIso LIKE :monthPrefix ORDER BY dateIso ASC")
    suspend fun getWinsForMonth(monthPrefix: String): List<DailyWinEntity>

    @Query("SELECT * FROM daily_wins WHERE LOWER(text) LIKE '%' || LOWER(:query) || '%' OR dateIso LIKE '%' || :query || '%' ORDER BY dateIso DESC LIMIT 100")
    suspend fun searchWins(query: String): List<DailyWinEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWin(win: DailyWinEntity)

    @Query("DELETE FROM daily_wins WHERE dateIso = :dateIso")
    suspend fun deleteWin(dateIso: String)

    @Query("DELETE FROM daily_wins")
    suspend fun deleteAllWins()
}
