package app.habitfocus2027.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "habits",
    indices = [Index(value = ["archived", "sortOrder"])]
)
data class HabitEntity(
    @PrimaryKey val id: String,
    val title: String,
    val reminderHour: Int = 8,
    val reminderMinute: Int = 0,
    val reminderEnabled: Boolean = false,
    val sortOrder: Int = 0,
    val archived: Boolean = false,
    // Cached streak counters for instant cold starts
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val totalCompletions: Int = 0,
    val lastCompletedDate: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Append-only completion log. Every toggle inserts a new immutable row
 * (`COMPLETE` or `UNDO`) rather than mutating or deleting history.
 * Latest event per (habitId, dateIso) determines the day's state.
 */
@Entity(
    tableName = "habit_completion_log",
    foreignKeys = [
        ForeignKey(
            entity = HabitEntity::class,
            parentColumns = ["id"],
            childColumns = ["habitId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["habitId", "dateIso"]),
        Index(value = ["dateIso"])
    ]
)
data class HabitCompletionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val habitId: String,
    val dateIso: String,
    val action: String, // "COMPLETE" or "UNDO"
    val completedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "focus_sessions",
    indices = [Index(value = ["dateIso"])]
)
data class FocusSessionEntity(
    @PrimaryKey val id: String,
    val mode: String, // "FOCUS" or "BREAK"
    val presetLabel: String,
    val durationMs: Long,
    val startEpochMs: Long,
    val completedAtMs: Long,
    val dateIso: String
)

@Entity(tableName = "daily_wins")
data class DailyWinEntity(
    @PrimaryKey val dateIso: String,
    val text: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)
