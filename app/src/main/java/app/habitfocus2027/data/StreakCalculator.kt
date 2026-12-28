package app.habitfocus2027.data

import java.time.LocalDate

/**
 * Pure Kotlin streak & append-only log resolver (100% unit-testable).
 */
object StreakCalculator {
    const val ACTION_COMPLETE = "COMPLETE"
    const val ACTION_UNDO = "UNDO"

    data class HabitStats(
        val currentStreak: Int,
        val bestStreak: Int,
        val totalCompletions: Int,
        val lastCompletedDate: String?
    )

    /**
     * Replays append-only log entries in order so the latest action for each
     * (habitId, dateIso) pair determines whether the habit is completed.
     */
    fun resolveCompletedDates(logs: List<HabitCompletionLogEntity>): Set<String> {
        val stateByDate = linkedMapOf<String, Boolean>()
        val sorted = logs.sortedWith(compareBy({ it.id }, { it.completedAtMs }))
        for (entry in sorted) {
            when (entry.action) {
                ACTION_COMPLETE -> stateByDate[entry.dateIso] = true
                ACTION_UNDO -> stateByDate[entry.dateIso] = false
            }
        }
        return stateByDate.filterValues { it }.keys.toSet()
    }

    /**
     * Resolves completed habit IDs for a single date from that date's logs.
     */
    fun resolveCompletedHabitIdsForDate(logs: List<HabitCompletionLogEntity>): Set<String> {
        val stateByHabit = linkedMapOf<String, Boolean>()
        val sorted = logs.sortedWith(compareBy({ it.id }, { it.completedAtMs }))
        for (entry in sorted) {
            when (entry.action) {
                ACTION_COMPLETE -> stateByHabit[entry.habitId] = true
                ACTION_UNDO -> stateByHabit[entry.habitId] = false
            }
        }
        return stateByHabit.filterValues { it }.keys.toSet()
    }

    /**
     * Computes calm current streak (counts back from today, or yesterday if
     * today isn't checked yet so users aren't punished before bedtime),
     * best streak, total completions, and last completed ISO date.
     */
    fun computeStats(completedDatesIso: Set<String>, todayIso: String): HabitStats {
        if (completedDatesIso.isEmpty()) {
            return HabitStats(0, 0, 0, null)
        }
        val dates = completedDatesIso
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .sorted()
        if (dates.isEmpty()) {
            return HabitStats(0, 0, 0, null)
        }

        // Best streak
        var best = 1
        var run = 1
        for (i in 1 until dates.size) {
            if (dates[i] == dates[i - 1].plusDays(1)) {
                run++
                if (run > best) best = run
            } else if (dates[i] != dates[i - 1]) {
                run = 1
            }
        }

        // Current streak (calm: anchor on today if completed, else yesterday)
        val today = runCatching { LocalDate.parse(todayIso) }.getOrDefault(LocalDate.now())
        val dateSet = dates.toSet()
        val anchor = when {
            dateSet.contains(today) -> today
            dateSet.contains(today.minusDays(1)) -> today.minusDays(1)
            else -> null
        }

        var current = 0
        if (anchor != null) {
            var cursor = anchor
            while (dateSet.contains(cursor)) {
                current++
                cursor = cursor.minusDays(1)
            }
        }

        return HabitStats(
            currentStreak = current,
            bestStreak = best,
            totalCompletions = dates.size,
            lastCompletedDate = dates.last().toString()
        )
    }
}
