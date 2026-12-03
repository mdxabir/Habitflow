package com.habitflow.app.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.habitflow.app.data.local.entity.ETCBookEntity
import com.habitflow.app.data.local.entity.ETCReadingLogEntity
import com.habitflow.app.data.local.entity.HabitEntity
import com.habitflow.app.data.local.entity.HabitLogEntity
import com.habitflow.app.data.local.entity.HadithRecordEntity
import com.habitflow.app.data.local.entity.JournalEntity
import com.habitflow.app.data.local.entity.QuranRecordEntity
import com.habitflow.app.data.local.entity.ReminderEntity
import com.habitflow.app.data.local.entity.ReminderType
import com.habitflow.app.data.local.entity.SLYBookEntity
import com.habitflow.app.data.local.entity.SLYReadingLogEntity
import com.habitflow.app.data.local.entity.SalahLogEntity
import com.habitflow.app.data.local.entity.SalahPrayer
import com.habitflow.app.data.local.entity.TESRecordEntity
import com.habitflow.app.data.preferences.NotificationSoundMode
import com.habitflow.app.data.preferences.ThemeMode
import com.habitflow.app.data.preferences.UserPreferences
import com.habitflow.app.data.repository.HabitFlowRepository
import com.habitflow.app.util.AnalyticsCalculator
import com.habitflow.app.util.CountAnalytics
import com.habitflow.app.util.DateUtils
import com.habitflow.app.util.HabitStats
import com.habitflow.app.util.NotificationToneManager
import com.habitflow.app.util.OBSAnalytics
import com.habitflow.app.util.SalahAnalytics
import com.habitflow.app.util.TESAnalytics
import com.habitflow.app.worker.ChannelHealthStatus
import com.habitflow.app.worker.ReminderNotificationHelper
import com.habitflow.app.worker.ReminderScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ReminderDiagnosticsState(
    val notificationPermissionGranted: Boolean = false,
    val appNotificationsEnabled: Boolean = false,
    val exactAlarmsAllowed: Boolean = false,
    val scheduledReminderCount: Int = 0,
    val channelStatuses: Map<String, ChannelHealthStatus> = emptyMap(),
    val lastTestNotificationStatus: String = "No test notification sent yet",
    val isImportingTone: Boolean = false
)

data class HabitFlowUiState(
    val preferences: UserPreferences = UserPreferences(),
    val habits: List<HabitEntity> = emptyList(),
    val habitLogs: List<HabitLogEntity> = emptyList(),
    val habitStats: List<HabitStats> = emptyList(),
    val tesRecords: List<TESRecordEntity> = emptyList(),
    val tesAnalytics: TESAnalytics = TESAnalytics(0, 0, 0, 0, emptyList()),
    val slyBooks: List<SLYBookEntity> = emptyList(),
    val slyLogs: List<SLYReadingLogEntity> = emptyList(),
    val etcBooks: List<ETCBookEntity> = emptyList(),
    val etcLogs: List<ETCReadingLogEntity> = emptyList(),
    val obsAnalytics: OBSAnalytics = AnalyticsCalculator.calculateOBSAnalytics(emptyList(), emptyList()),
    val quranRecords: List<QuranRecordEntity> = emptyList(),
    val quranAnalytics: CountAnalytics = CountAnalytics(0, 0, 0, 0),
    val hadithRecords: List<HadithRecordEntity> = emptyList(),
    val hadithAnalytics: CountAnalytics = CountAnalytics(0, 0, 0, 0),
    val salahLogs: List<SalahLogEntity> = emptyList(),
    val salahAnalytics: SalahAnalytics = SalahAnalytics(0, 0, 0, 0, 0, 0, 0, 0),
    val journalEntries: List<JournalEntity> = emptyList(),
    val reminders: List<ReminderEntity> = emptyList(),
    val isLoaded: Boolean = false
)

private data class StudySlice(
    val tes: List<TESRecordEntity>,
    val slyBooks: List<SLYBookEntity>,
    val slyLogs: List<SLYReadingLogEntity>,
    val etcBooks: List<ETCBookEntity>,
    val etcLogs: List<ETCReadingLogEntity>
)

private data class SeiAndSalahSlice(
    val quran: List<QuranRecordEntity>,
    val hadith: List<HadithRecordEntity>,
    val salah: List<SalahLogEntity>,
    val journals: List<JournalEntity>,
    val reminders: List<ReminderEntity>
)

class HabitFlowViewModel(
    private val repository: HabitFlowRepository,
    private val reminderScheduler: ReminderScheduler
) : ViewModel() {

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _reminderDiagnostics = MutableStateFlow(ReminderDiagnosticsState())
    val reminderDiagnostics: StateFlow<ReminderDiagnosticsState> = _reminderDiagnostics.asStateFlow()

    private val studySliceFlow = combine(
        repository.tesRecordsFlow,
        repository.slyBooksFlow,
        repository.slyLogsFlow,
        repository.etcBooksFlow,
        repository.etcLogsFlow
    ) { tes, slyB, slyL, etcB, etcL ->
        StudySlice(tes, slyB, slyL, etcB, etcL)
    }

    private val seiAndSalahSliceFlow = combine(
        repository.quranRecordsFlow,
        repository.hadithRecordsFlow,
        repository.salahLogsFlow,
        repository.journalEntriesFlow,
        repository.remindersFlow
    ) { quran, hadith, salah, journals, reminders ->
        SeiAndSalahSlice(quran, hadith, salah, journals, reminders)
    }

    val uiState: StateFlow<HabitFlowUiState> = combine(
        repository.preferencesFlow,
        repository.habitsFlow,
        repository.habitLogsFlow,
        studySliceFlow,
        seiAndSalahSliceFlow
    ) { prefs, habits, habitLogs, study, seiSalah ->
        val logsByHabit = habitLogs.groupBy { it.habitId }
        val stats = habits.map { habit ->
            AnalyticsCalculator.calculateHabitStats(
                habit = habit,
                allLogsForHabit = logsByHabit[habit.id].orEmpty(),
                firstDayOfWeek = prefs.firstDayOfWeek
            )
        }
        val tesAnalytics = AnalyticsCalculator.calculateTESAnalytics(
            records = study.tes,
            firstDayOfWeek = prefs.firstDayOfWeek
        )
        val obsAnalytics = AnalyticsCalculator.calculateOBSAnalytics(
            slyBooks = study.slyBooks,
            etcBooks = study.etcBooks
        )
        val quranAnalytics = AnalyticsCalculator.calculateQuranAnalytics(
            records = seiSalah.quran,
            firstDayOfWeek = prefs.firstDayOfWeek
        )
        val hadithAnalytics = AnalyticsCalculator.calculateHadithAnalytics(
            records = seiSalah.hadith,
            firstDayOfWeek = prefs.firstDayOfWeek
        )
        val salahAnalytics = AnalyticsCalculator.calculateSalahAnalytics(
            logs = seiSalah.salah,
            firstDayOfWeek = prefs.firstDayOfWeek
        )

        HabitFlowUiState(
            preferences = prefs,
            habits = habits,
            habitLogs = habitLogs,
            habitStats = stats,
            tesRecords = study.tes,
            tesAnalytics = tesAnalytics,
            slyBooks = study.slyBooks,
            slyLogs = study.slyLogs,
            etcBooks = study.etcBooks,
            etcLogs = study.etcLogs,
            obsAnalytics = obsAnalytics,
            quranRecords = seiSalah.quran,
            quranAnalytics = quranAnalytics,
            hadithRecords = seiSalah.hadith,
            hadithAnalytics = hadithAnalytics,
            salahLogs = seiSalah.salah,
            salahAnalytics = salahAnalytics,
            journalEntries = seiSalah.journals,
            reminders = seiSalah.reminders,
            isLoaded = true
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HabitFlowUiState()
    )

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    private fun postMessage(msg: String) {
        _statusMessage.value = msg
    }

    // --- Habits ---
    fun saveHabit(
        habit: HabitEntity,
        withReminder: Boolean = false,
        reminderHour: Int = 8,
        reminderMinute: Int = 0,
        reminderDays: String = "1,2,3,4,5,6,7",
        reminderMessage: String = ""
    ) {
        viewModelScope.launch {
            val savedId = repository.saveHabit(habit)
            if (withReminder) {
                val msg = reminderMessage.trim().ifEmpty {
                    "Time to complete your ${habit.name} habit."
                }
                val remId = repository.saveReminder(
                    ReminderEntity(
                        type = ReminderType.HABIT,
                        subType = habit.category,
                        referenceId = savedId,
                        title = "Habit Reminder",
                        message = msg,
                        hour = reminderHour,
                        minute = reminderMinute,
                        selectedDays = reminderDays,
                        enabled = true
                    )
                )
                val prefs = repository.getPreferencesSnapshot()
                repository.getReminderById(remId)?.let {
                    reminderScheduler.scheduleReminder(it, prefs.masterNotificationsEnabled)
                }
            }
            postMessage(if (habit.id == 0L) "Habit added" else "Habit updated")
        }
    }

    fun deleteHabit(habitId: Long) {
        viewModelScope.launch {
            val all = repository.getAllRemindersSync().filter {
                it.type == ReminderType.HABIT && it.referenceId == habitId
            }
            all.forEach { reminderScheduler.cancelReminder(it.id) }
            repository.deleteHabit(habitId)
            postMessage("Habit deleted")
        }
    }

    fun toggleHabitCompletion(
        habitId: Long,
        date: String,
        completed: Boolean,
        actualValue: Int? = null,
        note: String = ""
    ) {
        viewModelScope.launch {
            repository.toggleHabitCompletion(habitId, date, completed, actualValue, note)
        }
    }

    // --- Study: TES ---
    fun saveTESRecord(
        subjectName: String,
        chapterTopic: String,
        date: String,
        hours: Int,
        minutes: Int,
        notes: String
    ) {
        if (subjectName.isBlank() || (hours <= 0 && minutes <= 0)) return
        viewModelScope.launch {
            repository.saveTESRecord(
                TESRecordEntity(
                    subjectName = subjectName.trim(),
                    chapterTopic = chapterTopic.trim(),
                    date = date,
                    durationHours = hours.coerceAtLeast(0),
                    durationMinutes = minutes.coerceAtLeast(0),
                    totalMinutes = hours.coerceAtLeast(0) * 60 + minutes.coerceAtLeast(0),
                    notes = notes.trim()
                )
            )
            postMessage("Study session recorded")
        }
    }

    fun deleteTESRecord(record: TESRecordEntity) {
        viewModelScope.launch {
            repository.deleteTESRecord(record)
            postMessage("Study record removed")
        }
    }

    // --- Study: OBS SLY ---
    fun saveSLYBook(bookName: String, totalPages: Int?, existingId: Long = 0L) {
        if (bookName.isBlank()) return
        viewModelScope.launch {
            val existing = uiState.value.slyBooks.firstOrNull { it.id == existingId }
            val entity = existing?.copy(
                bookName = bookName.trim(),
                totalPages = totalPages?.takeIf { it > 0 }
            ) ?: SLYBookEntity(
                bookName = bookName.trim(),
                totalPages = totalPages?.takeIf { it > 0 }
            )
            repository.saveSLYBook(entity)
            postMessage(if (existingId == 0L) "Syllabus book added" else "Syllabus book updated")
        }
    }

    fun deleteSLYBook(book: SLYBookEntity) {
        viewModelScope.launch {
            repository.deleteSLYBook(book)
            postMessage("Syllabus book removed")
        }
    }

    fun addSLYReadingLog(
        bookId: Long,
        date: String,
        pagesRead: Int,
        chapterTopic: String,
        notes: String
    ) {
        if (pagesRead <= 0) return
        viewModelScope.launch {
            repository.addSLYReadingLog(
                SLYReadingLogEntity(
                    bookId = bookId,
                    date = date,
                    pagesRead = pagesRead,
                    chapterTopic = chapterTopic.trim(),
                    notes = notes.trim()
                )
            )
            postMessage("SLY reading logged (+$pagesRead pages)")
        }
    }

    fun deleteSLYReadingLog(log: SLYReadingLogEntity) {
        viewModelScope.launch {
            repository.deleteSLYReadingLog(log)
        }
    }

    fun markSLYBookCompleted(bookId: Long) {
        viewModelScope.launch {
            repository.markSLYBookCompleted(bookId, DateUtils.todayIso())
            postMessage("SLY book marked completed")
        }
    }

    fun reopenSLYBook(bookId: Long) {
        viewModelScope.launch {
            repository.reopenSLYBook(bookId)
            postMessage("SLY book reopened")
        }
    }

    // --- Study: OBS ETC ---
    fun saveETCBook(bookName: String, totalPages: Int?, existingId: Long = 0L) {
        if (bookName.isBlank()) return
        viewModelScope.launch {
            val existing = uiState.value.etcBooks.firstOrNull { it.id == existingId }
            val entity = existing?.copy(
                bookName = bookName.trim(),
                totalPages = totalPages?.takeIf { it > 0 }
            ) ?: ETCBookEntity(
                bookName = bookName.trim(),
                totalPages = totalPages?.takeIf { it > 0 }
            )
            repository.saveETCBook(entity)
            postMessage(if (existingId == 0L) "Book added to Other" else "Book updated")
        }
    }

    fun deleteETCBook(book: ETCBookEntity) {
        viewModelScope.launch {
            repository.deleteETCBook(book)
            postMessage("Book removed")
        }
    }

    fun addETCReadingLog(
        bookId: Long,
        date: String,
        pagesRead: Int,
        chapterTopic: String,
        notes: String
    ) {
        if (pagesRead <= 0) return
        viewModelScope.launch {
            repository.addETCReadingLog(
                ETCReadingLogEntity(
                    bookId = bookId,
                    date = date,
                    pagesRead = pagesRead,
                    chapterTopic = chapterTopic.trim(),
                    notes = notes.trim()
                )
            )
            postMessage("ETC reading logged (+$pagesRead pages)")
        }
    }

    fun deleteETCReadingLog(log: ETCReadingLogEntity) {
        viewModelScope.launch {
            repository.deleteETCReadingLog(log)
        }
    }

    fun markETCBookCompleted(bookId: Long) {
        viewModelScope.launch {
            repository.markETCBookCompleted(bookId, DateUtils.todayIso())
            postMessage("ETC book marked completed")
        }
    }

    fun reopenETCBook(bookId: Long) {
        viewModelScope.launch {
            repository.reopenETCBook(bookId)
            postMessage("ETC book reopened")
        }
    }

    // --- Study: SEI (Quran & Hadith) ---
    fun saveQuranRecord(
        date: String,
        surahName: String,
        startingAyat: Int?,
        endingAyat: Int?,
        manualTotal: Int?,
        notes: String
    ) {
        val total = AnalyticsCalculator.calculateQuranAyatCount(startingAyat, endingAyat, manualTotal)
        if (surahName.isBlank() || total <= 0) return
        viewModelScope.launch {
            repository.saveQuranRecord(
                QuranRecordEntity(
                    date = date,
                    surahName = surahName.trim(),
                    startingAyat = startingAyat,
                    endingAyat = endingAyat,
                    totalAyat = total,
                    notes = notes.trim()
                )
            )
            postMessage("Quran recitation recorded ($total Ayat)")
        }
    }

    fun deleteQuranRecord(record: QuranRecordEntity) {
        viewModelScope.launch {
            repository.deleteQuranRecord(record)
            postMessage("Quran record deleted")
        }
    }

    fun saveHadithRecord(
        date: String,
        bookName: String,
        chapterTopic: String,
        hadithCount: Int,
        notes: String
    ) {
        if (bookName.isBlank() || hadithCount <= 0) return
        viewModelScope.launch {
            repository.saveHadithRecord(
                HadithRecordEntity(
                    date = date,
                    bookName = bookName.trim(),
                    chapterTopic = chapterTopic.trim(),
                    hadithCount = hadithCount,
                    notes = notes.trim()
                )
            )
            postMessage("Hadith study recorded ($hadithCount Hadith)")
        }
    }

    fun deleteHadithRecord(record: HadithRecordEntity) {
        viewModelScope.launch {
            repository.deleteHadithRecord(record)
            postMessage("Hadith record deleted")
        }
    }

    // --- Salah ---
    fun saveSalahStatus(date: String, prayer: SalahPrayer, statusKey: String, note: String) {
        viewModelScope.launch {
            repository.saveSalahStatus(date, prayer.key, statusKey, note)
            postMessage("${prayer.displayName} updated")
        }
    }

    fun clearSalahStatus(date: String, prayer: SalahPrayer) {
        viewModelScope.launch {
            repository.clearSalahStatus(date, prayer.key)
            postMessage("${prayer.displayName} cleared")
        }
    }

    // --- Journal ---
    fun saveJournalEntry(entry: JournalEntity) {
        viewModelScope.launch {
            repository.saveJournalEntry(entry)
            postMessage("Journal saved")
        }
    }

    fun deleteJournalEntry(entry: JournalEntity) {
        viewModelScope.launch {
            repository.deleteJournalEntry(entry)
            postMessage("Journal entry deleted")
        }
    }

    // --- Notifications & Reminders ---
    fun refreshReminderDiagnostics(context: Context) {
        viewModelScope.launch {
            val prefs = repository.getPreferencesSnapshot()
            val reminders = repository.getAllRemindersSync()
            val permGranted = ReminderNotificationHelper.hasNotificationPermission(context)
            val appNotifsEnabled = ReminderNotificationHelper.areAppNotificationsEnabled(context)
            val exactAllowed = reminderScheduler.canScheduleExactAlarms()
            val statuses = prefs.notificationSounds.allCategories().associate { config ->
                config.category to ReminderNotificationHelper.inspectChannelStatus(context, config)
            }
            val scheduledCount = if (prefs.masterNotificationsEnabled && permGranted) {
                reminderScheduler.countVerifiablyScheduledReminders(reminders)
            } else {
                0
            }
            _reminderDiagnostics.value = _reminderDiagnostics.value.copy(
                notificationPermissionGranted = permGranted,
                appNotificationsEnabled = appNotifsEnabled,
                exactAlarmsAllowed = exactAllowed,
                scheduledReminderCount = scheduledCount,
                channelStatuses = statuses
            )
        }
    }

    fun setMasterNotificationsEnabled(enabled: Boolean, context: Context? = null) {
        viewModelScope.launch {
            if (enabled && context != null && !ReminderNotificationHelper.hasNotificationPermission(context)) {
                repository.updateMasterNotifications(false)
                postMessage("Notification permission is required to activate reminders")
                refreshReminderDiagnostics(context)
                return@launch
            }
            repository.updateMasterNotifications(enabled)
            val reminders = repository.getAllRemindersSync()
            if (enabled) {
                val prefs = repository.getPreferencesSnapshot()
                if (context != null) {
                    ReminderNotificationHelper.createNotificationChannels(context, prefs.notificationSounds)
                }
                reminderScheduler.rescheduleAll(reminders, masterEnabled = true)
                val enabledCount = reminders.count { it.enabled }
                postMessage(
                    if (enabledCount > 0) "Reminders active ($enabledCount scheduled)"
                    else "Master reminders enabled — add or turn on a reminder below"
                )
            } else {
                reminderScheduler.cancelAllReminders(reminders)
                postMessage("All reminders paused")
            }
            if (context != null) {
                refreshReminderDiagnostics(context)
            }
        }
    }

    fun markNotificationPermissionPrompted() {
        viewModelScope.launch {
            repository.markNotificationPermissionPrompted()
        }
    }

    fun saveReminder(reminder: ReminderEntity, context: Context? = null) {
        viewModelScope.launch {
            val id = repository.saveReminder(reminder)
            val saved = repository.getReminderById(id) ?: return@launch
            val prefs = repository.getPreferencesSnapshot()
            val canDeliver = context == null || ReminderNotificationHelper.hasNotificationPermission(context)
            if (prefs.masterNotificationsEnabled && saved.enabled && canDeliver) {
                if (context != null) {
                    ReminderNotificationHelper.ensureChannelForCategory(
                        context = context,
                        config = prefs.notificationSounds.forCategory(saved.type),
                        cleanupOldChannels = false
                    )
                }
                reminderScheduler.scheduleReminder(saved, masterEnabled = true)
                postMessage("Reminder saved and scheduled")
            } else {
                reminderScheduler.cancelReminder(saved.id, cancelDisplayedNotification = false)
                postMessage(
                    when {
                        !saved.enabled -> "Reminder saved (currently off)"
                        !prefs.masterNotificationsEnabled -> "Reminder saved — turn on Master Reminders to schedule"
                        else -> "Reminder saved — grant notification permission to schedule"
                    }
                )
            }
            if (context != null) {
                refreshReminderDiagnostics(context)
            }
        }
    }

    fun toggleReminder(reminder: ReminderEntity, enabled: Boolean, context: Context? = null) {
        viewModelScope.launch {
            val updated = reminder.copy(enabled = enabled)
            repository.saveReminder(updated)
            val prefs = repository.getPreferencesSnapshot()
            val canDeliver = context == null || ReminderNotificationHelper.hasNotificationPermission(context)
            if (prefs.masterNotificationsEnabled && enabled && canDeliver) {
                reminderScheduler.scheduleReminder(updated, masterEnabled = true)
            } else {
                reminderScheduler.cancelReminder(updated.id, cancelDisplayedNotification = false)
            }
            if (context != null) {
                refreshReminderDiagnostics(context)
            }
        }
    }

    fun deleteReminder(id: Long, context: Context? = null) {
        viewModelScope.launch {
            reminderScheduler.cancelReminder(id, cancelDisplayedNotification = true)
            repository.deleteReminder(id)
            postMessage("Reminder deleted")
            if (context != null) {
                refreshReminderDiagnostics(context)
            }
        }
    }

    fun selectCustomToneFromUri(context: Context, category: String, uri: Uri) {
        viewModelScope.launch {
            _reminderDiagnostics.value = _reminderDiagnostics.value.copy(isImportingTone = true)
            try {
                val prefs = repository.getPreferencesSnapshot()
                val current = prefs.notificationSounds.forCategory(category)
                val nextVersion = current.channelVersion + 1

                val importResult = NotificationToneManager.importToneFromUri(
                    context = context,
                    category = category,
                    uri = uri,
                    version = nextVersion,
                    previousLocalPath = current.customLocalPath
                )

                importResult.onSuccess { imported ->
                    val updatedConfig = current.copy(
                        mode = NotificationSoundMode.CUSTOM,
                        customFileName = imported.displayName,
                        customLocalPath = imported.localFilePath,
                        customSourceUri = imported.sourceUri,
                        durationMillis = imported.durationMillis,
                        channelVersion = nextVersion
                    )
                    repository.saveCategorySoundConfig(updatedConfig)
                    ReminderNotificationHelper.ensureChannelForCategory(
                        context = context,
                        config = updatedConfig,
                        cleanupOldChannels = true
                    )
                    postMessage("Custom tone saved for ${ReminderNotificationHelper.categoryDisplayName(category)}: ${imported.displayName}")
                    refreshReminderDiagnostics(context)
                }.onFailure { err ->
                    postMessage(err.message ?: "Could not import selected audio file")
                }
            } finally {
                _reminderDiagnostics.value = _reminderDiagnostics.value.copy(isImportingTone = false)
            }
        }
    }

    fun setCategorySoundMode(context: Context, category: String, mode: NotificationSoundMode) {
        viewModelScope.launch {
            val prefs = repository.getPreferencesSnapshot()
            val current = prefs.notificationSounds.forCategory(category)
            if (current.mode == mode) return@launch

            if (mode == NotificationSoundMode.CUSTOM &&
                !NotificationToneManager.isLocalToneReadable(current.customLocalPath)
            ) {
                postMessage("Choose a custom MP3 file first for ${ReminderNotificationHelper.categoryDisplayName(category)}")
                return@launch
            }

            val nextVersion = current.channelVersion + 1
            val updated = current.copy(
                mode = mode,
                channelVersion = nextVersion
            )
            repository.saveCategorySoundConfig(updated)
            ReminderNotificationHelper.ensureChannelForCategory(
                context = context,
                config = updated,
                cleanupOldChannels = true
            )
            postMessage("${ReminderNotificationHelper.categoryDisplayName(category)} sound set to ${mode.label}")
            refreshReminderDiagnostics(context)
        }
    }

    fun removeCustomTone(context: Context, category: String) {
        viewModelScope.launch {
            val prefs = repository.getPreferencesSnapshot()
            val current = prefs.notificationSounds.forCategory(category)
            NotificationToneManager.deleteManagedFileSafely(context, current.customLocalPath)

            val shouldBumpChannel = current.mode == NotificationSoundMode.CUSTOM
            val updated = current.copy(
                mode = if (current.mode == NotificationSoundMode.CUSTOM) NotificationSoundMode.DEFAULT else current.mode,
                customFileName = null,
                customLocalPath = null,
                customSourceUri = null,
                durationMillis = null,
                channelVersion = if (shouldBumpChannel) current.channelVersion + 1 else current.channelVersion
            )
            repository.saveCategorySoundConfig(updated)
            ReminderNotificationHelper.ensureChannelForCategory(
                context = context,
                config = updated,
                cleanupOldChannels = true
            )
            postMessage("Custom tone removed for ${ReminderNotificationHelper.categoryDisplayName(category)}")
            refreshReminderDiagnostics(context)
        }
    }

    fun restoreDefaultTone(context: Context, category: String) {
        viewModelScope.launch {
            val prefs = repository.getPreferencesSnapshot()
            val current = prefs.notificationSounds.forCategory(category)
            if (current.mode == NotificationSoundMode.DEFAULT) {
                postMessage("${ReminderNotificationHelper.categoryDisplayName(category)} is already using the default Android tone")
                return@launch
            }
            val updated = current.copy(
                mode = NotificationSoundMode.DEFAULT,
                channelVersion = current.channelVersion + 1
            )
            repository.saveCategorySoundConfig(updated)
            ReminderNotificationHelper.ensureChannelForCategory(
                context = context,
                config = updated,
                cleanupOldChannels = true
            )
            postMessage("Restored default Android sound for ${ReminderNotificationHelper.categoryDisplayName(category)}")
            refreshReminderDiagnostics(context)
        }
    }

    fun sendTestNotification(context: Context, category: String) {
        viewModelScope.launch {
            val prefs = repository.getPreferencesSnapshot()
            val config = prefs.notificationSounds.forCategory(category)
            val result = ReminderNotificationHelper.sendTestNotification(context, category, config)
            _reminderDiagnostics.value = _reminderDiagnostics.value.copy(
                lastTestNotificationStatus = result.statusText
            )
            postMessage(result.statusText)
            refreshReminderDiagnostics(context)
        }
    }

    fun canScheduleExactAlarms(): Boolean = reminderScheduler.canScheduleExactAlarms()

    // --- Settings ---
    fun updateProfileName(name: String) {
        viewModelScope.launch {
            repository.updateProfileName(name)
            postMessage("Profile updated")
        }
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.updateThemeMode(mode) }
    }

    fun updateHapticFeedback(enabled: Boolean) {
        viewModelScope.launch { repository.updateHapticFeedback(enabled) }
    }

    fun updateStudyGoals(dailyMinutes: Int, weeklyMinutes: Int) {
        viewModelScope.launch {
            repository.updateStudyGoals(dailyMinutes, weeklyMinutes)
            postMessage("Study goals updated")
        }
    }

    fun updateFirstDayOfWeek(dayOfWeek: Int) {
        viewModelScope.launch { repository.updateFirstDayOfWeek(dayOfWeek) }
    }

    // --- Backup / Restore / Export / Clear ---
    suspend fun generateBackupJson(): String = repository.exportBackupJson()

    suspend fun generateStudyCsv(): String = repository.exportStudyCsv()

    fun restoreBackupJson(json: String) {
        viewModelScope.launch {
            runCatching {
                repository.restoreFromBackupJson(json)
                val prefs = repository.getPreferencesSnapshot()
                val reminders = repository.getAllRemindersSync()
                reminderScheduler.rescheduleAll(reminders, prefs.masterNotificationsEnabled)
            }.onSuccess {
                postMessage("Backup restored successfully")
            }.onFailure { err ->
                postMessage("Restore failed: ${err.message ?: "Invalid JSON"}")
            }
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            val reminders = repository.getAllRemindersSync()
            reminderScheduler.cancelAllReminders(reminders)
            repository.clearAllData()
            postMessage("All data cleared")
        }
    }

    class Factory(
        private val repository: HabitFlowRepository,
        private val reminderScheduler: ReminderScheduler
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HabitFlowViewModel(repository, reminderScheduler) as T
        }
    }
}
