package com.yashpandit.eventradar.qa

import android.app.Activity
import android.app.Instrumentation
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.ViewModelProvider
import com.yashpandit.eventradar.MainActivity
import com.yashpandit.eventradar.R
import com.yashpandit.eventradar.widget.DeadlineWidgetProvider
import com.yashpandit.eventradar.ui.RadarViewModel
import com.yashpandit.eventradar.reminders.*

class ScoutChecks : Instrumentation() {
    private lateinit var vm: RadarViewModel
    private val state get() = vm.state.value
    private var mode = ""
    override fun onCreate(args: Bundle?) {
        super.onCreate(args)
        mode = args?.getString("mode") ?: "ui"
        start()
    }
    private fun report(msg: String) {
        android.util.Log.i("ScoutChecks", msg)
        sendStatus(0, Bundle().apply { putString("stream", msg + "\n") })
    }
    private fun waitFor(label: String, limit: Long = 20000, test: () -> Boolean) {
        val start = SystemClock.elapsedRealtime()
        while (!test()) {
            check(SystemClock.elapsedRealtime() - start < limit) { label }
            Thread.sleep(160)
        }
        report("PASS " + label)
    }
    private fun nodes(): List<AccessibilityNodeInfo> {
        val root = uiAutomation.rootInActiveWindow ?: return emptyList()
        if (root.packageName != targetContext.packageName) return emptyList()
        val out = mutableListOf<AccessibilityNodeInfo>()
        fun walk(n: AccessibilityNodeInfo) {
            out.add(n)
            for (i in 0 until n.childCount) n.getChild(i)?.let(::walk)
        }
        walk(root)
        return out
    }
    private fun label(n: AccessibilityNodeInfo) = (n.text ?: n.contentDescription ?: "").toString()
    private fun has(s: String) = nodes().any { label(it) == s }
    private fun see(s: String) = waitFor(s) { has(s) }
    private fun click(s: String, last: Boolean = false) {
        waitFor("tap " + s) {
            val found = nodes().filter { label(it) == s }
            var n = if (last) found.lastOrNull() else found.firstOrNull()
            while (n != null && !n.isClickable) n = n.parent
            n?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
        Thread.sleep(650)
    }
    private fun type(text: String) {
        waitFor("edit field") {
            nodes().firstOrNull { it.isEditable }?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }) == true
        }
        Thread.sleep(520)
    }
    private fun back() { sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); Thread.sleep(950) }
    private fun deep(kind: String, id: String = "") {
        targetContext.startActivity(Intent(targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("open_kind",kind).putExtra("open_id",id))
        Thread.sleep(1250)
    }
    @Volatile private var current: MainActivity? = null
    override fun callActivityOnResume(activity: Activity) {
        super.callActivityOnResume(activity)
        if (activity is MainActivity) current = activity
    }
    private fun swipe(title: String, from: Float, to: Float) {
        see(title)
        val node = nodes().first { label(it) == title }
        val rect = android.graphics.Rect()
        node.getBoundsInScreen(rect)
        val width = targetContext.resources.displayMetrics.widthPixels
        val down = SystemClock.uptimeMillis()
        for (i in 0..16) {
            val action = if (i == 0) 0 else if (i == 16) 1 else 2
            val e = android.view.MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                width * (from + (to - from) * i / 16), rect.centerY().toFloat(), 0)
            e.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            sendPointerSync(e)
            e.recycle()
            Thread.sleep(24)
        }
    }
    private fun widget(activity: MainActivity) {
        val manager = AppWidgetManager.getInstance(activity)
        val host = AppWidgetHost(activity, 410)
        val provider = ComponentName(activity, DeadlineWidgetProvider::class.java)
        val id = host.allocateAppWidgetId()
        try {
            check(manager.bindAppWidgetIdIfAllowed(id, provider))
            lateinit var view: AppWidgetHostView
            runOnMainSync {
                view = host.createView(activity, id, manager.getAppWidgetInfo(id))
                host.startListening()
            }
            fun labels(): List<String> {
                var result = emptyList<String>()
                runOnMainSync {
                    result = listOf(R.id.widget_item_1, R.id.widget_item_2, R.id.widget_item_3).map {
                        view.findViewById<android.widget.TextView>(it)?.text?.toString().orEmpty()
                    }
                }
                return result
            }
            DeadlineWidgetProvider.updateAll(activity)
            waitFor("widget shows three eligible deadlines") {
                val rows = labels()
                rows.first().contains("Workshop") && rows.all { it.isNotBlank() } && rows.none { it.contains("Reserved") }
            }
            val event = state.events.first { it.item.eventId == "qa0" }.item
            runOnMainSync { vm.updateEventStatus(event, "Registered") }
            waitFor("registration removes the widget deadline") {
                val rows = labels()
                rows.first().contains("Sprint") && rows.none { it.contains("Workshop") }
            }
            runOnMainSync { vm.updateEventStatus(event.copy(myStatus = "Registered"), "New") }
            waitFor("widget restores the deadline after reset") { labels().first().contains("Workshop") }
        } finally {
            host.stopListening()
            host.deleteAppWidgetId(id)
            host.deleteHost()
        }
    }

    override fun onStart() {
        try {
            check(targetContext.packageName == "com.yashpandit.eventradar.qa")
            report("Starting " + mode)
            targetContext.startActivity(Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            waitFor("resume", 25000) { current != null }
            val activity = current!!
            runOnMainSync { vm = ViewModelProvider(activity)[RadarViewModel::class.java] }
            waitFor("loaded", 25000) { state.splashDone && !state.isRefreshing && state.events.size == 6 && state.internships.size == 5 }
            Thread.sleep(900)
            when (mode) {
                "widget" -> widget(activity)
                "ui" -> {
                    see("Upcoming")
                    click("Search")
                    type("bharat")
                    see("Clear query")
                    type("Workshop")
                    see("Workshop")
                    click("Internships")
                    see("Clear query")
                    click("All")
                    type("✨[]()*.? ~")
                    click("Clear query")
                    see("Top Upcoming Events")
                    click("Events", true)
                    click("Workshop")
                    see("Track status")
                    click("Registered", true)
                    waitFor("registered") { state.events.first { it.item.eventId=="qa0" }.item.isRegistered }
                    back()
                    click("My week")
                    see("My week")
                    back()
                    click("Interns")
                    click("AI Engineer 1")
                    click("Applied", true)
                    waitFor("applied date") { state.applications["role1"]?.applied != null }
                    back()
                    click("Calendar")
                    click("Agenda")
                    click("Search")
                    click("Calendar")
                    check(!has("Next month")) { "Agenda lost on tab switch" }
                }
                "offline" -> {
                    val today = java.time.LocalDate.now(ReminderPlan.IST)
                    fun event() = state.events.first { it.item.eventId == "qa0" }.item
                    fun role() = state.internships.first { it.item.internshipId == "role1" }.item
                    waitFor("status and date survive process restart") {
                        event().isRegistered && role().myStatus == "Applied" && state.applications["role1"]?.applied == today && state.pendingSyncCount == 2
                    }
                    runOnMainSync {
                        vm.setRules(state.rules.copy(quiet = false))
                        vm.updateEventStatus(event(), "Registered", notes = "offline note")
                        vm.updateInternshipStatus(role(), "Interviewing", notes = "interview prep")
                        vm.saveDates("role1", ApplicationDates(today, today.plusDays(1), today.plusDays(3)))
                    }
                    waitFor("notes, interview and application follow-up") {
                        event().userNotes == "offline note" && role().userNotes == "interview prep" &&
                            state.scheduledReminders.any { it.id.startsWith("app_role1_") }
                    }
                    runOnMainSync { vm.updateEventStatus(event(), "Attended") }
                    waitFor("coalesce note with newer status") { event().myStatus == "Attended" && event().userNotes == "offline note" }
                    runOnMainSync { vm.updateEventStatus(event(), "Registered") }
                    waitFor("registration removes deadline") { event().isRegistered &&
                        state.scheduledReminders.none { it.id.startsWith("ev_qa0_") || it.id.startsWith("in_role1_") } }
                    runOnMainSync { vm.setItemReminder("internship:role4", false) }
                    waitFor("mute saved role") { state.mutedItems.contains("internship:role4") && state.scheduledReminders.none { it.id.startsWith("in_role4_") } }
                    runOnMainSync { vm.setItemReminder("internship:role4", true) }
                    waitFor("unmute saved role") { state.scheduledReminders.any { it.id.startsWith("in_role4_") } }
                    runOnMainSync { vm.setRemindersEnabled(false) }
                    waitFor("pause all") { state.scheduledReminders.isEmpty() }
                    runOnMainSync { vm.setRemindersEnabled(true) }
                    waitFor("resume all") { state.scheduledReminders.size >= 2 }
                    runOnMainSync { vm.markSeen(setOf("e:qa5")); vm.refreshAll() }
                    waitFor("offline refresh respects edits") { !state.isRefreshing && event().userNotes == "offline note" && !state.events.first { it.item.eventId=="qa5" }.fresh }
                    runOnMainSync { vm.sendTestNotificationNow(); vm.scheduleTestReminderInOneMinute() }
                    waitFor("test scheduled") { state.scheduledReminders.any { it.kind=="Test" } }
                }
                "restore" -> {
                    waitFor("notes, dates and seen after relaunch") {
                        state.applications["role1"]?.interview != null && state.events.first { it.item.eventId == "qa0" }.item.userNotes == "offline note" &&
                        state.internships.first { it.item.internshipId == "role1" }.item.userNotes == "interview prep" && "e:qa5" in state.seen
                    }
                    deep("event", "qa0")
                    see("Track status")
                    val old = current!!
                    runOnMainSync { old.recreate() }
                    waitFor("detail survives recreation") { current !== old && has("Track status") }
                    deep("settings")
                    see("Reminders")
                    deep("week")
                    see("Next registered event")
                    back()
                    see("Upcoming")
                    check(!has("Reminders") && !has("Track status"))
                    deep("internship", "role1")
                    see("Track status")
                    back()
                    see("Open")
                    targetContext.startActivity(Intent(targetContext, MainActivity::class.java).apply {
                        action = Intent.ACTION_SEND
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "Tech day https://example.org/demo")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    })
                    see("Save to Scout Inbox")
                    see("https://example.org/demo")
                    click("Close")
                    val last = current!!
                    runOnMainSync { last.recreate() }
                    waitFor("dismissed share stays dismissed") { current !== last && has("Open") && !has("Save to Scout Inbox") }
                }
                "logout" -> {
                    runOnMainSync { vm.signOut("Session expired. Please sign in again.") }
                    waitFor("signed out on expiry") { !state.signedIn }
                    val cache = java.io.File(targetContext.filesDir,"events_cache.json")
                    val edits = java.io.File(targetContext.filesDir,"pending_statuses.json")
                    check(cache.exists() && edits.exists())
                    report("PASS expiry keeps offline work")
                    runOnMainSync { vm.signOut() }
                    check(!cache.exists() && !edits.exists())
                    report("PASS explicit sign-out clears cache and queue")
                }
                "gestures" -> {
                    fun event() = state.events.first { it.item.eventId == "qa0" }.item
                    swipe("Workshop", 0.3f, 0.45f)
                    Thread.sleep(750)
                    check(event().myStatus == "New")
                    report("PASS short swipe didn't commit")
                    swipe("Workshop", 0.19f, 0.85f)
                    waitFor("swipe interested") { event().myStatus == "Interested" }
                    click("Undo")
                    waitFor("undo interested") { event().myStatus == "New" }
                    Thread.sleep(1100)
                    swipe("Workshop", 0.8f, 0.15f)
                    waitFor("swipe skipped") { event().myStatus == "Skipped" }
                    click("Undo")
                    waitFor("undo skipped") { event().myStatus == "New" }
                    click("Interns")
                    swipe("AI Engineer 1", 0.19f, 0.87f)
                    waitFor("swipe saved") { state.internships.any { it.item.internshipId=="role1" && it.item.myStatus=="Saved" } }
                    click("Undo")
                    waitFor("undo saved") { state.internships.any { it.item.internshipId=="role1" && it.item.myStatus=="New" } }
                }
                "badrows" -> {
                    val cache = java.io.File(targetContext.filesDir, "events_cache.json")
                    val queue = java.io.File(targetContext.filesDir, "pending_statuses.json")
                    val rows = org.json.JSONArray(cache.readText())
                    rows.put(rows[0]).put(org.json.JSONObject()).put(5).put(org.json.JSONObject.NULL)
                    cache.writeText(rows.toString())
                    kotlinx.coroutines.runBlocking {
                        val parsed = vm.repo.loadCachedEvents()
                        check(parsed.size == 6 && parsed.map { it.eventId }.distinct().size == 6)
                        report("PASS invalid and duplicated rows isolated")
                        if (queue.exists()) {
                            queue.writeText(org.json.JSONArray(queue.readText()).put(5).toString())
                            check(vm.repo.getPendingCount() == 2)
                            report("PASS damaged queue skips only bad entry")
                        }
                    }
                }
                "notify" -> {
                    val manager = targetContext.getSystemService(android.app.NotificationManager::class.java)
                    runOnMainSync { vm.sendTestNotificationNow() }
                    waitFor("test delivered now") { manager.activeNotifications.any { it.notification.extras.getString("android.title").orEmpty().contains("test",true) } }
                    runOnMainSync { vm.scheduleTestReminderInOneMinute() }
                    waitFor("test queued") { state.scheduledReminders.any { it.kind=="Test" } }
                    val expected = state.scheduledReminders.last { it.kind=="Test" }
                    runOnMainSync { vm.refreshAll() }
                    waitFor("test survives refresh") { !state.isRefreshing && state.scheduledReminders.any { it.id == expected.id } }
                    waitFor("test delivered by receiver", 210000) { manager.activeNotifications.any { it.id == expected.requestCode } }
                }
                "forms" -> {
                    deep("settings")
                    click("Dark")
                    waitFor("dark theme") { state.themeMode.name == "DARK" }
                    click("Light")
                    waitFor("light theme") { state.themeMode.name == "LIGHT" }
                    click("System")
                    waitFor("system theme") { state.themeMode.name == "SYSTEM" }
                    click("Alert types & quiet hours")
                    see("Weekly discoveries")
                    click("Hide alert options")
                    back()
                    deep("event","qa0")
                    click("Log Person")
                    type("Sample contact")
                    val old = current!!
                    runOnMainSync { old.recreate() }
                    waitFor("contact draft after recreation") { current !== old && has("Sample contact") }
                    back()
                    targetContext.startActivity(Intent(targetContext, MainActivity::class.java).apply {
                        action = Intent.ACTION_SEND
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "not a link")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    })
                    see("Enter a valid https:// URL.")
                    type("https://example.org/path")
                    see("https://example.org/path")
                    click("Close")
                }
                "intents" -> {
                    deep("event","qa0")
                    see("Track status")
                    val clipboard = targetContext.getSystemService(android.content.ClipboardManager::class.java)
                    click("Copy Link")
                    waitFor("link on QA clipboard") { clipboard.primaryClip?.getItemAt(0)?.text.toString() == "https://example.org" }
                    fun intercept(label: String, action: String, scheme: String? = null) {
                        val received = java.util.concurrent.atomic.AtomicReference<Intent>()
                        val monitor = object : ActivityMonitor() {
                            override fun onStartActivity(intent: Intent): ActivityResult {
                                received.set(intent)
                                return ActivityResult(Activity.RESULT_CANCELED, null)
                            }
                        }
                        addMonitor(monitor)
                        try {
                            click(label)
                            waitFor("intercept " + label) { received.get() != null }
                            val intent = received.get()
                            check(intent.action == action && (scheme == null || intent.scheme == scheme))
                            if (action == Intent.ACTION_INSERT) {
                                val begin = intent.getLongExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, -1)
                                val end = intent.getLongExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, -1)
                                check(begin > 0 && begin % 86400000L == 0L && end - begin == 86400000L)
                                report("PASS all-day calendar boundaries")
                            }
                        } finally {
                            removeMonitor(monitor)
                        }
                    }
                    intercept("Share", Intent.ACTION_CHOOSER)
                    intercept("Calendar", Intent.ACTION_INSERT, "content")
                    intercept("Directions", Intent.ACTION_VIEW, "https")
                    intercept("Open Link", Intent.ACTION_VIEW, "https")
                }
                else -> error("Unknown QA suite")
            }
            finish(Activity.RESULT_OK, Bundle().apply { putString("stream","PASS suite " + mode) })
        } catch (e: Throwable) {
            report("FAIL " + e.toString() + " " + e.stackTrace.take(3).joinToString())
            report(nodes().map(::label).filter { it.isNotBlank() }.joinToString(" / ").take(1200))
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("stream", "FAILED") })
        }
    }
}
