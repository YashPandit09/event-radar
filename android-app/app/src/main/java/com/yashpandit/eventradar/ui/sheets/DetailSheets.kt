package com.yashpandit.eventradar.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import com.yashpandit.eventradar.model.ConnectionItem
import com.yashpandit.eventradar.data.RadarLogic
import com.yashpandit.eventradar.model.EventUi
import com.yashpandit.eventradar.model.InternshipUi
import com.yashpandit.eventradar.reminders.ReminderPlan
import com.yashpandit.eventradar.reminders.ReminderScheduler
import com.yashpandit.eventradar.ui.RadarUiState
import com.yashpandit.eventradar.ui.components.BellToggleButton
import com.yashpandit.eventradar.ui.components.BulletLine
import com.yashpandit.eventradar.ui.components.FoldSendButton
import com.yashpandit.eventradar.ui.components.RadarFilterChip
import com.yashpandit.eventradar.ui.components.ScorePill
import com.yashpandit.eventradar.ui.components.SpecularButton
import com.yashpandit.eventradar.ui.components.StatusBadge
import com.yashpandit.eventradar.ui.components.PersonalNotes
import com.yashpandit.eventradar.ui.components.ApplicationTracker
import com.yashpandit.eventradar.ui.components.verificationText
import com.yashpandit.eventradar.reminders.ApplicationDates
import com.yashpandit.eventradar.data.Discovery
import com.yashpandit.eventradar.ui.components.UrgencyBadge
import com.yashpandit.eventradar.ui.components.formatDisplayDate
import com.yashpandit.eventradar.ui.components.formatDisplayDateWithDay
import com.yashpandit.eventradar.ui.theme.RadarRadii
import java.time.LocalDate

private val EVENT_ACTION_STATUSES = listOf("Interested", "Registered", "Attended", "Skipped")
private val INTERNSHIP_ACTION_STATUSES = listOf("Saved", "Applied", "Interviewing", "Rejected", "Offer", "Skipped")
private val SKIP_REASONS = listOf("Too far", "Low relevance", "Paid/expensive", "Eligibility", "Already know", "Date clash")

@Composable
private fun StatusHint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp)
    )
}

@Composable
fun ItemReminder(plan: ReminderPlan, state: RadarUiState, onToggle: (String, Boolean) -> Unit) {
    val active = plan.preferenceKey !in state.mutedItems
    val alarm = state.scheduledReminders.find { it.id == plan.id }
    if (plan.id in state.deliveredIds) {
        StatusHint("Reminder already sent for ${formatDisplayDate(plan.date)}.")
        return
    }
    Spacer(Modifier.height(8.dp))
    BellToggleButton(
        checked = active,
        onCheckedChange = { onToggle(plan.preferenceKey, it) },
        offLabel = "Reminder off",
        onLabel = "Reminder on",
        showBadge = false
    )
    StatusHint(when {
        !active -> "Muted on this device. Your status stays the same."
        !state.rules.permits(plan.kind) -> "This type of reminder is off in Settings."
        !state.remindersEnabled -> "All reminders are paused in Settings."
        state.notificationDiagnostics?.canPost == false -> "Notifications are blocked. Open Settings to allow them."
        alarm != null -> "Scheduled for ${ReminderScheduler.formatTriggerTime(alarm.triggerMs)}."
        else -> "Preparing your reminder…"
    })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventDetailSheetContent(
    evUi: EventUi,
    conflicts: List<EventUi>,
    onNotes: (String) -> Unit,
    reminder: @Composable (ReminderPlan) -> Unit,
    onOpenLink: () -> Unit,
    onCopyLink: () -> Unit,
    onShare: () -> Unit,
    onDirections: () -> Unit,
    onAddToCalendar: () -> Unit,
    onCopyOpeningLine: () -> Unit,
    onSelectStatus: (status: String, skipReason: String) -> Unit,
    onAddConnection: suspend (ConnectionItem) -> Result<Unit>
) {
    val colors = MaterialTheme.colorScheme
    val ev = evUi.item
    var showSkipReasons by rememberSaveable(ev.eventId) { mutableStateOf(false) }
    var showAddConnection by rememberSaveable(ev.eventId) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 32.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Text(
                ev.name,
                style = MaterialTheme.typography.headlineSmall,
                color = colors.onSurface,
                modifier = Modifier.weight(1f).padding(end = 12.dp)
            )
            ScorePill(evUi.ratingText)
        }
        evUi.startDate?.let { date ->
            Text(
                listOf(formatDisplayDateWithDay(date), ev.city).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (ev.myStatus.equals("New", true)) {
                if (!evUi.isPast && !evUi.registrationClosed)
                    StatusBadge(if (evUi.fresh) "NEW" else "OPEN", colors.secondaryContainer, colors.onSecondaryContainer)
            } else {
                StatusBadge(
                    ev.myStatus,
                    containerColor = if (ev.myStatus.equals("Skipped", true)) colors.surfaceContainerHighest else colors.secondaryContainer,
                    contentColor = if (ev.myStatus.equals("Skipped", true)) colors.onSurfaceVariant else colors.onSecondaryContainer
                )
            }
            evUi.urgencyLabel?.let { UrgencyBadge(it, isClosedOrPast = evUi.isPast || evUi.registrationClosed) }
            if (ev.skipReason.isNotBlank() && ev.myStatus.equals("Skipped", true)) {
                StatusBadge(ev.skipReason, colors.surfaceContainerHighest, colors.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(16.dp))

        if (conflicts.isNotEmpty()) {
            Text("Also registered on this date · " + conflicts.joinToString { it.item.name },
                color = colors.tertiary, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 12.dp))
        }
        // Open Link is the single filled primary CTA (restored SpecularButton); all others outlined.
        val compactPad = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SpecularButton(
                onClick = onOpenLink,
                enabled = RadarLogic.isWebLink(ev.officialLink),
                radius = 16.dp,
                tint = colors.primary,
                tintOpacity = 1.0f,
                textColor = colors.onPrimary,
                lineColor = colors.tertiary,
                baseColor = colors.outline,
                contentPadding = compactPad,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Text(if (evUi.registrationClosed || evUi.isPast) "View listing" else "Open Link", style = MaterialTheme.typography.labelLarge, color = colors.onPrimary, maxLines = 1)
            }
            OutlinedButton(
                onClick = onDirections,
                shape = RadarRadii.Button,
                border = BorderStroke(1.dp, colors.outline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                contentPadding = compactPad,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Directions", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (evUi.startDate != null) {
                OutlinedButton(
                    onClick = onAddToCalendar,
                    shape = RadarRadii.Button,
                    border = BorderStroke(1.dp, colors.outline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                    contentPadding = compactPad,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Calendar", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
            OutlinedButton(
                onClick = { showAddConnection = !showAddConnection },
                shape = RadarRadii.Button,
                border = BorderStroke(1.dp, colors.outline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                contentPadding = compactPad,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Log Person", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) {
            if (RadarLogic.isWebLink(ev.officialLink)) {
                OutlinedButton(
                    onClick = onCopyLink,
                    shape = RadarRadii.Button,
                    border = BorderStroke(1.dp, colors.outline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                    contentPadding = compactPad,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Copy Link", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
            OutlinedButton(
                onClick = onShare,
                shape = RadarRadii.Button,
                border = BorderStroke(1.dp, colors.outline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                contentPadding = compactPad,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }

        if (showAddConnection) {
            Spacer(Modifier.height(12.dp))
            QuickConnectionForm(
                eventName = ev.name,
                onSave = onAddConnection,
                onDone = { showAddConnection = false }
            )
        }

        Spacer(Modifier.height(12.dp))
        Text("Track status", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            EVENT_ACTION_STATUSES.forEach { st ->
                RadarFilterChip(
                    label = st,
                    selected = ev.myStatus.equals(st, true),
                    onClick = {
                        if (ev.myStatus.equals(st, true)) { showSkipReasons = false; onSelectStatus("New", "") }
                        else if (st == "Skipped") { showSkipReasons = true; onSelectStatus("Skipped", "") }
                        else { showSkipReasons = false; onSelectStatus(st, "") }
                    }
                )
            }
        }
        when {
            ev.isRegistered -> StatusHint("Registration deadlines are off. Manage attendance alerts in Settings.")
            evUi.registrationClosed -> StatusHint("Registration has closed.")
            ev.myStatus.equals("Interested", true) -> {
                val plan = ReminderPlan.event(ev, LocalDate.now(ReminderPlan.IST))
                if (plan != null) reminder(plan) else StatusHint("No upcoming registration or start date to remind you about.")
            }
            ev.myStatus.equals("New", true) && !evUi.isPast ->
                StatusHint("Interested enables reminders. Registered moves the event to the bottom and stops deadline alerts.")
            else -> StatusHint("Tap the selected status again to reset.")
        }
        if (showSkipReasons || ev.myStatus.equals("Skipped", true)) {
            Text(
                "Why skipped? (steers next week's scout)",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SKIP_REASONS.forEach { reason ->
                    RadarFilterChip(
                        label = reason,
                        selected = ev.skipReason == reason,
                        onClick = { onSelectStatus("Skipped", reason); showSkipReasons = false }
                    )
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp), color = colors.outlineVariant)

        val dateRangeText = if (ev.endDate.isNotBlank() && ev.endDate != ev.startDate) {
            "${formatDisplayDate(ev.startDate)} – ${formatDisplayDate(ev.endDate)}"
        } else {
            formatDisplayDate(ev.startDate)
        }
        PersonalNotes(ev.eventId, ev.userNotes, onNotes)
        DetailSection("Event Details") {
            BulletLine(verificationText(ev.lastVerified, ev.deadline), maxLines = 3)
            if (ev.travelTime.isNotBlank()) BulletLine("Travel time from Thane · " + ev.travelTime, maxLines = 3)
            if (ev.travelCost.isNotBlank()) BulletLine("Travel estimate · " + ev.travelCost, maxLines = 3)
            Discovery.tripBudget(ev.fees, ev.travelCost)?.let { BulletLine("Estimated ticket + travel · $it", maxLines = 2) }
            BulletLine("Date: $dateRangeText", maxLines = 3)
            BulletLine("Fees: ${ev.fees.ifBlank { "Unconfirmed" }}", maxLines = 3)
            if (ev.canRegister && ev.deadline.isNotBlank() && !ev.deadline.equals("Unconfirmed", true)) {
                BulletLine("Registration deadline: ${formatDisplayDate(ev.deadline)}", maxLines = 3)
            }
            if (ev.venue.isNotBlank() || ev.city.isNotBlank()) {
                BulletLine("Venue: ${listOf(ev.venue, ev.city).filter { it.isNotBlank() }.joinToString(", ")}", maxLines = 4)
            }
            if (ev.routeFromThane.isNotBlank() && !ev.routeFromThane.equals("Unconfirmed", true)) {
                BulletLine("Route from Thane: ${ev.routeFromThane}", maxLines = 4)
            }
        }
        if (evUi.whyBullets.isNotEmpty()) {
            DetailSection("Why it fits you") {
                evUi.whyBullets.forEach { BulletLine(it, maxLines = 5) }
            }
        }
        if (evUi.whoToMeetBullets.isNotEmpty()) {
            DetailSection("Who to meet") {
                evUi.whoToMeetBullets.forEach { BulletLine(it, maxLines = 3) }
            }
        }
        if (ev.projectToPitch.isNotBlank() && !ev.projectToPitch.equals("Unconfirmed", true)) {
            DetailSection("What to pitch") {
                Surface(
                    color = colors.surfaceContainer,
                    shape = RadarRadii.Card,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(ev.projectToPitch, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface, modifier = Modifier.padding(16.dp))
                }
            }
        }
        if (ev.openingLine.isNotBlank() && !ev.openingLine.equals("Unconfirmed", true)) {
            DetailSection("Opening line") {
                Surface(
                    color = colors.surfaceContainer,
                    shape = RadarRadii.Card,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "\"${ev.openingLine}\"",
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = FontStyle.Italic,
                            color = colors.onSurface
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onCopyOpeningLine,
                            shape = RadarRadii.Button,
                            border = BorderStroke(1.dp, colors.outline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Copy opening line", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InternshipDetailSheetContent(
    intUi: InternshipUi,
    dates: ApplicationDates,
    onDates: (ApplicationDates) -> Unit,
    onNotes: (String) -> Unit,
    reminder: @Composable (ReminderPlan) -> Unit,
    onApply: () -> Unit,
    onCopyLink: () -> Unit,
    onShare: () -> Unit,
    onDirections: () -> Unit,
    onCopyPitch: () -> Unit,
    onSelectStatus: (status: String, skipReason: String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val item = intUi.item
    var showSkipReasons by rememberSaveable(item.internshipId) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 32.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(item.role, style = MaterialTheme.typography.headlineSmall, color = colors.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(item.company, style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant)
            }
            ScorePill(intUi.ratingText)
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (item.myStatus.equals("New", true)) {
                if (!intUi.isClosed) StatusBadge(if (intUi.fresh) "NEW" else "OPEN", colors.secondaryContainer, colors.onSecondaryContainer)
            } else {
                StatusBadge(
                    item.myStatus,
                    containerColor = if (item.myStatus.equals("Skipped", true) || item.myStatus.equals("Rejected", true)) colors.surfaceContainerHighest else colors.secondaryContainer,
                    contentColor = if (item.myStatus.equals("Skipped", true) || item.myStatus.equals("Rejected", true)) colors.onSurfaceVariant else colors.onSecondaryContainer
                )
            }
            intUi.urgencyLabel?.let { UrgencyBadge(it, isClosedOrPast = intUi.isClosed) }
        }
        Spacer(Modifier.height(16.dp))
        // Open Apply Page is the single filled primary CTA (restored SpecularButton); Directions is outlined.
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SpecularButton(
                onClick = onApply,
                enabled = RadarLogic.isWebLink(item.applyLink),
                radius = 16.dp,
                tint = colors.primary,
                tintOpacity = 1.0f,
                textColor = colors.onPrimary,
                lineColor = colors.tertiary,
                baseColor = colors.outline,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Text(if (intUi.isClosed || !item.canApply) "View listing" else "Open Apply Page", style = MaterialTheme.typography.labelLarge, color = colors.onPrimary, maxLines = 1)
            }
            if (intUi.mapsDirectionsUrl != null) {
                OutlinedButton(
                    onClick = onDirections,
                    shape = RadarRadii.Button,
                    border = BorderStroke(1.dp, colors.outline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Place, contentDescription = "Directions", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Directions", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) {
            if (RadarLogic.isWebLink(item.applyLink)) {
                OutlinedButton(
                    onClick = onCopyLink,
                    shape = RadarRadii.Button,
                    border = BorderStroke(1.dp, colors.outline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Copy Link", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
            OutlinedButton(
                onClick = onShare,
                shape = RadarRadii.Button,
                border = BorderStroke(1.dp, colors.outline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Track status", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            INTERNSHIP_ACTION_STATUSES.forEach { st ->
                RadarFilterChip(
                    label = st,
                    selected = item.myStatus.equals(st, true),
                    onClick = {
                        if (item.myStatus.equals(st, true)) { showSkipReasons = false; onSelectStatus("New", "") }
                        else if (st == "Skipped") { showSkipReasons = true; onSelectStatus("Skipped", "") }
                        else { showSkipReasons = false; onSelectStatus(st, "") }
                    }
                )
            }
        }
        when {
            item.myStatus.equals("Saved", true) -> {
                val plan = ReminderPlan.internship(item, LocalDate.now(ReminderPlan.IST))
                if (plan != null) reminder(plan) else StatusHint("No upcoming application deadline to remind you about.")
            }
            item.myStatus.equals("New", true) && !intUi.isClosed -> StatusHint("Choose Saved for a deadline reminder.")
            else -> StatusHint("Application reminders are off. Tap the selected status again to reset.")
        }
        if (showSkipReasons || item.myStatus.equals("Skipped", true)) {
            Text(
                "Why skipped? (steers next week's scout)",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SKIP_REASONS.forEach { reason ->
                    RadarFilterChip(
                        label = reason,
                        selected = item.skipReason == reason,
                        onClick = { onSelectStatus("Skipped", reason); showSkipReasons = false }
                    )
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp), color = colors.outlineVariant)

        if (Discovery.tracking(intUi) || item.myStatus.equals("Rejected", true)) {
            ApplicationTracker(dates, onDates)
        }
        PersonalNotes(item.internshipId, item.userNotes, onNotes)
        DetailSection("Role Details") {
            BulletLine(verificationText(item.lastVerified, item.deadline), maxLines = 3)
            BulletLine("Mode: ${item.workMode.ifBlank { "Unconfirmed" }}", maxLines = 2)
            BulletLine("Location: ${item.location.ifBlank { "Unconfirmed" }}", maxLines = 2)
            BulletLine("Stipend: ${item.stipend.ifBlank { "Unconfirmed" }}", maxLines = 2)
            if (item.duration.isNotBlank() && !item.duration.equals("Unconfirmed", true)) {
                BulletLine("Duration: ${item.duration}", maxLines = 2)
            }
            if (item.deadline.isNotBlank() && !item.deadline.equals("Unconfirmed", true)) {
                BulletLine("Deadline: ${formatDisplayDate(item.deadline)}", maxLines = 2)
            }
        }
        if (intUi.whyBullets.isNotEmpty()) {
            DetailSection("Why it fits your portfolio") {
                intUi.whyBullets.forEach { BulletLine(it, maxLines = 5) }
            }
        }
        if (item.matchingProject.isNotBlank() && !item.matchingProject.equals("Unconfirmed", true)) {
            DetailSection("Matching project") {
                Surface(
                    color = colors.surfaceContainer,
                    shape = RadarRadii.Card,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(item.matchingProject, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface, modifier = Modifier.padding(16.dp))
                }
            }
        }
        if (item.pitchAngle.isNotBlank() && !item.pitchAngle.equals("Unconfirmed", true)) {
            DetailSection("Pitch angle") {
                Surface(
                    color = colors.surfaceContainer,
                    shape = RadarRadii.Card,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(item.pitchAngle, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onCopyPitch,
                            shape = RadarRadii.Button,
                            border = BorderStroke(1.dp, colors.outline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Copy pitch angle", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickConnectionForm(
    eventName: String,
    onSave: suspend (ConnectionItem) -> Result<Unit>,
    onDone: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var name by rememberSaveable { mutableStateOf("") }
    var company by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf("") }
    var contact by rememberSaveable { mutableStateOf("") }
    var followUp by rememberSaveable { mutableStateOf(LocalDate.now(ReminderPlan.IST).plusDays(3).toString()) }
    var notes by rememberSaveable { mutableStateOf("") }
    val validFollowUp = followUp.isBlank() || runCatching { LocalDate.parse(followUp.trim()) }.isSuccess
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.primary,
        unfocusedBorderColor = colors.outline,
        cursorColor = colors.tertiary,
        focusedLabelColor = colors.onSurface,
        unfocusedLabelColor = colors.onSurfaceVariant
    )

    Surface(
        color = colors.surfaceContainer,
        shape = RadarRadii.Card,
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Log Person", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(1024) },
                label = { Text("Name *") },
                singleLine = true,
                shape = RadarRadii.Button,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = company,
                    onValueChange = { company = it.take(1024) },
                    label = { Text("Company") },
                    singleLine = true,
                    shape = RadarRadii.Button,
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = role,
                    onValueChange = { role = it.take(1024) },
                    label = { Text("Role") },
                    singleLine = true,
                    shape = RadarRadii.Button,
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = contact,
                    onValueChange = { contact = it.take(1024) },
                    label = { Text("LinkedIn / Email") },
                    singleLine = true,
                    shape = RadarRadii.Button,
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = followUp,
                    onValueChange = { followUp = it.take(1024) },
                    label = { Text("Follow-up") },
                    isError = !validFollowUp,
                    supportingText = if (validFollowUp) null else ({ Text("Use YYYY-MM-DD") }),
                    singleLine = true,
                    shape = RadarRadii.Button,
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it.take(8192) },
                label = { Text("Context / Notes") },
                maxLines = 2,
                shape = RadarRadii.Button,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(4.dp))
            FoldSendButton(
                label = "Save to Connections CRM",
                pendingLabel = "Saving",
                successLabel = "Saved",
                retryLabel = "Try again",
                background = colors.surface.copy(alpha = 0f),
                contentColor = colors.onSurface,
                borderColor = colors.outline,
                successColor = colors.onSurface,
                errorColor = colors.error,
                enabled = name.isNotBlank() && validFollowUp,
                onSend = {
                    onSave(
                        ConnectionItem(
                            name = name.trim(),
                            company = company.trim(),
                            role = role.trim(),
                            event = eventName,
                            dateMet = LocalDate.now(ReminderPlan.IST).toString(),
                            contact = contact.trim(),
                            followUpDate = followUp.trim(),
                            notes = notes.trim()
                        )
                    )
                },
                onSuccess = onDone,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun DetailSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(bottom = 4.dp))
        content()
    }
}
