package com.habitflow.app.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.habitflow.app.data.local.entity.ReminderEntity
import com.habitflow.app.data.local.entity.ReminderType
import com.habitflow.app.data.preferences.CategorySoundConfig
import com.habitflow.app.data.preferences.NotificationSoundMode
import com.habitflow.app.data.preferences.NotificationSoundPreferences
import com.habitflow.app.util.NotificationToneManager

data class ChannelHealthStatus(
    val category: String,
    val channelId: String,
    val isBlockedInSystem: Boolean,
    val isMutedInSystem: Boolean,
    val missingCustomFile: Boolean
) {
    val hasWarning: Boolean
        get() = isBlockedInSystem || isMutedInSystem || missingCustomFile
}

data class TestNotificationResult(
    val delivered: Boolean,
    val statusText: String
)

object ReminderNotificationHelper {
    const val CHANNEL_HABIT = "habitflow_channel_habit"
    const val CHANNEL_STUDY = "habitflow_channel_study"
    const val CHANNEL_SALAH = "habitflow_channel_salah"
    const val CHANNEL_CUSTOM = "habitflow_channel_custom"

    const val EXTRA_TARGET_ROUTE = "habitflow_target_route"
    const val EXTRA_REMINDER_ID = "habitflow_reminder_id"

    private const val TEST_NOTIFICATION_BASE_ID = 9_100

    fun baseChannelIdForType(type: String): String = when (type) {
        ReminderType.HABIT -> CHANNEL_HABIT
        ReminderType.STUDY -> CHANNEL_STUDY
        ReminderType.SALAH -> CHANNEL_SALAH
        else -> CHANNEL_CUSTOM
    }

    /**
     * Legacy compatibility helper returning the default v1 channel ID for a category.
     */
    fun channelIdForType(type: String): String = baseChannelIdForType(type)

    /**
     * Returns the versioned notification channel ID for a category's sound configuration.
     * Android 8+ locks a channel's sound once created, so changing the sound creates a new
     * versioned channel ID while cleaning up older HabitFlow channels for the same category.
     */
    fun channelIdForConfig(config: CategorySoundConfig): String {
        val base = baseChannelIdForType(config.category)
        val version = config.channelVersion.coerceAtLeast(1)
        return if (version == 1 && config.mode == NotificationSoundMode.DEFAULT) {
            base
        } else {
            "${base}_v${version}"
        }
    }

    fun categoryDisplayName(type: String): String = when (type) {
        ReminderType.HABIT -> "Habit Reminders"
        ReminderType.STUDY -> "Study Reminders"
        ReminderType.SALAH -> "Salah Reminders"
        else -> "Custom Reminders"
    }

    private fun categoryDescription(context: Context, type: String): String = when (type) {
        ReminderType.HABIT -> context.getString(R.string.channel_habit_desc)
        ReminderType.STUDY -> context.getString(R.string.channel_study_desc)
        ReminderType.SALAH -> context.getString(R.string.channel_salah_desc)
        else -> context.getString(R.string.channel_custom_desc)
    }

    fun createNotificationChannels(
        context: Context,
        soundPrefs: NotificationSoundPreferences = NotificationSoundPreferences()
    ) {
        soundPrefs.allCategories().forEach { config ->
            ensureChannelForCategory(context, config, cleanupOldChannels = false)
        }
    }

    /**
     * Ensures the active versioned NotificationChannel exists with the configured sound URI,
     * grants SystemUI read permission to the FileProvider audio URI, and optionally removes
     * superseded HabitFlow channel IDs for the same category to avoid duplicate clutter.
     */
    fun ensureChannelForCategory(
        context: Context,
        config: CategorySoundConfig,
        cleanupOldChannels: Boolean = true
    ): String {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val activeChannelId = channelIdForConfig(config)
        val basePrefix = baseChannelIdForType(config.category)

        if (cleanupOldChannels) {
            runCatching {
                manager.notificationChannels
                    .filter { existing ->
                        existing.id != activeChannelId &&
                            (existing.id == basePrefix || existing.id.startsWith("${basePrefix}_v"))
                    }
                    .forEach { stale ->
                        manager.deleteNotificationChannel(stale.id)
                    }
            }
        }

        val soundUri: Uri? = when (config.mode) {
            NotificationSoundMode.SILENT -> null
            NotificationSoundMode.DEFAULT ->
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            NotificationSoundMode.CUSTOM -> {
                val managedUri = NotificationToneManager.getPlayableContentUri(
                    context = context,
                    localFilePath = config.customLocalPath
                )
                managedUri ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            }
        }

        // If channel already exists, just ensure URI permissions are fresh (Android locks channel sound)
        val existingChannel = manager.getNotificationChannel(activeChannelId)
        if (existingChannel != null) {
            if (config.mode == NotificationSoundMode.CUSTOM && soundUri != null) {
                NotificationToneManager.grantSystemNotificationReadPermission(context, soundUri)
            }
            return activeChannelId
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val importance = when (config.mode) {
            NotificationSoundMode.SILENT -> NotificationManager.IMPORTANCE_DEFAULT
            else -> NotificationManager.IMPORTANCE_HIGH
        }

        val channelName = categoryDisplayName(config.category)
        val channel = NotificationChannel(activeChannelId, channelName, importance).apply {
            description = categoryDescription(context, config.category)
            if (config.mode == NotificationSoundMode.SILENT) {
                setSound(null, null)
                enableVibration(false)
            } else {
                setSound(soundUri, audioAttributes)
                enableVibration(true)
            }
        }
        manager.createNotificationChannel(channel)
        return activeChannelId
    }

    /**
     * Inspects the real system NotificationChannel state to detect if the user blocked the channel
     * or manually silenced its sound in Android Settings.
     */
    fun inspectChannelStatus(context: Context, config: CategorySoundConfig): ChannelHealthStatus {
        val activeChannelId = ensureChannelForCategory(context, config, cleanupOldChannels = false)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = manager.getNotificationChannel(activeChannelId)

        val blocked = channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE
        val mutedInSystem = channel != null &&
            config.mode != NotificationSoundMode.SILENT &&
            (channel.sound == null || channel.importance <= NotificationManager.IMPORTANCE_LOW)
        val missingFile = config.mode == NotificationSoundMode.CUSTOM &&
            !NotificationToneManager.isLocalToneReadable(config.customLocalPath)

        return ChannelHealthStatus(
            category = config.category,
            channelId = activeChannelId,
            isBlockedInSystem = blocked,
            isMutedInSystem = mutedInSystem,
            missingCustomFile = missingFile
        )
    }

    /**
     * Checks runtime POST_NOTIFICATIONS permission (Android 13+) AND app-level system toggle.
     */
    fun hasNotificationPermission(context: Context): Boolean {
        val runtimeGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val systemEnabled = runCatching {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }.getOrDefault(runtimeGranted)
        return runtimeGranted && systemEnabled
    }

    fun areAppNotificationsEnabled(context: Context): Boolean {
        return runCatching {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }.getOrDefault(true)
    }

    fun targetRouteForReminder(reminder: ReminderEntity): String = targetRouteForCategory(reminder.type)

    fun targetRouteForCategory(type: String): String = when (type) {
        ReminderType.HABIT -> "habits"
        ReminderType.STUDY -> "study"
        ReminderType.SALAH -> "salah"
        else -> "home"
    }

    fun showReminderNotification(
        context: Context,
        reminder: ReminderEntity,
        soundPrefs: NotificationSoundPreferences = NotificationSoundPreferences()
    ): Boolean {
        if (!hasNotificationPermission(context)) return false

        val config = soundPrefs.forCategory(reminder.type)
        val channelId = ensureChannelForCategory(context, config, cleanupOldChannels = false)
        val targetRoute = targetRouteForReminder(reminder)
        val notificationId = (reminder.id.toInt() and 0x7FFFFFFF).coerceAtLeast(1000)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_TARGET_ROUTE, targetRoute)
            putExtra(EXTRA_REMINDER_ID, reminder.id)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification_habitflow)
            .setContentTitle(reminder.title)
            .setContentText(reminder.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reminder.message))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(
                if (config.mode == NotificationSoundMode.SILENT) {
                    NotificationCompat.PRIORITY_DEFAULT
                } else {
                    NotificationCompat.PRIORITY_HIGH
                }
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        if (config.mode == NotificationSoundMode.SILENT) {
            builder.setSilent(true)
        }

        return runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
            true
        }.getOrDefault(false)
    }

    /**
     * Immediately sends a non-persistent test notification using the category's active channel
     * and configured tone, returning clear diagnostic feedback if blocked or muted.
     */
    fun sendTestNotification(
        context: Context,
        category: String,
        config: CategorySoundConfig
    ): TestNotificationResult {
        if (!hasNotificationPermission(context)) {
            return TestNotificationResult(
                delivered = false,
                statusText = "Blocked: Notification permission is disabled in Android Settings."
            )
        }

        val health = inspectChannelStatus(context, config)
        if (health.isBlockedInSystem) {
            return TestNotificationResult(
                delivered = false,
                statusText = "Blocked: ${categoryDisplayName(category)} channel is turned off in Android Settings."
            )
        }

        val targetRoute = targetRouteForCategory(category)
        val testNotifId = TEST_NOTIFICATION_BASE_ID + when (category) {
            ReminderType.HABIT -> 1
            ReminderType.STUDY -> 2
            ReminderType.SALAH -> 3
            else -> 4
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_TARGET_ROUTE, targetRoute)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            testNotifId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toneSummary = config.displaySummary()
        val body = "Test notification for ${categoryDisplayName(category)} • Tone: $toneSummary"

        val builder = NotificationCompat.Builder(context, health.channelId)
            .setSmallIcon(R.drawable.ic_notification_habitflow)
            .setContentTitle("HabitFlow Test • ${categoryDisplayName(category)}")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(
                if (config.mode == NotificationSoundMode.SILENT) {
                    NotificationCompat.PRIORITY_DEFAULT
                } else {
                    NotificationCompat.PRIORITY_HIGH
                }
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        if (config.mode == NotificationSoundMode.SILENT) {
            builder.setSilent(true)
        }

        val posted = runCatching {
            NotificationManagerCompat.from(context).notify(testNotifId, builder.build())
            true
        }.getOrDefault(false)

        if (!posted) {
            return TestNotificationResult(
                delivered = false,
                statusText = "Failed to post test notification."
            )
        }

        return when {
            health.missingCustomFile -> TestNotificationResult(
                delivered = true,
                statusText = "Delivered with fallback sound (custom MP3 file missing — re-select file)."
            )
            health.isMutedInSystem -> TestNotificationResult(
                delivered = true,
                statusText = "Delivered, but sound is muted in Android Channel Settings."
            )
            else -> TestNotificationResult(
                delivered = true,
                statusText = "Delivered (${categoryDisplayName(category)} • $toneSummary)"
            )
        }
    }

    fun cancelNotification(context: Context, reminderId: Long) {
        val notificationId = (reminderId.toInt() and 0x7FFFFFFF).coerceAtLeast(1000)
        NotificationManagerCompat.from(context).cancel(notificationId)
    }

    fun cancelAllDisplayedNotifications(context: Context) {
        NotificationManagerCompat.from(context).cancelAll()
    }

    fun openAppNotificationSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openChannelNotificationSettings(context: Context, channelId: String): Boolean {
        val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse {
            openAppNotificationSettings(context)
        }
    }

    fun openExactAlarmSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
                true
            }.getOrDefault(false)
        }
    }

    fun openAppDetailsSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
