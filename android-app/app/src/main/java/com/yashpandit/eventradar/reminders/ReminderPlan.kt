package com.yashpandit.eventradar.reminders

import com.yashpandit.eventradar.data.RadarLogic
import com.yashpandit.eventradar.model.ConnectionItem
import com.yashpandit.eventradar.model.EventItem
import com.yashpandit.eventradar.model.InternshipItem
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One source of truth for both scheduled alarms and immediate catch-up alerts. */
data class ReminderPlan(
    val id: String,
    val date: LocalDate,
    val title: String,
    val body: String,
    val kind: String,
    val openKind: String,
    val openId: String,
    val daysBefore: Long = 2,
    val hour: Int = 9,
    val immediate: Boolean = false
) {
    val preferenceKey: String get() = "$openKind:$openId"

    val triggerMs: Long get() = if (immediate) 0L else date.minusDays(daysBefore).atTime(LocalTime.of(hour, 0))
        .atZone(IST).toInstant().toEpochMilli()

    companion object {
        val IST: ZoneId = ZoneId.of("Asia/Kolkata")
        private val displayDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

        fun build(
            events: List<EventItem>,
            internships: List<InternshipItem>,
            connections: List<ConnectionItem>,
            today: LocalDate,
            muted: Set<String>,
            enabled: Boolean,
            rules: AlertRules = AlertRules(),
            dates: Map<String, ApplicationDates> = emptyMap(),
            notices: List<ReminderPlan> = emptyList()
        ): List<ReminderPlan> {
            if (!enabled) return emptyList()
            return buildList {
                events.mapNotNullTo(this) { event(it, today) }
                internships.mapNotNullTo(this) { internship(it, today) }
                connections.mapNotNullTo(this) { followUp(it, today) }
                if (rules.attendance) events.mapNotNullTo(this) { attendance(it, today) }
                internships.forEach { item ->
                    val day = dates[item.internshipId]?.followUp ?: return@forEach
                    if (day >= today && item.myStatus.lowercase() in setOf("applied", "interviewing", "offer")) {
                        add(ReminderPlan("app_${item.internshipId}_$day", day, "Follow up with ${item.company}",
                            item.role, "Application", "internship", item.internshipId, daysBefore = 0))
                    }
                }
                addAll(notices.filter { it.date >= today })
            }.filter { rules.permits(it.kind) && !deadlineMuted(it.kind, it.preferenceKey, muted) }.distinctBy { it.id }
        }

        // Only deadline cards have a mute switch. Following up after applying, venue
        // changes and attendance use the independent preferences in Settings.
        fun deadlineMuted(kind: String, key: String, muted: Set<String>) =
            (kind == "Event" || kind == "Internship") && key in muted

        fun attendance(ev: EventItem, today: LocalDate): ReminderPlan? {
            if (!ev.isRegistered || ev.eventStatus.trim().equals("expired", true) || RadarLogic.cancelled(ev.eventStatus)) return null
            val day = RadarLogic.parseLocalDate(ev.startDate)?.takeIf { it > today } ?: return null
            return ReminderPlan("attend_${ev.eventId}_$day", day, "Tomorrow · ${ev.name}",
                listOf(ev.venue, ev.city).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "View event details" },
                "Attendance", "event", ev.eventId, daysBefore = 1, hour = 18)
        }

        fun event(ev: EventItem, today: LocalDate): ReminderPlan? {
            if (!ev.myStatus.equals("Interested", true)) return null
            val date = RadarLogic.eventActionDate(ev, today) ?: return null
            val action = if (RadarLogic.parseLocalDate(ev.deadline) != null) "Registration closes" else "Event starts"
            return ReminderPlan(
                "ev_${ev.eventId}_$date", date, "Upcoming: ${ev.name}",
                "$action on ${date.format(displayDate)}${ev.city.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}.",
                "Event", "event", ev.eventId
            )
        }

        fun internship(item: InternshipItem, today: LocalDate): ReminderPlan? {
            if (!item.myStatus.equals("Saved", true)) return null
            val date = RadarLogic.internshipActionDate(item, today) ?: return null
            return ReminderPlan(
                "in_${item.internshipId}_$date", date, "Internship due: ${item.company}",
                "Apply for ${item.role} by ${date.format(displayDate)}.",
                "Internship", "internship", item.internshipId
            )
        }

        fun followUp(conn: ConnectionItem, today: LocalDate): ReminderPlan? {
            val date = RadarLogic.parseLocalDate(conn.followUpDate)?.takeUnless { it.isBefore(today) } ?: return null
            val who = if (conn.company.isNotBlank()) "${conn.name} (${conn.company})" else conn.name
            val source = if (conn.event.isNotBlank()) " from ${conn.event}" else ""
            return ReminderPlan(
                "fu_${conn.name.lowercase(Locale.ROOT)}_${conn.company.lowercase(Locale.ROOT)}_$date",
                date, "Follow up: $who", "Planned follow-up$source.",
                "Follow-up", "settings", "", daysBefore = 0
            )
        }
    }
}
