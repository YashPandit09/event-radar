package com.yashpandit.eventradar.ui.tools

import androidx.compose.ui.res.stringResource
import com.yashpandit.eventradar.R

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yashpandit.eventradar.data.RadarLogic
import com.yashpandit.eventradar.model.ConnectionItem
import com.yashpandit.eventradar.model.ScoutRunInfo
import com.yashpandit.eventradar.ui.components.AlertOptions
import com.yashpandit.eventradar.ui.components.lastSyncLabel
import com.yashpandit.eventradar.reminders.AlertRules
import com.yashpandit.eventradar.reminders.NotificationDiagnostics
import com.yashpandit.eventradar.reminders.ReminderScheduler
import com.yashpandit.eventradar.reminders.ScheduledReminderInfo
import com.yashpandit.eventradar.ui.components.BellToggleButton
import com.yashpandit.eventradar.ui.components.EnableWindowBlurBehind
import com.yashpandit.eventradar.ui.components.FoldSendButton
import com.yashpandit.eventradar.ui.components.RadarFilterChip
import com.yashpandit.eventradar.ui.components.RadarIcons
import com.yashpandit.eventradar.ui.components.StatusBadge
import com.yashpandit.eventradar.ui.components.formatDisplayDate
import com.yashpandit.eventradar.ui.components.rememberFrostedSheetColor
import com.yashpandit.eventradar.ui.theme.RadarRadii
import com.yashpandit.eventradar.ui.theme.ThemeMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolsSheetContent(
    themeMode: ThemeMode,
    onSetThemeMode: (ThemeMode) -> Unit,
    scoutRun: ScoutRunInfo?,
    scoutDaysAgo: Long?,
    rules: AlertRules,
    lastSync: Long,
    onRules: (AlertRules) -> Unit,
    connections: List<ConnectionItem>,
    remindersEnabled: Boolean,
    notificationDiagnostics: NotificationDiagnostics?,
    scheduledReminders: List<ScheduledReminderInfo>,
    onToggleReminders: (Boolean) -> Unit,
    onRequestNotifPermission: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onSendTestNotification: () -> Unit,
    onScheduleTestReminder: () -> Unit,
    onSubmitFeedback: suspend (String) -> Result<Unit>,
    onOpenBatterySettings: () -> Unit,
    onShareCrashLog: () -> Unit,
    onAddManualInboxLink: suspend (String, String) -> Result<Unit>,
    pendingCount: Int,
    onSignOut: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var feedbackText by rememberSaveable { mutableStateOf("") }
    var inboxUrl by rememberSaveable { mutableStateOf("") }
    var inboxNote by rememberSaveable { mutableStateOf("") }
    var confirmSignOut by remember { mutableStateOf(false) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.primary,
        unfocusedBorderColor = colors.outline,
        cursorColor = colors.tertiary,
        focusedLabelColor = colors.onSurface,
        unfocusedLabelColor = colors.onSurfaceVariant,
        errorBorderColor = colors.error,
        errorLabelColor = colors.error
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, color = colors.onSurface)

        // Appearance: System / Light / Dark (saved immediately, applied before first frame on restart)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Appearance", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThemeMode.entries.forEach { mode ->
                    RadarFilterChip(
                        label = mode.label,
                        selected = themeMode == mode,
                        onClick = { onSetThemeMode(mode) }
                    )
                }
            }
        }

        HorizontalDivider(color = colors.outlineVariant)

        // Only pending, non-test alarms count towards the badge.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Reminders", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                Text(
                    if (remindersEnabled) "Deadlines and follow-ups" else "Paused on this device",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            BellToggleButton(
                checked = remindersEnabled,
                onCheckedChange = onToggleReminders,
                offLabel = "Paused",
                onLabel = "Active",
                count = scheduledReminders.count { it.kind != "Test" },
                showBadge = true,
                showClapper = true,
                showWaves = true
            )
        }

        Text(
            "Interested events and Saved internships get one alert two days before the deadline at 9 AM IST, or right away if closer. " +
                "An unknown event deadline uses the start date. Registered events never receive registration deadlines.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )

        AlertOptions(rules, onRules)

        // Notification permission diagnostics, tests, and scheduled reminders list
        val diagHasIssue = notificationDiagnostics != null && (
            !notificationDiagnostics.canPost ||
                !notificationDiagnostics.highPriority ||
                !notificationDiagnostics.channelHasSound
            )
        Surface(
            color = if (diagHasIssue) colors.tertiaryContainer else colors.surfaceContainer,
            shape = RadarRadii.Card,
            border = BorderStroke(1.dp, colors.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        if (diagHasIssue) RadarIcons.Alert else RadarIcons.Clock,
                        contentDescription = null,
                        tint = if (diagHasIssue) colors.onTertiaryContainer else colors.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        "Notification Status",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (diagHasIssue) colors.onTertiaryContainer else colors.onSurface
                    )
                }
                Text(
                    notificationDiagnostics?.summary ?: "Checking notification status…",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (diagHasIssue) colors.onTertiaryContainer else colors.onSurfaceVariant
                )
                if (notificationDiagnostics != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!notificationDiagnostics.runtimePermGranted || !notificationDiagnostics.notificationsEnabled || notificationDiagnostics.channelMuted) {
                            OutlinedButton(
                                onClick = onRequestNotifPermission,
                                shape = RadarRadii.Button,
                                border = BorderStroke(1.dp, colors.outline),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Allow / Fix", style = MaterialTheme.typography.labelLarge)
                            }
                        } else {
                            OutlinedButton(
                                onClick = onOpenNotificationSettings,
                                shape = RadarRadii.Button,
                                border = BorderStroke(1.dp, colors.outline),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Channel Settings", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        if (!notificationDiagnostics.exactAlarmsAllowed) {
                            OutlinedButton(
                                onClick = onOpenExactAlarmSettings,
                                shape = RadarRadii.Button,
                                border = BorderStroke(1.dp, colors.outline),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Exact Alarms", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onSendTestNotification,
                        enabled = notificationDiagnostics?.canPost == true,
                        shape = RadarRadii.Button,
                        border = BorderStroke(1.dp, colors.outline),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Send test notification", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onScheduleTestReminder,
                        enabled = notificationDiagnostics?.canPost == true,
                        shape = RadarRadii.Button,
                        border = BorderStroke(1.dp, colors.outline),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Test reminder in 1 min", style = MaterialTheme.typography.labelLarge)
                    }
                }
                HorizontalDivider(color = colors.outlineVariant)
                Text(
                    "Scheduled Reminders (${scheduledReminders.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurface
                )
                if (scheduledReminders.isEmpty()) {
                    Text(
                        if (remindersEnabled) "No reminders scheduled. Choose Interested on an event or Saved on an internship."
                        else "Resume reminders to schedule alerts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                } else {
                    scheduledReminders.take(10).forEach { rem ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    rem.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                                Text(
                                    ReminderScheduler.formatTriggerTime(rem.triggerMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            StatusBadge(
                                text = rem.kind,
                                containerColor = if (rem.kind == "Test") colors.tertiaryContainer else colors.secondaryContainer,
                                contentColor = if (rem.kind == "Test") colors.onTertiaryContainer else colors.onSecondaryContainer
                            )
                        }
                    }
                }
            }
        }

        // Weekly Scout Status
        val stale = (scoutDaysAgo ?: 0L) > 8L
        Surface(
            color = if (stale) colors.tertiaryContainer else colors.surfaceContainer,
            shape = RadarRadii.Card,
            border = BorderStroke(1.dp, colors.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (stale) {
                        Icon(RadarIcons.Alert, contentDescription = null, tint = colors.onTertiaryContainer, modifier = Modifier.size(18.dp))
                    }
                    Text(
                        "Weekly Scout Status",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (stale) colors.onTertiaryContainer else colors.onSurface
                    )
                }
                Text(lastSyncLabel(lastSync), style = MaterialTheme.typography.bodySmall)
                if (scoutRun == null) {
                    Text(
                        "No scout run recorded yet. Pull to refresh after syncing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                } else {
                    Text(
                        "Last scouted: ${if (scoutDaysAgo == 0L) "Today" else "${scoutDaysAgo ?: "?"} day(s) ago"}${if (stale) " — overdue" else ""}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (stale) colors.onTertiaryContainer else colors.onSurface
                    )
                    Text(
                        "+${scoutRun.eventsAdded} events · +${scoutRun.internshipsAdded} internships · ${scoutRun.sourcesChecked} sources checked",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (stale) colors.onTertiaryContainer else colors.onSurfaceVariant
                    )
                    if (scoutRun.errors.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            Icon(RadarIcons.Alert, contentDescription = null, tint = colors.onTertiaryContainer, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                            Text(
                                scoutRun.errors,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onTertiaryContainer
                            )
                        }
                    }
                }
            }
        }

        // Steer Next Week's Scout
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Steer Next Week's Scout", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            OutlinedTextField(
                value = feedbackText,
                onValueChange = { feedbackText = it.take(8192) },
                label = { Text("Feedback (e.g. 'more FinTech remote internships')") },
                minLines = 2,
                shape = RadarRadii.Button,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            FoldSendButton(
                label = "Send Feedback to Scout",
                pendingLabel = "Sending",
                successLabel = "Sent",
                retryLabel = "Try again",
                background = colors.surface.copy(alpha = 0f),
                contentColor = colors.onSurface,
                borderColor = colors.outline,
                successColor = colors.onSurface,
                errorColor = colors.error,
                enabled = feedbackText.isNotBlank(),
                onSend = {
                    val msg = feedbackText.trim()
                    onSubmitFeedback(msg)
                },
                onSuccess = { feedbackText = "" },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Quick Inbox Link
        val inboxValid = RadarLogic.isSafeHttpsUrl(inboxUrl)
        val inboxInvalid = inboxUrl.isNotBlank() && !inboxValid
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Quick Inbox Link", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            Text(
                stringResource(R.string.share_links_hint, stringResource(R.string.app_name)),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
            OutlinedTextField(
                value = inboxUrl,
                onValueChange = { inboxUrl = it.take(8192) },
                label = { Text("https://…") },
                isError = inboxInvalid,
                supportingText = if (inboxInvalid) {
                    {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(RadarIcons.Alert, contentDescription = null, tint = colors.error, modifier = Modifier.size(14.dp))
                            Text("Enter a valid https:// URL.", color = colors.error, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                } else null,
                singleLine = true,
                shape = RadarRadii.Button,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = inboxNote,
                onValueChange = { inboxNote = it.take(8192) },
                label = { Text("Optional note") },
                singleLine = true,
                shape = RadarRadii.Button,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            FoldSendButton(
                label = "Queue Link for Scout",
                pendingLabel = "Queueing",
                successLabel = "Queued",
                retryLabel = "Try again",
                background = colors.surface.copy(alpha = 0f),
                contentColor = colors.onSurface,
                borderColor = colors.outline,
                successColor = colors.onSurface,
                errorColor = colors.error,
                enabled = inboxValid,
                onSend = {
                    val u = inboxUrl.trim()
                    val n = inboxNote.trim()
                    onAddManualInboxLink(u, n)
                },
                onSuccess = { inboxUrl = ""; inboxNote = "" },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Connections CRM list
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Connections (${connections.size})", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            if (connections.isEmpty()) {
                Text(
                    "Tap 'Log Person' inside any event sheet to track founders and recruiters you meet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            } else {
                connections.take(8).forEach { c ->
                    Surface(
                        color = colors.surfaceContainer,
                        shape = RadarRadii.Card,
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "${c.name}${if (c.company.isNotBlank()) " · ${c.company}" else ""}",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurface
                            )
                            val meta = listOf(
                                c.role,
                                c.event,
                                if (c.followUpDate.isNotBlank()) "Follow-up: ${formatDisplayDate(c.followUpDate)}" else ""
                            ).filter { it.isNotBlank() }.joinToString(" · ")
                            if (meta.isNotBlank()) {
                                Text(meta, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            if (c.contact.isNotBlank()) {
                                Text(c.contact, style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = colors.outlineVariant)

        // Diagnostics & battery shortcut
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onOpenBatterySettings,
                shape = RadarRadii.Button,
                border = BorderStroke(1.dp, colors.outline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Text("Battery Settings", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
            OutlinedButton(
                onClick = onShareCrashLog,
                shape = RadarRadii.Button,
                border = BorderStroke(1.dp, colors.outline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Text("Crash Log", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }

        // Account: Logout moved out of header into Settings with confirmation dialog
        OutlinedButton(
            onClick = { confirmSignOut = true },
            shape = RadarRadii.Button,
            border = BorderStroke(1.dp, colors.error),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text("Log out", style = MaterialTheme.typography.labelLarge)
        }
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            shape = RadarRadii.Dialog,
            containerColor = rememberFrostedSheetColor(colors.surfaceContainerHigh),
            icon = { EnableWindowBlurBehind(); Icon(RadarIcons.Alert, contentDescription = null, tint = colors.error) },
            title = { Text(stringResource(R.string.logout_title, stringResource(R.string.app_name)), style = MaterialTheme.typography.titleLarge, color = colors.onSurface) },
            text = {
                Text(
                    "This clears the saved session, cached lists and application dates on this phone." +
                        if (pendingCount > 0) " You still have $pendingCount unsynced change(s). Logging out will discard them." else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
            },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        confirmSignOut = false
                        onSignOut()
                    },
                    shape = RadarRadii.Button,
                    border = BorderStroke(1.dp, colors.error),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Log out", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmSignOut = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
                }
            }
        )
    }
}

/** Dialog shown when the user shares a link from another app. */
@Composable
fun ShareInboxDialog(
    initialUrl: String,
    initialTitle: String,
    onDismiss: () -> Unit,
    onSave: suspend (url: String, title: String, note: String) -> Result<Unit>
) {
    val colors = MaterialTheme.colorScheme
    var url by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }
    var title by rememberSaveable(initialTitle) { mutableStateOf(initialTitle) }
    var note by rememberSaveable { mutableStateOf("") }
    val valid = RadarLogic.isSafeHttpsUrl(url)
    val invalid = url.isNotBlank() && !valid
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.primary,
        unfocusedBorderColor = colors.outline,
        cursorColor = colors.tertiary,
        errorBorderColor = colors.error
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RadarRadii.Dialog,
        containerColor = rememberFrostedSheetColor(colors.surfaceContainerHigh),
        title = { EnableWindowBlurBehind(); Text("Save to Scout Inbox", style = MaterialTheme.typography.titleLarge, color = colors.onSurface) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Next weekly run will verify and score this link.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it.take(8192) },
                    label = { Text("HTTPS Link") },
                    isError = invalid,
                    supportingText = if (invalid) {
                        {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(RadarIcons.Alert, contentDescription = null, tint = colors.error, modifier = Modifier.size(14.dp))
                                Text("Enter a valid https:// URL.", color = colors.error, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = RadarRadii.Button,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(512) },
                    label = { Text("Title (optional)") },
                    singleLine = true,
                    shape = RadarRadii.Button,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(8192) },
                    label = { Text("Note (optional)") },
                    maxLines = 2,
                    shape = RadarRadii.Button,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                FoldSendButton(
                    label = "Save to Inbox",
                    pendingLabel = "Saving",
                    successLabel = "Saved",
                    retryLabel = "Try again",
                    background = colors.surface.copy(alpha = 0f),
                    contentColor = colors.onSurface,
                    borderColor = colors.outline,
                    successColor = colors.onSurface,
                    errorColor = colors.error,
                    enabled = valid,
                    onSend = { onSave(url.trim(), title.trim(), note.trim()) },
                    onSuccess = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Close", style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
            }
        }
    )
}
