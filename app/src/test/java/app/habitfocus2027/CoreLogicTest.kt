package app.habitfocus2027

import app.habitfocus2027.data.BackupSecurity
import app.habitfocus2027.data.DailyWinEntity
import app.habitfocus2027.data.FocusSessionEntity
import app.habitfocus2027.data.HabitCompletionLogEntity
import app.habitfocus2027.data.HabitEntity
import app.habitfocus2027.data.StreakCalculator
import app.habitfocus2027.data.TimerCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {

    @Test
    fun appendOnlyLogReplayAndCalmStreak() {
        val logs = listOf(
            HabitCompletionLogEntity(id = 1, habitId = "h1", dateIso = "2027-01-01", action = StreakCalculator.ACTION_COMPLETE, completedAtMs = 10),
            HabitCompletionLogEntity(id = 2, habitId = "h1", dateIso = "2027-01-02", action = StreakCalculator.ACTION_COMPLETE, completedAtMs = 20),
            HabitCompletionLogEntity(id = 3, habitId = "h1", dateIso = "2027-01-02", action = StreakCalculator.ACTION_UNDO, completedAtMs = 30),
            HabitCompletionLogEntity(id = 4, habitId = "h1", dateIso = "2027-01-02", action = StreakCalculator.ACTION_COMPLETE, completedAtMs = 40),
            HabitCompletionLogEntity(id = 5, habitId = "h1", dateIso = "2027-01-03", action = StreakCalculator.ACTION_COMPLETE, completedAtMs = 50)
        )
        val completed = StreakCalculator.resolveCompletedDates(logs)
        assertEquals(setOf("2027-01-01", "2027-01-02", "2027-01-03"), completed)

        // Calm streak: even if today (2027-01-04) isn't checked yet, yesterday anchors the 3-day streak
        val stats = StreakCalculator.computeStats(completed, todayIso = "2027-01-04")
        assertEquals(3, stats.currentStreak)
        assertEquals(3, stats.bestStreak)
        assertEquals(3, stats.totalCompletions)
        assertEquals("2027-01-03", stats.lastCompletedDate)
    }

    @Test
    fun timestampAccurateFocusTimerSurvivesPauseAndKill() {
        val t0 = 1_700_000_000_000L
        var state = TimerCalculator.TimerState(
            focusMinutes = 25,
            breakMinutes = 5,
            durationMs = 25L * 60_000L,
            remainingWhenPausedMs = 25L * 60_000L
        )
        state = TimerCalculator.start(state, t0)

        // Simulate app killed for 10 minutes
        val after10m = t0 + 10L * 60_000L
        assertEquals(15L * 60_000L, TimerCalculator.remainingMs(state, after10m))
        assertEquals("15:00", TimerCalculator.formatMmSs(TimerCalculator.remainingMs(state, after10m)))

        // Pause & resume 5 minutes later (timer must not advance while paused)
        state = TimerCalculator.pause(state, after10m)
        val resumeAt = after10m + 5L * 60_000L
        assertEquals(15L * 60_000L, TimerCalculator.remainingMs(state, resumeAt))

        state = TimerCalculator.start(state, resumeAt)
        val finishAt = resumeAt + 15L * 60_000L
        assertTrue(TimerCalculator.isFinished(state, finishAt))
    }

    @Test
    fun csvFormulaInjectionIsNeutralized() {
        assertEquals("'=SUM(A1:A2)", BackupSecurity.csvCell("=SUM(A1:A2)"))
        assertEquals("'+cmd|' /C calc", BackupSecurity.csvCell("+cmd|' /C calc"))
        assertEquals("'-1+1", BackupSecurity.csvCell("-1+1"))
        assertEquals("'@RISK", BackupSecurity.csvCell("@RISK"))
        assertEquals("\"Hello, world\"", BackupSecurity.csvCell("Hello, world"))
    }

    @Test
    fun jsonBackupRoundTripAndSecurityLimits() {
        val payload = BackupSecurity.BackupPayload(
            habits = listOf(HabitEntity(id = "h1", title = "Drink Water", currentStreak = 2, bestStreak = 5, totalCompletions = 7)),
            logs = listOf(HabitCompletionLogEntity(id = 1, habitId = "h1", dateIso = "2027-01-01", action = StreakCalculator.ACTION_COMPLETE, completedAtMs = 1000L)),
            sessions = listOf(FocusSessionEntity(id = "s1", mode = "FOCUS", presetLabel = "25/5", durationMs = 1_500_000L, startEpochMs = 1000L, completedAtMs = 1_501_000L, dateIso = "2027-01-01")),
            wins = listOf(DailyWinEntity(dateIso = "2027-01-01", text = "Finished first deep focus block", updatedAtMs = 1000L))
        )
        val json = BackupSecurity.buildJson(payload)
        val parsed = BackupSecurity.validateAndParseJson(json)
        assertTrue(parsed is BackupSecurity.ValidationResult.Ok)

        // Prototype pollution key blocked
        val evil = """{"data":{"habits":[{"id":"__proto__","title":"Evil"}]}}"""
        assertTrue(BackupSecurity.validateAndParseJson(evil) is BackupSecurity.ValidationResult.Error)

        // Orphan log reference blocked
        val orphan = """{"data":{"habits":[],"logs":[{"habitId":"missing","dateIso":"2027-01-01","action":"COMPLETE"}]}}"""
        assertTrue(BackupSecurity.validateAndParseJson(orphan) is BackupSecurity.ValidationResult.Error)

        // Oversized payload blocked (> 5 MB)
        val huge = " ".repeat(BackupSecurity.MAX_IMPORT_BYTES + 10)
        assertFalse(BackupSecurity.validateAndParseJson(huge) is BackupSecurity.ValidationResult.Ok)
    }
}
