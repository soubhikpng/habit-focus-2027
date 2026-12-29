package app.habitfocus2027.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.TimePicker
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import app.habitfocus2027.BuildConfig
import app.habitfocus2027.HabitFocusApp
import app.habitfocus2027.R
import app.habitfocus2027.audio.SoundEngine
import app.habitfocus2027.data.AppDatabase
import app.habitfocus2027.data.BackupSecurity
import app.habitfocus2027.data.DailyWinEntity
import app.habitfocus2027.data.FocusSessionEntity
import app.habitfocus2027.data.HabitEntity
import app.habitfocus2027.data.PrefsStore
import app.habitfocus2027.data.StreakCalculator
import app.habitfocus2027.data.TimerCalculator
import app.habitfocus2027.databinding.ActivityMainBinding
import app.habitfocus2027.reminders.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private lateinit var db: AppDatabase
    private lateinit var prefs: PrefsStore

    private lateinit var habitAdapter: HabitAdapter
    private lateinit var winAdapter: WinAdapter

    private var selectedDate: LocalDate = LocalDate.now()
    private var showingArchived = false
    private var currentHabits: List<HabitEntity> = emptyList()
    private var saveLock = false

    private var timerState: TimerCalculator.TimerState = TimerCalculator.TimerState()
    private val uiHandler = Handler(Looper.getMainLooper())
    private var lastTickSecond: Long = -1L
    private var searchJob: Job? = null
    private var appUnlockedThisSession = false

    private val dateDisplayFmt = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.US)

    private val timerTickRunnable = object : Runnable {
        override fun run() {
            if (timerState.phase == TimerCalculator.PHASE_RUNNING) {
                val remMs = TimerCalculator.remainingMs(timerState, System.currentTimeMillis())
                val sec = (remMs + 999L) / 1000L
                if (sec != lastTickSecond && sec > 0L) {
                    lastTickSecond = sec
                    if (prefs.soundEnabled && prefs.tickSoundEnabled) {
                        SoundEngine.playTick()
                    }
                }
                renderTimerUi()
                if (TimerCalculator.isFinished(timerState, System.currentTimeMillis())) {
                    onTimerCompleted()
                } else {
                    uiHandler.postDelayed(this, 200L)
                }
            }
        }
    }

    private val notificationPermLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* calm fallback */ }

    private val exportJsonLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            lifecycleScope.launch {
                val json = withContext(Dispatchers.IO) {
                    val payload = BackupSecurity.BackupPayload(
                        habits = db.habitDao().getAllHabits(),
                        logs = db.completionLogDao().getAllLogs(),
                        sessions = db.focusSessionDao().getAllSessions(),
                        wins = db.dailyWinDao().getAllWins()
                    )
                    BackupSecurity.buildJson(payload)
                }
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                        true
                    }.getOrDefault(false)
                }
                toast(if (ok) "JSON backup exported." else "Export failed.")
            }
        }

    private val exportCsvLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            if (uri == null) return@registerForActivityResult
            lifecycleScope.launch {
                val csv = withContext(Dispatchers.IO) {
                    BackupSecurity.buildCsv(
                        habits = db.habitDao().getAllHabits(),
                        logs = db.completionLogDao().getAllLogs(),
                        sessions = db.focusSessionDao().getAllSessions(),
                        wins = db.dailyWinDao().getAllWins()
                    )
                }
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
                        true
                    }.getOrDefault(false)
                }
                toast(if (ok) "Safe CSV exported." else "CSV export failed.")
            }
        }

    private val importJsonLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            lifecycleScope.launch {
                val raw = withContext(Dispatchers.IO) {
                    runCatching {
                        contentResolver.openInputStream(uri)?.use { stream ->
                            val buf = ByteArray(BackupSecurity.MAX_IMPORT_BYTES + 1)
                            var total = 0
                            while (total < buf.size) {
                                val read = stream.read(buf, total, buf.size - total)
                                if (read == -1) break
                                total += read
                            }
                            if (total > BackupSecurity.MAX_IMPORT_BYTES) {
                                return@runCatching null
                            }
                            String(buf, 0, total, Charsets.UTF_8)
                        }
                    }.getOrNull()
                }
                if (raw == null) {
                    toast("File could not be read or exceeds 5 MB limit.")
                    return@launch
                }
                when (val result = BackupSecurity.validateAndParseJson(raw)) {
                    is BackupSecurity.ValidationResult.Error -> toast(result.message)
                    is BackupSecurity.ValidationResult.Ok -> confirmImport(result.payload)
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        val app = application as HabitFocusApp
        prefs = app.prefs
        db = app.database

        applyThemeMode(prefs.themeMode)
        super.onCreate(savedInstanceState)

        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        setupNavigation()
        setupTodayScreen()
        setupFocusScreen()
        setupWinScreen()
        setupSafetyScreen()

        timerState = prefs.loadTimerState()
        updateKeepScreenOn()
        renderTimerUi()

        if (prefs.appLockEnabled && !appUnlockedThisSession) {
            promptAppLock(onSuccess = {
                appUnlockedThisSession = true
                refreshAll()
            }, onCancel = { finish() })
        } else {
            refreshAll()
        }
    }

    override fun onResume() {
        super.onResume()
        timerState = prefs.loadTimerState()
        if (timerState.phase == TimerCalculator.PHASE_RUNNING) {
            if (TimerCalculator.isFinished(timerState, System.currentTimeMillis())) {
                onTimerCompleted()
            } else {
                uiHandler.removeCallbacks(timerTickRunnable)
                uiHandler.post(timerTickRunnable)
            }
        }
        renderTimerUi()
        updateKeepScreenOn()
    }

    override fun onPause() {
        super.onPause()
        uiHandler.removeCallbacks(timerTickRunnable)
    }

    private fun applyThemeMode(mode: String) {
        val night = if (mode == PrefsStore.THEME_LIGHT) {
            AppCompatDelegate.MODE_NIGHT_NO
        } else {
            AppCompatDelegate.MODE_NIGHT_YES
        }
        if (AppCompatDelegate.getDefaultNightMode() != night) {
            AppCompatDelegate.setDefaultNightMode(night)
        }
    }

    private fun setupNavigation() {
        b.bottomNav.setOnItemSelectedListener { item ->
            b.screenToday.visibility = if (item.itemId == R.id.nav_today) View.VISIBLE else View.GONE
            b.screenFocus.visibility = if (item.itemId == R.id.nav_focus) View.VISIBLE else View.GONE
            b.screenWin.visibility = if (item.itemId == R.id.nav_win) View.VISIBLE else View.GONE
            b.screenSafety.visibility = if (item.itemId == R.id.nav_safety) View.VISIBLE else View.GONE

            when (item.itemId) {
                R.id.nav_today -> loadHabits()
                R.id.nav_focus -> loadFocusStats()
                R.id.nav_win -> loadWinScreen()
                R.id.nav_safety -> loadStorageStats()
            }
            true
        }
    }

    private fun setupTodayScreen() {
        habitAdapter = HabitAdapter(
            onToggle = { item -> toggleHabit(item) },
            onEdit = { habit -> showHabitDialog(habit) },
            onMoveUp = { pos -> reorderHabit(pos, pos - 1) },
            onMoveDown = { pos -> reorderHabit(pos, pos + 1) }
        )
        b.rvHabits.layoutManager = LinearLayoutManager(this)
        b.rvHabits.adapter = habitAdapter

        b.btnPrevDate.setOnClickListener {
            selectedDate = selectedDate.minusDays(1)
            loadHabits()
        }
        b.btnNextDate.setOnClickListener {
            selectedDate = selectedDate.plusDays(1)
            loadHabits()
        }
        b.dateTapTarget.setOnClickListener {
            selectedDate = LocalDate.now()
            loadHabits()
        }
        b.btnAddStarters.setOnClickListener {
            if (saveLock) return@setOnClickListener
            saveLock = true
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) { db.addStarterHabits() }
                    loadHabits()
                } finally {
                    saveLock = false
                }
            }
        }
        b.btnAddHabit.setOnClickListener { showHabitDialog(null) }
        b.btnToggleArchived.setOnClickListener {
            showingArchived = !showingArchived
            b.btnToggleArchived.text = if (showingArchived) "Active" else "Archived"
            loadHabits()
        }
    }

    private fun refreshAll() {
        loadHabits()
        loadFocusStats()
        loadWinScreen()
        loadStorageStats()
    }

    private fun loadHabits() {
        val dateIso = selectedDate.toString()
        val isToday = selectedDate == LocalDate.now()
        b.tvSelectedDate.text = if (isToday) "Today • ${selectedDate.format(DateTimeFormatter.ofPattern("d MMM", Locale.US))}" else selectedDate.format(dateDisplayFmt)

        lifecycleScope.launch {
            val (habits, completedIds) = withContext(Dispatchers.IO) {
                val list = if (showingArchived) db.habitDao().getArchivedHabits() else db.habitDao().getActiveHabits()
                val logs = db.completionLogDao().getLogsForDate(dateIso)
                list to StreakCalculator.resolveCompletedHabitIdsForDate(logs)
            }
            currentHabits = habits
            val uiItems = habits.map { HabitUiItem(it, completedIds.contains(it.id)) }
            habitAdapter.submit(uiItems, showingArchived)

            val doneCount = uiItems.count { it.completedOnSelectedDate }
            val bestCurrent = habits.maxOfOrNull { it.currentStreak } ?: 0
            b.tvCalmStreak.text = if (showingArchived) {
                "${habits.size} archived"
            } else {
                "$doneCount/${habits.size} done • calm streak ${bestCurrent}d"
            }

            b.emptyHabitsCard.visibility = if (!showingArchived && habits.isEmpty()) View.VISIBLE else View.GONE
            b.rvHabits.visibility = if (!showingArchived && habits.isEmpty()) View.GONE else View.VISIBLE
        }
    }

    private fun toggleHabit(item: HabitUiItem) {
        if (saveLock) return
        saveLock = true
        val dateIso = selectedDate.toString()
        lifecycleScope.launch {
            try {
                val isNowCompleted = withContext(Dispatchers.IO) {
                    db.toggleHabitCompletion(item.habit.id, dateIso)
                }
                if (prefs.soundEnabled) {
                    if (isNowCompleted) SoundEngine.playCheck() else SoundEngine.playUncheck()
                }
                loadHabits()
            } finally {
                saveLock = false
            }
        }
    }

    private fun reorderHabit(from: Int, to: Int) {
        if (from !in currentHabits.indices || to !in currentHabits.indices) return
        val first = currentHabits[from]
        val second = currentHabits[to]
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { db.swapHabitOrder(first, second) }
            loadHabits()
        }
    }

    private fun showHabitDialog(existing: HabitEntity?) {
        val pad = (18 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        val titleInput = EditText(this).apply {
            hint = "Habit name (e.g., Drink Water)"
            maxLines = 1
            setText(existing?.title.orEmpty())
        }
        val reminderCheck = CheckBox(this).apply {
            text = "Daily offline reminder"
            isChecked = existing?.reminderEnabled ?: false
        }
        val timePicker = TimePicker(this).apply {
            setIs24HourView(false)
            hour = existing?.reminderHour ?: 8
            minute = existing?.reminderMinute ?: 0
            visibility = if (reminderCheck.isChecked) View.VISIBLE else View.GONE
        }
        reminderCheck.setOnCheckedChangeListener { _, checked ->
            timePicker.visibility = if (checked) View.VISIBLE else View.GONE
            if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }

        container.addView(titleInput)
        container.addView(reminderCheck)
        container.addView(timePicker)

        val builder = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "New Habit" else "Edit Habit")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val title = titleInput.text.toString().trim().take(120)
                if (title.isEmpty()) {
                    toast("Please enter a habit name.")
                    return@setPositiveButton
                }
                val remEnabled = reminderCheck.isChecked
                val remHour = timePicker.hour
                val remMin = timePicker.minute
                lifecycleScope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        if (existing == null) {
                            val h = HabitEntity(
                                id = UUID.randomUUID().toString(),
                                title = title,
                                reminderEnabled = remEnabled,
                                reminderHour = remHour,
                                reminderMinute = remMin,
                                sortOrder = db.habitDao().nextSortOrder()
                            )
                            db.habitDao().insertHabit(h)
                            h
                        } else {
                            val h = existing.copy(
                                title = title,
                                reminderEnabled = remEnabled,
                                reminderHour = remHour,
                                reminderMinute = remMin
                            )
                            db.habitDao().updateHabit(h)
                            h
                        }
                    }
                    val exact = ReminderScheduler.scheduleHabitReminder(this@MainActivity, saved)
                    if (remEnabled && !exact) {
                        toast("Saved. Using battery-friendly reminder (exact alarm permission not granted).")
                    }
                    loadHabits()
                }
            }
            .setNegativeButton("Cancel", null)

        if (existing != null) {
            val archiveLabel = if (existing.archived) "Restore" else "Archive"
            builder.setNeutralButton(archiveLabel) { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        db.habitDao().setArchived(existing.id, !existing.archived)
                    }
                    if (!existing.archived) {
                        ReminderScheduler.cancelHabitReminder(this@MainActivity, existing.id)
                    }
                    loadHabits()
                }
            }
        }
        builder.show()
    }

    // ================= FOCUS TIMER =================

    private fun setupFocusScreen() {
        b.switchKeepAwake.isChecked = prefs.keepScreenOn
        b.switchKeepAwake.setOnCheckedChangeListener { _, checked ->
            prefs.keepScreenOn = checked
            updateKeepScreenOn()
        }

        b.btnPreset25.setOnClickListener { applyPreset("25/5", 25, 5) }
        b.btnPreset50.setOnClickListener { applyPreset("50/10", 50, 10) }
        b.btnPresetCustom.setOnClickListener { showCustomPresetDialog() }

        b.btnTimerPrimary.setOnClickListener {
            val now = System.currentTimeMillis()
            timerState = when (timerState.phase) {
                TimerCalculator.PHASE_RUNNING -> TimerCalculator.pause(timerState, now)
                else -> TimerCalculator.start(timerState, now)
            }
            prefs.saveTimerState(timerState)
            updateKeepScreenOn()
            renderTimerUi()
            uiHandler.removeCallbacks(timerTickRunnable)
            if (timerState.phase == TimerCalculator.PHASE_RUNNING) {
                uiHandler.post(timerTickRunnable)
            }
        }

        b.btnTimerReset.setOnClickListener {
            timerState = TimerCalculator.reset(timerState, toBreak = false)
            prefs.saveTimerState(timerState)
            uiHandler.removeCallbacks(timerTickRunnable)
            updateKeepScreenOn()
            renderTimerUi()
        }
    }

    private fun applyPreset(label: String, focusMin: Int, breakMin: Int) {
        uiHandler.removeCallbacks(timerTickRunnable)
        timerState = TimerCalculator.TimerState(
            phase = TimerCalculator.PHASE_IDLE,
            isBreak = false,
            presetLabel = label,
            focusMinutes = focusMin,
            breakMinutes = breakMin,
            durationMs = focusMin * 60_000L,
            remainingWhenPausedMs = focusMin * 60_000L
        )
        prefs.saveTimerState(timerState)
        updateKeepScreenOn()
        renderTimerUi()
    }

    private fun showCustomPresetDialog() {
        val pad = (18 * resources.displayMetrics.density).toInt()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        val focusEt = EditText(this).apply {
            hint = "Focus minutes (1–180)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(timerState.focusMinutes.toString())
        }
        val breakEt = EditText(this).apply {
            hint = "Break minutes (1–60)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(timerState.breakMinutes.toString())
        }
        box.addView(focusEt)
        box.addView(breakEt)

        AlertDialog.Builder(this)
            .setTitle("Custom Timer")
            .setView(box)
            .setPositiveButton("Apply") { _, _ ->
                val f = (focusEt.text.toString().toIntOrNull() ?: 25).coerceIn(1, 180)
                val br = (breakEt.text.toString().toIntOrNull() ?: 5).coerceIn(1, 60)
                applyPreset("$f/$br", f, br)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun onTimerCompleted() {
        uiHandler.removeCallbacks(timerTickRunnable)
        val finished = timerState
        val now = System.currentTimeMillis()
        val todayIso = LocalDate.now().toString()

        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                db.focusSessionDao().insertSession(
                    FocusSessionEntity(
                        id = UUID.randomUUID().toString(),
                        mode = if (finished.isBreak) "BREAK" else "FOCUS",
                        presetLabel = finished.presetLabel,
                        durationMs = finished.durationMs,
                        startEpochMs = finished.startEpochMs,
                        completedAtMs = now,
                        dateIso = todayIso
                    )
                )
            }
            val nextIsBreak = !finished.isBreak
            timerState = TimerCalculator.reset(finished, toBreak = nextIsBreak)
            lastTickSecond = -1L
            prefs.saveTimerState(timerState)
            if (prefs.soundEnabled) SoundEngine.playBell()
            updateKeepScreenOn()
            renderTimerUi()
            loadFocusStats()
            toast(if (finished.isBreak) "Break done." else "Session saved.")
        }
    }

    private fun renderTimerUi() {
        val now = System.currentTimeMillis()
        val rem = TimerCalculator.remainingMs(timerState, now)
        b.tvTimerClock.text = TimerCalculator.formatMmSs(rem)
        b.focusRing.isBreakMode = timerState.isBreak
        b.focusRing.progress = TimerCalculator.progressFraction(timerState, now)

        val modeLabel = if (timerState.isBreak) "BREAK" else "FOCUS"
        b.tvFocusPhase.text = "$modeLabel • ${timerState.presetLabel}"

        when (timerState.phase) {
            TimerCalculator.PHASE_RUNNING -> {
                b.btnTimerPrimary.text = "Pause"
                b.tvTimerStatus.text = "Running (timestamp-accurate)"
            }
            TimerCalculator.PHASE_PAUSED -> {
                b.btnTimerPrimary.text = "Resume"
                b.tvTimerStatus.text = "Paused"
            }
            else -> {
                b.btnTimerPrimary.text = "Start"
                b.tvTimerStatus.text = "Ready"
            }
        }
    }

    private fun updateKeepScreenOn() {
        val shouldKeep = prefs.keepScreenOn && timerState.phase == TimerCalculator.PHASE_RUNNING
        if (shouldKeep) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun loadFocusStats() {
        val todayIso = LocalDate.now().toString()
        lifecycleScope.launch {
            val sessions = withContext(Dispatchers.IO) {
                db.focusSessionDao().getSessionsForDate(todayIso).filter { it.mode == "FOCUS" }
            }
            val totalMin = sessions.sumOf { it.durationMs / 60_000L }
            b.tvFocusSummary.text = "${sessions.size} sessions • $totalMin min focused"
            b.tvFocusHistory.text = if (sessions.isEmpty()) {
                "No completed focus sessions yet today."
            } else {
                sessions.take(6).joinToString("\n") { s ->
                    "• ${s.durationMs / 60_000L} min (${s.presetLabel})"
                }
            }
        }
    }

    // ================= 1-LINE DAILY WIN =================

    private fun setupWinScreen() {
        winAdapter = WinAdapter { win ->
            b.etWinInput.setText(win.text)
            b.tvWinDateHeader.text = "Editing ${win.dateIso}"
        }
        b.rvWins.layoutManager = LinearLayoutManager(this)
        b.rvWins.adapter = winAdapter

        b.btnSaveWin.setOnClickListener {
            if (saveLock) return@setOnClickListener
            val text = b.etWinInput.text.toString().trim().take(200)
            if (text.isEmpty()) {
                toast("Write one calm line first.")
                return@setOnClickListener
            }
            saveLock = true
            val dateIso = selectedDate.toString()
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        db.dailyWinDao().upsertWin(DailyWinEntity(dateIso, text))
                    }
                    toast("Saved 1-line win.")
                    loadWinScreen()
                } finally {
                    saveLock = false
                }
            }
        }

        // 150ms debounced search (from 103-item checklist)
        b.etWinSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim().orEmpty()
                searchJob?.cancel()
                searchJob = lifecycleScope.launch {
                    delay(150L)
                    loadWinList(q)
                }
            }
        })
    }

    private fun loadWinScreen() {
        val dateIso = selectedDate.toString()
        val ym = YearMonth.from(selectedDate)
        val monthPrefix = "${ym}-%"
        b.tvWinDateHeader.text = if (selectedDate == LocalDate.now()) "Today's 1-Line Win" else "1-Line Win • $dateIso"
        b.tvMonthDotsLabel.text = "${ym.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US))} Dot History"

        lifecycleScope.launch {
            val (todayWin, monthWins) = withContext(Dispatchers.IO) {
                db.dailyWinDao().getWinForDate(dateIso) to db.dailyWinDao().getWinsForMonth(monthPrefix)
            }
            b.etWinInput.setText(todayWin?.text.orEmpty())
            val filledDays = monthWins.mapNotNull {
                runCatching { LocalDate.parse(it.dateIso).dayOfMonth }.getOrNull()
            }.toSet()
            b.monthDots.setData(ym, filledDays, selectedDate.dayOfMonth)
            loadWinList(b.etWinSearch.text.toString().trim())
        }
    }

    private fun loadWinList(query: String) {
        lifecycleScope.launch {
            val wins = withContext(Dispatchers.IO) {
                if (query.isEmpty()) db.dailyWinDao().getAllWins().take(60)
                else db.dailyWinDao().searchWins(query)
            }
            winAdapter.submit(wins)
        }
    }

    // ================= BACKUP & SAFETY =================

    private fun setupSafetyScreen() {
        b.tvVersionInfo.text = "v${BuildConfig.VERSION_NAME} • Build ${BuildConfig.VERSION_CODE} • Room SQLite v1"

        b.switchDarkMode.isChecked = prefs.themeMode != PrefsStore.THEME_LIGHT
        b.switchDarkMode.setOnCheckedChangeListener { _, isDark ->
            val newMode = if (isDark) PrefsStore.THEME_DARK else PrefsStore.THEME_LIGHT
            if (prefs.themeMode != newMode) {
                prefs.themeMode = newMode
                applyThemeMode(newMode)
            }
        }

        b.switchAppLock.isChecked = prefs.appLockEnabled
        b.switchAppLock.setOnCheckedChangeListener { _, enabled ->
            if (enabled) {
                val bm = BiometricManager.from(this)
                val canAuth = bm.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
                if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
                    b.switchAppLock.isChecked = false
                    toast("Set a device PIN, pattern, or biometric in Android Settings first.")
                    return@setOnCheckedChangeListener
                }
            }
            prefs.appLockEnabled = enabled
        }

        b.btnExportJson.setOnClickListener {
            exportJsonLauncher.launch("habit-focus-2027-backup-${LocalDate.now()}.json")
        }
        b.btnImportJson.setOnClickListener {
            importJsonLauncher.launch(arrayOf("application/json", "text/plain"))
        }
        b.btnExportCsv.setOnClickListener {
            exportCsvLauncher.launch("habit-focus-2027-history-${LocalDate.now()}.csv")
        }
        b.btnDeleteAll.setOnClickListener { confirmDeleteAllStep1() }
    }

    private fun loadStorageStats() {
        lifecycleScope.launch {
            val stats = withContext(Dispatchers.IO) {
                val habits = db.habitDao().getAllHabits().size
                val logs = db.completionLogDao().getAllLogs().size
                val sessions = db.focusSessionDao().getAllSessions().size
                val wins = db.dailyWinDao().getAllWins().size
                val dbFile = getDatabasePath(AppDatabase.DB_NAME)
                val kb = if (dbFile.exists()) (dbFile.length() / 1024L).coerceAtLeast(1L) else 0L
                "Local SQLite: ${kb} KB • $habits habits • $logs logs • $sessions focus • $wins wins"
            }
            b.tvStorageStats.text = stats
        }
    }

    private fun confirmImport(payload: BackupSecurity.BackupPayload) {
        AlertDialog.Builder(this)
            .setTitle("Import Backup")
            .setMessage("Validated ${payload.habits.size} habits, ${payload.logs.size} logs, ${payload.sessions.size} focus sessions, and ${payload.wins.size} wins. Replace current local data?")
            .setPositiveButton("Replace") { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        db.clearAllLocalData()
                        for (h in payload.habits) db.habitDao().upsertHabit(h)
                        for (l in payload.logs) db.completionLogDao().appendLog(l)
                        for (s in payload.sessions) db.focusSessionDao().insertSession(s)
                        for (w in payload.wins) db.dailyWinDao().upsertWin(w)
                    }
                    toast("Backup restored.")
                    refreshAll()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmDeleteAllStep1() {
        AlertDialog.Builder(this)
            .setTitle("Delete All Local Data?")
            .setMessage("This permanently erases all habits, completion logs, focus sessions, and daily wins from this device. Export a backup first if needed.")
            .setPositiveButton("Continue") { _, _ -> confirmDeleteAllStep2() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmDeleteAllStep2() {
        AlertDialog.Builder(this)
            .setTitle("Final Confirmation")
            .setMessage("Are you sure? This cannot be undone.")
            .setPositiveButton("Delete Everything") { _, _ ->
                lifecycleScope.launch {
                    val existing = withContext(Dispatchers.IO) { db.habitDao().getAllHabits() }
                    for (h in existing) ReminderScheduler.cancelHabitReminder(this@MainActivity, h.id)
                    withContext(Dispatchers.IO) { db.clearAllLocalData() }
                    timerState = TimerCalculator.TimerState()
                    prefs.saveTimerState(timerState)
                    toast("All local data deleted.")
                    refreshAll()
                }
            }
            .setNegativeButton("Keep Data", null)
            .show()
    }

    private fun promptAppLock(onSuccess: () -> Unit, onCancel: () -> Unit) {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onCancel()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Habit & Focus 2027")
            .setSubtitle("Unlock your local-only journal")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        prompt.authenticate(info)
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
