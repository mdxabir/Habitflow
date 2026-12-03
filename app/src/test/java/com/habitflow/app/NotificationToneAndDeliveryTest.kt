package com.habitflow.app

import com.habitflow.app.data.local.entity.ReminderType
import com.habitflow.app.data.preferences.CategorySoundConfig
import com.habitflow.app.data.preferences.NotificationSoundMode
import com.habitflow.app.data.preferences.NotificationSoundPreferences
import com.habitflow.app.util.NotificationToneManager
import com.habitflow.app.worker.ReminderNotificationHelper
import com.habitflow.app.worker.ReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class NotificationToneAndDeliveryTest {

    @Test
    fun versionedChannelIds_preserveLegacyV1Default_andBumpOnChanges() {
        val v1Default = CategorySoundConfig(
            category = ReminderType.HABIT,
            mode = NotificationSoundMode.DEFAULT,
            channelVersion = 1
        )
        assertEquals(
            ReminderNotificationHelper.CHANNEL_HABIT,
            ReminderNotificationHelper.channelIdForConfig(v1Default)
        )

        val v2Custom = v1Default.copy(
            mode = NotificationSoundMode.CUSTOM,
            customFileName = "adhan_soft.mp3",
            channelVersion = 2
        )
        assertEquals(
            "${ReminderNotificationHelper.CHANNEL_HABIT}_v2",
            ReminderNotificationHelper.channelIdForConfig(v2Custom)
        )

        val v3Silent = v2Custom.copy(
            mode = NotificationSoundMode.SILENT,
            channelVersion = 3
        )
        assertEquals(
            "${ReminderNotificationHelper.CHANNEL_HABIT}_v3",
            ReminderNotificationHelper.channelIdForConfig(v3Silent)
        )

        val v4RestoredDefault = v3Silent.copy(
            mode = NotificationSoundMode.DEFAULT,
            channelVersion = 4
        )
        assertEquals(
            "${ReminderNotificationHelper.CHANNEL_HABIT}_v4",
            ReminderNotificationHelper.channelIdForConfig(v4RestoredDefault)
        )
        assertNotEquals(
            ReminderNotificationHelper.channelIdForConfig(v2Custom),
            ReminderNotificationHelper.channelIdForConfig(v4RestoredDefault)
        )
    }

    @Test
    fun separateCategories_produceDistinctChannelIdsAndPreferences() {
        val prefs = NotificationSoundPreferences(
            habit = CategorySoundConfig(ReminderType.HABIT, NotificationSoundMode.CUSTOM, "habit.mp3", "/tmp/h.mp3", null, 3_500L, 2),
            study = CategorySoundConfig(ReminderType.STUDY, NotificationSoundMode.SILENT, null, null, null, null, 2),
            salah = CategorySoundConfig(ReminderType.SALAH, NotificationSoundMode.CUSTOM, "fajr.mp3", "/tmp/s.mp3", null, 12_000L, 3),
            custom = CategorySoundConfig(ReminderType.CUSTOM, NotificationSoundMode.DEFAULT, null, null, null, null, 1)
        )

        val channelIds = prefs.allCategories().map { ReminderNotificationHelper.channelIdForConfig(it) }.toSet()
        assertEquals(4, channelIds.size)

        assertEquals("habit.mp3", prefs.forCategory(ReminderType.HABIT).displaySummary())
        assertEquals("Silent", prefs.forCategory(ReminderType.STUDY).displaySummary())
        assertEquals("fajr.mp3", prefs.forCategory(ReminderType.SALAH).displaySummary())
        assertEquals("Default Android Sound", prefs.forCategory(ReminderType.CUSTOM).displaySummary())
    }

    @Test
    fun freshSchedule_nextMinuteAt57Seconds_firesTodayNotTomorrow() {
        val zone = ZoneId.of("UTC")
        // Monday 2026-05-04 08:29:57 UTC -> scheduling 08:30 should fire in 3 seconds TODAY
        val now = ZonedDateTime.of(2026, 5, 4, 8, 29, 57, 0, zone)
        val triggerMillis = ReminderScheduler.computeNextTriggerMillis(
            hour = 8,
            minute = 30,
            selectedDaysCsv = "1,2,3,4,5,6,7",
            nowMillis = now.toInstant().toEpochMilli(),
            zoneId = zone,
            minLeadMillis = ReminderScheduler.FRESH_SCHEDULE_MIN_LEAD_MS
        )
        val triggerTime = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(triggerMillis), zone)
        assertEquals(2026, triggerTime.year)
        assertEquals(5, triggerTime.monthValue)
        assertEquals(4, triggerTime.dayOfMonth)
        assertEquals(8, triggerTime.hour)
        assertEquals(30, triggerTime.minute)
    }

    @Test
    fun postFireReschedule_neverDoubleFiresWithinSameMinute() {
        val zone = ZoneId.of("UTC")
        // Suppose AlarmManager wakes up 1 second early at 08:29:59 for an 08:30 daily reminder
        val now = ZonedDateTime.of(2026, 5, 4, 8, 29, 59, 0, zone)
        val nextMillis = ReminderScheduler.computeNextTriggerMillis(
            hour = 8,
            minute = 30,
            selectedDaysCsv = "1,2,3,4,5,6,7",
            nowMillis = now.toInstant().toEpochMilli(),
            zoneId = zone,
            minLeadMillis = ReminderScheduler.POST_FIRE_MIN_LEAD_MS
        )
        val nextTime = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nextMillis), zone)
        // Must skip today's 08:30 and schedule tomorrow's 08:30
        assertEquals(5, nextTime.dayOfMonth)
        assertEquals(8, nextTime.hour)
        assertEquals(30, nextTime.minute)
    }

    @Test
    fun weekdayFiltering_skipsDisallowedDaysAccurately() {
        val zone = ZoneId.of("UTC")
        // Monday 2026-05-04 10:00 UTC, only Wednesday (3) and Friday (5) allowed at 09:00
        val now = ZonedDateTime.of(2026, 5, 4, 10, 0, 0, 0, zone)
        val nextMillis = ReminderScheduler.computeNextTriggerMillis(
            hour = 9,
            minute = 0,
            selectedDaysCsv = "3,5",
            nowMillis = now.toInstant().toEpochMilli(),
            zoneId = zone,
            minLeadMillis = ReminderScheduler.FRESH_SCHEDULE_MIN_LEAD_MS
        )
        val nextTime = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nextMillis), zone)
        assertEquals(6, nextTime.dayOfMonth) // Wednesday May 6
        assertEquals(3, nextTime.dayOfWeek.value)
        assertEquals(9, nextTime.hour)
    }

    @Test
    fun notificationToneHelpers_formatDurationAndResolveExtensionsSafely() {
        assertNull(NotificationToneManager.formatDuration(null))
        assertNull(NotificationToneManager.formatDuration(0L))
        assertEquals("1s", NotificationToneManager.formatDuration(400L))
        assertEquals("7s", NotificationToneManager.formatDuration(7_400L))
        assertEquals("1:05", NotificationToneManager.formatDuration(65_000L))

        assertEquals("mp3", NotificationToneManager.resolveSafeAudioExtension("fajr_call.MP3", "audio/mpeg"))
        assertEquals("m4a", NotificationToneManager.resolveSafeAudioExtension("chime.m4a", "audio/mp4"))
        assertEquals("ogg", NotificationToneManager.resolveSafeAudioExtension("tone_without_ext", "audio/ogg"))
        assertEquals("mp3", NotificationToneManager.resolveSafeAudioExtension("weird.exe", "application/octet-stream"))

        assertEquals("habit", NotificationToneManager.sanitizeCategoryKey(ReminderType.HABIT))
        assertEquals("study", NotificationToneManager.sanitizeCategoryKey(ReminderType.STUDY))
        assertEquals("salah", NotificationToneManager.sanitizeCategoryKey(ReminderType.SALAH))
        assertEquals("custom", NotificationToneManager.sanitizeCategoryKey(ReminderType.CUSTOM))
        assertTrue(NotificationToneManager.SUPPORTED_AUDIO_MIME_TYPES.contains("audio/mpeg"))
    }

    @Test
    fun timeInputHelper_keepsKeyboardOpenForIncompleteAndInvalidInput_andDismissesOnValidCompleteTime() {
        // Clearing field is incomplete -> never dismiss
        val clearedHour = com.habitflow.app.util.TimeInputHelper.processHourInput("09", "", 9)
        assertEquals("", clearedHour.displayText)
        org.junit.Assert.assertFalse(clearedHour.shouldDismissKeyboard)

        // Single digit '1' or '2' in hour could become 10..23 -> incomplete, keep open
        val prefixHour = com.habitflow.app.util.TimeInputHelper.processHourInput("", "1", 9)
        assertEquals("1", prefixHour.displayText)
        assertEquals(1, prefixHour.parsedValue)
        org.junit.Assert.assertFalse(prefixHour.shouldDismissKeyboard)

        // Completing "14" -> valid hour, auto-dismiss and keep visible
        val completeHour = com.habitflow.app.util.TimeInputHelper.processHourInput("1", "14", 1)
        assertEquals("14", completeHour.displayText)
        assertEquals(14, completeHour.parsedValue)
        assertTrue(completeHour.shouldDismissKeyboard)

        // Typing unambiguous single digit '7' into empty hour -> auto-dismiss
        val singleDigitHour = com.habitflow.app.util.TimeInputHelper.processHourInput("", "7", 9)
        assertEquals("7", singleDigitHour.displayText)
        assertEquals(7, singleDigitHour.parsedValue)
        assertTrue(singleDigitHour.shouldDismissKeyboard)

        // Invalid second digit "25" keeps "2" and stays open
        val invalidHour = com.habitflow.app.util.TimeInputHelper.processHourInput("2", "25", 2)
        assertEquals("2", invalidHour.displayText)
        org.junit.Assert.assertFalse(invalidHour.shouldDismissKeyboard)

        // Typing directly onto existing "00" minute: "003" -> "3" (incomplete), then "30" (dismiss)
        val firstMin = com.habitflow.app.util.TimeInputHelper.processMinuteInput("00", "003", 0)
        assertEquals("3", firstMin.displayText)
        org.junit.Assert.assertFalse(firstMin.shouldDismissKeyboard)

        val secondMin = com.habitflow.app.util.TimeInputHelper.processMinuteInput("3", "30", 3)
        assertEquals("30", secondMin.displayText)
        assertEquals(30, secondMin.parsedValue)
        assertTrue(secondMin.shouldDismissKeyboard)

        // Deleting from "07" to "7" should NOT auto-dismiss while backspacing
        val backspaced = com.habitflow.app.util.TimeInputHelper.processHourInput("07", "7", 7)
        assertEquals("7", backspaced.displayText)
        org.junit.Assert.assertFalse(backspaced.shouldDismissKeyboard)
    }
}
