package com.yashpandit.eventradar.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yashpandit.eventradar.data.RadarLogic
import com.yashpandit.eventradar.data.RadarRepository
import com.yashpandit.eventradar.model.ConnectionItem
import com.yashpandit.eventradar.model.EventItem
import com.yashpandit.eventradar.model.EventUi
import com.yashpandit.eventradar.model.FeedbackItem
import com.yashpandit.eventradar.model.InboxLinkItem
import com.yashpandit.eventradar.model.InternshipItem
import com.yashpandit.eventradar.model.InternshipUi
import com.yashpandit.eventradar.model.ScoutRunInfo
import com.yashpandit.eventradar.model.PendingStatusChange
import com.yashpandit.eventradar.reminders.NotificationDiagnostics
import com.yashpandit.eventradar.reminders.ReminderScheduler
import com.yashpandit.eventradar.reminders.ScheduledReminderInfo
import com.yashpandit.eventradar.reminders.SyncJobScheduler
import com.yashpandit.eventradar.ui.theme.ThemeMode
import com.yashpandit.eventradar.ui.theme.ThemePreferences
import com.yashpandit.eventradar.widget.DeadlineWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.yashpandit.eventradar.data.PlannerStore
import com.yashpandit.eventradar.data.Discovery
import com.yashpandit.eventradar.reminders.AlertRules
import com.yashpandit.eventradar.reminders.ApplicationDates
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class RadarUiState(
    val isConfigured: Boolean = true,
    val splashDone: Boolean = false,
    val signedIn: Boolean = false,
    val signingIn: Boolean = false,
    val isRefreshing: Boolean = false,
    val isInitialLoading: Boolean = false,
    val events: List<EventUi> = emptyList(),
    val internships: List<InternshipUi> = emptyList(),
    val connections: List<ConnectionItem> = emptyList(),
    val scoutRun: ScoutRunInfo? = null,
    val scoutDaysAgo: Long? = null,
    val remindersEnabled: Boolean = true,
    val rules: AlertRules = AlertRules(),
    val lastSync: Long = 0,
    val seen: Set<String> = emptySet(),
    val applications: Map<String, ApplicationDates> = emptyMap(),
    val mutedItems: Set<String> = emptySet(),
    val deliveredIds: Set<String> = emptySet(),
    val scheduledReminders: List<ScheduledReminderInfo> = emptyList(),
    val notificationDiagnostics: NotificationDiagnostics? = null,
    val pendingSyncCount: Int = 0,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val errorMsg: String? = null,
    val toastMsg: String? = null,
    val undoEvent: Pair<EventItem, String>? = null,
    val undoInternship: Pair<InternshipItem, String>? = null
)

/** P2 #14: Single ViewModel + StateFlow managing state cleanly across rotation. */
class RadarViewModel(app: Application) : AndroidViewModel(app) {
    val repo = RadarRepository(app)
    private val planner = PlannerStore(app)
    private val ist = ZoneId.of("Asia/Kolkata")
    private var rawEvents: List<EventItem> = emptyList()
    private var rawInternships: List<InternshipItem> = emptyList()
    private var lastFeedSyncMs: Long? = null

    private val _state = MutableStateFlow(
        RadarUiState(
            isConfigured = repo.isConfigured(),
            signedIn = repo.hasSession(),
            remindersEnabled = ReminderScheduler.isEnabled(app),
            themeMode = ThemePreferences.load(app)
        )
    )
    val state: StateFlow<RadarUiState> = _state.asStateFlow()

    val savedEmail: String get() = repo.savedEmail
    val rememberDevice: Boolean get() = repo.rememberDevice

    init {
        if (repo.hasSession()) {
            SyncJobScheduler.schedulePeriodicRefresh(app)
            bootstrapSignedIn()
        }
    }

    private fun computeScoutDaysAgo(info: ScoutRunInfo?): Long? {
        if (info == null || info.finishedAtIso.isBlank()) return null
        val instant = RadarLogic.parseInstant(info.finishedAtIso)
        if (instant == Instant.EPOCH) return null
        return ChronoUnit.DAYS.between(instant.atZone(ist).toLocalDate(), LocalDate.now(ist)).coerceAtLeast(0L)
    }

    private suspend fun rebuildUiModels(evs: List<EventItem>, ints: List<InternshipItem>) {
        val today = LocalDate.now(ist)
        val (evUi, intUi) = withContext(Dispatchers.Default) {
            val eList = evs.map { RadarLogic.toEventUi(it, today) }
            val iList = ints.map { RadarLogic.toInternshipUi(it, today) }
            eList to iList
        }
        if (evs !== rawEvents || ints !== rawInternships || !_state.value.signedIn) return
        val dates = ints.associate { it.internshipId to planner.dates(it.internshipId) }
        val seen = planner.seen
        _state.update { current ->
            current.copy(
                events = evUi.map { it.copy(fresh = Discovery.fresh(it, seen, today)) },
                internships = intUi.map { it.copy(fresh = Discovery.fresh(it, seen, today)) },
                applications = dates, seen = seen
            )
        }
    }

    fun markSeen(keys: Set<String>) {
        planner.markSeen(keys)
        _state.update { current ->
            current.copy(
                seen = planner.seen,
                events = current.events.map { if ("e:" + it.item.eventId in keys) it.copy(fresh = false) else it },
                internships = current.internships.map { if ("i:" + it.item.internshipId in keys) it.copy(fresh = false) else it }
            )
        }
    }

    fun setRules(value: AlertRules) {
        planner.saveRules(value)
        _state.update { it.copy(rules = value) }
        viewModelScope.launch { refreshReminders() }
    }

    fun saveDates(id: String, value: ApplicationDates) {
        planner.saveDates(id, value)
        _state.update { it.copy(applications = it.applications + (id to value)) }
        viewModelScope.launch { refreshReminders() }
    }

    fun setThemeMode(mode: ThemeMode) {
        val app = getApplication<Application>()
        ThemePreferences.save(app, mode)
        _state.update { it.copy(themeMode = mode) }
    }

    fun setRemindersEnabled(enabled: Boolean) {
        val app = getApplication<Application>()
        ReminderScheduler.setEnabled(app, enabled)
        _state.update { it.copy(remindersEnabled = enabled, toastMsg = if (enabled) "Reminders enabled" else "Reminders paused") }
        viewModelScope.launch { refreshReminders() }
    }

    fun setItemReminder(key: String, enabled: Boolean) {
        ReminderScheduler.setItemEnabled(getApplication(), key, enabled)
        refreshReminderDiagnostics()
        viewModelScope.launch { refreshReminders() }
    }

    private suspend fun refreshReminders() {
        ReminderScheduler.refresh(getApplication(), repo, rawEvents, rawInternships, _state.value.connections)
        refreshReminderDiagnostics()
    }

    fun onNotificationAccessChanged() {
        val previous = _state.value.notificationDiagnostics
        refreshReminderDiagnostics()
        if (previous != _state.value.notificationDiagnostics && _state.value.signedIn && !_state.value.isInitialLoading) {
            viewModelScope.launch { refreshReminders() }
        }
    }

    fun refreshSchedule() {
        val app = getApplication<Application>()
        val scheduled = ReminderScheduler.listScheduledReminders(app)
        _state.update {
            it.copy(
                scheduledReminders = scheduled,
                rules = planner.rules(), lastSync = planner.lastSync,
                remindersEnabled = ReminderScheduler.isEnabled(app),
                mutedItems = ReminderScheduler.mutedItems(app), deliveredIds = ReminderScheduler.deliveredIds(app)
            )
        }
    }

    fun refreshReminderDiagnostics() {
        val diag = ReminderScheduler.getDiagnostics(getApplication())
        _state.update { it.copy(notificationDiagnostics = diag) }
        refreshSchedule()
    }

    fun sendTestNotificationNow() {
        val app = getApplication<Application>()
        val res = ReminderScheduler.sendTestNotification(app)
        refreshReminderDiagnostics()
        _state.update {
            it.copy(toastMsg = res.getOrElse { e -> e.message ?: "Unable to send test notification" })
        }
    }

    fun scheduleTestReminderInOneMinute() {
        val app = getApplication<Application>()
        val res = ReminderScheduler.scheduleTestReminderInOneMinute(app)
        refreshReminderDiagnostics()
        _state.update {
            it.copy(
                toastMsg = res.fold(
                    onSuccess = { info -> "Test reminder scheduled for ${ReminderScheduler.formatTriggerTime(info.triggerMs)}" },
                    onFailure = { e -> e.message ?: "Unable to schedule test reminder" }
                )
            )
        }
    }

    private fun bootstrapSignedIn() {
        viewModelScope.launch {
            _state.update { it.copy(isInitialLoading = true) }
            if (!repo.rememberDevice) {
                refreshAll()
                return@launch
            }
            rawEvents = repo.loadCachedEvents()
            rawInternships = repo.loadCachedInternships()
            val cachedConns = repo.loadCachedConnections()
            val cachedRun = repo.loadCachedScoutRun()
            val pending = repo.getPendingCount()
            if (rawEvents.isNotEmpty() || rawInternships.isNotEmpty() || cachedConns.isNotEmpty()) {
                rebuildUiModels(rawEvents, rawInternships)
                _state.update {
                    it.copy(
                        isInitialLoading = false,
                        connections = cachedConns,
                        scoutRun = cachedRun,
                        scoutDaysAgo = computeScoutDaysAgo(cachedRun),
                        pendingSyncCount = pending
                    )
                }
                refreshReminders()
            }
            refreshAll()
        }
    }

    suspend fun signInAsync(email: String, password: String, remember: Boolean): Result<Unit> =
        viewModelScope.async { signInOnce(email, password, remember) }.await()

    private suspend fun signInOnce(email: String, password: String, remember: Boolean): Result<Unit> {
        if (_state.value.signingIn) return Result.failure(IllegalStateException("Already signing in"))
        _state.update { it.copy(signingIn = true, errorMsg = null) }
        val res = repo.signIn(email, password, remember)
        return res.fold(
            onSuccess = {
                _state.update { it.copy(signingIn = false, signedIn = true) }
                SyncJobScheduler.schedulePeriodicRefresh(getApplication())
                bootstrapSignedIn()
                Result.success(Unit)
            },
            onFailure = { err ->
                _state.update { it.copy(signingIn = false, errorMsg = err.message) }
                Result.failure(err)
            }
        )
    }

    fun signIn(email: String, password: String, remember: Boolean) {
        viewModelScope.launch { signInAsync(email, password, remember) }
    }

    fun signOut(message: String? = null) {
        viewModelScope.coroutineContext.cancelChildren()
        repo.signOut(expired = message != null)
        rawEvents = emptyList()
        rawInternships = emptyList()
        lastFeedSyncMs = null
        viewModelScope.launch {
            ReminderScheduler.refresh(getApplication(), repo)
            DeadlineWidgetProvider.updateAll(getApplication())
        }
        _state.update {
            RadarUiState(
                isConfigured = repo.isConfigured(),
                signedIn = false,
                splashDone = it.splashDone,
                themeMode = it.themeMode,
                errorMsg = message
            )
        }
    }

    private fun handleFailure(err: Throwable?) {
        if (err?.message == "SESSION_EXPIRED") {
            signOut("Session expired. Please sign in again.")
        } else {
            _state.update { it.copy(errorMsg = err?.message ?: "Network error") }
        }
    }

    fun clearToast() = _state.update { it.copy(toastMsg = null) }
    fun showToast(msg: String) = _state.update { it.copy(toastMsg = msg) }
    fun markSplashDone() = _state.update { it.copy(splashDone = true) }
    fun clearUndo() = _state.update { it.copy(undoEvent = null, undoInternship = null) }
    fun clearError() = _state.update { it.copy(errorMsg = null) }

    fun flushQueueAndSync() {
        if (!_state.value.signedIn) return
        viewModelScope.launch {
            repo.flushPendingQueue()
                .onSuccess { rep ->
                    _state.update {
                        it.copy(
                            pendingSyncCount = rep.remaining,
                            toastMsg = when {
                                rep.conflictsDropped > 0 -> "Synced ${rep.synced}; ${rep.conflictsDropped} newer Sheet edit(s) kept"
                                rep.permanentDropped > 0 -> "Synced ${rep.synced}; ${rep.permanentDropped} rejected update(s) cleared"
                                rep.synced > 0 -> "Synced ${rep.synced} offline update(s)"
                                else -> it.toastMsg
                            }
                        )
                    }
                    if (rep.conflictsDropped > 0 || rep.permanentDropped > 0) refreshAll()
                }
                .onFailure { handleFailure(it) }
        }
    }

    fun refreshIfStale(networkRestored: Boolean = false) {
        // NetworkCallback runs off the main thread. Serialize decisions with refreshAll.
        viewModelScope.launch {
            val current = _state.value
            if (!current.signedIn || current.isInitialLoading || current.isRefreshing) return@launch
            val last = lastFeedSyncMs
            if (last == null || android.os.SystemClock.elapsedRealtime() - last >= 60_000L) {
                refreshAll()
            } else if (networkRestored && current.pendingSyncCount > 0) {
                flushQueueAndSync()
            }
        }
    }

    fun refreshAll() {
        if (_state.value.isRefreshing || !_state.value.signedIn) return
        viewModelScope.launch {
            _state.update { it.copy(isRefreshing = true, errorMsg = null) }
            try {
                refreshFeeds()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                handleFailure(failure)
            } finally {
                _state.update { it.copy(isRefreshing = false, isInitialLoading = false) }
            }
        }
    }

    private suspend fun refreshFeeds() {
        val preFlush = repo.flushPendingQueue()
        if (preFlush.isFailure && preFlush.exceptionOrNull()?.message == "SESSION_EXPIRED") {
            handleFailure(preFlush.exceptionOrNull())
            return
        }
        val rep = preFlush.getOrNull()
        if (rep != null && rep.conflictsDropped > 0) {
            _state.update { it.copy(toastMsg = "${rep.conflictsDropped} edit(s) updated from newer Sheet changes") }
        }

        val events = repo.fetchEvents().onSuccess { rawEvents = it }.onFailure { handleFailure(it) }
        if (_state.value.signedIn) {
            val internships = repo.fetchInternships().onSuccess { rawInternships = it }.onFailure { handleFailure(it) }
            if (events.isSuccess && internships.isSuccess) {
                lastFeedSyncMs = android.os.SystemClock.elapsedRealtime()
                val latest = repo.fetchLatestScoutRun()
                if (!_state.value.signedIn) return
                planner.synced(latest.getOrNull())
                latest.onSuccess { run ->
                    _state.update { it.copy(scoutRun = run, scoutDaysAgo = computeScoutDaysAgo(run)) }
                }
            }
            repo.fetchConnections().onSuccess { conns ->
                _state.update { it.copy(connections = conns) }
            }
        }
        if (!_state.value.signedIn) return
        reloadStatusViews()
        val pending = repo.getPendingCount()
        _state.update { it.copy(pendingSyncCount = pending) }
    }

    private val statusViewsMutex = Mutex()

    private suspend fun reloadStatusViews() = statusViewsMutex.withLock {
        if (!_state.value.signedIn) return@withLock
        if (repo.rememberDevice) {
            rawEvents = repo.loadCachedEvents()
            rawInternships = repo.loadCachedInternships()
        }
        rebuildUiModels(rawEvents, rawInternships)
        refreshReminders()
        DeadlineWidgetProvider.updateAll(getApplication())
    }

    fun updateEventStatus(
        ev: EventItem,
        nextStatus: String,
        skipReason: String = "",
        showUndo: Boolean = false,
        notes: String? = null
    ) {
        if (ev.myStatus.equals(nextStatus, true) && ev.skipReason == skipReason && (notes == null || notes == ev.userNotes)) return
        val change = PendingStatusChange("events", "event_id", ev.eventId, nextStatus, skipReason, Instant.now().toString(), notes = notes)
        saveStatus(change) {
            rawEvents = rawEvents.map {
                if (it.eventId == ev.eventId) it.copy(userNotes = notes ?: it.userNotes, myStatus = nextStatus, skipReason = skipReason, statusChangedAt = change.changedAtIso)
                else it
            }
            if (showUndo) _state.update { it.copy(undoEvent = ev to nextStatus, undoInternship = null) }
        }
    }

    fun updateInternshipStatus(
        item: InternshipItem,
        nextStatus: String,
        skipReason: String = "",
        showUndo: Boolean = false,
        notes: String? = null
    ) {
        if (item.myStatus.equals(nextStatus, true) && item.skipReason == skipReason && (notes == null || notes == item.userNotes)) return
        val change = PendingStatusChange("internships", "internship_id", item.internshipId, nextStatus, skipReason, Instant.now().toString(), notes = notes)
        saveStatus(change) {
            if (nextStatus == "Applied" && item.myStatus != "Applied") {
                val dates = planner.dates(item.internshipId)
                if (dates.applied == null) planner.saveDates(item.internshipId, dates.copy(applied = LocalDate.now(ist)))
            }
            rawInternships = rawInternships.map {
                if (it.internshipId == item.internshipId) it.copy(userNotes = notes ?: it.userNotes, myStatus = nextStatus, skipReason = skipReason, statusChangedAt = change.changedAtIso)
                else it
            }
            if (showUndo) _state.update { it.copy(undoInternship = item to nextStatus, undoEvent = null) }
        }
    }

    private val editMutex = Mutex()
    private fun saveStatus(change: PendingStatusChange, applyLocal: () -> Unit) {
        if (!_state.value.signedIn) return
        viewModelScope.launch {
            editMutex.withLock {
                if (!repo.stageStatus(change)) {
                    showToast("Could not save this change on your device")
                    return@launch
                }
                if (!_state.value.signedIn) return@launch
                clearUndo()
                applyLocal()
                val pending = repo.getPendingCount()
                _state.update { it.copy(pendingSyncCount = pending) }
                reloadStatusViews()
            }
            repo.flushPendingQueue().onSuccess { report ->
                _state.update { it.copy(pendingSyncCount = report.remaining) }
                if (report.remaining > 0) SyncJobScheduler.scheduleQueueFlush(getApplication())
                if (report.conflictsDropped > 0 || report.permanentDropped > 0) {
                    clearUndo()
                    showToast(if (report.conflictsDropped > 0) "Kept a newer change from Sheets" else "Server rejected a status update")
                    reloadStatusViews()
                    refreshAll()
                }
            }.onFailure { handleFailure(it) }
        }
    }

    suspend fun submitFeedbackAsync(feedback: String, reason: String = "", itemRef: String = ""): Result<Unit> {
        val today = LocalDate.now(ist).toString()
        val res = repo.submitFeedback(FeedbackItem(today, feedback, reason, itemRef))
        res.onSuccess { _state.update { it.copy(toastMsg = "Feedback saved for next weekly scout!") } }
            .onFailure { handleFailure(it) }
        return res
    }

    fun submitFeedback(feedback: String, reason: String = "", itemRef: String = "") {
        viewModelScope.launch { submitFeedbackAsync(feedback, reason, itemRef) }
    }

    suspend fun addConnectionAsync(conn: ConnectionItem): Result<Unit> {
        val res = repo.addConnection(conn)
        res.onSuccess {
            val updated = listOf(conn) + _state.value.connections
            _state.update { it.copy(connections = updated, toastMsg = "Connection saved!") }
            val latest = repo.fetchConnections().getOrElse { updated }
            _state.update { it.copy(connections = latest) }
            refreshReminders()
        }.onFailure { handleFailure(it) }
        return res
    }

    fun addConnection(conn: ConnectionItem) {
        viewModelScope.launch { addConnectionAsync(conn) }
    }

    suspend fun submitInboxLinkAsync(url: String, title: String, note: String): Result<Unit> {
        val res = repo.submitInboxLink(InboxLinkItem(url, title, note))
        res.onSuccess { _state.update { it.copy(toastMsg = "Link saved to Scout Inbox!") } }
            .onFailure { err -> _state.update { it.copy(toastMsg = err.message ?: "Could not save link") } }
        return res
    }

    fun submitInboxLink(url: String, title: String, note: String) {
        viewModelScope.launch { submitInboxLinkAsync(url, title, note) }
    }
}
