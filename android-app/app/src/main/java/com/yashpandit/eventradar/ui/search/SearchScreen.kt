package com.yashpandit.eventradar.ui.search

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yashpandit.eventradar.data.RadarLogic
import com.yashpandit.eventradar.model.EventUi
import com.yashpandit.eventradar.model.InternshipUi
import com.yashpandit.eventradar.ui.components.EmptyStateCard
import com.yashpandit.eventradar.ui.components.EventSummaryCard
import com.yashpandit.eventradar.ui.components.FilterBar
import com.yashpandit.eventradar.ui.components.InternshipSummaryCard
import com.yashpandit.eventradar.ui.components.LocalScrollPaused
import com.yashpandit.eventradar.ui.components.RadarFilterChip
import com.yashpandit.eventradar.ui.components.SwipeableRadarCard
import com.yashpandit.eventradar.ui.theme.RadarRadii
import java.util.Locale

private val SEARCH_SCOPES = listOf("All", "Events", "Internships")
private val QUICK_SEARCHES = listOf("Open Terminal", "AI", "Hackathon", "Mumbai", "Pune", "Remote", "PPO", "Microsoft")

@Composable
fun SearchScreen(
    events: List<EventUi>,
    internships: List<InternshipUi>,
    listState: LazyListState,
    topPadding: Dp = 0.dp,
    onOpenEvent: (EventUi) -> Unit,
    onOpenInternship: (InternshipUi) -> Unit,
    onSwipeEventRight: (EventUi) -> Unit,
    onSwipeEventLeft: (EventUi) -> Unit,
    onSwipeInternshipRight: (InternshipUi) -> Unit,
    onSwipeInternshipLeft: (InternshipUi) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    var scopeFilter by rememberSaveable { mutableStateOf("All") }

    val q = query.trim().lowercase(Locale.ROOT)
    val matchedEvents = remember(events, q, scopeFilter) {
        if (scopeFilter == "Internships") emptyList()
        else if (q.isEmpty()) events.filter { !it.isPast && !it.registrationClosed && it.item.canRegister }.sortedWith(RadarLogic.eventOrder()).take(10)
        else events.filter { it.searchBlob.contains(q) }.sortedWith(RadarLogic.eventOrder())
    }
    val matchedInternships = remember(internships, q, scopeFilter) {
        if (scopeFilter == "Events") emptyList()
        else if (q.isEmpty()) internships.filter { !it.isClosed && it.item.canApply }.sortedByDescending { it.item.rating }.take(10)
        else internships.filter { it.searchBlob.contains(q) }.sortedByDescending { it.item.rating }
    }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val scrollPaused = remember(listState) { derivedStateOf { listState.isScrollInProgress } }
    CompositionLocalProvider(LocalScrollPaused provides scrollPaused) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = topPadding + 8.dp, bottom = navBottom + 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "search_box", contentType = { "search_box" }) {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(512) },
                    placeholder = { Text("Search events, roles, city…", style = MaterialTheme.typography.bodyMedium, maxLines = 1) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = colors.onSurfaceVariant) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = colors.onSurface)
                            }
                        }
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    shape = RadarRadii.Button,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.outline,
                        cursorColor = colors.tertiary,
                        focusedContainerColor = colors.surfaceContainerLow,
                        unfocusedContainerColor = colors.surfaceContainerLow
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                )
                FilterBar(SEARCH_SCOPES, scopeFilter) { scopeFilter = it }
                if (q.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QUICK_SEARCHES.forEach { suggestion ->
                            RadarFilterChip(label = suggestion, selected = false, onClick = { query = suggestion })
                        }
                    }
                }
            }
        }

        if (matchedEvents.isEmpty() && matchedInternships.isEmpty()) {
            item(key = "search_empty", contentType = { "empty" }) {
                EmptyStateCard(
                    if (q.isEmpty()) "No open matches" else "No matches for \"${query.take(80)}\"",
                    "Try a shorter keyword, a city or a company name.",
                    actionLabel = if (q.isNotEmpty()) "Clear query" else null,
                    onAction = { query = "" }
                )
            }
        } else {
            if (matchedEvents.isNotEmpty()) {
                item(key = "hdr_events", contentType = { "section_header" }) {
                    Text(
                        if (q.isEmpty()) "Top Upcoming Events" else "Events (${matchedEvents.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
                items(matchedEvents, key = { "ev_${it.item.eventId}" }, contentType = { "event_card" }) { evUi ->
                    Box(modifier = Modifier.padding(horizontal = 16.dp).animateItem()) {
                        SwipeableRadarCard(
                            enabled = !evUi.isPast && !evUi.registrationClosed && (evUi.item.canRegister || evUi.item.myStatus == "Skipped"),
                            rightLabel = "Interested",
                            onSwipeRight = { onSwipeEventRight(evUi) },
                            onSwipeLeft = { onSwipeEventLeft(evUi) }
                        ) { EventSummaryCard(evUi) { onOpenEvent(evUi) } }
                    }
                }
            }
            if (matchedInternships.isNotEmpty()) {
                item(key = "hdr_internships", contentType = { "section_header" }) {
                    Text(
                        if (q.isEmpty()) "Top Open Internships" else "Internships (${matchedInternships.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
                    )
                }
                items(matchedInternships, key = { "in_${it.item.internshipId}" }, contentType = { "internship_card" }) { intUi ->
                    Box(modifier = Modifier.padding(horizontal = 16.dp).animateItem()) {
                        SwipeableRadarCard(
                            enabled = !intUi.isClosed && (intUi.item.canApply || intUi.item.myStatus.equals("Skipped", true)),
                            rightLabel = "Saved",
                            onSwipeRight = { onSwipeInternshipRight(intUi) },
                            onSwipeLeft = { onSwipeInternshipLeft(intUi) }
                        ) { InternshipSummaryCard(intUi) { onOpenInternship(intUi) } }
                    }
                }
            }
        }
    }
    }
}
