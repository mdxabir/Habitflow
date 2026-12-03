package com.habitflow.app.worker

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.habitflow.app.data.local.HabitFlowDatabase
import com.habitflow.app.data.preferences.UserPreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val reminderId = inputData.getLong(ReminderScheduler.KEY_REMINDER_ID, -1L)
        if (reminderId <= 0L) return Result.success()

        val prefs = UserPreferencesManager(applicationContext).getSnapshot()
        if (!prefs.masterNotificationsEnabled) return Result.success()

        val db = HabitFlowDatabase.getInstance(applicationContext)
        val reminder = db.reminderDao().getReminderById(reminderId) ?: return Result.success()
        if (!reminder.enabled) return Result.success()

        ReminderNotificationHelper.showReminderNotification(
            context = applicationContext,
            reminder = reminder,
            soundPrefs = prefs.notificationSounds
        )

        // Schedule the next recurring occurrence without cancelling this worker or the just-posted notification
        ReminderScheduler(applicationContext).scheduleNextOccurrence(
            reminder = reminder,
            masterEnabled = true,
            fromWorkManager = true
        )

        return Result.success()
    }
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_FIRE_REMINDER = "com.habitflow.app.ACTION_FIRE_REMINDER"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FIRE_REMINDER) return
        val reminderId = intent.getLongExtra(ReminderScheduler.KEY_REMINDER_ID, -1L)
        if (reminderId <= 0L) return

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val appContext = context.applicationContext
                val prefs = UserPreferencesManager(appContext).getSnapshot()
                if (!prefs.masterNotificationsEnabled) return@launch

                val db = HabitFlowDatabase.getInstance(appContext)
                val reminder = db.reminderDao().getReminderById(reminderId) ?: return@launch
                if (!reminder.enabled) return@launch

                ReminderNotificationHelper.showReminderNotification(
                    context = appContext,
                    reminder = reminder,
                    soundPrefs = prefs.notificationSounds
                )

                ReminderScheduler(appContext).scheduleNextOccurrence(
                    reminder = reminder,
                    masterEnabled = true,
                    fromWorkManager = false
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class ReminderRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val supported = buildSet {
            add(Intent.ACTION_BOOT_COMPLETED)
            add(Intent.ACTION_MY_PACKAGE_REPLACED)
            add(Intent.ACTION_TIMEZONE_CHANGED)
            add(Intent.ACTION_TIME_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)
            }
        }
        if (action !in supported) return

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val appContext = context.applicationContext
                val prefs = UserPreferencesManager(appContext).getSnapshot()
                // Re-ensure channels and refresh FileProvider URI read permissions after reboot
                ReminderNotificationHelper.createNotificationChannels(
                    context = appContext,
                    soundPrefs = prefs.notificationSounds
                )
                val db = HabitFlowDatabase.getInstance(appContext)
                val allReminders = db.reminderDao().getAllRemindersSync()
                ReminderScheduler(appContext).rescheduleAll(
                    reminders = allReminders,
                    masterEnabled = prefs.masterNotificationsEnabled
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}
