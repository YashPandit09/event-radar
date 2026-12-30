package com.yashpandit.eventradar.ui.events

import androidx.compose.foundation.layout.*
import androidx.compose.animation.core.tween
import com.yashpandit.eventradar.ui.components.rememberReducedMotion
import com.yashpandit.eventradar.ui.components.KeepFeedPosition
import com.yashpandit.eventradar.reminders.ReminderPlan
import com.yashpandit.eventradar.data.Discovery
import java.time.LocalDate
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yashpandit.eventradar.data.RadarLogic
import com.yashpandit.eventradar.model.EventUi
import com.yashpandit.eventradar.ui.components.EmptyStateCard
import com.yashpandit.eventradar.ui.components.EventSummaryCard
import com.yashpandit.eventradar.ui.components.FilterBar
import com.yashpandit.eventradar.ui.components.LocalScrollPaused
import com.yashpandit.eventradar.ui.components.SkeletonListPlaceholder
import com.yashpandit.eventradar.ui.components.SwipeableRadarCard
import kotlinx.coroutines.launch

private val FILTERS = listOf("Upcoming", "My week") + Discovery.eventFacets.take(2) +
    Discovery.eventModes.drop(1).take(2) + Discovery.eventFacets.drop(2) + Discovery.eventModes.drop(3)

@Composable
fun EventsScreen(
    events: List<EventUi>,
    isInitialLoading: Boolean,
    seen: Set<String>,
    onWeek: () -> Unit,
    listState: LazyListState,
    topPadding: Dp = 0.dp,
    onRetry: () -> Unit,
    onOpenDetail: (EventUi) -> Unit,
    onSwipeInterested: (EventUi) -> Unit,
    onSwipeSkipped: (EventUi) -> Unit
) {
    val scope = rememberCoroutineScope()
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val selectedFilter = selected.firstOrNull { it in Discovery.eventModes } ?: "Upcoming"
    var sortByDate by rememberSaveable { mutableStateOf(false) }
    val today = LocalDate.now(ReminderPlan.IST)
    val reducedMotion = rememberReducedMotion()
    val filtered = remember(events, selected, sortByDate, today, seen) {
        val matches = events.filter { Discovery.matches(it, selected, today, seen) }
        if ("Closing Soon" in selected) matches.sortedBy { it.daysUntilDeadline ?: Long.MAX_VALUE }
        else matches.sortedWith(RadarLogic.eventOrder(sortByDate, past = selectedFilter == "Past"))
    }
    val split = remember(filtered) { filtered.indexOfFirst { it.item.isRegistered } }
    val moved = remember(filtered) { filtered.filter { it.item.isRegistered }.map { it.item.eventId } }
    KeepFeedPosition(listState, moved)

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    if (isInitialLoading && events.isEmpty()) {
        SkeletonListPlaceholder(topPadding = topPadding)
        return
    }

    val scrollPaused = remember(listState) { derivedStateOf { listState.isScrollInProgress } }
    CompositionLocalProvider(LocalScrollPaused provides scrollPaused) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = topPadding, bottom = navBottom + 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "events_filter_bar", contentType = { "filter_bar" }) {
            FilterBar(
                options = FILTERS,
                selectedExtras = selected,
                selected = selectedFilter,
                sortLabel = when {
                    "Closing Soon" in selected -> null
                    !sortByDate -> "↓ Score"
                    selectedFilter == "Past" -> "↓ Date"
                    else -> "↑ Date"
                },
                onToggleSort = {
                    sortByDate = !sortByDate
                    scope.launch { listState.scrollToItem(0) }
                }
            ) { chip ->
                if (chip == "My week") {
                    onWeek()
                    return@FilterBar
                }
                selected = Discovery.toggle(selected, chip, Discovery.eventModes)
                scope.launch { listState.scrollToItem(0) }
            }
        }
        if (filtered.isEmpty()) {
            item(key = "events_empty", contentType = { "empty" }) {
                EmptyStateCard(
                    title = if (selected.isEmpty()) "No upcoming events" else "No matching events",
                    subtitle = if (events.isEmpty()) "Tap Refresh after the weekly scan."
                    else "Tap Upcoming to clear filters, or deselect a chip.",
                    actionLabel = if (events.isEmpty()) "Refresh" else if (selected.isNotEmpty()) "Clear filters" else null,
                    onAction = if (events.isEmpty()) onRetry else ({ selected = emptyList() })
                )
            }
        } else {
            itemsIndexed(filtered, key = { _, ev -> ev.item.eventId },
                contentType = { _, _ -> "event_card" }) { index, evUi ->
                Column(modifier = Modifier.padding(horizontal = 16.dp).then(
                    if (reducedMotion) Modifier else Modifier.animateItem(placementSpec = tween(360))
                )) {
                    if (index == split && selectedFilter != "Registered") {
                        Text(
                            "Registered (${filtered.size - split})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(vertical = 12.dp).semantics { heading() }
                        )
                    }
                    SwipeableRadarCard(
                        enabled = !evUi.isPast && !evUi.registrationClosed && (evUi.item.canRegister || evUi.item.myStatus == "Skipped"),
                        rightLabel = "Interested",
                        onSwipeRight = { onSwipeInterested(evUi) },
                        onSwipeLeft = { onSwipeSkipped(evUi) }
                    ) {
                        EventSummaryCard(evUi) { onOpenDetail(evUi) }
                    }
                }
            }
        }
    }
    }
}
