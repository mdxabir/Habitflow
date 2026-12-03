package com.habitflow.app.ui.screens

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitflow.app.data.local.entity.ReminderType
import com.habitflow.app.data.preferences.CategorySoundConfig
import com.habitflow.app.data.preferences.NotificationSoundMode
import com.habitflow.app.data.preferences.NotificationSoundPreferences
import com.habitflow.app.ui.components.ForestCard
import com.habitflow.app.ui.components.SectionHeader
import com.habitflow.app.ui.components.StatusPillBadge
import com.habitflow.app.ui.theme.HabitFlowThemeTokens
import com.habitflow.app.ui.theme.MonoMetricSmall
import com.habitflow.app.ui.viewmodel.ReminderDiagnosticsState
import com.habitflow.app.util.NotificationToneManager
import com.habitflow.app.util.TonePreviewState
import com.habitflow.app.worker.ChannelHealthStatus
import com.habitflow.app.worker.ReminderNotificationHelper

private data class SoundCategoryTab(
    val key: String,
    val shortLabel: String
)

private val SOUND_CATEGORY_TABS = listOf(
    SoundCategoryTab(ReminderType.HABIT, "Habit"),
    SoundCategoryTab(ReminderType.STUDY, "Study"),
    SoundCategoryTab(ReminderType.SALAH, "Salah"),
    SoundCategoryTab(ReminderType.CUSTOM, "Custom")
)

@Composable
fun NotificationSoundSection(
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    soundPrefs: NotificationSoundPreferences,
    channelStatus: ChannelHealthStatus?,
    previewState: TonePreviewState,
    isImportingTone: Boolean,
    onPickCustomTone: (String) -> Unit,
    onSelectSoundMode: (String, NotificationSoundMode) -> Unit,
    onPlayPreview: (CategorySoundConfig) -> Unit,
    onStopPreview: () -> Unit,
    onRemoveCustomTone: (String) -> Unit,
    onRestoreDefaultTone: (String) -> Unit,
    onOpenChannelSettings: (String) -> Unit,
    onSendTestNotification: (String) -> Unit,
    lastTestNotificationStatus: String
) {
    val tokens = HabitFlowThemeTokens.colors
    val activeConfig = soundPrefs.forCategory(selectedCategory)
    val hasCustomFile = NotificationToneManager.isLocalToneReadable(activeConfig.customLocalPath)
    val durationLabel = NotificationToneManager.formatDuration(activeConfig.durationMillis)
    val isPreviewingThisCategory = previewState.isPlaying && previewState.playingCategory == selectedCategory
    val activeChannelId = channelStatus?.channelId ?: ReminderNotificationHelper.channelIdForConfig(activeConfig)

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(
            title = "Notification Sound",
            subtitle = "Per-category custom MP3 tones, default sound, or silent mode"
        )
        Spacer(modifier = Modifier.height(8.dp))

        ForestCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("notification_sound_card")
        ) {
            // 1. Category Selector
            Text(
                text = "Reminder Category",
                style = MaterialTheme.typography.labelMedium,
                color = tokens.mutedText
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SOUND_CATEGORY_TABS.forEach { tab ->
                    FilterChip(
                        selected = selectedCategory == tab.key,
                        onClick = { onSelectCategory(tab.key) },
                        label = { Text(tab.shortLabel) },
                        modifier = Modifier.testTag("sound_tab_${tab.key.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 2. Mode Selector (Default / Custom MP3 / Silent)
            Text(
                text = "Sound Mode",
                style = MaterialTheme.typography.labelMedium,
                color = tokens.mutedText
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NotificationSoundMode.entries.forEach { mode ->
                    FilterChip(
                        selected = activeConfig.mode == mode,
                        onClick = {
                            if (mode == NotificationSoundMode.CUSTOM && !hasCustomFile) {
                                onPickCustomTone(selectedCategory)
                            } else {
                                onSelectSoundMode(selectedCategory, mode)
                            }
                        },
                        label = { Text(mode.label) },
                        modifier = Modifier.testTag("sound_mode_${mode.key.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 3. Selected Sound Summary Panel
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = tokens.elevatedSurface,
                border = BorderStroke(1.dp, tokens.cardBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = when (activeConfig.mode) {
                            NotificationSoundMode.SILENT -> Icons.Rounded.VolumeOff
                            NotificationSoundMode.CUSTOM -> Icons.Outlined.AudioFile
                            NotificationSoundMode.DEFAULT -> Icons.Rounded.MusicNote
                        },
                        contentDescription = null,
                        tint = tokens.vibrantAccent,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeConfig.displaySummary(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("selected_sound_name")
                        )
                        val metaLine = buildString {
                            append(ReminderNotificationHelper.categoryDisplayName(selectedCategory))
                            if (activeConfig.mode == NotificationSoundMode.CUSTOM && durationLabel != null) {
                                append(" • Duration ")
                                append(durationLabel)
                            }
                            append(" • Channel v${activeConfig.channelVersion}")
                        }
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.mutedText
                        )
                    }
                    StatusPillBadge(
                        label = activeConfig.mode.label,
                        color = if (activeConfig.mode == NotificationSoundMode.SILENT) {
                            tokens.mutedText
                        } else {
                            tokens.vibrantAccent
                        }
                    )
                }
            }

            if (previewState.errorMessage != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = previewState.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.missedColor
                )
            }

            // Channel warning banner if muted/blocked in Android Settings or file missing
            if (channelStatus != null && channelStatus.hasWarning) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = tokens.qazaColor.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, tokens.qazaColor.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = "Channel sound warning",
                            tint = tokens.qazaColor,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            val warningMsg = when {
                                channelStatus.isBlockedInSystem ->
                                    "This notification channel is turned off in Android Settings. Enable it there to receive reminders."
                                channelStatus.missingCustomFile ->
                                    "The saved custom audio file could not be accessed. Please choose the MP3 file again."
                                else ->
                                    "Android Channel Settings currently has sound disabled or set to Silent for this channel. Open Notification Channel Settings to restore audio."
                            }
                            Text(
                                text = warningMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.qazaColor
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 4. Primary Picker Button: Choose Custom MP3 Tone
            Button(
                onClick = { onPickCustomTone(selectedCategory) },
                enabled = !isImportingTone,
                colors = ButtonDefaults.buttonColors(containerColor = tokens.vibrantAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("choose_custom_mp3_button")
            ) {
                if (isImportingTone) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Importing Audio…", color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Icon(
                        imageVector = Icons.Outlined.AudioFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose Custom MP3 Tone", color = MaterialTheme.colorScheme.onPrimary)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 5. Play Preview & Stop Preview Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onPlayPreview(activeConfig) },
                    enabled = activeConfig.mode != NotificationSoundMode.SILENT &&
                        (activeConfig.mode == NotificationSoundMode.DEFAULT || hasCustomFile),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("play_preview_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isPreviewingThisCategory) "Playing…" else "Play Preview")
                }

                OutlinedButton(
                    onClick = onStopPreview,
                    enabled = previewState.isPlaying,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("stop_preview_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Stop Preview")
                }
            }

            // 6. Remove Custom Tone & Restore Default Tone
            if (hasCustomFile || activeConfig.mode != NotificationSoundMode.DEFAULT) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (hasCustomFile) {
                        OutlinedButton(
                            onClick = {
                                onStopPreview()
                                onRemoveCustomTone(selectedCategory)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("remove_custom_tone_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = null,
                                tint = tokens.missedColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Remove Tone", color = tokens.missedColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (activeConfig.mode != NotificationSoundMode.DEFAULT) {
                        OutlinedButton(
                            onClick = {
                                onStopPreview()
                                onRestoreDefaultTone(selectedCategory)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("restore_default_tone_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Restore Default", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = tokens.cardBorder.copy(alpha = 0.7f))
            Spacer(modifier = Modifier.height(10.dp))

            // 7. Send Test Notification & Open Notification Channel Settings
            Button(
                onClick = { onSendTestNotification(selectedCategory) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = tokens.navActivePill,
                    contentColor = tokens.softAccent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("send_test_notification_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.NotificationsActive,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Send Test Notification (${SOUND_CATEGORY_TABS.first { it.key == selectedCategory }.shortLabel})",
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = { onOpenChannelSettings(activeChannelId) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("open_channel_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Open Notification Channel Settings")
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Android locks a notification channel's sound once created. Whenever you select a new tone, HabitFlow creates a fresh versioned channel automatically. If you manually silence a channel in Android Settings, re-enable its sound using the button above.",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.mutedText
            )
            if (lastTestNotificationStatus.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Last test: $lastTestNotificationStatus",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.softAccent
                )
            }
        }
    }
}

@Composable
fun ReminderDiagnosticsSection(
    masterEnabled: Boolean,
    enabledReminderCount: Int,
    soundPrefs: NotificationSoundPreferences,
    diagnostics: ReminderDiagnosticsState,
    onOpenNotificationSettings: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenAppBatterySettings: () -> Unit
) {
    val tokens = HabitFlowThemeTokens.colors

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(
            title = "Reminder Diagnostics",
            subtitle = "Live delivery status, permissions, and active tones"
        )
        Spacer(modifier = Modifier.height(8.dp))

        ForestCard(
            elevated = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reminder_diagnostics_card")
        ) {
            DiagnosticStatusRow(
                label = "Notification Permission",
                value = if (diagnostics.notificationPermissionGranted) "Granted" else "Blocked / Denied",
                isPositive = diagnostics.notificationPermissionGranted
            )
            DiagnosticStatusRow(
                label = "Master Reminders",
                value = when {
                    !masterEnabled -> "Paused"
                    !diagnostics.notificationPermissionGranted -> "Enabled (Permission Needed)"
                    else -> "Active"
                },
                isPositive = masterEnabled && diagnostics.notificationPermissionGranted
            )
            DiagnosticStatusRow(
                label = "Exact Alarm Permission",
                value = when {
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> "Always Allowed (Android < 12)"
                    diagnostics.exactAlarmsAllowed -> "Allowed"
                    else -> "Not Allowed (WorkManager fallback)"
                },
                isPositive = diagnostics.exactAlarmsAllowed
            )
            DiagnosticStatusRow(
                label = "Enabled Reminders",
                value = "$enabledReminderCount enabled",
                isPositive = enabledReminderCount > 0
            )
            DiagnosticStatusRow(
                label = "Verifiably Scheduled",
                value = "${diagnostics.scheduledReminderCount} / $enabledReminderCount scheduled",
                isPositive = enabledReminderCount == 0 ||
                    (masterEnabled && diagnostics.scheduledReminderCount >= enabledReminderCount)
            )

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = tokens.cardBorder.copy(alpha = 0.7f))
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Selected Tones by Category",
                style = MaterialTheme.typography.labelMedium,
                color = tokens.mutedText
            )
            Spacer(modifier = Modifier.height(6.dp))
            soundPrefs.allCategories().forEach { cfg ->
                val health = diagnostics.channelStatuses[cfg.category]
                val toneText = buildString {
                    append(cfg.displaySummary())
                    if (health?.isBlockedInSystem == true) append(" (Channel Blocked)")
                    else if (health?.isMutedInSystem == true) append(" (Muted in OS)")
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = ReminderNotificationHelper.categoryDisplayName(cfg.category),
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.mutedText
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = toneText,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = if (health?.hasWarning == true) tokens.qazaColor else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = tokens.cardBorder.copy(alpha = 0.7f))
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Last Test Notification",
                style = MaterialTheme.typography.labelMedium,
                color = tokens.mutedText
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = diagnostics.lastTestNotificationStatus,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("last_test_notification_status")
            )

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "On Xiaomi / Redmi (MIUI/HyperOS) or battery-restricted devices, set Battery Saver to \"No restrictions\" and allow Autostart so scheduled alarms fire reliably when the screen is off.",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.mutedText
            )

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenNotificationSettings,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("open_app_notif_settings_button")
                ) {
                    Text("Notification Settings", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onOpenAppBatterySettings,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("open_battery_settings_button")
                ) {
                    Text("App & Battery", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !diagnostics.exactAlarmsAllowed) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenExactAlarmSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("open_exact_alarm_settings_button")
                ) {
                    Text("Allow Exact Alarms in System Settings")
                }
            }
        }
    }
}

@Composable
private fun DiagnosticStatusRow(
    label: String,
    value: String,
    isPositive: Boolean
) {
    val tokens = HabitFlowThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = tokens.mutedText
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MonoMetricSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (isPositive) tokens.vibrantAccent else tokens.qazaColor
        )
    }
}
