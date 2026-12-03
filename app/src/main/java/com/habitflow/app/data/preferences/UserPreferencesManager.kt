package com.habitflow.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.habitflow.app.data.local.entity.ReminderType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.habitFlowDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "habitflow_preferences"
)

enum class ThemeMode(val key: String, val label: String) {
    DARK("DARK", "Dark"),
    LIGHT("LIGHT", "Light"),
    SYSTEM("SYSTEM", "System");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: DARK
    }
}

enum class NotificationSoundMode(val key: String, val label: String) {
    DEFAULT("DEFAULT", "Default"),
    CUSTOM("CUSTOM", "Custom MP3"),
    SILENT("SILENT", "Silent");

    companion object {
        fun fromKey(key: String?): NotificationSoundMode =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: DEFAULT
    }
}

data class CategorySoundConfig(
    val category: String,
    val mode: NotificationSoundMode = NotificationSoundMode.DEFAULT,
    val customFileName: String? = null,
    val customLocalPath: String? = null,
    val customSourceUri: String? = null,
    val durationMillis: Long? = null,
    val channelVersion: Int = 1
) {
    fun displaySummary(): String = when (mode) {
        NotificationSoundMode.DEFAULT -> "Default Android Sound"
        NotificationSoundMode.SILENT -> "Silent"
        NotificationSoundMode.CUSTOM -> customFileName?.takeIf { it.isNotBlank() } ?: "Custom Audio"
    }
}

data class NotificationSoundPreferences(
    val habit: CategorySoundConfig = CategorySoundConfig(ReminderType.HABIT),
    val study: CategorySoundConfig = CategorySoundConfig(ReminderType.STUDY),
    val salah: CategorySoundConfig = CategorySoundConfig(ReminderType.SALAH),
    val custom: CategorySoundConfig = CategorySoundConfig(ReminderType.CUSTOM)
) {
    fun forCategory(type: String): CategorySoundConfig = when (type) {
        ReminderType.HABIT -> habit
        ReminderType.STUDY -> study
        ReminderType.SALAH -> salah
        else -> custom
    }

    fun allCategories(): List<CategorySoundConfig> = listOf(habit, study, salah, custom)
}

data class UserPreferences(
    val profileName: String = "Learner",
    val themeMode: ThemeMode = ThemeMode.DARK,
    val hapticFeedbackEnabled: Boolean = true,
    val masterNotificationsEnabled: Boolean = false,
    val notificationPermissionPrompted: Boolean = false,
    val dailyStudyGoalMinutes: Int = 120,
    val weeklyStudyGoalMinutes: Int = 840,
    val firstDayOfWeek: Int = 1, // 1 = Monday, 6 = Saturday, 7 = Sunday
    // Fitness preferences
    val fitnessAutoRefreshEnabled: Boolean = true,
    val fitnessBackgroundRefreshEnabled: Boolean = false,
    val dailyStepGoal: Int = 8000,
    // Per-category notification sound preferences
    val notificationSounds: NotificationSoundPreferences = NotificationSoundPreferences()
)

class UserPreferencesManager(private val context: Context) {

    private class CategorySoundKeys(prefix: String) {
        val mode = stringPreferencesKey("sound_${prefix}_mode")
        val fileName = stringPreferencesKey("sound_${prefix}_file_name")
        val localPath = stringPreferencesKey("sound_${prefix}_local_path")
        val sourceUri = stringPreferencesKey("sound_${prefix}_source_uri")
        val durationMs = longPreferencesKey("sound_${prefix}_duration_ms")
        val channelVersion = intPreferencesKey("sound_${prefix}_channel_ver")
    }

    private object Keys {
        val PROFILE_NAME = stringPreferencesKey("profile_name")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HAPTIC_ENABLED = booleanPreferencesKey("haptic_enabled")
        val MASTER_NOTIFICATIONS = booleanPreferencesKey("master_notifications")
        val NOTIFICATION_PROMPTED = booleanPreferencesKey("notification_prompted")
        val DAILY_STUDY_GOAL_MIN = intPreferencesKey("daily_study_goal_min")
        val WEEKLY_STUDY_GOAL_MIN = intPreferencesKey("weekly_study_goal_min")
        val FIRST_DAY_OF_WEEK = intPreferencesKey("first_day_of_week")
        val FITNESS_AUTO_REFRESH = booleanPreferencesKey("fitness_auto_refresh")
        val FITNESS_BG_REFRESH = booleanPreferencesKey("fitness_bg_refresh")
        val DAILY_STEP_GOAL = intPreferencesKey("daily_step_goal")

        val SOUND_HABIT = CategorySoundKeys("habit")
        val SOUND_STUDY = CategorySoundKeys("study")
        val SOUND_SALAH = CategorySoundKeys("salah")
        val SOUND_CUSTOM = CategorySoundKeys("custom")

        fun soundKeysFor(category: String): CategorySoundKeys = when (category) {
            ReminderType.HABIT -> SOUND_HABIT
            ReminderType.STUDY -> SOUND_STUDY
            ReminderType.SALAH -> SOUND_SALAH
            else -> SOUND_CUSTOM
        }
    }

    private fun readCategorySound(
        prefs: Preferences,
        category: String,
        keys: CategorySoundKeys
    ): CategorySoundConfig {
        return CategorySoundConfig(
            category = category,
            mode = NotificationSoundMode.fromKey(prefs[keys.mode]),
            customFileName = prefs[keys.fileName],
            customLocalPath = prefs[keys.localPath],
            customSourceUri = prefs[keys.sourceUri],
            durationMillis = prefs[keys.durationMs],
            channelVersion = (prefs[keys.channelVersion] ?: 1).coerceAtLeast(1)
        )
    }

    val preferencesFlow: Flow<UserPreferences> = context.habitFlowDataStore.data.map { prefs ->
        UserPreferences(
            profileName = prefs[Keys.PROFILE_NAME] ?: "Learner",
            themeMode = ThemeMode.fromKey(prefs[Keys.THEME_MODE]),
            hapticFeedbackEnabled = prefs[Keys.HAPTIC_ENABLED] ?: true,
            masterNotificationsEnabled = prefs[Keys.MASTER_NOTIFICATIONS] ?: false,
            notificationPermissionPrompted = prefs[Keys.NOTIFICATION_PROMPTED] ?: false,
            dailyStudyGoalMinutes = prefs[Keys.DAILY_STUDY_GOAL_MIN] ?: 120,
            weeklyStudyGoalMinutes = prefs[Keys.WEEKLY_STUDY_GOAL_MIN] ?: 840,
            firstDayOfWeek = prefs[Keys.FIRST_DAY_OF_WEEK] ?: 1,
            fitnessAutoRefreshEnabled = prefs[Keys.FITNESS_AUTO_REFRESH] ?: true,
            fitnessBackgroundRefreshEnabled = prefs[Keys.FITNESS_BG_REFRESH] ?: false,
            dailyStepGoal = prefs[Keys.DAILY_STEP_GOAL] ?: 8000,
            notificationSounds = NotificationSoundPreferences(
                habit = readCategorySound(prefs, ReminderType.HABIT, Keys.SOUND_HABIT),
                study = readCategorySound(prefs, ReminderType.STUDY, Keys.SOUND_STUDY),
                salah = readCategorySound(prefs, ReminderType.SALAH, Keys.SOUND_SALAH),
                custom = readCategorySound(prefs, ReminderType.CUSTOM, Keys.SOUND_CUSTOM)
            )
        )
    }

    suspend fun getSnapshot(): UserPreferences = preferencesFlow.first()

    suspend fun updateProfileName(name: String) {
        context.habitFlowDataStore.edit { it[Keys.PROFILE_NAME] = name.trim().ifEmpty { "Learner" } }
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        context.habitFlowDataStore.edit { it[Keys.THEME_MODE] = mode.key }
    }

    suspend fun updateHapticFeedback(enabled: Boolean) {
        context.habitFlowDataStore.edit { it[Keys.HAPTIC_ENABLED] = enabled }
    }

    suspend fun updateMasterNotifications(enabled: Boolean) {
        context.habitFlowDataStore.edit { it[Keys.MASTER_NOTIFICATIONS] = enabled }
    }

    suspend fun markNotificationPermissionPrompted() {
        context.habitFlowDataStore.edit { it[Keys.NOTIFICATION_PROMPTED] = true }
    }

    suspend fun updateStudyGoals(dailyMinutes: Int, weeklyMinutes: Int) {
        context.habitFlowDataStore.edit {
            it[Keys.DAILY_STUDY_GOAL_MIN] = dailyMinutes.coerceAtLeast(15)
            it[Keys.WEEKLY_STUDY_GOAL_MIN] = weeklyMinutes.coerceAtLeast(60)
        }
    }

    suspend fun updateFirstDayOfWeek(dayOfWeek: Int) {
        context.habitFlowDataStore.edit { it[Keys.FIRST_DAY_OF_WEEK] = dayOfWeek }
    }

    suspend fun updateFitnessAutoRefresh(enabled: Boolean) {
        context.habitFlowDataStore.edit { it[Keys.FITNESS_AUTO_REFRESH] = enabled }
    }

    suspend fun updateFitnessBackgroundRefresh(enabled: Boolean) {
        context.habitFlowDataStore.edit { it[Keys.FITNESS_BG_REFRESH] = enabled }
    }

    suspend fun updateDailyStepGoal(steps: Int) {
        context.habitFlowDataStore.edit { it[Keys.DAILY_STEP_GOAL] = steps.coerceIn(1000, 100000) }
    }

    suspend fun saveCategorySoundConfig(config: CategorySoundConfig) {
        val keys = Keys.soundKeysFor(config.category)
        context.habitFlowDataStore.edit { prefs ->
            prefs[keys.mode] = config.mode.key
            prefs[keys.channelVersion] = config.channelVersion.coerceAtLeast(1)
            if (!config.customFileName.isNullOrBlank()) {
                prefs[keys.fileName] = config.customFileName
            } else {
                prefs.remove(keys.fileName)
            }
            if (!config.customLocalPath.isNullOrBlank()) {
                prefs[keys.localPath] = config.customLocalPath
            } else {
                prefs.remove(keys.localPath)
            }
            if (!config.customSourceUri.isNullOrBlank()) {
                prefs[keys.sourceUri] = config.customSourceUri
            } else {
                prefs.remove(keys.sourceUri)
            }
            if (config.durationMillis != null && config.durationMillis > 0L) {
                prefs[keys.durationMs] = config.durationMillis
            } else {
                prefs.remove(keys.durationMs)
            }
        }
    }

    suspend fun applyPreferences(prefs: UserPreferences) {
        context.habitFlowDataStore.edit {
            it[Keys.PROFILE_NAME] = prefs.profileName
            it[Keys.THEME_MODE] = prefs.themeMode.key
            it[Keys.HAPTIC_ENABLED] = prefs.hapticFeedbackEnabled
            it[Keys.MASTER_NOTIFICATIONS] = prefs.masterNotificationsEnabled
            it[Keys.DAILY_STUDY_GOAL_MIN] = prefs.dailyStudyGoalMinutes
            it[Keys.WEEKLY_STUDY_GOAL_MIN] = prefs.weeklyStudyGoalMinutes
            it[Keys.FIRST_DAY_OF_WEEK] = prefs.firstDayOfWeek
        }
    }

    suspend fun resetAll() {
        context.habitFlowDataStore.edit { it.clear() }
    }
}
