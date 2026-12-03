package com.habitflow.app.ui.screens

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitflow.app.data.local.entity.ReminderEntity
import com.habitflow.app.data.local.entity.ReminderType
import com.habitflow.app.data.local.entity.SalahPrayer
import com.habitflow.app.data.preferences.NotificationSoundMode
import com.habitflow.app.ui.components.ForestCard
import com.habitflow.app.ui.components.SectionHeader
import com.habitflow.app.ui.components.StatusPillBadge
import com.habitflow.app.ui.components.SubScreenTopBar
import com.habitflow.app.ui.components.WeekdaySelectorRow
import com.habitflow.app.ui.theme.HabitFlowThemeTokens
import com.habitflow.app.ui.theme.MonoMetricSmall
import com.habitflow.app.ui.viewmodel.HabitFlowUiState
import com.habitflow.app.ui.viewmodel.ReminderDiagnosticsState
import com.habitflow.app.util.DateUtils
import com.habitflow.app.util.NotificationToneManager
import com.habitflow.app.util.TimeInputHelper
import com.habitflow.app.util.TonePreviewPlayer
import com.habitflow.app.worker.ReminderNotificationHelper

@Composable
fun NotificationsScreen(
    uiState: HabitFlowUiState,
    diagnostics: ReminderDiagnosticsState,
    onBack: () -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onSetMasterEnabled: (Boolean) -> Unit,
    onMarkPermissionPrompted: () -> Unit,
    onSaveReminder: (ReminderEntity) -> Unit,
    onToggleReminder: (ReminderEntity, Boolean) -> Unit,
    onDeleteReminder: (Long) -> Unit,
    onSelectCustomTone: (String, Uri) -> Unit,
    onSelectSoundMode: (String, NotificationSoundMode) -> Unit,
    onRemoveCustomTone: (String) -> Unit,
    onRestoreDefaultTone: (String) -> Unit,
    onSendTestNotification: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tokens = HabitFlowThemeTokens.colors

    val previewPlayer = remember(context) { TonePreviewPlayer(context.applicationContext) }
    val previewState by previewPlayer.state.collectAsStateWithLifecycle()

    BackHandler {
        previewPlayer.stop()
        onBack()
    }

    var selectedSoundCategory by remember { mutableStateOf(ReminderType.HABIT) }
    var permissionDeniedNote by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefreshDiagnostics()
    }

    DisposableEffect(lifecycleOwner, previewPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    onRefreshDiagnostics()
                    if (ReminderNotificationHelper.hasNotificationPermission(context)) {
                        permissionDeniedNote = false
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    previewPlayer.stop()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            previewPlayer.release()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onMarkPermissionPrompted()
        val liveGranted = granted && ReminderNotificationHelper.hasNotificationPermission(context)
        if (liveGranted) {
            permissionDeniedNote = false
            onSetMasterEnabled(true)
        } else {
            permissionDeniedNote = true
            onSetMasterEnabled(false)
        }
        onRefreshDiagnostics()
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            previewPlayer.stop()
            onSelectCustomTone(selectedSoundCategory, uri)
        }
    }

    var editingReminder by remember { mutableStateOf<ReminderEntity?>(null) }
    var creatingType by remember { mutableStateOf<String?>(null) }

    val habitReminders = remember(uiState.reminders) {
        uiState.reminders.filter { it.type == ReminderType.HABIT }
    }
    val studyReminders = remember(uiState.reminders) {
        uiState.reminders.filter { it.type == ReminderType.STUDY }
    }
    val salahReminders = remember(uiState.reminders) {
        uiState.reminders.filter { it.type == ReminderType.SALAH }
    }
    val customReminders = remember(uiState.reminders) {
        uiState.reminders.filter { it.type == ReminderType.CUSTOM }
    }
    val enabledReminderCount = remember(uiState.reminders) {
        uiState.reminders.count { it.enabled }
    }

    val masterActiveAndPermitted =
        uiState.preferences.masterNotificationsEnabled && diagnostics.notificationPermissionGranted

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .testTag("notifications_screen")
    ) {
        SubScreenTopBar(
            title = "Notifications & Reminders",
            subtitle = "Custom tones, reliable local reminders & diagnostics",
            onBack = {
                previewPlayer.stop()
                onBack()
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Master Notification Toggle
            item {
                ForestCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Master Reminders",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = when {
                                    masterActiveAndPermitted ->
                                        "Active — ${diagnostics.scheduledReminderCount} of $enabledReminderCount enabled reminders scheduled."
                                    uiState.preferences.masterNotificationsEnabled && !diagnostics.notificationPermissionGranted ->
                                        "Permission needed in Android Settings before reminders can appear."
                                    else ->
                                        "Paused. Your reminder configurations and tones are preserved."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (uiState.preferences.masterNotificationsEnabled && !diagnostics.notificationPermissionGranted) {
                                    tokens.qazaColor
                                } else {
                                    tokens.mutedText
                                }
                            )
                        }
                        Switch(
                            checked = masterActiveAndPermitted,
                            onCheckedChange = { wantEnable ->
                                if (!wantEnable) {
                                    onSetMasterEnabled(false)
                                } else if (!ReminderNotificationHelper.hasNotificationPermission(context)) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        permissionDeniedNote = true
                                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        permissionDeniedNote = true
                                        ReminderNotificationHelper.openAppNotificationSettings(context)
                                    }
                                } else {
                                    permissionDeniedNote = false
                                    onSetMasterEnabled(true)
                                }
                            },
                            modifier = Modifier.testTag("master_notifications_switch")
                        )
                    }

                    if (permissionDeniedNote || !diagnostics.notificationPermissionGranted) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (!diagnostics.appNotificationsEnabled) {
                                "HabitFlow notifications are turned off in Android Settings. Enable them to receive reminders and test alerts."
                            } else {
                                "Notification permission is not granted yet. Grant permission or enable notifications in Android Settings."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.qazaColor
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && diagnostics.appNotificationsEnabled) {
                                OutlinedButton(
                                    onClick = {
                                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("request_notification_permission_button")
                                ) {
                                    Text("Grant Permission")
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    ReminderNotificationHelper.openAppNotificationSettings(context)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("open_system_notification_settings_button")
                            ) {
                                Text("Open Settings")
                            }
                        }
                    }
                }
            }

            // 2. Notification Sound (Custom MP3 Tone Picker, Preview, Test Notification, Channel Settings)
            item {
                NotificationSoundSection(
                    selectedCategory = selectedSoundCategory,
                    onSelectCategory = { newCat ->
                        if (previewState.isPlaying && previewState.playingCategory != newCat) {
                            previewPlayer.stop()
                        }
                        selectedSoundCategory = newCat
                    },
                    soundPrefs = uiState.preferences.notificationSounds,
                    channelStatus = diagnostics.channelStatuses[selectedSoundCategory],
                    previewState = previewState,
                    isImportingTone = diagnostics.isImportingTone,
                    onPickCustomTone = { cat ->
                        selectedSoundCategory = cat
                        previewPlayer.stop()
                        audioPickerLauncher.launch(NotificationToneManager.SUPPORTED_AUDIO_MIME_TYPES)
                    },
                    onSelectSoundMode = { cat, mode ->
                        previewPlayer.stop()
                        onSelectSoundMode(cat, mode)
                    },
                    onPlayPreview = { config ->
                        when (config.mode) {
                            NotificationSoundMode.CUSTOM ->
                                previewPlayer.playCustomTone(config.category, config.customLocalPath)
                            NotificationSoundMode.DEFAULT ->
                                previewPlayer.playDefaultNotificationTone(config.category)
                            NotificationSoundMode.SILENT ->
                                previewPlayer.stop()
                        }
                    },
                    onStopPreview = { previewPlayer.stop() },
                    onRemoveCustomTone = { cat ->
                        previewPlayer.stop()
                        onRemoveCustomTone(cat)
                    },
                    onRestoreDefaultTone = { cat ->
                        previewPlayer.stop()
                        onRestoreDefaultTone(cat)
                    },
                    onOpenChannelSettings = { channelId ->
                        ReminderNotificationHelper.openChannelNotificationSettings(context, channelId)
                    },
                    onSendTestNotification = { cat ->
                        previewPlayer.stop()
                        onSendTestNotification(cat)
                    },
                    lastTestNotificationStatus = diagnostics.lastTestNotificationStatus
                )
            }

            // 3. Reminder Diagnostics & Reliability
            item {
                ReminderDiagnosticsSection(
                    masterEnabled = uiState.preferences.masterNotificationsEnabled,
                    enabledReminderCount = enabledReminderCount,
                    soundPrefs = uiState.preferences.notificationSounds,
                    diagnostics = diagnostics,
                    onOpenNotificationSettings = {
                        ReminderNotificationHelper.openAppNotificationSettings(context)
                    },
                    onOpenExactAlarmSettings = {
                        ReminderNotificationHelper.openExactAlarmSettings(context)
                    },
                    onOpenAppBatterySettings = {
                        ReminderNotificationHelper.openAppDetailsSettings(context)
                    }
                )
            }

            // 4. Salah Reminders (Manual per-prayer toggle & time — no location/API)
            item {
                SectionHeader(
                    title = "Salah Reminders",
                    subtitle = "Manual prayer times only — never auto-marks Salah"
                )
            }
            items(SalahPrayer.entries, key = { "salah_rem_${it.key}" }) { prayer ->
                val existing = salahReminders.firstOrNull { it.subType == prayer.key }
                val defaultHour = when (prayer) {
                    SalahPrayer.FAJR -> 5
                    SalahPrayer.DHUHR -> 13
                    SalahPrayer.ASR -> 16
                    SalahPrayer.MAGHRIB -> 18
                    SalahPrayer.ISHA -> 20
                }
                ForestCard(contentPadding = PaddingValues(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(prayer.displayName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (existing != null) {
                                    "${DateUtils.formatTime12Hour(existing.hour, existing.minute)} • ${DateUtils.formatSelectedDays(existing.selectedDays)}"
                                } else {
                                    "Default ${DateUtils.formatTime12Hour(defaultHour, 0)} • Tap edit to customize"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.mutedText
                            )
                        }
                        IconButton(onClick = {
                            editingReminder = existing ?: ReminderEntity(
                                type = ReminderType.SALAH,
                                subType = prayer.key,
                                title = "Salah Reminder",
                                message = "It is time to prepare for ${prayer.displayName} prayer.",
                                hour = defaultHour,
                                minute = 0,
                                selectedDays = "1,2,3,4,5,6,7",
                                enabled = true,
                                useExactAlarm = diagnostics.exactAlarmsAllowed
                            )
                        }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit ${prayer.displayName} reminder", tint = tokens.mutedText)
                        }
                        Switch(
                            checked = existing?.enabled == true,
                            onCheckedChange = { checked ->
                                val target = existing?.copy(enabled = checked) ?: ReminderEntity(
                                    type = ReminderType.SALAH,
                                    subType = prayer.key,
                                    title = "Salah Reminder",
                                    message = "It is time to prepare for ${prayer.displayName} prayer.",
                                    hour = defaultHour,
                                    minute = 0,
                                    selectedDays = "1,2,3,4,5,6,7",
                                    enabled = checked,
                                    useExactAlarm = diagnostics.exactAlarmsAllowed
                                )
                                onSaveReminder(target)
                            }
                        )
                    }
                }
            }

            // 5. Study Reminders (TES / OBS / SEI)
            item {
                SectionHeader(
                    title = "Study Reminders",
                    subtitle = "TES, OBS, and SEI session reminders",
                    actionLabel = "Add",
                    onActionClick = { creatingType = ReminderType.STUDY }
                )
            }
            if (studyReminders.isEmpty()) {
                item {
                    ForestCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "No study reminders configured. Add reminders for TES, OBS, or SEI.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.mutedText
                        )
                    }
                }
            } else {
                items(studyReminders, key = { "study_rem_${it.id}" }) { rem ->
                    ReminderRowCard(
                        reminder = rem,
                        onToggle = { onToggleReminder(rem, it) },
                        onEdit = { editingReminder = rem },
                        onDelete = { onDeleteReminder(rem.id) }
                    )
                }
            }

            // 6. Habit Reminders
            item {
                SectionHeader(
                    title = "Habit Reminders",
                    actionLabel = "Add",
                    onActionClick = { creatingType = ReminderType.HABIT }
                )
            }
            if (habitReminders.isEmpty()) {
                item {
                    ForestCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "No habit reminders yet. Add reminders here or when creating a habit.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.mutedText
                        )
                    }
                }
            } else {
                items(habitReminders, key = { "habit_rem_${it.id}" }) { rem ->
                    ReminderRowCard(
                        reminder = rem,
                        onToggle = { onToggleReminder(rem, it) },
                        onEdit = { editingReminder = rem },
                        onDelete = { onDeleteReminder(rem.id) }
                    )
                }
            }

            // 7. Custom Reminders
            item {
                SectionHeader(
                    title = "Custom Reminders",
                    actionLabel = "Add",
                    onActionClick = { creatingType = ReminderType.CUSTOM }
                )
            }
            if (customReminders.isEmpty()) {
                item {
                    ForestCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Create custom personal reminders with your own title, message, time, and weekdays.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.mutedText
                        )
                    }
                }
            } else {
                items(customReminders, key = { "custom_rem_${it.id}" }) { rem ->
                    ReminderRowCard(
                        reminder = rem,
                        onToggle = { onToggleReminder(rem, it) },
                        onEdit = { editingReminder = rem },
                        onDelete = { onDeleteReminder(rem.id) }
                    )
                }
            }
        }
    }

    if (creatingType != null || editingReminder != null) {
        val type = editingReminder?.type ?: creatingType ?: ReminderType.CUSTOM
        ReminderEditorDialog(
            type = type,
            initialReminder = editingReminder,
            defaultUseExactAlarm = diagnostics.exactAlarmsAllowed,
            habits = uiState.habits.map { it.id to it.name },
            onDismiss = {
                creatingType = null
                editingReminder = null
            },
            onSave = { rem ->
                onSaveReminder(rem)
                creatingType = null
                editingReminder = null
            }
        )
    }
}

@Composable
private fun ReminderRowCard(
    reminder: ReminderEntity,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val tokens = HabitFlowThemeTokens.colors
    ForestCard(contentPadding = PaddingValues(14.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(reminder.title, style = MaterialTheme.typography.titleSmall)
                    if (reminder.subType.isNotBlank()) {
                        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                        StatusPillBadge(label = reminder.subType, color = tokens.softAccent)
                    }
                }
                Text(reminder.message, style = MaterialTheme.typography.bodySmall, color = tokens.mutedText)
                Text(
                    "${DateUtils.formatTime12Hour(reminder.hour, reminder.minute)} • ${DateUtils.formatSelectedDays(reminder.selectedDays)}",
                    style = MonoMetricSmall,
                    color = tokens.vibrantAccent
                )
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Outlined.Edit, contentDescription = "Edit reminder", tint = tokens.mutedText)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.Delete, contentDescription = "Delete reminder", tint = tokens.mutedText)
            }
            Switch(checked = reminder.enabled, onCheckedChange = onToggle)
        }
    }
}

@Composable
private fun ReminderEditorDialog(
    type: String,
    initialReminder: ReminderEntity?,
    defaultUseExactAlarm: Boolean,
    habits: List<Pair<Long, String>>,
    onDismiss: () -> Unit,
    onSave: (ReminderEntity) -> Unit
) {
    val tokens = HabitFlowThemeTokens.colors
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var title by remember {
        mutableStateOf(
            initialReminder?.title ?: when (type) {
                ReminderType.HABIT -> "Habit Reminder"
                ReminderType.STUDY -> "Study Time"
                ReminderType.SALAH -> "Salah Reminder"
                else -> ""
            }
        )
    }
    var message by remember {
        mutableStateOf(
            initialReminder?.message ?: when (type) {
                ReminderType.HABIT -> "Time to complete your daily habit."
                ReminderType.STUDY -> "Take some time for your studies today."
                ReminderType.SALAH -> "It is time to prepare for your prayer."
                else -> ""
            }
        )
    }
    var subType by remember {
        mutableStateOf(
            initialReminder?.subType ?: if (type == ReminderType.STUDY) "TES" else ""
        )
    }
    var refHabitId by remember {
        mutableStateOf(initialReminder?.referenceId ?: habits.firstOrNull()?.first)
    }
    var hour by remember { mutableIntStateOf(initialReminder?.hour ?: 9) }
    var minute by remember { mutableIntStateOf(initialReminder?.minute ?: 0) }
    var hourText by remember { mutableStateOf(TimeInputHelper.formatTwoDigits(initialReminder?.hour ?: 9)) }
    var minuteText by remember { mutableStateOf(TimeInputHelper.formatTwoDigits(initialReminder?.minute ?: 0)) }
    var selectedDays by remember {
        mutableStateOf(DateUtils.parseSelectedDays(initialReminder?.selectedDays ?: "1,2,3,4,5,6,7"))
    }
    var useExactAlarm by remember {
        mutableStateOf(initialReminder?.useExactAlarm ?: defaultUseExactAlarm)
    }

    fun dismissTimeKeyboard() {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.cardSurface,
        title = { Text(if (initialReminder == null) "Add Reminder" else "Edit Reminder") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (type == ReminderType.STUDY) {
                    Text("Study Category", style = MaterialTheme.typography.labelMedium, color = tokens.mutedText)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("TES", "OBS", "SEI").forEach { code ->
                            FilterChip(
                                selected = subType == code,
                                onClick = { subType = code },
                                label = { Text(code) }
                            )
                        }
                    }
                }
                if (type == ReminderType.HABIT && habits.isNotEmpty()) {
                    Text("Select Habit", style = MaterialTheme.typography.labelMedium, color = tokens.mutedText)
                    habits.take(5).forEach { (id, name) ->
                        FilterChip(
                            selected = refHabitId == id,
                            onClick = {
                                refHabitId = id
                                message = "Time to complete your $name habit."
                            },
                            label = { Text(name) }
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text("Message *") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hourText,
                        onValueChange = { raw ->
                            val update = TimeInputHelper.processHourInput(
                                previousText = hourText,
                                newRawInput = raw,
                                fallbackHour = hour
                            )
                            hourText = update.displayText
                            hour = update.parsedValue
                            if (update.shouldDismissKeyboard) {
                                dismissTimeKeyboard()
                            }
                        },
                        label = { Text("Hour (0-23)") },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                hourText = TimeInputHelper.formatTwoDigits(hour)
                                dismissTimeKeyboard()
                            }
                        ),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { focusState ->
                                if (!focusState.isFocused && hourText.isEmpty()) {
                                    hourText = TimeInputHelper.formatTwoDigits(hour)
                                }
                            }
                            .testTag("reminder_hour_input")
                    )
                    OutlinedTextField(
                        value = minuteText,
                        onValueChange = { raw ->
                            val update = TimeInputHelper.processMinuteInput(
                                previousText = minuteText,
                                newRawInput = raw,
                                fallbackMinute = minute
                            )
                            minuteText = update.displayText
                            minute = update.parsedValue
                            if (update.shouldDismissKeyboard) {
                                dismissTimeKeyboard()
                            }
                        },
                        label = { Text("Minute (0-59)") },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                minuteText = TimeInputHelper.formatTwoDigits(minute)
                                dismissTimeKeyboard()
                            }
                        ),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { focusState ->
                                if (!focusState.isFocused && minuteText.isEmpty()) {
                                    minuteText = TimeInputHelper.formatTwoDigits(minute)
                                }
                            }
                            .testTag("reminder_minute_input")
                    )
                }
                Text(
                    "Preview: ${DateUtils.formatTime12Hour(hour, minute)}",
                    style = MonoMetricSmall,
                    color = tokens.vibrantAccent
                )
                Text("Weekdays", style = MaterialTheme.typography.labelMedium, color = tokens.mutedText)
                WeekdaySelectorRow(
                    selectedDays = selectedDays,
                    onToggleDay = { day ->
                        selectedDays = if (day in selectedDays && selectedDays.size > 1) {
                            selectedDays - day
                        } else {
                            selectedDays + day
                        }
                    }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Use Exact Clock Time", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Uses AlarmManager when permitted; otherwise falls back to WorkManager.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.mutedText
                        )
                    }
                    Switch(checked = useExactAlarm, onCheckedChange = { useExactAlarm = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        ReminderEntity(
                            id = initialReminder?.id ?: 0L,
                            type = type,
                            subType = subType,
                            referenceId = if (type == ReminderType.HABIT) refHabitId else null,
                            title = title.trim(),
                            message = message.trim(),
                            hour = hour,
                            minute = minute,
                            selectedDays = selectedDays.sorted().joinToString(","),
                            enabled = initialReminder?.enabled ?: true,
                            useExactAlarm = useExactAlarm
                        )
                    )
                },
                enabled = title.isNotBlank() && message.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = tokens.vibrantAccent)
            ) {
                Text("Save", color = MaterialTheme.colorScheme.onPrimary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
