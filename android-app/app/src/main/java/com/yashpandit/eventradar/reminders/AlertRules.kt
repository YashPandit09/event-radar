package com.yashpandit.eventradar.reminders

import com.yashpandit.eventradar.data.RadarLogic
import com.yashpandit.eventradar.model.EventItem
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

data class AlertRules(
    val weekly: Boolean = true,
    val events: Boolean = true,
    val jobs: Boolean = true,
    val attendance: Boolean = false,
    val changes: Boolean = true,
    val followUps: Boolean = true,
    val quiet: Boolean = true,
    val start: Int = 22,
    val end: Int = 8
) {
    fun permits(kind: String) = when (kind) {
        "Event" -> events
        "Internship" -> jobs
        "Attendance" -> attendance
        "Change" -> changes
        "Weekly" -> weekly
        "Follow-up", "Application" -> followUps
        else -> false
    }

    fun allowedTime(time: Long): Long {
        if (!quiet || start == end) return time
        val at = Instant.ofEpochMilli(time).atZone(ReminderPlan.IST)
        val quietNow = if (start < end) at.hour in start until end else at.hour >= start || at.hour < end
        if (!quietNow) return time
        val day = if (at.hour >= start && start > end) at.toLocalDate().plusDays(1) else at.toLocalDate()
        return day.atTime(LocalTime.of(end, 0)).atZone(ReminderPlan.IST).toInstant().toEpochMilli()
    }

    fun trigger(plan: ReminderPlan, now: Long): Long? {
        if (!permits(plan.kind)) return null
        val target = allowedTime(maxOf(plan.triggerMs, now))
        val latest = if (plan.kind == "Attendance") plan.date.minusDays(1) else plan.date
        return target.takeIf { Instant.ofEpochMilli(it).atZone(ReminderPlan.IST).toLocalDate() <= latest }
    }
}

/** Compare confirmed facts only. An unknown value should not create a false venue change. */
data class EventFacts(val start: String, val end: String, val place: String, val cancelled: Boolean) {
    companion object {
        fun from(e: EventItem): EventFacts {
            val place = listOf(e.venue, e.city).map { it.trim().lowercase() }
                .filterNot { it in listOf("", "unconfirmed", "tbd", "null") }.distinct().joinToString(", ")
            return EventFacts(RadarLogic.parseLocalDate(e.startDate)?.toString().orEmpty(),
                RadarLogic.parseLocalDate(e.endDate)?.toString().orEmpty(), place,
                RadarLogic.cancelled(e.eventStatus))
        }
    }

    fun difference(previous: EventFacts): String? {
        if (cancelled) return if (!previous.cancelled) "Event cancelled" else null
        val moved = (start != previous.start && start.isNotEmpty() && previous.start.isNotEmpty()) ||
            (end != previous.end && end.isNotEmpty() && previous.end.isNotEmpty())
        val relocated = place != previous.place && place.isNotEmpty() && previous.place.isNotEmpty()
        return when {
            previous.cancelled -> "Event reinstated"
            moved && relocated -> "Date and venue changed"
            moved -> "Event rescheduled"
            relocated -> "Venue changed"
            else -> null
        }
    }
}

data class ApplicationDates(
    val applied: LocalDate? = null,
    val interview: LocalDate? = null,
    val followUp: LocalDate? = null
)
