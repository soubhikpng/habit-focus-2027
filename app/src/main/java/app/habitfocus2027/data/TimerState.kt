package app.habitfocus2027.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Pure timestamp-accurate Pomodoro state calculator (100% unit-testable).
 */
object TimerCalculator {
    const val PHASE_IDLE = "IDLE"
    const val PHASE_RUNNING = "RUNNING"
    const val PHASE_PAUSED = "PAUSED"
    const val PHASE_COMPLETED = "COMPLETED"

    data class TimerState(
        val phase: String = PHASE_IDLE,
        val isBreak: Boolean = false,
        val presetLabel: String = "25/5",
        val focusMinutes: Int = 25,
        val breakMinutes: Int = 5,
        val durationMs: Long = 25L * 60_000L,
        val startEpochMs: Long = 0L,
        val remainingWhenPausedMs: Long = 25L * 60_000L
    )

    fun remainingMs(state: TimerState, nowEpochMs: Long): Long {
        return when (state.phase) {
            PHASE_RUNNING -> {
                val elapsed = (nowEpochMs - state.startEpochMs).coerceAtLeast(0L)
                (state.durationMs - elapsed).coerceAtLeast(0L)
            }
            PHASE_PAUSED, PHASE_IDLE -> state.remainingWhenPausedMs.coerceAtLeast(0L)
            else -> 0L
        }
    }

    fun progressFraction(state: TimerState, nowEpochMs: Long): Float {
        if (state.durationMs <= 0L) return 0f
        val remaining = remainingMs(state, nowEpochMs)
        val elapsed = (state.durationMs - remaining).coerceIn(0L, state.durationMs)
        return elapsed.toFloat() / state.durationMs.toFloat()
    }

    fun isFinished(state: TimerState, nowEpochMs: Long): Boolean {
        return state.phase == PHASE_RUNNING && remainingMs(state, nowEpochMs) <= 0L
    }

    fun start(state: TimerState, nowEpochMs: Long): TimerState {
        val dur = state.remainingWhenPausedMs.coerceAtLeast(1000L)
        return state.copy(
            phase = PHASE_RUNNING,
            startEpochMs = nowEpochMs,
            durationMs = dur,
            remainingWhenPausedMs = dur
        )
    }

    fun pause(state: TimerState, nowEpochMs: Long): TimerState {
        if (state.phase != PHASE_RUNNING) return state
        val rem = remainingMs(state, nowEpochMs)
        return state.copy(
            phase = PHASE_PAUSED,
            remainingWhenPausedMs = rem,
            startEpochMs = 0L
        )
    }

    fun reset(state: TimerState, toBreak: Boolean = state.isBreak): TimerState {
        val mins = if (toBreak) state.breakMinutes else state.focusMinutes
        val dur = mins.coerceAtLeast(1) * 60_000L
        return state.copy(
            phase = PHASE_IDLE,
            isBreak = toBreak,
            durationMs = dur,
            remainingWhenPausedMs = dur,
            startEpochMs = 0L
        )
    }

    fun formatMmSs(ms: Long): String {
        val totalSeconds = ((ms + 999L) / 1000L).coerceAtLeast(0L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format("%02d:%02d", minutes, seconds)
    }
}

class PrefsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var themeMode: String
        get() = prefs.getString(KEY_THEME, THEME_DARK) ?: THEME_DARK
        set(value) = prefs.edit().putString(KEY_THEME, value).apply()

    var appLockEnabled: Boolean
        get() = prefs.getBoolean(KEY_APP_LOCK, false)
        set(value) = prefs.edit().putBoolean(KEY_APP_LOCK, value).apply()

    var keepScreenOn: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SCREEN_ON, true)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, value).apply()

    var soundEnabled: Boolean
        get() = prefs.getBoolean(KEY_SOUND_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_SOUND_ENABLED, value).apply()

    var tickSoundEnabled: Boolean
        get() = prefs.getBoolean(KEY_TICK_SOUND, true)
        set(value) = prefs.edit().putBoolean(KEY_TICK_SOUND, value).apply()

    fun saveTimerState(state: TimerCalculator.TimerState) {
        prefs.edit()
            .putString(KEY_TIMER_PHASE, state.phase)
            .putBoolean(KEY_TIMER_BREAK, state.isBreak)
            .putString(KEY_TIMER_PRESET, state.presetLabel)
            .putInt(KEY_TIMER_FOCUS_MIN, state.focusMinutes)
            .putInt(KEY_TIMER_BREAK_MIN, state.breakMinutes)
            .putLong(KEY_TIMER_DURATION, state.durationMs)
            .putLong(KEY_TIMER_START_EPOCH, state.startEpochMs)
            .putLong(KEY_TIMER_PAUSED_REM, state.remainingWhenPausedMs)
            .apply()
    }

    fun loadTimerState(): TimerCalculator.TimerState {
        val focusMin = prefs.getInt(KEY_TIMER_FOCUS_MIN, 25).coerceIn(1, 180)
        val breakMin = prefs.getInt(KEY_TIMER_BREAK_MIN, 5).coerceIn(1, 60)
        val defaultDur = focusMin * 60_000L
        return TimerCalculator.TimerState(
            phase = prefs.getString(KEY_TIMER_PHASE, TimerCalculator.PHASE_IDLE) ?: TimerCalculator.PHASE_IDLE,
            isBreak = prefs.getBoolean(KEY_TIMER_BREAK, false),
            presetLabel = prefs.getString(KEY_TIMER_PRESET, "25/5") ?: "25/5",
            focusMinutes = focusMin,
            breakMinutes = breakMin,
            durationMs = prefs.getLong(KEY_TIMER_DURATION, defaultDur).coerceAtLeast(1000L),
            startEpochMs = prefs.getLong(KEY_TIMER_START_EPOCH, 0L),
            remainingWhenPausedMs = prefs.getLong(KEY_TIMER_PAUSED_REM, defaultDur).coerceAtLeast(0L)
        )
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_NAME = "habit_focus_prefs"
        const val THEME_DARK = "dark"
        const val THEME_LIGHT = "light"

        private const val KEY_THEME = "theme_mode"
        private const val KEY_APP_LOCK = "app_lock_enabled"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_SOUND_ENABLED = "sound_enabled"
        private const val KEY_TICK_SOUND = "tick_sound_enabled"

        private const val KEY_TIMER_PHASE = "timer_phase"
        private const val KEY_TIMER_BREAK = "timer_is_break"
        private const val KEY_TIMER_PRESET = "timer_preset"
        private const val KEY_TIMER_FOCUS_MIN = "timer_focus_min"
        private const val KEY_TIMER_BREAK_MIN = "timer_break_min"
        private const val KEY_TIMER_DURATION = "timer_duration_ms"
        private const val KEY_TIMER_START_EPOCH = "timer_start_epoch_ms"
        private const val KEY_TIMER_PAUSED_REM = "timer_paused_rem_ms"
    }
}
