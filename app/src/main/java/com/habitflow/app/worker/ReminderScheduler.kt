package com.habitflow.app.worker

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.habitflow.app.data.local.entity.ReminderEntity
import com.habitflow.app.util.DateUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

class ReminderScheduler(private val context: Context) {

    companion object {
        const val WORK_TAG_ALL_REMINDERS = "habitflow_all_reminders"
        const val KEY_REMINDER_ID = "reminder_id"
        private const val ALARM_REQUEST_BASE = 20_000

        /** Minimum lead time when user creates/updates a reminder so 1-minute-ahead tests fire today. */
        const val FRESH_SCHEDULE_MIN_LEAD_MS = 1_000L

        /** Minimum lead time right after a reminder fires so it cannot double-fire within the same minute. */
        const val POST_FIRE_MIN_LEAD_MS = 65_000L

        fun uniqueWorkName(reminderId: Long): String = "habitflow_reminder_$reminderId"

        fun alarmRequestCode(reminderId: Long): Int =
            ALARM_REQUEST_BASE + (reminderId.toInt() and 0xFFFF)

        /**
         * Calculates the next trigger epoch millis in the specified ZoneId for the given
         * hour, minute, and selected ISO weekdays (1=Mon..7=Sun).
         */
        fun computeNextTriggerMillis(
            hour: Int,
            minute: Int,
            selectedDaysCsv: String,
            nowMillis: Long = System.currentTimeMillis(),
            zoneId: ZoneId = ZoneId.systemDefault(),
            minLeadMillis: Long = FRESH_SCHEDULE_MIN_LEAD_MS
        ): Long {
            val allowedDays = DateUtils.parseSelectedDays(selectedDaysCsv)
            val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
            val safeHour = hour.coerceIn(0, 23)
            val safeMinute = minute.coerceIn(0, 59)
            val safeLead = minLeadMillis.coerceAtLeast(1_000L)

            for (offsetDays in 0..7) {
                val candidateDate = now.toLocalDate().plusDays(offsetDays.toLong())
                if (candidateDate.dayOfWeek.value in allowedDays) {
                    val candidate = candidateDate.atTime(safeHour, safeMinute)
                        .atZone(zoneId)
                    if (candidate.toInstant().toEpochMilli() > nowMillis + safeLead) {
                        return candidate.toInstant().toEpochMilli()
                    }
                }
            }
            // Fallback: 7 days later at the same clock time
            return now.plusDays(7)
                .withHour(safeHour)
                .withMinute(safeMinute)
                .withSecond(0)
                .withNano(0)
                .toInstant()
                .toEpochMilli()
        }
    }

    fun canScheduleExactAlarms(): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    /**
     * Schedules (or replaces) a reminder's trigger from user actions or reconciliation.
     * Does NOT cancel active displayed notifications unless explicitly disabled.
     */
    fun scheduleReminder(reminder: ReminderEntity, masterEnabled: Boolean) {
        if (!masterEnabled || !reminder.enabled) {
            cancelReminder(reminder.id, cancelDisplayedNotification = true)
            return
        }

        // Clear any prior scheduled trigger without erasing already-displayed notifications
        cancelScheduledTriggerOnly(reminder.id)

        val now = System.currentTimeMillis()
        val triggerAtMillis = computeNextTriggerMillis(
            hour = reminder.hour,
            minute = reminder.minute,
            selectedDaysCsv = reminder.selectedDays,
            nowMillis = now,
            minLeadMillis = FRESH_SCHEDULE_MIN_LEAD_MS
        )
        enqueueTrigger(
            reminder = reminder,
            triggerAtMillis = triggerAtMillis,
            nowMillis = now,
            workPolicy = ExistingWorkPolicy.REPLACE
        )
    }

    /**
     * Schedules the next recurring occurrence right after a reminder fires.
     * - Uses POST_FIRE_MIN_LEAD_MS (65s) to prevent duplicate firing in the same minute.
     * - NEVER dismisses the notification that was just shown.
     * - When called from inside ReminderWorker, uses APPEND_OR_REPLACE so the currently
     *   running worker is never self-cancelled before returning Result.success().
     */
    fun scheduleNextOccurrence(
        reminder: ReminderEntity,
        masterEnabled: Boolean,
        fromWorkManager: Boolean
    ) {
        if (!masterEnabled || !reminder.enabled) return

        val now = System.currentTimeMillis()
        val triggerAtMillis = computeNextTriggerMillis(
            hour = reminder.hour,
            minute = reminder.minute,
            selectedDaysCsv = reminder.selectedDays,
            nowMillis = now,
            minLeadMillis = POST_FIRE_MIN_LEAD_MS
        )

        if (!fromWorkManager) {
            // Fired from AlarmManager receiver; cancel any stale work/alarm triggers without touching displayed notification
            cancelScheduledTriggerOnly(reminder.id)
        } else {
            // Cancel only any stale AlarmManager PendingIntent; do NOT cancel our own running unique work
            cancelAlarmOnly(reminder.id)
        }

        val policy = if (fromWorkManager) {
            ExistingWorkPolicy.APPEND_OR_REPLACE
        } else {
            ExistingWorkPolicy.REPLACE
        }
        enqueueTrigger(
            reminder = reminder,
            triggerAtMillis = triggerAtMillis,
            nowMillis = now,
            workPolicy = policy
        )
    }

    private fun enqueueTrigger(
        reminder: ReminderEntity,
        triggerAtMillis: Long,
        nowMillis: Long,
        workPolicy: ExistingWorkPolicy
    ) {
        val delayMillis = (triggerAtMillis - nowMillis).coerceAtLeast(1_000L)
        if (reminder.useExactAlarm && canScheduleExactAlarms()) {
            scheduleExactAlarm(reminder.id, triggerAtMillis, workPolicy)
        } else {
            scheduleWithWorkManager(reminder.id, delayMillis, workPolicy)
        }
    }

    private fun scheduleWithWorkManager(
        reminderId: Long,
        delayMillis: Long,
        policy: ExistingWorkPolicy
    ) {
        val inputData = Data.Builder()
            .putLong(KEY_REMINDER_ID, reminderId)
            .build()

        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setInputData(inputData)
            .addTag(WORK_TAG_ALL_REMINDERS)
            .addTag(uniqueWorkName(reminderId))
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            uniqueWorkName(reminderId),
            policy,
            request
        )
    }

    private fun scheduleExactAlarm(
        reminderId: Long,
        triggerAtMillis: Long,
        fallbackPolicy: ExistingWorkPolicy
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = buildAlarmPendingIntent(reminderId)
        try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        } catch (_: SecurityException) {
            // Gracefully fall back to WorkManager if exact alarm permission was revoked
            val delay = (triggerAtMillis - System.currentTimeMillis()).coerceAtLeast(1_000L)
            scheduleWithWorkManager(reminderId, delay, fallbackPolicy)
        }
    }

    private fun cancelAlarmOnly(reminderId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val existing = findExistingAlarmPendingIntent(reminderId)
        if (existing != null) {
            alarmManager.cancel(existing)
            existing.cancel()
        }
    }

    private fun cancelScheduledTriggerOnly(reminderId: Long) {
        WorkManager.getInstance(context).cancelUniqueWork(uniqueWorkName(reminderId))
        cancelAlarmOnly(reminderId)
    }

    fun cancelReminder(reminderId: Long, cancelDisplayedNotification: Boolean = true) {
        cancelScheduledTriggerOnly(reminderId)
        if (cancelDisplayedNotification) {
            ReminderNotificationHelper.cancelNotification(context, reminderId)
        }
    }

    fun cancelAllReminders(allReminders: List<ReminderEntity>) {
        WorkManager.getInstance(context).cancelAllWorkByTag(WORK_TAG_ALL_REMINDERS)
        allReminders.forEach { cancelReminder(it.id, cancelDisplayedNotification = true) }
        ReminderNotificationHelper.cancelAllDisplayedNotifications(context)
    }

    fun rescheduleAll(reminders: List<ReminderEntity>, masterEnabled: Boolean) {
        if (!masterEnabled) {
            cancelAllReminders(reminders)
            return
        }
        reminders.forEach { reminder ->
            if (reminder.enabled) {
                scheduleReminder(reminder, masterEnabled = true)
            } else {
                cancelReminder(reminder.id, cancelDisplayedNotification = false)
            }
        }
    }

    /**
     * Counts how many enabled reminders currently have a verifiable active WorkManager job
     * or AlarmManager PendingIntent registered on the device.
     */
    suspend fun countVerifiablyScheduledReminders(reminders: List<ReminderEntity>): Int =
        withContext(Dispatchers.IO) {
            val enabledReminders = reminders.filter { it.enabled }
            if (enabledReminders.isEmpty()) return@withContext 0

            val wm = WorkManager.getInstance(context)
            var count = 0
            for (rem in enabledReminders) {
                val hasAlarm = findExistingAlarmPendingIntent(rem.id) != null
                val hasWork = if (hasAlarm) {
                    false
                } else {
                    runCatching {
                        val infos = wm.getWorkInfosForUniqueWork(uniqueWorkName(rem.id)).get()
                        infos.any {
                            it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING
                        }
                    }.getOrDefault(false)
                }
                if (hasAlarm || hasWork) {
                    count++
                }
            }
            count
        }

    private fun findExistingAlarmPendingIntent(reminderId: Long): PendingIntent? {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ReminderAlarmReceiver.ACTION_FIRE_REMINDER
            putExtra(KEY_REMINDER_ID, reminderId)
        }
        return PendingIntent.getBroadcast(
            context,
            alarmRequestCode(reminderId),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildAlarmPendingIntent(reminderId: Long): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ReminderAlarmReceiver.ACTION_FIRE_REMINDER
            putExtra(KEY_REMINDER_ID, reminderId)
        }
        return PendingIntent.getBroadcast(
            context,
            alarmRequestCode(reminderId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
