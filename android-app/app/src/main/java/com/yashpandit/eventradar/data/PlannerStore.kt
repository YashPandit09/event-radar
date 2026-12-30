package com.yashpandit.eventradar.data

import android.content.Context
import com.yashpandit.eventradar.model.EventItem
import com.yashpandit.eventradar.model.ScoutRunInfo
import com.yashpandit.eventradar.reminders.AlertRules
import com.yashpandit.eventradar.reminders.ApplicationDates
import com.yashpandit.eventradar.reminders.EventFacts
import com.yashpandit.eventradar.reminders.ReminderPlan
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Device-only preferences. No account credentials, links or personal notes are kept here. */
class PlannerStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("scout_planner", Context.MODE_PRIVATE)
    val lastSync: Long get() = prefs.getLong("synced", 0L)
    val seen: Set<String> get() = prefs.getStringSet("seen", emptySet()).orEmpty().toSet()
    fun markSeen(keys: Set<String>) = prefs.edit().putStringSet("seen", seen + keys).apply()

    fun rules() = AlertRules(
        weekly = prefs.getBoolean("weekly", true), events = prefs.getBoolean("events", true),
        jobs = prefs.getBoolean("jobs", true), attendance = prefs.getBoolean("attendance", false),
        changes = prefs.getBoolean("changes", true), followUps = prefs.getBoolean("follow", true),
        quiet = prefs.getBoolean("quiet", true), start = prefs.getInt("start", 22), end = prefs.getInt("end", 8)
    )

    fun saveRules(value: AlertRules) = prefs.edit()
        .putBoolean("weekly", value.weekly).putBoolean("events", value.events).putBoolean("jobs", value.jobs)
        .putBoolean("attendance", value.attendance).putBoolean("changes", value.changes)
        .putBoolean("follow", value.followUps).putBoolean("quiet", value.quiet)
        .putInt("start", value.start).putInt("end", value.end).apply()

    fun dates(id: String) = ApplicationDates(
        RadarLogic.parseLocalDate(prefs.getString("applied:$id", "").orEmpty()),
        RadarLogic.parseLocalDate(prefs.getString("interview:$id", "").orEmpty()),
        RadarLogic.parseLocalDate(prefs.getString("due:$id", "").orEmpty())
    )

    fun saveDates(id: String, dates: ApplicationDates) = prefs.edit()
        .putString("applied:$id", dates.applied?.toString())
        .putString("interview:$id", dates.interview?.toString())
        .putString("due:$id", dates.followUp?.toString()).apply()

    private fun json(key: String) = runCatching { JSONObject(prefs.getString(key, "{}") ?: "{}") }.getOrDefault(JSONObject())

    fun synced(run: ScoutRunInfo?) = synchronized(lock) {
        val edit = prefs.edit().putLong("synced", System.currentTimeMillis())
        if (run != null) {
            val date = RadarLogic.parseInstant(run.finishedAtIso).atZone(ReminderPlan.IST).toLocalDate()
            val week = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)).toString()
            val last = prefs.getString("week", null)
            // First sync establishes a baseline. Reruns in one Sunday cycle do not repeat the digest.
            if (last == null || week > last) {
                edit.putString("week", week).remove("digest")
                if (last != null && run.eventsAdded + run.internshipsAdded > 0 && rules().weekly) {
                    edit.putString("digest", JSONObject().put("until", date.plusDays(6).toString())
                        .put("body", "${run.eventsAdded} events · ${run.internshipsAdded} internships. Review your week.")
                        .toString())
                }
            }
        }
        edit.apply()
    }

    /** Keep change notices across quiet hours, restarts and repeated fetches of the same version. */
    fun notices(events: List<EventItem>, today: LocalDate, enabled: Boolean): List<ReminderPlan> = synchronized(lock) {
        val old = json("facts")
        val next = JSONObject()
        val queued = json("changesPending")
        val keep = JSONObject()
        val rules = rules()
        val plans = mutableListOf<ReminderPlan>()
        val edit = prefs.edit()
        val digest = json("digest")
        val expiry = RadarLogic.parseLocalDate(digest.optString("until"))
        if (enabled && rules.weekly && expiry != null && expiry >= today) {
            plans.add(ReminderPlan("week_$expiry", expiry, "New this week", digest.optString("body"),
                "Weekly", "week", "", immediate = true))
        } else edit.remove("digest")

        for (ev in events.filter { it.isRegistered }) {
            val id = ev.eventId
            val facts = EventFacts.from(ev)
            next.put(id, JSONObject().put("start", facts.start).put("end", facts.end)
                .put("place", facts.place).put("cancel", facts.cancelled))
            if (!enabled || !rules.changes) continue
            val prior = old.optJSONObject(id) ?: continue
            val before = EventFacts(prior.optString("start"), prior.optString("end"),
                prior.optString("place"), prior.optBoolean("cancel"))
            val change = facts.difference(before)
            val pending = if (change == null) queued.optJSONObject(id) else {
                val until = today.plusDays(6)
                val detail = listOf(ev.name, facts.start, ev.venue, ev.city).filter { it.isNotBlank() }.joinToString(" · ")
                JSONObject().put("id", "change_${id}_${System.currentTimeMillis()}_$until")
                    .put("until", until.toString()).put("title", change).put("detail", detail)
            }
            if (pending == null) continue
            val until = RadarLogic.parseLocalDate(pending.optString("until")) ?: continue
            if (until < today || (RadarLogic.parseLocalDate(facts.end.ifEmpty { facts.start })?.isBefore(today) == true && !facts.cancelled)) continue
            val noticeId = pending.optString("id").takeIf { it.isNotBlank() } ?: continue
            keep.put(id, pending)
            plans.add(ReminderPlan(noticeId, until, pending.optString("title"),
                pending.optString("detail"), "Change", "event", id, immediate = true))
        }
        edit.putString("facts", next.toString()).putString("changesPending", keep.toString()).apply()
        plans
    }

    fun clearAccount() = synchronized(lock) {
        val settings = rules()
        prefs.edit().clear().apply()
        saveRules(settings)
    }

    companion object { private val lock = Any() }
}
