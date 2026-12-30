package com.yashpandit.eventradar.ui.internships

import androidx.compose.foundation.layout.*
import androidx.compose.animation.core.tween
import com.yashpandit.eventradar.ui.components.rememberReducedMotion
import com.yashpandit.eventradar.ui.components.KeepFeedPosition
import com.yashpandit.eventradar.reminders.ReminderPlan
import com.yashpandit.eventradar.data.Discovery
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yashpandit.eventradar.model.InternshipUi
import com.yashpandit.eventradar.ui.components.EmptyStateCard
import com.yashpandit.eventradar.ui.components.FilterBar
import com.yashpandit.eventradar.ui.components.InternshipSummaryCard
import com.yashpandit.eventradar.ui.components.LocalScrollPaused
import com.yashpandit.eventradar.ui.components.SkeletonListPlaceholder
import com.yashpandit.eventradar.ui.components.SwipeableRadarCard
import kotlinx.coroutines.launch
import java.time.LocalDate

private val FILTERS = listOf("Open", "My week") + Discovery.roleFacets.take(2) +
    Discovery.roleModes.drop(1).take(2) + Discovery.roleFacets.drop(2) + Discovery.roleModes.drop(3)

@Composable
fun InternshipsScreen(
    internships: List<InternshipUi>,
    isInitialLoading: Boolean,
    seen: Set<String>,
    onWeek: () -> Unit,
    listState: LazyListState,
    topPadding: Dp = 0.dp,
    onRetry: () -> Unit,
    onOpenDetail: (InternshipUi) -> Unit,
    onSwipeSaved: (InternshipUi) -> Unit,
    onSwipeSkipped: (InternshipUi) -> Unit
) {
    val scope = rememberCoroutineScope()
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val selectedFilter = selected.firstOrNull { it in Discovery.roleModes } ?: "Open"
    var sortByDeadline by rememberSaveable { mutableStateOf(false) }
    val today = LocalDate.now(ReminderPlan.IST)
    val reducedMotion = rememberReducedMotion()
    val filtered = remember(internships, selected, sortByDeadline, today, seen) {
        val matches = internships.filter { Discovery.matches(it, selected, today, seen) }
        val order = if (sortByDeadline || "Closing Soon" in selected) {
            compareBy<InternshipUi> { it.deadlineDate ?: LocalDate.MAX }.thenByDescending { it.item.rating }
        } else compareByDescending<InternshipUi> { it.item.rating }.thenBy { it.deadlineDate ?: LocalDate.MAX }
        matches.sortedWith(compareBy<InternshipUi> { Discovery.tracking(it) }.then(order))
    }
    val split = remember(filtered) { filtered.indexOfFirst { Discovery.tracking(it) } }
    val moved = remember(filtered) { filtered.filter { Discovery.tracking(it) }.map { it.item.internshipId } }
    KeepFeedPosition(listState, moved)

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    if (isInitialLoading && internships.isEmpty()) {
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
        item(key = "internships_filter_bar", contentType = { "filter_bar" }) {
            FilterBar(
                options = FILTERS,
                selectedExtras = selected,
                selected = selectedFilter,
                sortLabel = if ("Closing Soon" in selected) null else if (sortByDeadline) "↑ Deadline" else "↓ Score",
                onToggleSort = {
                    sortByDeadline = !sortByDeadline
                    scope.launch { listState.scrollToItem(0) }
                }
            ) { chip ->
                if (chip == "My week") {
                    onWeek()
                    return@FilterBar
                }
                selected = Discovery.toggle(selected, chip, Discovery.roleModes)
                scope.launch { listState.scrollToItem(0) }
            }
        }
        if (filtered.isEmpty()) {
            item(key = "internships_empty", contentType = { "empty" }) {
                EmptyStateCard(
                    title = "No internships match yet",
                    subtitle = if (internships.isEmpty()) "Tap Refresh after the weekly scan."
                    else "Tap Open to clear filters, or deselect a chip.",
                    actionLabel = if (internships.isEmpty()) "Refresh" else if (selected.isNotEmpty()) "Clear filters" else null,
                    onAction = if (internships.isEmpty()) onRetry else ({ selected = emptyList() })
                )
            }
        } else {
            itemsIndexed(filtered, key = { _, job -> job.item.internshipId }, contentType = { _, _ -> "internship_card" }) { index, intUi ->
                Column(modifier = Modifier.padding(horizontal = 16.dp).then(
                    if (reducedMotion) Modifier else Modifier.animateItem(placementSpec = tween(360))
                )) {
                    if (index == split && selectedFilter in listOf("Open", "All")) {
                        Text("Applications (${filtered.size - split})", style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(vertical = 12.dp).semantics { heading() })
                    }
                    SwipeableRadarCard(
                        enabled = !intUi.isClosed && (intUi.item.canApply || intUi.item.myStatus.equals("Skipped", true)),
                        rightLabel = "Saved",
                        onSwipeRight = { onSwipeSaved(intUi) },
                        onSwipeLeft = { onSwipeSkipped(intUi) }
                    ) {
                        InternshipSummaryCard(intUi) { onOpenDetail(intUi) }
                    }
                }
            }
        }
    }
    }
}
