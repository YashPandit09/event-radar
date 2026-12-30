package com.yashpandit.eventradar.ui.calendar

import com.yashpandit.eventradar.data.Discovery
import com.yashpandit.eventradar.data.RadarLogic
import com.yashpandit.eventradar.reminders.ApplicationDates
import com.yashpandit.eventradar.reminders.ReminderPlan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yashpandit.eventradar.model.CalendarEntry
import com.yashpandit.eventradar.model.EventUi
import com.yashpandit.eventradar.model.InternshipUi
import com.yashpandit.eventradar.ui.components.EmptyStateCard
import com.yashpandit.eventradar.ui.components.RadarFilterChip
import com.yashpandit.eventradar.ui.components.RadarIcons
import com.yashpandit.eventradar.ui.components.StatusBadge
import com.yashpandit.eventradar.ui.components.formatDisplayDate
import com.yashpandit.eventradar.ui.components.formatDisplayDateWithDay
import com.yashpandit.eventradar.ui.components.simulatedGlassCard
import com.yashpandit.eventradar.ui.theme.RadarRadii
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalendarScreen(
    applications: Map<String, ApplicationDates>,
    events: List<EventUi>,
    internships: List<InternshipUi>,
    topPadding: Dp = 0.dp,
    onOpenEvent: (EventUi) -> Unit,
    onOpenInternship: (InternshipUi) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val today = LocalDate.now(ReminderPlan.IST)
    var showMonthGrid by rememberSaveable { mutableStateOf(true) }
    val origin = rememberSaveable { YearMonth.from(today) }
    val center = 12000
    val pager = rememberPagerState(initialPage = center) { center * 2 + 1 }
    val scope = rememberCoroutineScope()
    var preferredDay by rememberSaveable { mutableIntStateOf(today.dayOfMonth) }
    fun monthAt(page: Int) = origin.plusMonths((page - center).toLong())
    val visibleMonth = monthAt(pager.currentPage)
    val selectedDate = visibleMonth.atDay(minOf(preferredDay, visibleMonth.lengthOfMonth()))
    fun step(delta: Int) {
        val target = (pager.currentPage + delta).coerceIn(0, pager.pageCount - 1)
        scope.launch { pager.animateScrollToPage(target) }
    }

    val entries = remember(events, internships, applications) {
        buildList {
            events.forEach { evUi ->
                if (evUi.item.myStatus.equals("Skipped", true) || RadarLogic.cancelled(evUi.item.eventStatus)) return@forEach
                val d = evUi.startDate ?: return@forEach
                add(
                    CalendarEntry(
                        "ev_${evUi.item.eventId}",
                        d,
                        evUi.item.name,
                        "${evUi.item.city.ifBlank { "Unconfirmed" }} · ${evUi.ratingText}",
                        evUi.item.rating,
                        false,
                        eventUi = evUi
                    )
                )
            }
            internships.forEach { intUi ->
                val item = intUi.item
                if (Discovery.tracking(intUi)) {
                    val dates = applications[item.internshipId] ?: return@forEach
                    for ((label, day) in listOf("Interview" to dates.interview, "Follow-up" to dates.followUp)) {
                        if (day != null) add(CalendarEntry("app_${item.internshipId}_$label", day,
                            "${item.role} @ ${item.company}", "$label · ${item.workMode}",
                            item.rating, true, internshipUi = intUi, dateKind = label))
                    }
                    return@forEach
                }
                if (!item.canApply || intUi.isClosed) return@forEach
                val d = intUi.deadlineDate ?: return@forEach
                add(
                    CalendarEntry(
                        "in_${intUi.item.internshipId}",
                        d,
                        "${intUi.item.role} @ ${intUi.item.company}",
                        "Deadline · ${intUi.item.workMode} · ${intUi.ratingText}",
                        intUi.item.rating,
                        true,
                        internshipUi = intUi
                    )
                )
            }
        }.sortedWith(compareBy<CalendarEntry> { it.date }.thenByDescending { it.rating })
    }
    val entriesByDate = remember(entries) { entries.groupBy { it.date } }
    val upcomingEntries = remember(entries, today) { entries.filter { !it.date.isBefore(today) } }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPadding, bottom = navBottom + 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "calendar_controls", contentType = { "controls" }) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RadarFilterChip(label = "Month", selected = showMonthGrid, onClick = { showMonthGrid = true })
                RadarFilterChip(label = "Agenda", selected = !showMonthGrid, onClick = { showMonthGrid = false })
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.align(Alignment.CenterVertically).padding(start = 4.dp)
                ) {
                    EventDotLegend("Event")
                    DeadlineRingLegend("Internship")
                }
            }
        }

        if (showMonthGrid) {
                item(key = "calendar_grid", contentType = { "grid" }) {
                    Box(modifier = Modifier.fillMaxWidth().simulatedGlassCard(RadarRadii.Card)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { step(-1) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month", tint = colors.onSurface)
                                }
                                Text(
                                    "${visibleMonth.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${visibleMonth.year}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.onSurface
                                )
                                IconButton(
                                    onClick = { step(1) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month", tint = colors.onSurface)
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth()) {
                                listOf("M", "T", "W", "T", "F", "S", "S").forEach { wd ->
                                    Text(
                                        wd,
                                        modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                                        textAlign = TextAlign.Center,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                            HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top) { page ->
                                val month = monthAt(page)
                                Column(Modifier.fillMaxWidth()) {
                                    val leadingBlanks = month.atDay(1).dayOfWeek.value - 1
                                    val totalDays = month.lengthOfMonth()
                                    val rows = (leadingBlanks + totalDays + 6) / 7
                                    for (r in 0 until rows) {
                                        Row(modifier = Modifier.fillMaxWidth()) {
                                            for (c in 0 until 7) {
                                                val dayNum = r * 7 + c - leadingBlanks + 1
                                                if (dayNum < 1 || dayNum > totalDays) {
                                                    Box(modifier = Modifier.weight(1f).heightIn(min = 48.dp))
                                                } else {
                                                    val date = month.atDay(dayNum)
                                                    val dayItems = entriesByDate[date].orEmpty()
                                                    val hasEvent = dayItems.any { !it.isInternship }
                                                    val hasDeadline = dayItems.any { it.isInternship }
                                                    val isSelected = date == selectedDate
                                                    val isToday = date == today
                                                    Box(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .heightIn(min = 48.dp)
                                                            .padding(2.dp)
                                                            .clip(RadarRadii.Chip)
                                                            .background(
                                                                if (isSelected) colors.primary
                                                                else colors.surface.copy(alpha = 0f)
                                                            )
                                                            .then(
                                                                if (isToday && !isSelected) {
                                                                    Modifier.border(BorderStroke(1.5.dp, colors.outline), RadarRadii.Chip)
                                                                } else Modifier
                                                            )
                                                            .clickable { preferredDay = date.dayOfMonth },
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                            Text(
                                                                "$dayNum",
                                                                style = MaterialTheme.typography.labelLarge,
                                                                color = if (isSelected) colors.onPrimary else colors.onSurface
                                                            )
                                                            if (hasEvent || hasDeadline) {
                                                                Spacer(Modifier.height(3.dp))
                                                                Row(
                                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                                    verticalAlignment = Alignment.CenterVertically
                                                                ) {
                                                                    if (hasEvent) {
                                                                        Box(
                                                                            Modifier
                                                                                .size(6.dp)
                                                                                .clip(CircleShape)
                                                                                .background(if (isSelected) colors.onPrimary else colors.onSurface)
                                                                        )
                                                                    }
                                                                    if (hasDeadline) {
                                                                        Box(
                                                                            Modifier
                                                                                .size(6.dp)
                                                                                .border(
                                                                                    width = 1.5.dp,
                                                                                    color = if (isSelected) colors.onPrimary else colors.tertiary,
                                                                                    shape = CircleShape
                                                                                )
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "selected_date_hdr", contentType = { "date_hdr" }) {
                    Text(
                        formatDisplayDateWithDay(selectedDate),
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                val dayEntries = entriesByDate[selectedDate].orEmpty()
                if (dayEntries.isEmpty()) {
                    item(key = "day_empty", contentType = { "empty" }) {
                        Box(modifier = Modifier.fillMaxWidth().simulatedGlassCard(RadarRadii.Card)) {
                            Text(
                                "Nothing scheduled on this date.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(dayEntries, key = { it.id }, contentType = { "cal_entry" }) { entry ->
                        CalendarEntryCard(entry) {
                            entry.eventUi?.let(onOpenEvent)
                            entry.internshipUi?.let(onOpenInternship)
                        }
                    }
                }
        } else {
            val listToShow = if (upcomingEntries.isNotEmpty()) upcomingEntries else entries
            if (listToShow.isEmpty()) {
                item(key = "agenda_empty", contentType = { "empty" }) {
                    EmptyStateCard("No dated items yet", "Pull down to refresh after the weekly run.")
                }
            } else {
                items(listToShow, key = { it.id }, contentType = { "cal_entry" }) { entry ->
                    CalendarEntryCard(entry, showDate = true) {
                        entry.eventUi?.let(onOpenEvent)
                        entry.internshipUi?.let(onOpenInternship)
                    }
                }
            }
        }
    }
}

@Composable
private fun EventDotLegend(label: String) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(colors.onSurface))
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun DeadlineRingLegend(label: String) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(7.dp).border(1.5.dp, colors.tertiary, CircleShape))
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun CalendarEntryCard(entry: CalendarEntry, showDate: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .simulatedGlassCard(RadarRadii.Card)
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (entry.isInternship) {
                    StatusBadge(
                        text = entry.dateKind,
                        containerColor = colors.tertiaryContainer,
                        contentColor = colors.onTertiaryContainer,
                        icon = RadarIcons.Clock
                    )
                } else {
                    StatusBadge(
                        text = if (entry.eventUi?.item?.isRegistered == true) "Registered" else "Event",
                        containerColor = colors.secondaryContainer,
                        contentColor = colors.onSecondaryContainer
                    )
                }
                if (showDate) {
                    Text(
                        formatDisplayDate(entry.date),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            Text(
                entry.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                entry.meta,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
