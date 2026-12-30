package com.yashpandit.eventradar

import com.yashpandit.eventradar.data.RadarLogic
import com.yashpandit.eventradar.data.Discovery
import com.yashpandit.eventradar.reminders.ApplicationDates
import com.yashpandit.eventradar.reminders.AlertRules
import com.yashpandit.eventradar.reminders.EventFacts
import com.yashpandit.eventradar.model.EventItem
import com.yashpandit.eventradar.model.ConnectionItem
import com.yashpandit.eventradar.model.InternshipItem
import com.yashpandit.eventradar.model.PendingStatusChange
import com.yashpandit.eventradar.reminders.ReminderPlan
import java.time.Instant
import java.time.LocalDate

private fun checkEq(name: String, expected: Any?, actual: Any?) {
    if (expected != actual) throw AssertionError("FAIL [$name]: expected=<$expected>, actual=<$actual>")
    println("PASS [$name]")
}

private fun checkTrue(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL [$name]")
    println("PASS [$name]")
}

fun main() {
    // 1. Date parsing
    checkEq("parseLocalDate valid", LocalDate.of(2027, 3, 5), RadarLogic.parseLocalDate("2027-03-05"))
    checkEq("parseLocalDate timestamp prefix", LocalDate.of(2027, 1, 16), RadarLogic.parseLocalDate("2027-01-16T09:00:00Z"))
    checkEq("parseLocalDate invalid", null, RadarLogic.parseLocalDate("TBD"))
    checkEq("parseLocalDate blank", null, RadarLogic.parseLocalDate(""))

    // 2. Urgency badges
    checkEq("urgency due today", "Due today", RadarLogic.urgencyLabel(0L, false))
    checkEq("urgency due 3d", "Due in 3d", RadarLogic.urgencyLabel(3L, true))
    checkEq("urgency closing soon", "Closing Soon", RadarLogic.urgencyLabel(14L, true))
    checkEq("urgency none", null, RadarLogic.urgencyLabel(14L, false))

    // 3. Parenthesis-safe Who to meet splitting
    val who = RadarLogic.splitTopLevel("Nishant Patil (Co-Founder & CEO, Auroraa Sentinel), Omkar Kamble (Founder, OneflowAI), Farhan Budye (Daynt)")
    checkEq("whoToMeet count", 3, who.size)
    checkEq("whoToMeet first intact", "Nishant Patil (Co-Founder & CEO, Auroraa Sentinel)", who[0])

    // 4. Bullet splitting
    val bullets = RadarLogic.toBullets("AI hackathon with Microsoft mentors; Azure credits provided. Direct internship interviews!")
    checkTrue("bullet split produces >= 2", bullets.size >= 2)

    // 5. Maps destination cleanup
    checkEq(
        "cleanMapsDestination strips TBA",
        "Microsoft, Windsor, 4th Floor, Kalina, Santacruz East, Mumbai",
        RadarLogic.cleanMapsDestination("Planned at Microsoft, Windsor, 4th Floor, Kalina, Santacruz East (exact Mumbai day TBA in Mar-Apr window)", "Mumbai")
    )

    // 6. HTTPS URL validation
    checkTrue("safe https valid", RadarLogic.isSafeHttpsUrl("https://lu.ma/test-event"))
    checkTrue("safe https rejects http", !RadarLogic.isSafeHttpsUrl("http://lu.ma/test"))
    checkTrue("safe https rejects javascript", !RadarLogic.isSafeHttpsUrl("javascript:alert(1)"))
    checkEq("extractFirstHttpsUrl", "https://devfolio.co/hack", RadarLogic.extractFirstHttpsUrl("Check out https://devfolio.co/hack)."))

    // 7. Conflict resolution (P0 #1)
    checkTrue("drop queued when server newer", RadarLogic.shouldDropQueuedOnConflict("2026-12-22T09:00:00Z", "2026-12-22T10:00:00Z"))
    checkTrue("drop queued when equal", RadarLogic.shouldDropQueuedOnConflict("2026-12-22T10:00:00Z", "2026-12-22T10:00:00Z"))
    checkTrue("keep queued when local newer", !RadarLogic.shouldDropQueuedOnConflict("2026-12-22T11:00:00Z", "2026-12-22T10:00:00Z"))

    // 8. Queue replay dedupe (P1 #11)
    val q0 = listOf(PendingStatusChange("events", "event_id", "ev1", "Interested", "", "2026-12-22T10:00:00Z"))
    val q1 = RadarLogic.mergePendingQueue(q0, PendingStatusChange("events", "event_id", "ev1", "Registered", "", "2026-12-22T11:00:00Z"))
    checkEq("queue dedupe size", 1, q1.size)
    checkEq("queue dedupe newer wins", "Registered", q1[0].newStatus)
    val q2 = RadarLogic.mergePendingQueue(q1, PendingStatusChange("events", "event_id", "ev1", "Skipped", "Too far", "2026-12-22T09:00:00Z"))
    checkEq("queue dedupe ignores older", "Registered", q2[0].newStatus)

    // 9. Retry policy (P1 #10)
    checkTrue("retry 429", RadarLogic.isRetryableHttpCode(429))
    checkTrue("retry 503", RadarLogic.isRetryableHttpCode(503))
    checkTrue("do not retry 400", !RadarLogic.isRetryableHttpCode(400))
    checkTrue("do not retry 404", !RadarLogic.isRetryableHttpCode(404))

    // 10. EventUi precomputation
    val sample = EventItem(
        eventId = "ev1", name = "Open Terminal", startDate = "2027-03-05", endDate = "2027-03-05",
        venue = "Microsoft Windsor", city = "Mumbai", fees = "Free", description = "AI hackathon; great mentors.",
        rating = 9.1, deadline = "2026-12-25", routeFromThane = "Train", companiesPeople = "Microsoft",
        projectToPitch = "DhanDrishti", openingLine = "Hi", officialLink = "https://example.com",
        eventStatus = "Open", myStatus = "New"
    )
    val ui = RadarLogic.toEventUi(sample, LocalDate.of(2026, 12, 22))
    checkEq("eventUi urgency 3d", "Due in 3d", ui.urgencyLabel)
    checkTrue("eventUi isFree", ui.isFree)
    checkTrue("eventUi isMumbai", ui.isMumbai)
    checkTrue("eventUi not past", !ui.isPast)

    val today = LocalDate.of(2026, 12, 22)
    val interested = sample.copy(myStatus = "Interested")
    val registered = sample.copy(myStatus = "Registered", eventStatus = "Closing Soon", rating = 10.0)
    val registeredUi = RadarLogic.toEventUi(registered, today)
    val later = sample.copy(eventId = "ev2", rating = 7.0, startDate = "2027-04-03")
    val sooner = sample.copy(eventId = "ev3", rating = 6.0, startDate = "2027-03-07")
    val cards = listOf(registered, later, sooner).map { RadarLogic.toEventUi(it, today) }
    checkEq("score order keeps registration last", listOf("ev2", "ev3", "ev1"),
        cards.sortedWith(RadarLogic.eventOrder()).map { it.item.eventId })
    checkEq("date order keeps registration last", listOf("ev3", "ev2", "ev1"),
        cards.sortedWith(RadarLogic.eventOrder(byDate = true)).map { it.item.eventId })
    checkEq("past order keeps registration last", "ev1",
        cards.sortedWith(RadarLogic.eventOrder(byDate = true, past = true)).last().item.eventId)
    checkTrue("registered still searchable", "registered" in registeredUi.searchBlob)
    checkTrue("registered has no urgency or deadline bullet", !registeredUi.isClosingSoon &&
        registeredUi.urgencyLabel == null && registeredUi.daysUntilDeadline == null &&
        registeredUi.cardBullets.none { it.startsWith("Deadline") })
    checkTrue("reset restores closing soon", RadarLogic.toEventUi(registered.copy(myStatus = "New"), today).isClosingSoon)
    checkEq("registered absent from widget", null, RadarLogic.eventActionDate(registered, today))
    checkEq("new remains eligible for widget", today.plusDays(3), RadarLogic.eventActionDate(sample, today))
    for (status in listOf("Registered", "REGISTERED", "Skipped", "Attended", "New")) {
        checkEq("no alarm for $status", null, ReminderPlan.event(sample.copy(myStatus = status), today))
    }
    for (status in listOf("Expired", "Closed", "Cancelled")) {
        checkEq("no alarm when $status", null, ReminderPlan.event(interested.copy(eventStatus = status), today))
    }
    checkEq("past deadline does not fall back to event date", null, ReminderPlan.event(interested, today.plusDays(4)))
    checkEq("already ended event ignored", null, ReminderPlan.event(interested.copy(endDate = "2026-12-20"), today))
    checkEq("registered without deadline stays silent", null, ReminderPlan.event(registered.copy(deadline = ""), today))
    checkEq("missing dates ignored", null, ReminderPlan.event(interested.copy(deadline = "", startDate = ""), today))
    val fallback = ReminderPlan.event(interested.copy(deadline = "Unconfirmed"), today)!!
    checkTrue("interested start fallback labelled", fallback.date == ui.startDate && "starts" in fallback.body)
    val plan = ReminderPlan.event(interested, today)!!
    checkEq("two days before at 09:00 IST", Instant.parse("2026-12-23T03:30:00Z").toEpochMilli(), plan.triggerMs)
    checkEq("upgrade preserves dedupe id", "ev_ev1_2026-12-25", plan.id)
    checkEq("alarm opens event", "ev1", plan.openId)
    checkEq("deadline today remains actionable", plan, ReminderPlan.event(interested, today.plusDays(3)))

    val saved = InternshipItem("i1", "Engineer", "Example", "Remote", "", "", "", "2026-12-26", 8.0,
        "", "", "", "", "Open", "Saved")
    val contact = ConnectionItem(name = "A", company = "B", role = "", event = "", dateMet = "",
        contact = "", followUpDate = "2026-12-23", notes = "")
    checkEq("saved internship reminder", "in_i1_2026-12-26", ReminderPlan.internship(saved, today)?.id)
    for (status in listOf("Applied", "Interviewing", "Rejected", "Offer", "Skipped")) {
        val item = saved.copy(myStatus = status)
        checkTrue("$status has no alarm, urgency or widget row", ReminderPlan.internship(item, today) == null &&
            RadarLogic.toInternshipUi(item, today).urgencyLabel == null && RadarLogic.internshipActionDate(item, today) == null)
    }
    checkEq("closed internship ignored", null, ReminderPlan.internship(saved.copy(listingStatus = "Closed"), today))
    checkEq("follow-up at 09:00 IST on date", plan.triggerMs, ReminderPlan.followUp(contact, today)?.triggerMs)
    fun reminders(ev: EventItem, muted: Set<String> = emptySet(), enabled: Boolean = true) =
        ReminderPlan.build(listOf(ev, ev), listOf(saved), listOf(contact), today, muted, enabled)
    checkEq("dedupe same event", 3, reminders(interested).size)
    checkEq("register removes only event", listOf("Internship", "Follow-up"), reminders(registered).map { it.kind })
    checkEq("mute preserves unrelated reminders", reminders(registered), reminders(interested, setOf(plan.preferenceKey)))
    checkEq("master pause clears all", 0, reminders(interested, enabled = false).size)
    checkTrue("unmute restores eligible reminder", plan in reminders(interested))
    val saturday = sample.copy(startDate = "2026-12-26", endDate = "2026-12-26", firstSeen = today.toString(),
        eventType = "Hackathon", eventId = "sat")
    val sunday = saturday.copy(eventId = "sun", startDate = "2026-12-27", endDate = "2026-12-27")
    val satUi = RadarLogic.toEventUi(saturday, today)
    val sunUi = RadarLogic.toEventUi(sunday, today)
    fun evMatch(ev: EventItem, vararg chips: String) =
        Discovery.matches(RadarLogic.toEventUi(ev, today), chips.toList(), today, emptySet())
    fun roleMatch(job: InternshipItem, vararg chips: String) =
        Discovery.matches(RadarLogic.toInternshipUi(job, today), chips.toList(), today, emptySet())
    val skipped = saturday.copy(myStatus = "Skipped")
    checkTrue("skipped hidden even by location", !evMatch(skipped, "Mumbai"))
    checkTrue("skipped filter restores record", evMatch(skipped, "Skipped", "Mumbai"))
    checkTrue("registration remains accessible", evMatch(saturday.copy(myStatus = "Registered")))
    checkTrue("closed excludes past deadline", !evMatch(saturday.copy(deadline = "2026-12-21")))
    checkTrue("closed filter includes sold out", evMatch(saturday.copy(eventStatus = "Sold Out"), "Closed"))
    checkTrue("multiple facets", evMatch(saturday, "Mumbai", "Free", "Weekend", "Hackathon", "8+", "7 days"))
    checkTrue("facet exclusion", !evMatch(saturday, "Pune", "Free"))
    checkTrue("recent window", evMatch(saturday, "New this week"))
    checkTrue("hide seen records", !Discovery.fresh(satUi, setOf("e:sat"), today))
    checkTrue("old discoveries excluded", !evMatch(saturday.copy(firstSeen = "2026-12-15"), "New this week"))
    checkTrue("previous Saturday excluded on Tuesday", !evMatch(saturday.copy(firstSeen = "2026-12-19"), "New this week"))
    checkTrue("Sunday belongs to current scan", evMatch(saturday.copy(firstSeen = "2026-12-20"), "New this week"))
    checkEq("exclusive window", listOf("Free", "30 days"), Discovery.toggle(listOf("7 days", "Free"), "30 days", Discovery.eventModes))
    checkTrue("reset filters", Discovery.toggle(listOf("Mumbai"), "Upcoming", Discovery.eventModes).isEmpty())
    val paid = saved.copy(role = "AI Engineer", stipend = "₹20,000 / month", firstSeen = today.toString(), myStatus = "New")
    checkTrue("role filters", roleMatch(paid, "Remote", "Paid", "AI/ML", "8+", "7 days", "New this week"))
    checkTrue("unpaid is not paid", !roleMatch(paid.copy(stipend = "Unpaid"), "Paid"))
    for (status in listOf("Skipped", "Rejected")) {
        checkTrue("hide $status", !roleMatch(paid.copy(myStatus = status), "Remote"))
        checkTrue("show $status in archive", roleMatch(paid.copy(myStatus = status), status))
    }
    checkTrue("track applied role", Discovery.tracking(RadarLogic.toInternshipUi(paid.copy(myStatus = "Applied"), today)))
    val busy = RadarLogic.toEventUi(saturday.copy(eventId = "trip", myStatus = "Registered", endDate = sunday.endDate), today)
    checkEq("overlapping date range", listOf(busy), Discovery.conflicts(sunUi, listOf(sunUi, busy)))
    checkTrue("no self conflict", Discovery.conflicts(busy, listOf(busy)).isEmpty())
    checkEq("weekend honors registration", listOf(busy), Discovery.weekend(listOf(satUi, busy, sunUi), today))
    checkEq("weekend fits both days", listOf(satUi, sunUi), Discovery.weekend(listOf(sunUi, satUi), today))
    checkEq("ticket plus round trip", "₹580–₹650", Discovery.tripBudget("₹500", "~₹80-₹150 round-trip"))
    checkEq("no false price precision", null, Discovery.tripBudget("₹500 per team", "₹80"))
    val rules = AlertRules()
    val late = today.atTime(23, 0).atZone(ReminderPlan.IST).toInstant().toEpochMilli()
    val next = today.plusDays(1).atTime(8, 0).atZone(ReminderPlan.IST).toInstant().toEpochMilli()
    checkEq("quiet deferral", next, rules.allowedTime(late))
    checkEq("quiet end boundary", next, rules.allowedTime(next))
    checkEq("no expired catch up", null, rules.trigger(plan.copy(date = today), late))
    checkEq("category disabled", null, rules.copy(events = false).trigger(plan, late))
    val attend = ReminderPlan.attendance(saturday.copy(myStatus = "Registered"), today)!!
    checkEq("attendance opt in only", null, rules.trigger(attend, late))
    checkEq("attendance 18 IST", Instant.parse("2026-12-25T12:30:00Z").toEpochMilli(), rules.copy(attendance = true).trigger(attend, late))
    checkEq("no attendance on event day", null, ReminderPlan.attendance(saturday.copy(myStatus = "Registered"), satUi.startDate!!))
    val facts = EventFacts.from(saturday)
    checkEq("no phantom change", null, facts.difference(facts))
    checkEq("new venue", "Venue changed", EventFacts.from(saturday.copy(venue = "New Hall")).difference(facts))
    checkEq("new date", "Event rescheduled", EventFacts.from(sunday).difference(facts))
    checkEq("cancellation", "Event cancelled", facts.copy(cancelled = true).difference(facts))
    val appDates = mapOf("i1" to ApplicationDates(followUp = today.plusDays(2)))
    val alerts = ReminderPlan.build(emptyList(), listOf(saved.copy(myStatus = "Applied")), emptyList(), today,
        emptySet(), true, dates = appDates)
    checkEq("application follow up only", listOf("Application"), alerts.map { it.kind })
    val note = PendingStatusChange("events", "event_id", "ev1", "New", "", "2026-12-22T04:00:00Z", notes = "Portfolio")
    val tap = note.copy(newStatus = "Registered", changedAtIso = "2026-12-22T04:01:00Z", notes = null)
    checkEq("offline tap retains notes", "Portfolio", RadarLogic.mergePendingQueue(listOf(note), tap).single().notes)
    checkEq("explicitly clear notes", "", RadarLogic.mergePendingQueue(listOf(note), tap.copy(notes = "")).single().notes)
    checkTrue("share URL without a path", RadarLogic.isSafeHttpsUrl("https://example.org?event=1"))
    checkTrue("share URL rejects spaces", !RadarLogic.isSafeHttpsUrl("https://example.org/a b"))
    checkTrue("share rejects malformed domain", !RadarLogic.isSafeHttpsUrl("https://bad..example.org"))
    checkTrue("placeholder listing disabled", !RadarLogic.isWebLink("Unconfirmed"))
    checkTrue("listing query and fragment", RadarLogic.isWebLink("https://example.com/apply?a=b&source=search#details"))
    checkTrue("reject credentials in host", !RadarLogic.isWebLink("https://example.com@fake.org/"))
    checkTrue("oversized host does not overflow", !RadarLogic.isSafeHttpsUrl("https://" + "a.".repeat(2500) + "org"))
    checkTrue("legacy listing allowed", RadarLogic.isWebLink("http://example.com"))
    checkTrue("non remote", !roleMatch(paid.copy(workMode = "Not remote"), "Remote"))
    checkTrue("remote from home", roleMatch(paid.copy(workMode = "Work from home"), "Remote"))
    val badRange = saturday.copy(endDate = "2026-10-01")
    checkTrue("explicit past end still suppresses stale events", !evMatch(badRange))
    checkEq("reversed range disregarded", null, RadarLogic.toEventUi(badRange, today).endDate)
    for (cancel in listOf("Canceled", "CANCELLED ")) {
        val gone = interested.copy(eventStatus = cancel)
        checkTrue("hide $cancel event", !evMatch(gone))
        checkEq("ignore $cancel reminder", null, ReminderPlan.event(gone, today))
        checkEq("ignore $cancel attendance", null, ReminderPlan.attendance(gone.copy(myStatus = "Registered"), today))
        checkTrue("hide $cancel role", !roleMatch(paid.copy(listingStatus = cancel)))
        checkEq("ignore $cancel role reminder", null, ReminderPlan.internship(saved.copy(listingStatus = cancel), today))
    }
    val mutedDeadline = setOf("internship:i1", "event:sat")
    val updates = ReminderPlan.build(listOf(saturday.copy(myStatus = "Registered")), listOf(saved.copy(myStatus = "Applied")),
        emptyList(), today, mutedDeadline, true, rules.copy(attendance = true), appDates,
        listOf(attend.copy(kind = "Change", id = "change_sat")))
    checkEq("past deadline mute doesn't silence independent alerts",
        setOf("Change", "Attendance", "Application"), updates.map { it.kind }.toSet())
    checkTrue("deadline mute still honored", ReminderPlan.build(emptyList(), listOf(saved),
        emptyList(), today, mutedDeadline, true).isEmpty())
    println("ALL KOTLIN LOGIC TESTS PASSED!")
}
