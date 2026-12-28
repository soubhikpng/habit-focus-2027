package app.habitfocus2027.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Hardened Backup Export / Import (adapted from the 103-item production checklist
 * & Kharcha & Udhaar security review):
 * - CWE-1236 CSV formula injection protection
 * - RFC 4180 CSV escaping
 * - 5 MB hard import size cap
 * - Record-count caps & strict schema/type/date validation
 * - Dangerous key filtering (`__proto__`, `constructor`, `prototype`)
 * - Zero external JSON libraries (uses built-in org.json)
 */
object BackupSecurity {
    const val APP_NAME = "Habit & Focus 2027"
    const val SCHEMA_VERSION = 1
    const val MAX_IMPORT_BYTES = 5 * 1024 * 1024 // 5 MB hard cap
    const val MAX_HABITS = 500
    const val MAX_LOGS = 50_000
    const val MAX_SESSIONS = 20_000
    const val MAX_WINS = 10_000
    private const val MAX_TITLE_LEN = 120
    private const val MAX_WIN_LEN = 240
    private val DANGEROUS_KEYS = setOf("__proto__", "constructor", "prototype")

    data class BackupPayload(
        val habits: List<HabitEntity>,
        val logs: List<HabitCompletionLogEntity>,
        val sessions: List<FocusSessionEntity>,
        val wins: List<DailyWinEntity>
    )

    sealed class ValidationResult {
        data class Ok(val payload: BackupPayload) : ValidationResult()
        data class Error(val message: String) : ValidationResult()
    }

    /**
     * Neutralizes leading spreadsheet formula characters (=, +, -, @, \t, \r)
     * and applies RFC 4180 quoting.
     */
    fun csvCell(raw: String?): String {
        var s = raw ?: ""
        if (s.isNotEmpty() && s[0] in listOf('=', '+', '-', '@', '\t', '\r')) {
            s = "'$s"
        }
        return if (s.any { it == '"' || it == ',' || it == '\n' || it == '\r' }) {
            "\"${s.replace("\"", "\"\"")}\""
        } else {
            s
        }
    }

    fun buildCsv(
        habits: List<HabitEntity>,
        logs: List<HabitCompletionLogEntity>,
        sessions: List<FocusSessionEntity>,
        wins: List<DailyWinEntity>
    ): String {
        val habitTitles = habits.associate { it.id to it.title }
        val sb = StringBuilder()
        sb.append(
            listOf("RecordType", "Date", "TitleOrMode", "ActionOrPreset", "ValueMinutes", "ID")
                .joinToString(",") { csvCell(it) }
        ).append("\r\n")

        for (log in logs) {
            val title = habitTitles[log.habitId] ?: "Archived Habit"
            sb.append(
                listOf("HabitLog", log.dateIso, title, log.action, "", log.id.toString())
                    .joinToString(",") { csvCell(it) }
            ).append("\r\n")
        }

        for (s in sessions) {
            val mins = (s.durationMs / 60_000L).toString()
            sb.append(
                listOf("FocusSession", s.dateIso, s.mode, s.presetLabel, mins, s.id)
                    .joinToString(",") { csvCell(it) }
            ).append("\r\n")
        }

        for (w in wins) {
            sb.append(
                listOf("DailyWin", w.dateIso, w.text, "WIN", "", w.dateIso)
                    .joinToString(",") { csvCell(it) }
            ).append("\r\n")
        }
        return sb.toString()
    }

    fun buildJson(payload: BackupPayload, exportedAtMs: Long = System.currentTimeMillis()): String {
        val root = JSONObject()
        root.put("app", APP_NAME)
        root.put("schemaVersion", SCHEMA_VERSION)
        root.put("exportedAtMs", exportedAtMs)

        val habitsArr = JSONArray()
        for (h in payload.habits) {
            habitsArr.put(JSONObject().apply {
                put("id", h.id)
                put("title", h.title)
                put("reminderHour", h.reminderHour)
                put("reminderMinute", h.reminderMinute)
                put("reminderEnabled", h.reminderEnabled)
                put("sortOrder", h.sortOrder)
                put("archived", h.archived)
                put("currentStreak", h.currentStreak)
                put("bestStreak", h.bestStreak)
                put("totalCompletions", h.totalCompletions)
                put("lastCompletedDate", h.lastCompletedDate ?: JSONObject.NULL)
                put("createdAtMs", h.createdAtMs)
            })
        }

        val logsArr = JSONArray()
        for (l in payload.logs) {
            logsArr.put(JSONObject().apply {
                put("habitId", l.habitId)
                put("dateIso", l.dateIso)
                put("action", l.action)
                put("completedAtMs", l.completedAtMs)
            })
        }

        val sessionsArr = JSONArray()
        for (s in payload.sessions) {
            sessionsArr.put(JSONObject().apply {
                put("id", s.id)
                put("mode", s.mode)
                put("presetLabel", s.presetLabel)
                put("durationMs", s.durationMs)
                put("startEpochMs", s.startEpochMs)
                put("completedAtMs", s.completedAtMs)
                put("dateIso", s.dateIso)
            })
        }

        val winsArr = JSONArray()
        for (w in payload.wins) {
            winsArr.put(JSONObject().apply {
                put("dateIso", w.dateIso)
                put("text", w.text)
                put("updatedAtMs", w.updatedAtMs)
            })
        }

        val dataObj = JSONObject()
        dataObj.put("habits", habitsArr)
        dataObj.put("logs", logsArr)
        dataObj.put("sessions", sessionsArr)
        dataObj.put("wins", winsArr)
        root.put("data", dataObj)
        return root.toString(2)
    }

    private fun isSafeId(id: String): Boolean {
        return id.isNotBlank() && id.length <= 120 && id !in DANGEROUS_KEYS
    }

    private fun isValidDateIso(dateIso: String): Boolean {
        return runCatching { LocalDate.parse(dateIso) }.isSuccess
    }

    fun validateAndParseJson(rawJson: String): ValidationResult {
        val byteLen = rawJson.toByteArray(Charsets.UTF_8).size
        if (byteLen > MAX_IMPORT_BYTES) {
            return ValidationResult.Error("Backup file exceeds the 5 MB safety limit.")
        }
        val root = runCatching { JSONObject(rawJson) }.getOrElse {
            return ValidationResult.Error("Invalid JSON backup file.")
        }
        val data = root.optJSONObject("data")
            ?: return ValidationResult.Error("Backup is missing the required 'data' object.")

        val habitsArr = data.optJSONArray("habits") ?: JSONArray()
        val logsArr = data.optJSONArray("logs") ?: JSONArray()
        val sessionsArr = data.optJSONArray("sessions") ?: JSONArray()
        val winsArr = data.optJSONArray("wins") ?: JSONArray()

        if (habitsArr.length() > MAX_HABITS ||
            logsArr.length() > MAX_LOGS ||
            sessionsArr.length() > MAX_SESSIONS ||
            winsArr.length() > MAX_WINS
        ) {
            return ValidationResult.Error("Backup exceeds maximum allowed record limits.")
        }

        val habits = mutableListOf<HabitEntity>()
        val habitIds = mutableSetOf<String>()
        for (i in 0 until habitsArr.length()) {
            val obj = habitsArr.optJSONObject(i)
                ?: return ValidationResult.Error("Invalid habit entry at index $i.")
            val id = obj.optString("id", "").trim()
            val title = obj.optString("title", "").trim().take(MAX_TITLE_LEN)
            if (!isSafeId(id) || title.isEmpty()) {
                return ValidationResult.Error("Invalid habit ID or title at index $i.")
            }
            if (!habitIds.add(id)) continue
            val lastDate = if (obj.isNull("lastCompletedDate")) null else {
                obj.optString("lastCompletedDate").takeIf { isValidDateIso(it) }
            }
            habits.add(
                HabitEntity(
                    id = id,
                    title = title,
                    reminderHour = obj.optInt("reminderHour", 8).coerceIn(0, 23),
                    reminderMinute = obj.optInt("reminderMinute", 0).coerceIn(0, 59),
                    reminderEnabled = obj.optBoolean("reminderEnabled", false),
                    sortOrder = obj.optInt("sortOrder", i).coerceIn(0, 10_000),
                    archived = obj.optBoolean("archived", false),
                    currentStreak = obj.optInt("currentStreak", 0).coerceAtLeast(0),
                    bestStreak = obj.optInt("bestStreak", 0).coerceAtLeast(0),
                    totalCompletions = obj.optInt("totalCompletions", 0).coerceAtLeast(0),
                    lastCompletedDate = lastDate,
                    createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()).coerceAtLeast(0L)
                )
            )
        }

        val logs = mutableListOf<HabitCompletionLogEntity>()
        for (i in 0 until logsArr.length()) {
            val obj = logsArr.optJSONObject(i)
                ?: return ValidationResult.Error("Invalid log entry at index $i.")
            val habitId = obj.optString("habitId", "").trim()
            val dateIso = obj.optString("dateIso", "").trim()
            val action = obj.optString("action", "").trim()
            if (habitId !in habitIds) {
                return ValidationResult.Error("Log entry references missing habit '$habitId'.")
            }
            if (!isValidDateIso(dateIso) || (action != StreakCalculator.ACTION_COMPLETE && action != StreakCalculator.ACTION_UNDO)) {
                return ValidationResult.Error("Invalid log date or action at index $i.")
            }
            logs.add(
                HabitCompletionLogEntity(
                    habitId = habitId,
                    dateIso = dateIso,
                    action = action,
                    completedAtMs = obj.optLong("completedAtMs", System.currentTimeMillis()).coerceAtLeast(0L)
                )
            )
        }

        val sessions = mutableListOf<FocusSessionEntity>()
        for (i in 0 until sessionsArr.length()) {
            val obj = sessionsArr.optJSONObject(i)
                ?: return ValidationResult.Error("Invalid focus session at index $i.")
            val id = obj.optString("id", "").trim()
            val dateIso = obj.optString("dateIso", "").trim()
            val durationMs = obj.optLong("durationMs", 0L)
            if (!isSafeId(id) || !isValidDateIso(dateIso) || durationMs <= 0L || durationMs > 12L * 3_600_000L) {
                return ValidationResult.Error("Invalid focus session bounds at index $i.")
            }
            sessions.add(
                FocusSessionEntity(
                    id = id,
                    mode = if (obj.optString("mode") == "BREAK") "BREAK" else "FOCUS",
                    presetLabel = obj.optString("presetLabel", "25/5").take(20),
                    durationMs = durationMs,
                    startEpochMs = obj.optLong("startEpochMs", 0L).coerceAtLeast(0L),
                    completedAtMs = obj.optLong("completedAtMs", 0L).coerceAtLeast(0L),
                    dateIso = dateIso
                )
            )
        }

        val wins = mutableListOf<DailyWinEntity>()
        for (i in 0 until winsArr.length()) {
            val obj = winsArr.optJSONObject(i)
                ?: return ValidationResult.Error("Invalid daily win at index $i.")
            val dateIso = obj.optString("dateIso", "").trim()
            val text = obj.optString("text", "").trim().take(MAX_WIN_LEN)
            if (!isValidDateIso(dateIso) || text.isEmpty()) {
                return ValidationResult.Error("Invalid daily win entry at index $i.")
            }
            wins.add(
                DailyWinEntity(
                    dateIso = dateIso,
                    text = text,
                    updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()).coerceAtLeast(0L)
                )
            )
        }

        return ValidationResult.Ok(BackupPayload(habits, logs, sessions, wins))
    }
}
