package com.yashpandit.eventradar.data

import android.content.Context
import android.net.Uri
import com.yashpandit.eventradar.BuildConfig
import com.yashpandit.eventradar.model.ConnectionItem
import com.yashpandit.eventradar.model.EventItem
import com.yashpandit.eventradar.model.FeedbackItem
import com.yashpandit.eventradar.model.InboxLinkItem
import com.yashpandit.eventradar.model.InternshipItem
import com.yashpandit.eventradar.model.PendingStatusChange
import com.yashpandit.eventradar.model.ScoutRunInfo
import com.yashpandit.eventradar.model.UpdateOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.random.Random

/**
 * Single source of truth for Supabase auth, caching, conflict-safe status updates,
 * retry/backoff, and offline queue replay.
 */
class RadarRepository(
    context: Context,
    private val baseUrl: String = BuildConfig.SUPABASE_URL.trimEnd('/'),
    private val anonKey: String = BuildConfig.SUPABASE_ANON_KEY
) {
    private val appContext = context.applicationContext
    private val tokenStore = synchronized(Companion) {
        sharedTokens ?: SecureTokenStore(appContext).also { sharedTokens = it }
    }
    private val eventsCacheFile = File(appContext.filesDir, "events_cache.json")
    private val internshipsCacheFile = File(appContext.filesDir, "internships_cache.json")
    private val connectionsCacheFile = File(appContext.filesDir, "connections_cache.json")
    private val scoutRunCacheFile = File(appContext.filesDir, "scout_run_cache.json")
    private val pendingQueueFile = File(appContext.filesDir, "pending_statuses.json")

    // The activity, widget, receiver and JobService construct separate repositories.
    private companion object {
        var sharedTokens: SecureTokenStore? = null
        @Volatile var sessionGeneration = 0L
        val refreshMutex = Mutex()
        val queueMutex = Mutex()
        val flushMutex = Mutex()
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    var rememberDevice: Boolean
        get() = tokenStore.rememberDevice
        set(value) { tokenStore.rememberDevice = value }

    val savedEmail: String
        get() = tokenStore.savedEmail

    fun isConfigured(): Boolean = baseUrl.isNotBlank() && anonKey.isNotBlank()
    fun hasSession(): Boolean = tokenStore.hasSession()

    fun signOut(expired: Boolean = false) = synchronized(Companion) {
        sessionGeneration++
        tokenStore.clearAll()
        // Retain the queue only for reauthentication of this same remembered account.
        if (!expired || !rememberDevice) clearLocalAccount()
    }

    private fun clearLocalAccount() {
        for (file in listOf(eventsCacheFile, internshipsCacheFile, connectionsCacheFile, scoutRunCacheFile, pendingQueueFile)) {
            AtomicJsonStore.delete(file)
        }
        PlannerStore(appContext).clearAccount()
    }

    private fun <T> forSession(generation: Long, action: () -> T): T = synchronized(Companion) {
        if (generation != sessionGeneration) throw IOException("Session changed")
        action()
    }

    private fun decodeJwtExpEpochSec(jwt: String?): Long? {
        if (jwt.isNullOrBlank() || jwt.count { it == '.' } != 2) return null
        return runCatching {
            val payloadB64 = jwt.split('.')[1]
            val decoded = android.util.Base64.decode(
                payloadB64,
                android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
            )
            JSONObject(String(decoded, Charsets.UTF_8)).optLong("exp").takeIf { it > 0L }
        }.getOrNull()
    }

    private fun isTokenExpiredSoon(token: String?): Boolean {
        if (token.isNullOrBlank()) return true
        val exp = decodeJwtExpEpochSec(token) ?: return false
        return Instant.now().epochSecond + 30L >= exp
    }

    suspend fun signIn(
        email: String,
        password: String,
        rememberThisDevice: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("email", email.trim())
                .put("password", password)
                .toString()
                .toRequestBody(jsonType)
            val req = Request.Builder()
                .url("$baseUrl/auth/v1/token?grant_type=password")
                .addHeader("apikey", anonKey)
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Login failed (${resp.code})")
                val json = JSONObject(raw)
                val at = json.getString("access_token")
                val rt = json.optString("refresh_token").takeIf { it.isNotBlank() }
                synchronized(Companion) {
                    sessionGeneration++
                    if (!email.trim().equals(savedEmail, ignoreCase = true)) clearLocalAccount()
                    tokenStore.saveTokens(at, rt, email.trim(), persist = rememberThisDevice)
                }
                at
            }
        }
    }

    /**
     * P0 #5: Mutex-guarded token refresh with inside-lock expiry re-check.
     * Throws AuthRejectedException ONLY when the refresh token is explicitly rejected (400/401/403).
     * Throws IOException on network errors so offline users are NEVER signed out.
     */
    private class AuthRejectedException(message: String) : IllegalStateException(message)

    private suspend fun refreshSessionLocked(force: Boolean): String = refreshMutex.withLock {
        val currentAt = tokenStore.getAccessToken()
        if (!force && !isTokenExpiredSoon(currentAt) && currentAt != null) {
            return currentAt
        }
        val rt = tokenStore.getRefreshToken() ?: throw AuthRejectedException("SESSION_EXPIRED")
        val body = JSONObject().put("refresh_token", rt).toString().toRequestBody(jsonType)
        val req = Request.Builder()
            .url("$baseUrl/auth/v1/token?grant_type=refresh_token")
            .addHeader("apikey", anonKey)
            .post(body)
            .build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (resp.code == 400 || resp.code == 401 || resp.code == 403) {
                throw AuthRejectedException("SESSION_EXPIRED")
            }
            if (!resp.isSuccessful) {
                if (RadarLogic.isRetryableHttpCode(resp.code)) throw IOException("Refresh HTTP ${resp.code}")
                error("Refresh failed (${resp.code})")
            }
            val json = JSONObject(raw)
            val newAt = json.getString("access_token")
            val newRt = json.optString("refresh_token").takeIf { it.isNotBlank() }
            synchronized(Companion) {
                if (rt != tokenStore.getRefreshToken()) throw IOException("Session changed")
                tokenStore.saveTokens(newAt, newRt, email = null, persist = tokenStore.rememberDevice)
            }
            newAt
        }
    }

    private suspend fun executeWithRetry(
        maxAttempts: Int = 3,
        requestBuilder: (String) -> Request
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            var token = tokenStore.getAccessToken()
            if (isTokenExpiredSoon(token)) {
                token = refreshSessionLocked(force = false)
            }
            var retriedAuth = false
            var attempt = 0
            while (true) {
                attempt++
                try {
                    val activeToken = token ?: throw AuthRejectedException("SESSION_EXPIRED")
                    client.newCall(requestBuilder(activeToken)).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (resp.code == 401 && !retriedAuth) {
                            retriedAuth = true
                            token = refreshSessionLocked(force = true)
                            attempt-- // auth retry doesn't burn backoff attempts
                            return@use
                        }
                        if (resp.code == 401) throw AuthRejectedException("SESSION_EXPIRED")
                        if (RadarLogic.isRetryableHttpCode(resp.code)) throw IOException("HTTP ${resp.code}")
                        if (!resp.isSuccessful) {
                            throw PermanentHttpException(resp.code, raw)
                        }
                        return@runCatching raw
                    }
                } catch (e: IOException) {
                    if (attempt >= maxAttempts) throw e
                    val backoffMs = min(4000L, 400L * (1L shl (attempt - 1))) + Random.nextLong(50L, 250L)
                    delay(backoffMs)
                }
            }
            @Suppress("UNREACHABLE_CODE")
            error("Unexpected retry loop exit")
        }
    }

    class PermanentHttpException(val code: Int, val body: String) : IllegalStateException("HTTP $code: $body")

    // --- Atomic Queue ---

    private fun readQueueUnsafe(): List<PendingStatusChange> {
        val raw = AtomicJsonStore.readText(pendingQueueFile) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val table = o.optString("table")
                val column = when (table) {
                    "events" -> "event_id"
                    "internships" -> "internship_id"
                    else -> return@mapNotNull null
                }
                val id = o.opt("id_value") as? String ?: return@mapNotNull null
                val status = o.opt("new_status") as? String ?: return@mapNotNull null
                if (o.optString("id_column") != column || id.isBlank() || status.isBlank()) return@mapNotNull null
                PendingStatusChange(
                    table = table,
                    idColumn = column,
                    idValue = id,
                    newStatus = status,
                    skipReason = o.optString("skip_reason", ""),
                    changedAtIso = o.optString("changed_at_iso", Instant.now().toString()),
                    attempts = o.optInt("attempts", 0),
                    notes = if (o.isNull("user_notes")) null else o.getString("user_notes")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun writeQueueUnsafe(items: List<PendingStatusChange>): Boolean {
        if (items.isEmpty()) {
            AtomicJsonStore.delete(pendingQueueFile)
            return !pendingQueueFile.exists()
        }
        val arr = JSONArray()
        for (it in items) {
            arr.put(
                JSONObject()
                    .put("table", it.table)
                    .put("id_column", it.idColumn)
                    .put("id_value", it.idValue)
                    .put("new_status", it.newStatus)
                    .put("skip_reason", it.skipReason)
                    .put("changed_at_iso", it.changedAtIso)
                    .put("attempts", it.attempts)
                    .put("user_notes", it.notes)
            )
        }
        return AtomicJsonStore.writeText(pendingQueueFile, arr.toString())
    }

    suspend fun getPendingCount(): Int = withContext(Dispatchers.IO) {
        queueMutex.withLock { readQueueUnsafe().size }
    }

    /** Make the tap visible to the widget and reboot receiver before waiting on the network. */
    suspend fun stageStatus(item: PendingStatusChange): Boolean = withContext(Dispatchers.IO) {
        queueMutex.withLock {
            synchronized(Companion) {
                hasSession() && writeQueueUnsafe(RadarLogic.mergePendingQueue(readQueueUnsafe(), item))
            }
        }
    }

    private suspend fun removeFromQueue(table: String, idValue: String, changedAtIso: String) = queueMutex.withLock {
        val updated = readQueueUnsafe().filterNot {
            it.table == table && it.idValue == idValue && it.changedAtIso == changedAtIso
        }
        writeQueueUnsafe(updated)
    }

    data class FlushReport(val synced: Int, val conflictsDropped: Int, val permanentDropped: Int, val remaining: Int)

    suspend fun flushPendingQueue(): Result<FlushReport> = withContext(Dispatchers.IO) {
        flushMutex.withLock { flushSnapshot() }
    }

    private suspend fun flushSnapshot(): Result<FlushReport> {
        val generation = sessionGeneration
        val snapshot = queueMutex.withLock { readQueueUnsafe() }
        if (snapshot.isEmpty()) return Result.success(FlushReport(0, 0, 0, 0))

        var synced = 0
        var conflicts = 0
        var permanentDropped = 0

        for (item in snapshot) {
            if (generation != sessionGeneration || !hasSession()) return Result.failure(IOException("Session changed"))
            val res = runCatching { patchStatusWithConflictCheck(item).getOrThrow() }
            if (generation != sessionGeneration) return Result.failure(IOException("Session changed"))
            if (res.isSuccess) {
                when (res.getOrNull()) {
                    UpdateOutcome.SYNCED -> {
                        synced++
                        removeFromQueue(item.table, item.idValue, item.changedAtIso)
                    }
                    UpdateOutcome.CONFLICT_SERVER_NEWER -> {
                        conflicts++
                        removeFromQueue(item.table, item.idValue, item.changedAtIso)
                    }
                    UpdateOutcome.DROPPED_ERROR -> {
                        // P1 #10: Permanent 4xx error — do not let one bad item block the queue.
                        permanentDropped++
                        removeFromQueue(item.table, item.idValue, item.changedAtIso)
                    }
                    else -> Unit
                }
            } else {
                val err = res.exceptionOrNull()
                if (err is AuthRejectedException || err?.message == "SESSION_EXPIRED") {
                    return Result.failure(err)
                }
            }
        }
        val rem = getPendingCount()
        return Result.success(FlushReport(synced, conflicts, permanentDropped, rem))
    }

    // --- Caches ---

    // Compose list keys, status edits and reminders all require one real ID per row.
    private fun validRows(raw: String, idColumn: String): JSONArray {
        val source = JSONArray(raw)
        val seen = mutableSetOf<String>()
        val clean = JSONArray()
        for (i in 0 until source.length()) {
            val row = source.optJSONObject(i) ?: continue
            val id = row.opt(idColumn) as? String ?: continue
            if (id.isBlank() || !seen.add(id)) continue
            for (name in row.keys().asSequence().toList()) {
                if (row.isNull(name)) row.remove(name)
            }
            clean.put(row)
        }
        if (source.length() > 0 && clean.length() == 0) throw IOException("Invalid feed data")
        return clean
    }

    private fun cachedRows(file: File): JSONArray = runCatching {
        JSONArray(AtomicJsonStore.readText(file) ?: "[]")
    }.getOrElse { JSONArray() }

    private fun copyStatus(from: JSONObject, to: JSONObject) {
        for (column in listOf("my_status", "status_changed_at", "skip_reason", "user_notes")) {
            if (from.has(column)) to.put(column, from.opt(column))
        }
    }

    // A GET started before a successful PATCH can finish after it. Keep the newer confirmed fields.
    private fun cacheFetchedRows(file: File, idColumn: String, raw: String): String {
        val rows = validRows(raw, idColumn)
        if (!rememberDevice) return rows.toString()
        val cached = cachedRows(file)
        val previous = (0 until cached.length()).mapNotNull { cached.optJSONObject(it) }.associateBy { it.optString(idColumn) }
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val prior = previous[row.optString(idColumn)] ?: continue
            if (RadarLogic.parseInstant(prior.optString("status_changed_at")) >
                RadarLogic.parseInstant(row.optString("status_changed_at"))) copyStatus(prior, row)
        }
        return rows.toString().also { if (!AtomicJsonStore.writeText(file, it)) throw IOException("Could not save feed on this device") }
    }

    /** Commit the confirmed status before the pending overlay disappears. */
    private suspend fun cacheConfirmed(change: PendingStatusChange, serverRow: JSONObject): Boolean {
        if (!rememberDevice) return true
        return queueMutex.withLock {
            val file = if (change.table == "events") eventsCacheFile else internshipsCacheFile
            val rows = cachedRows(file)
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                if (row.optString(change.idColumn) != change.idValue) continue
                if (RadarLogic.parseInstant(row.optString("status_changed_at")) >
                    RadarLogic.parseInstant(serverRow.optString("status_changed_at"))) return@withLock true
                copyStatus(serverRow, row)
                return@withLock AtomicJsonStore.writeText(file, rows.toString())
            }
            true
        }
    }

    private fun applyPendingEvents(events: List<EventItem>): List<EventItem> {
        val pending = readQueueUnsafe().filter { it.table == "events" }.associateBy { it.idValue }
        if (pending.isEmpty()) return events
        return events.map { ev ->
            pending[ev.eventId]?.let {
                if (RadarLogic.parseInstant(it.changedAtIso).isAfter(RadarLogic.parseInstant(ev.statusChangedAt))) {
                    ev.copy(userNotes = it.notes ?: ev.userNotes, myStatus = it.newStatus, skipReason = it.skipReason, statusChangedAt = it.changedAtIso)
                } else ev
            } ?: ev
        }
    }

    private fun applyPendingInternships(items: List<InternshipItem>): List<InternshipItem> {
        val pending = readQueueUnsafe().filter { it.table == "internships" }.associateBy { it.idValue }
        if (pending.isEmpty()) return items
        return items.map { item ->
            pending[item.internshipId]?.let {
                if (RadarLogic.parseInstant(it.changedAtIso).isAfter(RadarLogic.parseInstant(item.statusChangedAt))) {
                    item.copy(userNotes = it.notes ?: item.userNotes, myStatus = it.newStatus, skipReason = it.skipReason, statusChangedAt = it.changedAtIso)
                } else item
            } ?: item
        }
    }

    suspend fun loadCachedEvents(): List<EventItem> = withContext(Dispatchers.IO) {
        queueMutex.withLock {
            val raw = AtomicJsonStore.readText(eventsCacheFile) ?: return@withLock emptyList()
            applyPendingEvents(runCatching { parseEvents(raw) }.getOrDefault(emptyList()))
        }
    }

    suspend fun loadCachedInternships(): List<InternshipItem> = withContext(Dispatchers.IO) {
        queueMutex.withLock {
            val raw = AtomicJsonStore.readText(internshipsCacheFile) ?: return@withLock emptyList()
            applyPendingInternships(runCatching { parseInternships(raw) }.getOrDefault(emptyList()))
        }
    }

    suspend fun loadCachedConnections(): List<ConnectionItem> = withContext(Dispatchers.IO) {
        val raw = AtomicJsonStore.readText(connectionsCacheFile) ?: return@withContext emptyList()
        runCatching { parseConnections(raw) }.getOrDefault(emptyList())
    }

    suspend fun loadCachedScoutRun(): ScoutRunInfo? = withContext(Dispatchers.IO) {
        val raw = AtomicJsonStore.readText(scoutRunCacheFile) ?: return@withContext null
        runCatching { parseScoutRun(JSONObject(raw)) }.getOrNull()
    }

    // --- Parsers ---

    private fun parseEvents(raw: String): List<EventItem> {
        val arr = validRows(raw, "event_id")
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            EventItem(
                eventId = o.optString("event_id"),
                name = o.optString("name"),
                startDate = o.optString("start_date").takeUnless { it == "null" }.orEmpty(),
                endDate = o.optString("end_date").takeUnless { it == "null" }.orEmpty(),
                venue = o.optString("venue"),
                city = o.optString("city"),
                fees = o.optString("ticket_price", "Unconfirmed"),
                description = o.optString("why_it_fits"),
                rating = o.optDouble("score", 0.0),
                deadline = o.optString("registration_deadline"),
                eventType = o.optString("type"),
                travelTime = o.optString("travel_time"),
                travelCost = o.optString("travel_cost"),
                routeFromThane = o.optString("route_from_thane"),
                companiesPeople = o.optString("companies_people"),
                projectToPitch = o.optString("project_to_pitch"),
                openingLine = o.optString("opening_line"),
                officialLink = o.optString("official_link"),
                eventStatus = o.optString("event_status", "Open"),
                myStatus = o.optString("my_status", "New").ifBlank { "New" },
                statusChangedAt = o.optString("status_changed_at", "1970-01-01T00:00:00Z"),
                skipReason = o.optString("skip_reason", ""),
                firstSeen = o.optString("first_seen").take(10),
                lastVerified = o.optString("last_verified").take(10),
                userNotes = o.optString("user_notes", "")
            )
        }
    }

    private fun parseInternships(raw: String): List<InternshipItem> {
        val arr = validRows(raw, "internship_id")
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            InternshipItem(
                internshipId = o.optString("internship_id"),
                role = o.optString("role"),
                company = o.optString("company"),
                workMode = o.optString("work_mode"),
                location = o.optString("location"),
                stipend = o.optString("stipend", "Unconfirmed"),
                duration = o.optString("duration"),
                deadline = o.optString("deadline").takeUnless { it == "null" }.orEmpty(),
                rating = o.optDouble("score", 0.0),
                whyItFits = o.optString("why_it_fits"),
                matchingProject = o.optString("matching_project"),
                pitchAngle = o.optString("pitch_angle"),
                applyLink = o.optString("apply_link"),
                listingStatus = o.optString("listing_status", "Open"),
                myStatus = o.optString("my_status", "New").ifBlank { "New" },
                statusChangedAt = o.optString("status_changed_at", "1970-01-01T00:00:00Z"),
                skipReason = o.optString("skip_reason", ""),
                firstSeen = o.optString("first_seen").take(10),
                lastVerified = o.optString("last_verified").take(10),
                userNotes = o.optString("user_notes", "")
            )
        }
    }

    private fun parseConnections(raw: String): List<ConnectionItem> {
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            ConnectionItem(
                id = o.optString("id"),
                name = o.optString("name"),
                company = o.optString("company"),
                role = o.optString("role"),
                event = o.optString("event"),
                dateMet = o.optString("date_met").takeUnless { it == "null" }.orEmpty(),
                contact = o.optString("contact"),
                followUpDate = o.optString("follow_up_date").takeUnless { it == "null" }.orEmpty(),
                notes = o.optString("notes")
            )
        }
    }

    private fun parseScoutRun(o: JSONObject): ScoutRunInfo = ScoutRunInfo(
        runKey = o.optString("run_key"),
        finishedAtIso = o.optString("finished_at"),
        eventsAdded = o.optInt("events_added", 0),
        eventsUpdated = o.optInt("events_updated", 0),
        internshipsAdded = o.optInt("internships_added", 0),
        sourcesChecked = o.optInt("sources_checked", 0),
        emailStatus = o.optString("email_status"),
        errors = o.optString("errors")
    )

    // --- Remote Fetches ---

    suspend fun fetchEvents(): Result<List<EventItem>> {
        val generation = sessionGeneration
        return executeWithRetry { token ->
            Request.Builder()
                .url("$baseUrl/rest/v1/events?select=*&order=score.desc.nullslast,start_date.asc.nullslast")
                .addHeader("apikey", anonKey)
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()
        }.mapCatching { raw ->
            withContext(Dispatchers.IO) {
                queueMutex.withLock {
                    forSession(generation) { applyPendingEvents(parseEvents(cacheFetchedRows(eventsCacheFile, "event_id", raw))) }
                }
            }
        }
    }

    suspend fun fetchInternships(): Result<List<InternshipItem>> {
        val generation = sessionGeneration
        return executeWithRetry { token ->
            Request.Builder()
                .url("$baseUrl/rest/v1/internships?select=*&order=score.desc.nullslast,deadline.asc.nullslast")
                .addHeader("apikey", anonKey)
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()
        }.mapCatching { raw ->
            withContext(Dispatchers.IO) {
                queueMutex.withLock {
                    forSession(generation) { applyPendingInternships(parseInternships(cacheFetchedRows(internshipsCacheFile, "internship_id", raw))) }
                }
            }
        }
    }

    suspend fun fetchLatestScoutRun(): Result<ScoutRunInfo?> {
        val generation = sessionGeneration
        return executeWithRetry(maxAttempts = 2) { token ->
            Request.Builder()
                .url("$baseUrl/rest/v1/scout_runs?select=*&order=finished_at.desc&limit=1")
                .addHeader("apikey", anonKey)
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()
        }.mapCatching { raw ->
            val arr = JSONArray(raw)
            if (arr.length() == 0) null
            else {
                val obj = arr.getJSONObject(0)
                forSession(generation) { if (rememberDevice) AtomicJsonStore.writeText(scoutRunCacheFile, obj.toString()) }
                parseScoutRun(obj)
            }
        }
    }

    suspend fun fetchConnections(): Result<List<ConnectionItem>> {
        val generation = sessionGeneration
        return executeWithRetry(maxAttempts = 2) { token ->
            Request.Builder()
                .url("$baseUrl/rest/v1/connections?select=*&order=created_at.desc")
                .addHeader("apikey", anonKey)
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()
        }.recoverCatching {
            // Legacy schema may not have created_at; retry ordered by date_met.
            executeWithRetry(maxAttempts = 1) { token ->
                Request.Builder()
                    .url("$baseUrl/rest/v1/connections?select=*&order=date_met.desc.nullslast")
                    .addHeader("apikey", anonKey)
                    .addHeader("Authorization", "Bearer $token")
                    .get()
                    .build()
            }.getOrThrow()
        }.mapCatching { raw ->
            forSession(generation) { if (rememberDevice) AtomicJsonStore.writeText(connectionsCacheFile, raw) }
            parseConnections(raw)
        }
    }

    // --- P0 #1 Conflict-Safe Status Update ---

    private suspend fun patchStatusWithConflictCheck(change: PendingStatusChange): Result<UpdateOutcome> {
        val generation = sessionGeneration
        val encodedId = Uri.encode(change.idValue)
        val encodedTs = Uri.encode(change.changedAtIso)
        val payload = JSONObject()
            .put("my_status", change.newStatus)
            .put("status_changed_at", change.changedAtIso)
            .put("skip_reason", change.skipReason)
            .put("user_notes", change.notes)
            .toString()
            .toRequestBody(jsonType)

        val condResp = executeWithRetry { token ->
            Request.Builder()
                .url("$baseUrl/rest/v1/${change.table}?${change.idColumn}=eq.$encodedId&status_changed_at=lt.$encodedTs")
                .addHeader("apikey", anonKey)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Prefer", "return=representation")
                .patch(payload)
                .build()
        }

        if (generation != sessionGeneration) return Result.failure(IOException("Session changed"))
        if (condResp.isSuccess) {
            val arr = runCatching { JSONArray(condResp.getOrThrow()) }.getOrNull()
            if (arr != null && arr.length() > 0) {
                val confirmed = arr.optJSONObject(0) ?: return Result.failure(IOException("Invalid status confirmation"))
                if (!cacheConfirmed(change, confirmed)) return Result.failure(IOException("Cache write failed"))
                return Result.success(UpdateOutcome.SYNCED)
            }
            // Empty array returned: refetch row to check if server copy is newer (P0 #1).
            val checkResp = executeWithRetry(maxAttempts = 2) { token ->
                Request.Builder()
                    .url("$baseUrl/rest/v1/${change.table}?${change.idColumn}=eq.$encodedId&select=my_status,status_changed_at,skip_reason,user_notes")
                    .addHeader("apikey", anonKey)
                    .addHeader("Authorization", "Bearer $token")
                    .get()
                    .build()
            }
            val raw = checkResp.getOrElse { return Result.failure(it) }
            if (generation != sessionGeneration) return Result.failure(IOException("Session changed"))
            val rows = JSONArray(raw)
            if (rows.length() == 0) return Result.success(UpdateOutcome.DROPPED_ERROR)
            val server = rows.optJSONObject(0) ?: return Result.failure(IOException("Invalid status confirmation"))
            if (!RadarLogic.shouldDropQueuedOnConflict(change.changedAtIso, server.optString("status_changed_at"))) {
                return Result.failure(IOException("Status confirmation pending"))
            }
            if (!cacheConfirmed(change, server)) return Result.failure(IOException("Cache write failed"))
            val alreadySaved = server.optString("my_status") == change.newStatus && server.optString("skip_reason") == change.skipReason &&
                (change.notes == null || server.optString("user_notes") == change.notes)
            return Result.success(if (alreadySaved) UpdateOutcome.SYNCED else UpdateOutcome.CONFLICT_SERVER_NEWER)
        }

        val err = condResp.exceptionOrNull()
        // Graceful fallback if migration_v2_4.sql (status_changed_at column) isn't applied yet.
        if (err is PermanentHttpException && (err.code == 400 || err.code == 404) &&
            (err.body.contains("status_changed_at") || err.body.contains("skip_reason"))
        ) {
            if (change.notes != null) return Result.success(UpdateOutcome.DROPPED_ERROR)
            val fallbackBody = JSONObject().put("my_status", change.newStatus).toString().toRequestBody(jsonType)
            val fb = executeWithRetry { token ->
                Request.Builder()
                    .url("$baseUrl/rest/v1/${change.table}?${change.idColumn}=eq.$encodedId")
                    .addHeader("apikey", anonKey)
                    .addHeader("Authorization", "Bearer $token")
                    .patch(fallbackBody)
                    .build()
            }
            return if (fb.isSuccess) {
                if (cacheConfirmed(change, JSONObject().put("my_status", change.newStatus))) Result.success(UpdateOutcome.SYNCED)
                else Result.failure(IOException("Cache write failed"))
            }
            else if (fb.exceptionOrNull() is IOException) Result.failure(fb.exceptionOrNull()!!)
            else Result.success(UpdateOutcome.DROPPED_ERROR)
        }

        return when (err) {
            is AuthRejectedException -> Result.failure(err)
            is PermanentHttpException -> Result.success(UpdateOutcome.DROPPED_ERROR)
            else -> Result.failure(err ?: IOException("Network failure"))
        }
    }

    // --- P3 Features: Feedback, Connections CRM, Share-to-App Inbox ---

    suspend fun submitFeedback(item: FeedbackItem): Result<Unit> {
        val body = JSONObject()
            .put("date", item.date)
            .put("feedback", item.feedback)
            .put("reason", item.reason)
            .put("item_ref", item.itemRef)
            .put("applied", "No")
            .toString()
            .toRequestBody(jsonType)
        return executeWithRetry(maxAttempts = 2) { token ->
            Request.Builder()
                .url("$baseUrl/rest/v1/feedback")
                .addHeader("apikey", anonKey)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Prefer", "return=minimal")
                .post(body)
                .build()
        }.map { }
    }

    suspend fun addConnection(conn: ConnectionItem): Result<Unit> {
        val obj = JSONObject()
            .put("name", conn.name)
            .put("company", conn.company)
            .put("role", conn.role)
            .put("event", conn.event)
            .put("contact", conn.contact)
            .put("notes", conn.notes)
        if (conn.dateMet.isNotBlank()) obj.put("date_met", conn.dateMet)
        if (conn.followUpDate.isNotBlank()) obj.put("follow_up_date", conn.followUpDate)
        val body = obj.toString().toRequestBody(jsonType)
        return executeWithRetry(maxAttempts = 2) { token ->
            Request.Builder()
                .url("$baseUrl/rest/v1/connections")
                .addHeader("apikey", anonKey)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Prefer", "return=minimal")
                .post(body)
                .build()
        }.map { }
    }

    suspend fun submitInboxLink(item: InboxLinkItem): Result<Unit> {
        if (!RadarLogic.isSafeHttpsUrl(item.url)) {
            return Result.failure(IllegalArgumentException("Only valid https:// links are accepted."))
        }
        val body = JSONObject()
            .put("url", item.url.trim())
            .put("title", item.title.trim())
            .put("note", item.note.trim())
            .put("status", "Pending")
            .toString()
            .toRequestBody(jsonType)
        return executeWithRetry(maxAttempts = 2) { token ->
            Request.Builder()
                .url("$baseUrl/rest/v1/inbox_links")
                .addHeader("apikey", anonKey)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Prefer", "return=minimal")
                .post(body)
                .build()
        }.map { }
    }
}
