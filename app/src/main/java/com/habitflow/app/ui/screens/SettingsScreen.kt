package com.habitflow.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.habitflow.app.data.fitness.HealthConnectAvailability
import com.habitflow.app.data.fitness.HealthConnectManager
import com.habitflow.app.data.preferences.ThemeMode
import com.habitflow.app.ui.components.AnimatedForestEntry
import com.habitflow.app.ui.components.ForestCard
import com.habitflow.app.ui.components.LocalHabitFlowHapticsEnabled
import com.habitflow.app.ui.components.SectionHeader
import com.habitflow.app.ui.components.SocialBrandIcons
import com.habitflow.app.ui.components.StatusPillBadge
import com.habitflow.app.ui.components.SubScreenTopBar
import com.habitflow.app.ui.components.bouncyPressScale
import com.habitflow.app.ui.theme.HabitFlowThemeTokens
import com.habitflow.app.ui.viewmodel.FitnessUiState
import com.habitflow.app.ui.viewmodel.HabitFlowUiState
import com.habitflow.app.util.DateUtils
import com.habitflow.app.util.SocialLinkHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun SettingsScreen(
    uiState: HabitFlowUiState,
    fitnessUiState: FitnessUiState,
    onBack: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenConnectFitness: () -> Unit,
    onUpdateProfileName: (String) -> Unit,
    onUpdateThemeMode: (ThemeMode) -> Unit,
    onUpdateHapticFeedback: (Boolean) -> Unit,
    onUpdateStudyGoals: (Int, Int) -> Unit,
    onUpdateFirstDayOfWeek: (Int) -> Unit,
    onSetFitnessAutoRefresh: (Boolean) -> Unit,
    onSetFitnessBackgroundRefresh: (Boolean) -> Unit,
    onUpdateDailyStepGoal: (Int) -> Unit,
    onDeleteLocalFitnessData: () -> Unit,
    onGenerateBackupJson: suspend () -> String,
    onRestoreBackupJson: (String) -> Unit,
    onGenerateStudyCsv: suspend () -> String,
    onClearAllData: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tokens = HabitFlowThemeTokens.colors
    val prefs = uiState.preferences

    var profileInput by remember(prefs.profileName) { mutableStateOf(prefs.profileName) }
    var dailyGoalInput by remember(prefs.dailyStudyGoalMinutes) { mutableStateOf(prefs.dailyStudyGoalMinutes.toString()) }
    var weeklyGoalInput by remember(prefs.weeklyStudyGoalMinutes) { mutableStateOf(prefs.weeklyStudyGoalMinutes.toString()) }
    var stepGoalInput by remember(fitnessUiState.dailyStepGoal) { mutableStateOf(fitnessUiState.dailyStepGoal.toString()) }
    var exportStatus by remember { mutableStateOf<String?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showDeleteFitnessConfirm by remember { mutableStateOf(false) }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = onGenerateBackupJson()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        }
                    }
                }.onSuccess {
                    exportStatus = "JSON backup saved successfully."
                }.onFailure {
                    exportStatus = "Export failed: ${it.message}"
                }
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: error("Could not read file")
                    }
                }.onSuccess { content ->
                    onRestoreBackupJson(content)
                    exportStatus = "Restore request processed."
                }.onFailure {
                    exportStatus = "Could not open backup: ${it.message}"
                }
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val csv = onGenerateStudyCsv()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(csv.toByteArray(Charsets.UTF_8))
                        }
                    }
                }.onSuccess {
                    exportStatus = "Study CSV exported successfully."
                }.onFailure {
                    exportStatus = "CSV export failed: ${it.message}"
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .testTag("settings_screen")
    ) {
        SubScreenTopBar(
            title = "Settings",
            subtitle = "Appearance, goals, fitness, reminders & data",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Profile
            item {
                AnimatedForestEntry(index = 0) {
                    Column {
                        SectionHeader(title = "Profile")
                        Spacer(modifier = Modifier.height(8.dp))
                        ForestCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = profileInput,
                                    onValueChange = { profileInput = it },
                                    label = { Text("Profile Name") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_profile_input")
                                )
                                BouncyPrimaryButton(
                                    label = "Save",
                                    onClick = { onUpdateProfileName(profileInput) }
                                )
                            }
                        }
                    }
                }
            }

            // Fitness & Health Connect Settings (strictly on-device Health Connect)
            item {
                AnimatedForestEntry(index = 1) {
                    val coreGranted = fitnessUiState.grantedPermissions.count {
                        it in HealthConnectManager.CORE_READ_PERMISSIONS
                    }
                    val coreTotal = HealthConnectManager.CORE_READ_PERMISSIONS.size
                    val hcBadge = when {
                        fitnessUiState.isConnected -> "Connected" to tokens.vibrantAccent
                        fitnessUiState.availability == HealthConnectAvailability.UPDATE_OR_INSTALL_REQUIRED ->
                            "Install Needed" to tokens.qazaColor
                        fitnessUiState.availability == HealthConnectAvailability.UNAVAILABLE ->
                            "Unsupported" to tokens.missedColor
                        else -> "Not Connected" to tokens.mutedText
                    }
                    val lastSyncLabel = remember(fitnessUiState.syncState.lastSyncTimeMillis) {
                        fitnessUiState.syncState.lastSyncTimeMillis?.let { millis ->
                            val zdt = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
                            "Last sync: " + zdt.format(
                                DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.getDefault())
                            )
                        } ?: "Not synced yet"
                    }

                    Column {
                        SectionHeader(title = "Fitness & Health Connect")
                        Spacer(modifier = Modifier.height(8.dp))
                        ForestCard(
                            onClick = onOpenConnectFitness,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_health_connect_card")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FitnessCenter,
                                        contentDescription = null,
                                        tint = tokens.vibrantAccent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            "Connect / Manage Health Connect",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = "$coreGranted/$coreTotal read permissions • $lastSyncLabel",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tokens.mutedText
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                StatusPillBadge(label = hcBadge.first, color = hcBadge.second)
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Manage Health Connect",
                                    tint = tokens.mutedText
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        ForestCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "Auto-Refresh Fitness on Open",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "Refresh Health Connect records when opening the Fitness screen.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.mutedText
                                    )
                                }
                                Switch(
                                    checked = fitnessUiState.autoRefreshEnabled,
                                    onCheckedChange = onSetFitnessAutoRefresh,
                                    modifier = Modifier.testTag("fitness_auto_refresh_switch")
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "Periodic Background Refresh",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "Optional best-effort WorkManager refresh (every 6h). Requires Health Connect Background Read permission.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.mutedText
                                    )
                                }
                                Switch(
                                    checked = fitnessUiState.backgroundRefreshEnabled,
                                    onCheckedChange = onSetFitnessBackgroundRefresh,
                                    modifier = Modifier.testTag("fitness_background_refresh_switch")
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = stepGoalInput,
                                    onValueChange = { stepGoalInput = it.filter(Char::isDigit).take(6) },
                                    label = { Text("Daily Step Goal") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_step_goal_input")
                                )
                                BouncyPrimaryButton(
                                    label = "Save",
                                    modifier = Modifier.testTag("settings_step_goal_save"),
                                    onClick = {
                                        val goal = stepGoalInput.toIntOrNull() ?: 8000
                                        onUpdateDailyStepGoal(goal)
                                    }
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            BouncyOutlinedActionButton(
                                label = "Delete Local Fitness Data",
                                labelColor = tokens.missedColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("delete_local_fitness_data_button"),
                                onClick = { showDeleteFitnessConfirm = true }
                            )
                        }
                    }
                }
            }

            // Appearance & Haptics
            item {
                AnimatedForestEntry(index = 2) {
                    Column {
                        SectionHeader(title = "Appearance & Feedback")
                        Spacer(modifier = Modifier.height(8.dp))
                        ForestCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "Theme",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.mutedText
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ThemeMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = prefs.themeMode == mode,
                                        onClick = { onUpdateThemeMode(mode) },
                                        label = { Text(mode.label) },
                                        modifier = Modifier.testTag("theme_${mode.key.lowercase()}")
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Haptic Feedback", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Subtle tactile confirmation for navigation and check-ins.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.mutedText
                                    )
                                }
                                Switch(
                                    checked = prefs.hapticFeedbackEnabled,
                                    onCheckedChange = onUpdateHapticFeedback
                                )
                            }
                        }
                    }
                }
            }

            // Notifications shortcut
            item {
                AnimatedForestEntry(index = 3) {
                    ForestCard(onClick = onOpenNotifications, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Notifications & Reminders",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                val notifPermGranted = com.habitflow.app.worker.ReminderNotificationHelper.hasNotificationPermission(context)
                                Text(
                                    text = when {
                                        prefs.masterNotificationsEnabled && notifPermGranted ->
                                            "Active (${uiState.reminders.count { it.enabled }} enabled) • Custom tones & diagnostics"
                                        prefs.masterNotificationsEnabled ->
                                            "Permission required in Android Settings"
                                        else ->
                                            "Currently off • Custom tones & diagnostics"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (prefs.masterNotificationsEnabled && !notifPermGranted) {
                                        tokens.qazaColor
                                    } else {
                                        tokens.mutedText
                                    }
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Open reminders",
                                tint = tokens.mutedText
                            )
                        }
                    }
                }
            }

            // Study Goals & First Day of Week
            item {
                AnimatedForestEntry(index = 4) {
                    Column {
                        SectionHeader(title = "Study Goals & Calendar")
                        Spacer(modifier = Modifier.height(8.dp))
                        ForestCard(modifier = Modifier.fillMaxWidth()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = dailyGoalInput,
                                    onValueChange = {
                                        dailyGoalInput = it.filter(Char::isDigit).take(4)
                                    },
                                    label = { Text("Daily Goal (min)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = weeklyGoalInput,
                                    onValueChange = {
                                        weeklyGoalInput = it.filter(Char::isDigit).take(5)
                                    },
                                    label = { Text("Weekly Goal (min)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            BouncyPrimaryButton(
                                label = "Save Study Goals",
                                onClick = {
                                    val d = dailyGoalInput.toIntOrNull() ?: 120
                                    val w = weeklyGoalInput.toIntOrNull() ?: 840
                                    onUpdateStudyGoals(d, w)
                                }
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                "First Day of Week",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.mutedText
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(1 to "Monday", 7 to "Sunday", 6 to "Saturday").forEach { (dow, label) ->
                                    FilterChip(
                                        selected = prefs.firstDayOfWeek == dow,
                                        onClick = { onUpdateFirstDayOfWeek(dow) },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Data Backup, Restore & Export (Zero-permission SAF)
            item {
                AnimatedForestEntry(index = 5) {
                    Column {
                        SectionHeader(title = "Data Backup & Export")
                        Spacer(modifier = Modifier.height(8.dp))
                        ForestCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                BouncyOutlinedActionButton(
                                    label = "Backup JSON",
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_json_button"),
                                    onClick = {
                                        exportJsonLauncher.launch("habitflow_backup_${DateUtils.todayIso()}.json")
                                    }
                                )
                                BouncyOutlinedActionButton(
                                    label = "Restore JSON",
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("restore_json_button"),
                                    onClick = {
                                        importJsonLauncher.launch(arrayOf("application/json", "text/plain"))
                                    }
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            BouncyOutlinedActionButton(
                                label = "Export Study History (CSV)",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("export_csv_button"),
                                onClick = {
                                    exportCsvLauncher.launch("habitflow_study_${DateUtils.todayIso()}.csv")
                                }
                            )
                            if (exportStatus != null) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    exportStatus!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.vibrantAccent
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            BouncyPrimaryButton(
                                label = "Clear All Data",
                                containerColor = tokens.missedColor,
                                contentColor = MaterialTheme.colorScheme.onError,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("clear_all_data_button"),
                                onClick = { showClearConfirm = true }
                            )
                        }
                    }
                }
            }

            // Premium About & Developer Section
            item {
                AnimatedForestEntry(index = 6) {
                    AboutDeveloperSection(
                        onOpenFacebook = { SocialLinkHelper.openFacebookProfile(context) },
                        onOpenInstagram = { SocialLinkHelper.openInstagramProfile(context) }
                    )
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = tokens.cardSurface,
            title = { Text("Clear All HabitFlow Data?") },
            text = {
                Text("This permanently deletes all habits, study logs, books, Salah records, journal entries, and reminders from this device. Export a JSON backup first if you want to keep a copy.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClearAllData()
                        showClearConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.missedColor)
                ) {
                    Text("Clear Everything")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteFitnessConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteFitnessConfirm = false },
            containerColor = tokens.cardSurface,
            title = { Text("Delete Local Fitness Data?") },
            text = {
                Text("This removes locally imported fitness activities and daily summaries from HabitFlow only. Your original records inside Android Health Connect and other fitness apps will not be deleted or modified.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteLocalFitnessData()
                        showDeleteFitnessConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.missedColor)
                ) {
                    Text("Delete Local Copy")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteFitnessConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AboutDeveloperSection(
    onOpenFacebook: () -> Unit,
    onOpenInstagram: () -> Unit
) {
    val tokens = HabitFlowThemeTokens.colors

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(title = "About & Developer")
        Spacer(modifier = Modifier.height(8.dp))

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("about_developer_card"),
            shape = RoundedCornerShape(24.dp),
            color = tokens.cardSurface,
            border = BorderStroke(1.dp, tokens.cardBorder),
            shadowElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                tokens.navActivePill.copy(alpha = if (tokens.isDark) 0.42f else 0.28f),
                                Color.Transparent,
                                Color.Transparent
                            )
                        )
                    )
                    .padding(20.dp)
            ) {
                // App Identity Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(tokens.navActivePill)
                            .border(1.dp, tokens.vibrantAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "HabitFlow",
                            tint = tokens.vibrantAccent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "HabitFlow",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "A personal habit, study, Salah, fitness, and productivity tracker.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.mutedText
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))
                HorizontalDivider(color = tokens.cardBorder.copy(alpha = 0.75f), thickness = 1.dp)
                Spacer(modifier = Modifier.height(18.dp))

                // Developer Information
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        tokens.vibrantAccent.copy(alpha = 0.24f),
                                        tokens.navActivePill
                                    )
                                )
                            )
                            .border(1.dp, tokens.vibrantAccent.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "MA",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = tokens.softAccent
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "CREATED BY",
                            style = MaterialTheme.typography.labelSmall,
                            letterSpacing = 1.2.sp,
                            color = tokens.mutedText,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Md Sajjad Hossain Abir",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = tokens.softAccent
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        StatusPillBadge(
                            label = "From OAM",
                            color = tokens.vibrantAccent
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))
                HorizontalDivider(color = tokens.cardBorder.copy(alpha = 0.75f), thickness = 1.dp)
                Spacer(modifier = Modifier.height(16.dp))

                // Connect With Me
                Text(
                    text = "Connect With Me",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(10.dp))

                SocialConnectButton(
                    icon = SocialBrandIcons.Facebook,
                    label = "Facebook Profile",
                    subtitle = "Connect or join my community.",
                    badgeTint = tokens.vibrantAccent,
                    testTag = "about_facebook_button",
                    onClick = onOpenFacebook
                )
                Spacer(modifier = Modifier.height(10.dp))
                SocialConnectButton(
                    icon = SocialBrandIcons.Instagram,
                    label = "Instagram",
                    subtitle = "Follow me on Instagram.",
                    badgeTint = tokens.softAccent,
                    testTag = "about_instagram_button",
                    onClick = onOpenInstagram
                )

                Spacer(modifier = Modifier.height(18.dp))
                HorizontalDivider(color = tokens.cardBorder.copy(alpha = 0.65f), thickness = 1.dp)
                Spacer(modifier = Modifier.height(14.dp))

                // Footer
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Made with care by Md Sajjad Hossain Abir",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.mutedText,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "HabitFlow • Personal Productivity",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.softAccent,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun SocialConnectButton(
    icon: ImageVector,
    label: String,
    subtitle: String,
    badgeTint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val tokens = HabitFlowThemeTokens.colors
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHabitFlowHapticsEnabled.current

    Surface(
        onClick = {
            if (hapticsEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onClick()
        },
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .bouncyPressScale(interactionSource, pressedScale = 0.965f)
            .testTag(testTag),
        shape = RoundedCornerShape(16.dp),
        color = tokens.elevatedSurface,
        border = BorderStroke(1.dp, tokens.cardBorder),
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tokens.navActivePill)
                    .border(1.dp, badgeTint.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = badgeTint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.mutedText
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = "Open $label",
                tint = tokens.mutedText,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun BouncyPrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = HabitFlowThemeTokens.colors.vibrantAccent,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHabitFlowHapticsEnabled.current

    Button(
        onClick = {
            if (hapticsEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onClick()
        },
        interactionSource = interactionSource,
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .bouncyPressScale(interactionSource, pressedScale = 0.955f),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor
        )
    ) {
        Text(label, color = contentColor)
    }
}

@Composable
private fun BouncyOutlinedActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    labelColor: Color = Color.Unspecified
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHabitFlowHapticsEnabled.current

    OutlinedButton(
        onClick = {
            if (hapticsEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onClick()
        },
        interactionSource = interactionSource,
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .bouncyPressScale(interactionSource, pressedScale = 0.96f)
    ) {
        Text(text = label, color = labelColor)
    }
}
