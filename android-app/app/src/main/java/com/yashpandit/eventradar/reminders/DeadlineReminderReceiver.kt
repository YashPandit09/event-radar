package com.yashpandit.eventradar.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.yashpandit.eventradar.MainActivity
import com.yashpandit.eventradar.R
import com.yashpandit.eventradar.data.RadarLogic
import com.yashpandit.eventradar.data.RadarRepository
import com.yashpandit.eventradar.model.ConnectionItem
import com.yashpandit.eventradar.model.EventItem
import com.yashpandit.eventradar.model.InternshipItem
import com.yashpandit.eventradar.widget.DeadlineWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import com.yashpandit.eventradar.data.PlannerStore
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Immutable
data class ScheduledReminderInfo(
    val id: String,
    val requestCode: Int,
    val title: String,
    val body: String,
    val triggerMs: Long,
    val kind: String
)

@Immutable
data class NotificationDiagnostics(
    val runtimePermGranted: Boolean,
    val notificationsEnabled: Boolean,
    val channelExists: Boolean,
    val channelImportance: Int,
    val channelMuted: Boolean,
    val channelHasSound: Boolean,
    val exactAlarmsAllowed: Boolean
) {
    val canPost: Boolean get() = runtimePermGranted && notificationsEnabled && !channelMuted
    val highPriority: Boolean get() = channelImportance >= NotificationManager.IMPORTANCE_HIGH
    val summary: String
        get() = when {
            !runtimePermGranted -> "Permission denied — tap Allow / Fix"
            !notificationsEnabled -> "App notifications turned off in system settings"
            channelMuted -> "Channel blocked in system settings — tap Allow / Fix"
            else -> listOf(
                "Allowed",
                if (highPriority) "High priority" else "Banners may be hidden",
                if (channelHasSound) "Sound on" else "Silent",
                if (exactAlarmsAllowed) "Exact alarms on" else "Timing may vary"
            ).joinToString(" · ")
        }
}

/** Local date-based reminders. Keep the channel and alarm identities stable across upgrades. */
object ReminderScheduler {
    const val CHANNEL_ID = "event_radar_deadlines_v2"
    const val EXTRA_OPEN_KIND = "open_kind"
    const val EXTRA_OPEN_ID = "open_id"
    private const val LEGACY_CHANNEL_ID = "event_radar_deadlines"
    private const val PREFS_NAME = "event_radar_reminders"
    private const val KEY_ENABLED = "reminders_enabled"
    private const val KEY_MUTED = "muted_items"
    private const val KEY_NOTIFIED = "notified_ids"
    private const val KEY_SCHEDULED = "scheduled_request_codes"
    private const val KEY_SCHEDULED_META = "scheduled_reminders_json"
    private const val ACTION_PREFIX = "com.yashpandit.eventradar.REMINDER_"
    private const val EXTRA_ID = "reminder_id"
    private const val EXTRA_TITLE = "reminder_title"
    private const val EXTRA_BODY = "reminder_body"
    private const val EXTRA_TEST = "reminder_is_test"
    private val IST = ReminderPlan.IST
    private val refreshMutex = Mutex()
    private val DISPLAY_TS_FMT = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm 'IST'", Locale.ENGLISH)

    fun formatTriggerTime(triggerMs: Long): String =
        Instant.ofEpochMilli(triggerMs).atZone(IST).format(DISPLAY_TS_FMT)

    fun isEnabled(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)

    fun mutedItems(context: Context): Set<String> = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getStringSet(KEY_MUTED, emptySet()).orEmpty().toSet()

    fun deliveredIds(context: Context): Set<String> = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getStringSet(KEY_NOTIFIED, emptySet()).orEmpty().toSet()

    fun observeSchedule(context: Context, onChange: () -> Unit): () -> Unit {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_SCHEDULED_META || key == KEY_NOTIFIED) onChange()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    @Synchronized
    fun setItemEnabled(context: Context, key: String, enabled: Boolean) {
        val muted = mutedItems(context)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putStringSet(KEY_MUTED, if (enabled) muted - key else muted + key).apply()
    }

    @Synchronized
    fun setEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun ensureChannel(context: Context) {
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // Remove the old silenced v1 channel so Android Settings doesn't show duplicate channels.
        runCatching { mgr.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
        val existing = mgr.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Deadline Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts 48 hours before deadlines for Interested events and Saved internships (IST)."
            enableVibration(true)
            enableLights(true)
            setShowBadge(true)
            setSound(soundUri, attrs)
        }
        mgr.createNotificationChannel(channel)
    }

    fun getDiagnostics(context: Context): NotificationDiagnostics {
        val appCtx = context.applicationContext
        ensureChannel(appCtx)
        val runtimeGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(appCtx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val appEnabled = NotificationManagerCompat.from(appCtx).areNotificationsEnabled()
        val mgr = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = mgr.getNotificationChannel(CHANNEL_ID)
        val imp = ch?.importance ?: NotificationManager.IMPORTANCE_NONE
        val muted = ch == null || imp == NotificationManager.IMPORTANCE_NONE
        val alarmMgr = appCtx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val exact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { alarmMgr.canScheduleExactAlarms() }.getOrDefault(false)
        } else {
            true
        }
        return NotificationDiagnostics(
            runtimePermGranted = runtimeGranted,
            notificationsEnabled = appEnabled,
            channelExists = ch != null,
            channelImportance = imp,
            channelMuted = muted,
            channelHasSound = ch?.sound != null && imp >= NotificationManager.IMPORTANCE_DEFAULT,
            exactAlarmsAllowed = exact
        )
    }

    fun openNotificationSettings(context: Context) {
        ensureChannel(context)
        val action = if (NotificationManagerCompat.from(context).areNotificationsEnabled())
            Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS else Settings.ACTION_APP_NOTIFICATION_SETTINGS
        val intent = Intent(action).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure {
            val fallback = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(fallback) }
        }
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }.onFailure { openBatterySettings(context) }
        } else {
            openBatterySettings(context)
        }
    }

    fun openBatterySettings(context: Context) {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(fallback) }
        }
    }

    private fun intentFor(
        context: Context,
        id: String,
        title: String? = null,
        body: String? = null,
        isTest: Boolean = false,
        openKind: String = "",
        openId: String = ""
    ): Intent = Intent(context, DeadlineReminderReceiver::class.java).apply {
        action = "$ACTION_PREFIX$id"
        if (title != null) {
            putExtra(EXTRA_ID, id)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_BODY, body.orEmpty())
            putExtra(EXTRA_TEST, isTest)
            putExtra(EXTRA_OPEN_KIND, openKind)
            putExtra(EXTRA_OPEN_ID, openId)
        }
    }

    private fun buildPendingIntent(
        context: Context,
        requestCode: Int,
        id: String,
        title: String,
        body: String,
        isTest: Boolean = false,
        openKind: String = "",
        openId: String = ""
    ): PendingIntent = PendingIntent.getBroadcast(
        context,
        requestCode,
        intentFor(context, id, title, body, isTest, openKind, openId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun scheduleAlarm(alarmMgr: AlarmManager, triggerMs: Long, pi: PendingIntent): Boolean {
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { alarmMgr.canScheduleExactAlarms() }.getOrDefault(false)
        } else {
            true
        }
        if (canExact) {
            try {
                alarmMgr.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
                return true
            } catch (_: SecurityException) {
                // Fall through safely to inexact idle-safe alarm.
            } catch (_: IllegalStateException) {
                return false // Device alarm limit reached.
            }
        }
        return try {
            alarmMgr.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            true
        } catch (_: IllegalStateException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun loadMeta(context: Context): List<ScheduledReminderInfo> {
        val raw = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SCHEDULED_META, "[]").orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        ScheduledReminderInfo(
                            id = o.optString("id"),
                            requestCode = o.optInt("requestCode"),
                            title = o.optString("title"),
                            body = o.optString("body"),
                            triggerMs = o.optLong("triggerMs"),
                            kind = o.optString("kind", "Event")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveMeta(context: Context, list: List<ScheduledReminderInfo>) {
        val arr = JSONArray()
        list.sortedBy { it.triggerMs }.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("requestCode", item.requestCode)
                    put("title", item.title)
                    put("body", item.body)
                    put("triggerMs", item.triggerMs)
                    put("kind", item.kind)
                }
            )
        }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_SCHEDULED_META, arr.toString()).apply()
    }

    /** Serialize background and foreground rebuilds. Always read the latest pending edits inside the lock. */
    suspend fun refresh(
        context: Context,
        repo: RadarRepository,
        events: List<EventItem> = emptyList(),
        internships: List<InternshipItem> = emptyList(),
        connections: List<ConnectionItem> = emptyList()
    ) = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            when {
                !repo.hasSession() -> rescheduleAll(context, emptyList(), emptyList())
                !repo.rememberDevice -> rescheduleAll(context, events, internships, connections)
                else -> rescheduleAll(context, repo.loadCachedEvents(), repo.loadCachedInternships(), repo.loadCachedConnections())
            }
        }
    }

    /** A cancelled alarm may already be queued by Android. Validate the current status at delivery too. */
    internal suspend fun receive(context: Context, intent: Intent) = refreshMutex.withLock {
        val id = intent.getStringExtra(EXTRA_ID) ?: return@withLock
        val repo = RadarRepository(context)
        if (intent.getBooleanExtra(EXTRA_TEST, false) || !repo.rememberDevice) {
            deliverAlarm(context, intent, true)
            return@withLock
        }
        // Rebuild against the latest local state. A delayed alarm may now fall inside
        // quiet hours, belong to an old date, or be for a role that was just filled.
        if (loadMeta(context).none { it.id == id }) return@withLock
        if (repo.hasSession()) {
            rescheduleAll(context, repo.loadCachedEvents(), repo.loadCachedInternships(), repo.loadCachedConnections())
        } else rescheduleAll(context, emptyList(), emptyList())
    }

    @Synchronized
    private fun deliverAlarm(context: Context, intent: Intent, valid: Boolean) {
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val scheduled = loadMeta(context)
        val info = scheduled.firstOrNull { it.id == id } ?: return
        val isTest = info.kind == "Test"
        val now = System.currentTimeMillis()
        if (info.triggerMs > now) return
        if (!isTest) {
            val rules = PlannerStore(context).rules()
            val allowed = rules.allowedTime(now)
            if (allowed > now && isEnabled(context) && rules.permits(info.kind)) {
                val pi = buildPendingIntent(context, info.requestCode, info.id, info.title, info.body, false,
                    intent.getStringExtra(EXTRA_OPEN_KIND).orEmpty(), intent.getStringExtra(EXTRA_OPEN_ID).orEmpty())
                val success = scheduleAlarm(context.getSystemService(AlarmManager::class.java), allowed, pi)
                saveMeta(context, scheduled.mapNotNull {
                    if (it.id != id) it else if (success) it.copy(triggerMs = allowed) else null
                })
                return
            }
        }
        saveMeta(context, scheduled.filterNot { it.id == id })
        if (!valid) return
        if (!isTest) {
            val today = LocalDate.now(IST)
            val key = "${intent.getStringExtra(EXTRA_OPEN_KIND)}:${intent.getStringExtra(EXTRA_OPEN_ID)}"
            if (!PlannerStore(context).rules().permits(info.kind) ||
                (info.kind == "Attendance" && RadarLogic.parseLocalDate(id.takeLast(10)) == today) ||
                !isEnabled(context) || id in deliveredIds(context) || ReminderPlan.deadlineMuted(info.kind, key, mutedItems(context)) ||
                RadarLogic.parseLocalDate(id.takeLast(10))?.isBefore(today) != false
            ) return
        }
        showNotification(
            context, id, info.title, info.body, isTest,
            intent.getStringExtra(EXTRA_OPEN_KIND).orEmpty(),
            intent.getStringExtra(EXTRA_OPEN_ID).orEmpty()
        )
    }

    fun listScheduledReminders(context: Context): List<ScheduledReminderInfo> {
        val now = System.currentTimeMillis()
        // Inexact alarms can arrive late. Keep them visible until delivered or reconciled.
        return loadMeta(context).filter { it.triggerMs > now - 3_600_000L }.sortedBy { it.triggerMs }
    }

    @Synchronized
    private fun rescheduleAll(
        context: Context,
        events: List<EventItem>,
        internships: List<InternshipItem>,
        connections: List<ConnectionItem> = emptyList()
    ) {
        val appCtx = context.applicationContext
        ensureChannel(appCtx)
        val alarmMgr = appCtx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val notified = prefs.getStringSet(KEY_NOTIFIED, emptySet()).orEmpty().toMutableSet()
        val oldCodes = prefs.getStringSet(KEY_SCHEDULED, emptySet()).orEmpty()
        val prevMeta = loadMeta(appCtx)
        val nowMs = System.currentTimeMillis()

        // Preserve any active 1-minute Test reminder across refreshes.
        val activeTests = prevMeta.filter { it.kind == "Test" && it.triggerMs > nowMs - 3_600_000L }
        val testIds = activeTests.map { it.id }.toSet()

        // Cancel every previous non-test alarm cleanly using matching action+class.
        for (meta in prevMeta) {
            if (meta.id in testIds) continue
            val pi = PendingIntent.getBroadcast(
                appCtx,
                meta.requestCode,
                intentFor(appCtx, meta.id),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmMgr.cancel(pi)
                pi.cancel()
            }
        }
        // Clean up any legacy pre-v3.2 actionless PendingIntents stored in KEY_SCHEDULED.
        for (rawCode in oldCodes) {
            val code = rawCode.toIntOrNull() ?: continue
            val legacyPi = PendingIntent.getBroadcast(
                appCtx,
                code,
                Intent(appCtx, DeadlineReminderReceiver::class.java),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (legacyPi != null) {
                alarmMgr.cancel(legacyPi)
                legacyPi.cancel()
            }
        }

        val today = LocalDate.now(IST)
        val store = PlannerStore(appCtx)
        val rules = store.rules()
        val enabled = isEnabled(appCtx)
        val notices = store.notices(events, today, enabled)
        val plans = ReminderPlan.build(events, internships, connections, today, mutedItems(appCtx), enabled,
            rules, internships.associate { it.internshipId to store.dates(it.internshipId) }, notices)

        // Clear obsolete notifications already in the shade, including alerts posted by older builds.
        // Keep today's delivery history so toggling a status or pausing cannot replay the same alert.
        val activeIds = plans.mapTo(mutableSetOf()) { it.id }
        val obsolete = notified.filterNot { it in activeIds }.mapTo(mutableSetOf()) { it.hashCode() and 0x7FFFFFFF }
        if (obsolete.isNotEmpty()) {
            val manager = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.activeNotifications.filter { it.id in obsolete }.forEach { manager.cancel(it.id) }
        }
        notified.removeAll { RadarLogic.parseLocalDate(it.takeLast(10))?.isBefore(today) == true }
        prefs.edit().putStringSet(KEY_NOTIFIED, notified).apply()

        val newMeta = activeTests.toMutableList()
        for (plan in plans.sortedBy { it.triggerMs }) {
            if (plan.id in notified) continue
            val trigger = rules.trigger(plan, nowMs) ?: continue
            if (trigger <= nowMs) {
                showNotification(appCtx, plan.id, plan.title, plan.body, false, plan.openKind, plan.openId)
                continue
            }
            val code = plan.id.hashCode() and 0x7FFFFFFF
            val pi = buildPendingIntent(appCtx, code, plan.id, plan.title, plan.body, false, plan.openKind, plan.openId)
            if (scheduleAlarm(alarmMgr, trigger, pi)) {
                newMeta.add(ScheduledReminderInfo(plan.id, code, plan.title, plan.body, trigger, plan.kind))
            } else pi.cancel()
        }
        prefs.edit().remove(KEY_SCHEDULED).apply()
        saveMeta(appCtx, newMeta)
    }

    fun sendTestNotification(context: Context): Result<String> {
        val appCtx = context.applicationContext
        val diag = getDiagnostics(appCtx)
        if (!diag.canPost) {
            return Result.failure(IllegalStateException(diag.summary))
        }
        val ts = System.currentTimeMillis()
        val id = "test_now_$ts"
        val ok = showNotification(
            appCtx,
            id,
            "${appCtx.getString(R.string.app_name)} test",
            "Deadline reminders use this notification channel.",
            isTest = true
        )
        return if (ok) Result.success("Test notification sent")
        else Result.failure(IllegalStateException("System blocked notification"))
    }

    @Synchronized
    fun scheduleTestReminderInOneMinute(context: Context): Result<ScheduledReminderInfo> {
        val appCtx = context.applicationContext
        val diag = getDiagnostics(appCtx)
        if (!diag.canPost) {
            return Result.failure(IllegalStateException(diag.summary))
        }
        val nowMs = System.currentTimeMillis()
        val triggerMs = nowMs + 60_000L
        val id = "test_1m_$nowMs"
        val code = id.hashCode() and 0x7FFFFFFF
        val info = ScheduledReminderInfo(
            id = id,
            requestCode = code,
            title = "${appCtx.getString(R.string.app_name)} 1-minute test",
            body = "Test reminder scheduled for ${formatTriggerTime(triggerMs)}.",
            triggerMs = triggerMs,
            kind = "Test"
        )
        val alarmMgr = appCtx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = buildPendingIntent(appCtx, code, info.id, info.title, info.body, isTest = true)
        if (!scheduleAlarm(alarmMgr, triggerMs, pi)) {
            pi.cancel()
            return Result.failure(IllegalStateException("Android could not schedule a test reminder"))
        }
        val updated = loadMeta(appCtx) + info
        saveMeta(appCtx, updated)
        return Result.success(info)
    }

    private fun showNotification(
        context: Context,
        id: String,
        title: String,
        body: String,
        isTest: Boolean = false,
        openKind: String = "",
        openId: String = ""
    ): Boolean {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!manager.areNotificationsEnabled() ||
            manager.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE) {
            return false
        }
        val tapIntent = Intent(context, MainActivity::class.java).apply {
            action = "com.yashpandit.eventradar.OPEN_NOTIF_$id"
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (openKind.isNotBlank()) putExtra(EXTRA_OPEN_KIND, openKind)
            if (openId.isNotBlank()) putExtra(EXTRA_OPEN_ID, openId)
        }
        val notifId = id.hashCode() and 0x7FFFFFFF
        val tapPi = PendingIntent.getActivity(
            context,
            notifId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_radar)
            .setColor(ContextCompat.getColor(context, R.color.notification_accent))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(tapPi)
            .setAutoCancel(true)
            .build()
        return runCatching {
            NotificationManagerCompat.from(context).notify(notifId, notif)
            if (!isTest) {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val updated = prefs.getStringSet(KEY_NOTIFIED, emptySet()).orEmpty().toMutableSet()
                updated.add(id)
                prefs.edit().putStringSet(KEY_NOTIFIED, updated).apply()
            }
            true
        }.getOrDefault(false)
    }
}

class DeadlineReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReminderScheduler.receive(app, intent)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Non-blocking goAsync() receiver handling both BOOT_COMPLETED and MY_PACKAGE_REPLACED. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = RadarRepository(appCtx)
                ReminderScheduler.refresh(appCtx, repo)
                DeadlineWidgetProvider.updateAll(appCtx)
                if (repo.hasSession()) SyncJobScheduler.schedulePeriodicRefresh(appCtx)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
