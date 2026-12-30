package com.yashpandit.eventradar.ui.components

import android.app.DatePickerDialog
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yashpandit.eventradar.data.Discovery
import com.yashpandit.eventradar.data.RadarLogic
import com.yashpandit.eventradar.reminders.AlertRules
import com.yashpandit.eventradar.reminders.ApplicationDates
import com.yashpandit.eventradar.reminders.ReminderPlan
import com.yashpandit.eventradar.ui.RadarUiState
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun KeepFeedPosition(state: LazyListState, moved: List<String>) {
    // The first visible card can move to the bottom. Avoid following it there.
    var previous by remember { mutableStateOf(moved) }
    SideEffect {
        val anchor = state.layoutInfo.visibleItemsInfo.firstOrNull()?.key as? String
        if (anchor != null && anchor in moved && anchor !in previous) {
            state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
        }
        previous = moved
    }
}

fun lastSyncLabel(ms: Long): String {
    if (ms <= 0L) return "Waiting for first phone sync"
    val fmt = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH)
    return "Phone synced " + Instant.ofEpochMilli(ms).atZone(ReminderPlan.IST).format(fmt) + " IST"
}

@Composable
fun MyWeek(
    state: RadarUiState,
    event: (String) -> Unit,
    role: (String) -> Unit,
    seen: (Set<String>) -> Unit
) {
    val today = LocalDate.now(ReminderPlan.IST)
    val freshEvents = state.events.filter { Discovery.fresh(it, state.seen, today) }.sortedByDescending { it.item.rating }
    val freshRoles = state.internships.filter { Discovery.fresh(it, state.seen, today) }.sortedByDescending { it.item.rating }
    val keys = (freshEvents.map { "e:" + it.item.eventId } + freshRoles.map { "i:" + it.item.internshipId }).toSet()
    val booked = state.events.filter { !it.isPast && it.item.isRegistered }.sortedBy { it.startDate ?: LocalDate.MAX }
    val closing = state.events.filter { it.isClosingSoon }.sortedBy { it.daysUntilDeadline }
    val closingJobs = state.internships.filter { Discovery.matches(it, listOf("Closing Soon"), today, state.seen) }
    val applications = state.internships.filter { Discovery.tracking(it) }.sortedBy {
        state.applications[it.item.internshipId]?.followUp ?: LocalDate.MAX
    }
    val weekend = Discovery.weekend(state.events, today)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
        .padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val colors = MaterialTheme.colorScheme
        Column {
            Text("My week", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(lastSyncLabel(state.lastSync), style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
        }
        Surface(shape = RoundedCornerShape(20.dp), color = colors.secondaryContainer) {
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                listOf("New" to keys.size, "Closing soon" to closing.size + closingJobs.size,
                    "Registered" to booked.size).forEachIndexed { index, (label, count) ->
                    if (index > 0) VerticalDivider(Modifier.height(36.dp), color = colors.outline.copy(alpha = 0.35f))
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {},
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(count.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(label, style = MaterialTheme.typography.labelMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        }
        booked.firstOrNull()?.let { next ->
            SectionTitle("Next registered event")
            WeekRow(next.item.name, formatDisplayDate(next.item.startDate, "Date unconfirmed") + " · " + next.item.city) {
                event(next.item.eventId)
            }
        }
        if (keys.isNotEmpty()) {
            SectionTitle("New since Sunday")
            freshEvents.forEach { ev ->
                WeekRow(ev.item.name, formatDisplayDate(ev.item.startDate, "Date unconfirmed") + " · " + ev.ratingText) {
                    event(ev.item.eventId)
                }
            }
            freshRoles.forEach { job ->
                WeekRow(job.item.role, "Internship · " + job.item.company + " · " + job.ratingText) { role(job.item.internshipId) }
            }
            OutlinedButton(onClick = { seen(keys) }, modifier = Modifier.fillMaxWidth()) { Text("Mark all ${keys.size} as seen") }
        }
        if (closing.isNotEmpty() || closingJobs.isNotEmpty()) {
            SectionTitle("Closing soon")
            closing.forEach { ev -> WeekRow(ev.item.name, formatDisplayDate(ev.item.deadline)) { event(ev.item.eventId) } }
            closingJobs.sortedBy { it.deadlineDate }.forEach { job ->
                WeekRow(job.item.company + " · " + job.item.role, formatDisplayDate(job.item.deadline)) { role(job.item.internshipId) }
            }
        }
        SectionTitle("Weekend plan")
        if (weekend.isEmpty()) Text("No matching events this weekend.", style = MaterialTheme.typography.bodyMedium)
        weekend.forEach { ev ->
            val reason = when {
                Discovery.conflicts(ev, state.events).isNotEmpty() -> "Date conflict"
                ev.item.isRegistered -> "Registered"
                else -> "Suggested · " + ev.ratingText
            }
            WeekRow(ev.item.name, formatDisplayDate(ev.item.startDate) + " · " + reason) { event(ev.item.eventId) }
        }
        if (applications.isNotEmpty()) {
            SectionTitle("Applications")
            applications.forEach { job ->
                val dates = state.applications[job.item.internshipId]
                val timing = listOfNotNull(job.item.myStatus,
                    dates?.interview?.takeUnless { it < today }?.let { "Interview " + formatDisplayDate(it) },
                    dates?.followUp?.let { "Follow up " + formatDisplayDate(it) }).joinToString(" · ")
                WeekRow(job.item.company + " · " + job.item.role, timing) { role(job.item.internshipId) }
            }
        }
    }
}

@Composable
private fun SectionTitle(label: String) {
    Text(label, Modifier.padding(top = 10.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun WeekRow(title: String, subtitle: String, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = open, shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerHigh, contentColor = colors.onSurface) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
fun PersonalNotes(id: String, value: String, onSave: (String) -> Unit) {
    var text by rememberSaveable(id) { mutableStateOf("") }
    var editing by rememberSaveable(id) { mutableStateOf(false) }
    if (editing) {
        OutlinedTextField(text, { text = it.take(16384) }, Modifier.fillMaxWidth().padding(top = 12.dp), minLines = 2,
            maxLines = 6, label = { Text("My notes") }, supportingText = { Text("Syncs to your private tracker") })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { text = value; editing = false }) { Text("Cancel") }
            OutlinedButton(enabled = text.trim() != value, onClick = {
                onSave(text.trim())
                editing = false
            }) { Text("Save notes") }
        }
    } else {
        if (value.isNotBlank()) Text(value, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = { text = value; editing = true }) { Text(if (value.isBlank()) "Add notes" else "Edit notes") }
    }
}

@Composable
fun ApplicationTracker(dates: ApplicationDates, onChange: (ApplicationDates) -> Unit) {
    Text("Application dates · on this phone", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
    DateControl("Applied", dates.applied) { onChange(dates.copy(applied = it)) }
    DateControl("Interview", dates.interview) { onChange(dates.copy(interview = it)) }
    DateControl("Follow up", dates.followUp) { onChange(dates.copy(followUp = it)) }
}

@Composable
private fun DateControl(label: String, value: LocalDate?, update: (LocalDate?) -> Unit) {
    val ctx = LocalContext.current
    var choosing by rememberSaveable { mutableStateOf(false) }
    if (choosing) {
        val currentUpdate by rememberUpdatedState(update)
        DisposableEffect(ctx) {
            val initial = value ?: LocalDate.now(ReminderPlan.IST)
            val dialog = DatePickerDialog(ctx, { _, y, m, d -> currentUpdate(LocalDate.of(y, m + 1, d)) },
                initial.year, initial.monthValue - 1, initial.dayOfMonth)
            dialog.setOnDismissListener { choosing = false }
            dialog.show()
            onDispose {
                dialog.setOnDismissListener(null)
                dialog.dismiss()
            }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = { choosing = true }) { Text(value?.let { formatDisplayDate(it) } ?: "Set date") }
        if (value != null) TextButton(onClick = { update(null) }) { Text("Clear") }
    }
}

fun verificationText(raw: String, deadline: String): String {
    val verified = RadarLogic.parseLocalDate(raw)
    val today = LocalDate.now(ReminderPlan.IST)
    return listOfNotNull(
        verified?.let { "Last checked " + formatDisplayDate(it) } ?: "Verification date unknown",
        if (verified != null && verified < today.minusDays(8)) "Recheck the source" else null,
        if (RadarLogic.parseLocalDate(deadline) == null) "Deadline unconfirmed" else null
    ).joinToString(" · ")
}

@Composable
fun AlertOptions(rules: AlertRules, change: (AlertRules) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { expanded = !expanded }) {
        Text(if (expanded) "Hide alert options" else "Alert types & quiet hours")
    }
    if (!expanded) return
    Column(Modifier.fillMaxWidth()) {
        Toggle("Weekly discoveries", rules.weekly) { change(rules.copy(weekly = it)) }
        Toggle("Interested event deadlines", rules.events) { change(rules.copy(events = it)) }
        Toggle("Saved internship deadlines", rules.jobs) { change(rules.copy(jobs = it)) }
        Toggle("Registered events · 6 PM the day before", rules.attendance) { change(rules.copy(attendance = it)) }
        Toggle("Cancellations, date and venue changes", rules.changes) { change(rules.copy(changes = it)) }
        Toggle("Contact and application follow-ups", rules.followUps) { change(rules.copy(followUps = it)) }
        Toggle("Quiet hours · IST", rules.quiet) { change(rules.copy(quiet = it)) }
        if (rules.quiet) {
            Row {
                HourButton("From", rules.start, rules.end) { change(rules.copy(start = it)) }
                HourButton("Until", rules.end, rules.start) { change(rules.copy(end = it)) }
            }
            Text("Alerts wait until quiet hours end. Expired alerts are dropped.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Toggle(title: String, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = enabled, onCheckedChange = change)
    }
}

@Composable
private fun HourButton(title: String, value: Int, exclude: Int, choose: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    fun label(hour: Int) = "%02d:00".format(Locale.ENGLISH, hour)
    Box {
        TextButton(onClick = { open = true }) { Text(title + " " + label(value)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (hour in 0..23) DropdownMenuItem(text = { Text(label(hour)) }, enabled = hour != exclude,
                onClick = { choose(hour); open = false })
        }
    }
}
