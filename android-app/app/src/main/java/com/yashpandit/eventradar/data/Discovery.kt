package com.yashpandit.eventradar.data

import com.yashpandit.eventradar.model.EventUi
import com.yashpandit.eventradar.model.InternshipUi
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Shared selection rules for both feeds and the weekly overview. */
object Discovery {
    val eventModes = listOf("Upcoming", "Registered", "Interested", "Skipped", "Attended", "Closed", "Past")
    val roleModes = listOf("Open", "Saved", "Applied", "Interviewing", "Offer", "Rejected", "Skipped", "Closed", "All")
    private val windows = listOf("7 days", "30 days", "90 days")
    val eventFacets = listOf("New this week", "Closing Soon", "Mumbai", "Pune", "Free", "Weekend", "Hackathon", "8+") + windows
    val roleFacets = listOf("New this week", "Closing Soon", "Remote", "Mumbai", "Pune", "Paid", "AI/ML", "8+") + windows

    fun toggle(selected: List<String>, chip: String, modes: List<String>): List<String> {
        if (chip == modes.first()) return emptyList()
        if (chip in selected) return selected - chip
        val group = when (chip) {
            in modes -> modes
            in windows -> windows
            "Pune", "Mumbai" -> listOf("Pune", "Mumbai")
            else -> emptyList()
        }
        return selected.filterNot { it in group } + chip
    }

    private fun recent(raw: String, today: LocalDate) = RadarLogic.parseLocalDate(raw)?.let {
        !it.isAfter(today) && !it.isBefore(today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)))
    } == true

    fun fresh(ev: EventUi, seen: Set<String>, today: LocalDate) =
        recent(ev.item.firstSeen, today) && "e:" + ev.item.eventId !in seen &&
            ev.item.myStatus.equals("New", true) && !ev.isPast && !ev.registrationClosed

    fun fresh(job: InternshipUi, seen: Set<String>, today: LocalDate) =
        recent(job.item.firstSeen, today) && "i:" + job.item.internshipId !in seen &&
            job.item.myStatus.equals("New", true) && !job.isClosed

    fun upcoming(ev: EventUi) = !ev.isPast && (ev.item.isRegistered ||
        (ev.item.canRegister && !ev.registrationClosed))

    fun open(job: InternshipUi) = !job.isClosed && (job.item.canApply || tracking(job))
    fun tracking(job: InternshipUi) = job.item.myStatus.lowercase() in setOf("applied", "interviewing", "offer")

    private fun inWindow(chip: String, date: LocalDate?, today: LocalDate) =
        date != null && !date.isBefore(today) && !date.isAfter(today.plusDays(chip.substringBefore(' ').toLong()))

    private val ai = Regex("""\b(ai|ml|genai|llms?|machine learning|artificial intelligence|deep learning|nlp|computer vision)\b""", RegexOption.IGNORE_CASE)
    private val stipend = Regex("""\b(paid|stipend provided)\b|(?:₹|rs\.?|inr|\$)\s*[1-9]|\b[1-9][\d,]*(?:k|\s*(?:/|inr|per month))""", RegexOption.IGNORE_CASE)

    fun matches(ev: EventUi, filters: List<String>, today: LocalDate, seen: Set<String>): Boolean {
        val eligible = when (val mode = filters.firstOrNull { it in eventModes }) {
            null, "Upcoming" -> upcoming(ev)
            "Past" -> ev.isPast
            "Closed" -> ev.registrationClosed && !ev.item.isRegistered
            else -> ev.item.myStatus.equals(mode, true)
        }
        return eligible && filters.all { chip ->
            when (chip) {
                "Mumbai" -> ev.isMumbai
                "Pune" -> ev.isPune
                "Closing Soon" -> ev.isClosingSoon
                "Free" -> ev.isFree
                "Weekend" -> ev.startDate?.let { start ->
                    val first = maxOf(start, today)
                    val weekend = if (first.dayOfWeek == DayOfWeek.SUNDAY) first else first.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
                    weekend <= (ev.endDate ?: start)
                } == true
                "Hackathon" -> (ev.item.eventType + " " + ev.item.name).contains("hackathon", true)
                "8+" -> ev.item.rating >= 8
                "New this week" -> fresh(ev, seen, today)
                in windows -> inWindow(chip, ev.startDate, today)
                else -> true
            }
        }
    }

    fun matches(job: InternshipUi, filters: List<String>, today: LocalDate, seen: Set<String>): Boolean {
        val eligible = when (val mode = filters.firstOrNull { it in roleModes }) {
            null, "Open" -> open(job)
            "All" -> true
            "Closed" -> job.isClosed
            else -> job.item.myStatus.equals(mode, true)
        }
        return eligible && filters.all { chip ->
            when (chip) {
                "Remote" -> job.isRemote
                "Mumbai" -> job.isMumbai
                "Pune" -> job.isPune
                "Closing Soon" -> job.item.canApply && !job.isClosed &&
                    (job.item.listingStatus.equals("Closing Soon", true) || (job.daysUntilDeadline ?: 8L) in 0L..7L)
                "Paid" -> stipend.containsMatchIn(job.item.stipend) &&
                    listOf("unpaid", "unconfirmed", "not paid", "no stipend").none { job.item.stipend.contains(it, true) }
                "AI/ML" -> ai.containsMatchIn(job.item.role + " " + job.item.whyItFits)
                "8+" -> job.item.rating >= 8
                "New this week" -> fresh(job, seen, today)
                in windows -> inWindow(chip, job.deadlineDate, today)
                else -> true
            }
        }
    }

    fun overlaps(a: EventUi, b: EventUi): Boolean {
        val startA = a.startDate ?: return false
        val startB = b.startDate ?: return false
        return startA <= (b.endDate ?: startB) && startB <= (a.endDate ?: startA)
    }

    fun conflicts(event: EventUi, all: List<EventUi>) = all.filter {
        !event.isPast && !it.isPast && it.item.isRegistered && event.item.eventId != it.item.eventId && overlaps(event, it)
    }

    /** Reserve registrations first. Compare single- and two-event plans by combined score. */
    fun weekend(all: List<EventUi>, today: LocalDate): List<EventUi> {
        val saturday = if (today.dayOfWeek == DayOfWeek.SUNDAY) today.minusDays(1)
            else today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
        val sunday = saturday.plusDays(1)
        val eligible = all.filter {
            val start = it.startDate ?: return@filter false
            upcoming(it) && start <= sunday && (it.endDate ?: start) >= maxOf(saturday, today)
        }
        val booked = eligible.filter { it.item.isRegistered }
        val free = eligible.filter { candidate -> candidate !in booked && booked.none { overlaps(it, candidate) } }
        val picks = free.map { a ->
            listOfNotNull(a, free.filterNot { overlaps(it, a) }.maxByOrNull { it.item.rating })
        }.maxByOrNull { pair -> pair.sumOf { it.item.rating } }.orEmpty()
        return (booked + picks).sortedBy { it.startDate }
    }

    /** Ticket and return travel are independent. Keep ranges rather than inventing a midpoint. */
    fun tripBudget(ticket: String, travel: String): String? {
        val fee = rupees(ticket) ?: return null
        val fare = travel.lowercase().trim().removePrefix("~").trim()
        val pattern = Regex("""(?:₹|rs\.?|inr)?\s*([\d,]+)(?:\s*(?:-|–|to)\s*(?:₹|rs\.?|inr)?\s*([\d,]+))?(?:\s+(?:round[- ]trip|return|total)(?:\s+[^\d]*)?)?""")
        val match = pattern.matchEntire(fare)
        val min = match?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull() ?: rupees(fare) ?: return null
        val max = match?.groupValues?.get(2)?.replace(",", "")?.toIntOrNull() ?: min
        if (max < min) return null
        val low = fee.toLong() + min
        val high = fee.toLong() + max
        return if (high == low) "₹$low" else "₹$low–₹$high"
    }

    /** Only add explicit amounts. Ranges, concessions and variable fares stay as descriptions. */
    fun rupees(raw: String): Int? {
        val s = raw.trim().lowercase()
        if (s in listOf("free", "free entry", "no fee", "no cost") || s.startsWith("free (")) return 0
        val match = Regex("""(?:₹|rs\.?|inr)?\s*(\d[\d,]*)(?:\.00)?(?:/-)?(?:\s+(?:round trip|return|total))?""").matchEntire(s)
        return match?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
    }
}
