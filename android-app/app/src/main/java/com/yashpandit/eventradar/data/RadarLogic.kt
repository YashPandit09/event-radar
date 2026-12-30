package com.yashpandit.eventradar.data

import com.yashpandit.eventradar.model.EventItem
import com.yashpandit.eventradar.model.EventUi
import com.yashpandit.eventradar.model.InternshipItem
import com.yashpandit.eventradar.model.InternshipUi
import com.yashpandit.eventradar.model.PendingStatusChange
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Pure Kotlin logic extracted for deterministic unit testing (P2 #15) and off-main-thread UI prep. */
object RadarLogic {
    private val PAREN_NOTE_REGEX = Regex(
        "\\s*\\([^)]*(?:TBA|confirm|approx|planned|tbd|window|check|note)[^)]*\\)",
        RegexOption.IGNORE_CASE
    )
    private val PLANNED_PREFIX_REGEX = Regex("^(?:planned at|venue:?|at)\\s+", RegexOption.IGNORE_CASE)
    private val CLAUSE_SPLIT_REGEX = Regex("\\s*(?:\\n|;|\\||—|\\.\\s+(?=[A-Z]))\\s*")
    private val hostLabel = Regex("""[a-zA-Z0-9-]{1,63}""")
    private val topLevel = Regex("""[a-zA-Z]{2,63}""")
    private val remote = Regex("""\b(remote|wfh|work from home)\b""")
    private val negatedRemote = Regex("""\b(no|not|non)[ -]+(?:remote|wfh|work from home)\b""")

    fun parseLocalDate(raw: String): LocalDate? {
        val clean = raw.trim().take(10)
        if (clean.length < 10) return null
        return runCatching { LocalDate.parse(clean) }.getOrNull()
    }

    fun parseInstant(raw: String?): Instant {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return Instant.EPOCH
        return runCatching { Instant.parse(s) }.getOrElse { Instant.EPOCH }
    }

    fun isSafeHttpsUrl(raw: String): Boolean {
        val clean = raw.trim()
        if (clean.length !in 1..8192 || !clean.startsWith("https://")) return false
        val uri = runCatching { java.net.URI(clean) }.getOrNull() ?: return false
        val host = uri.host ?: return false
        if (host.length > 253 || uri.rawAuthority != host || '.' !in host) return false
        val labels = host.split('.')
        return topLevel.matches(labels.last()) && labels.all { hostLabel.matches(it) && it.first() != '-' && it.last() != '-' }
    }

    fun isWebLink(raw: String) = isSafeHttpsUrl(raw.trim().replaceFirst(Regex("^http://"), "https://"))

    fun extractFirstHttpsUrl(raw: String): String? {
        val match = Regex("https://\\S+").find(raw) ?: return null
        return match.value.trimEnd('.', ',', ')', ']', ';', '"', '\'')
            .takeIf { isSafeHttpsUrl(it) }
    }

    fun splitTopLevel(raw: String, delimiter: Char = ','): List<String> {
        if (raw.isBlank()) return emptyList()
        val out = ArrayList<String>(6)
        val sb = StringBuilder()
        var depth = 0
        for (ch in raw) {
            when (ch) {
                '(' -> { depth++; sb.append(ch) }
                ')' -> { if (depth > 0) depth--; sb.append(ch) }
                delimiter -> if (depth == 0) {
                    val part = sb.toString().trim()
                    if (part.isNotEmpty() && !part.equals("Unconfirmed", true)) out.add(part)
                    sb.setLength(0)
                } else {
                    sb.append(ch)
                }
                else -> sb.append(ch)
            }
        }
        val tail = sb.toString().trim()
        if (tail.isNotEmpty() && !tail.equals("Unconfirmed", true)) out.add(tail)
        return out
    }

    fun toBullets(raw: String, maxItems: Int = 5): List<String> {
        if (raw.isBlank() || raw.equals("Unconfirmed", true)) return emptyList()
        return raw.split(CLAUSE_SPLIT_REGEX)
            .map { it.trim().trimEnd('.', ';') }
            .filter { it.length >= 6 }
            .take(maxItems)
    }

    fun urgencyLabel(daysUntilDeadline: Long?, isClosingSoon: Boolean = false): String? = when {
        daysUntilDeadline != null && daysUntilDeadline == 0L -> "Due today"
        daysUntilDeadline != null && daysUntilDeadline in 1L..7L -> "Due in ${daysUntilDeadline}d"
        isClosingSoon -> "Closing Soon"
        else -> null
    }

    fun cleanMapsDestination(venue: String, city: String): String {
        val cleanedVenue = venue
            .replace(PAREN_NOTE_REGEX, "")
            .replace(PLANNED_PREFIX_REGEX, "")
            .trim()
            .takeUnless { it.equals("Unconfirmed", true) || it.isBlank() }
        val cleanedCity = city.takeUnless { it.equals("Unconfirmed", true) || it.isBlank() }
        return when {
            cleanedVenue != null && cleanedCity != null && !cleanedVenue.contains(cleanedCity, true) ->
                "$cleanedVenue, $cleanedCity"
            cleanedVenue != null -> cleanedVenue
            cleanedCity != null -> cleanedCity
            else -> "Mumbai"
        }
    }

    fun buildMapsDirectionsUrl(venue: String, city: String): String {
        val dest = URLEncoder.encode(cleanMapsDestination(venue, city), "UTF-8").replace("+", "%20")
        return "https://www.google.com/maps/dir/?api=1&origin=Thane&destination=$dest"
    }

    /** P0 #1: Returns true if the local pending edit should be dropped because the server copy is newer or equal. */
    fun shouldDropQueuedOnConflict(localTapIso: String, serverChangedAtIso: String): Boolean {
        val local = parseInstant(localTapIso)
        val server = parseInstant(serverChangedAtIso)
        return !local.isAfter(server)
    }

    /** P1 #11: Keeps only the newest pending edit per (table, idValue). */
    fun mergePendingQueue(
        existing: List<PendingStatusChange>,
        incoming: PendingStatusChange
    ): List<PendingStatusChange> {
        val rest = existing.filterNot { it.table == incoming.table && it.idValue == incoming.idValue }
        val prior = existing.find { it.table == incoming.table && it.idValue == incoming.idValue }
        val winner = if (prior == null || !parseInstant(prior.changedAtIso).isAfter(parseInstant(incoming.changedAtIso))) {
            if (incoming.notes == null && prior?.notes != null) incoming.copy(notes = prior.notes) else incoming
        } else {
            prior
        }
        return rest + winner
    }

    fun isRetryableHttpCode(code: Int): Boolean = code == 429 || code in 500..599

    /** Keep the chosen order inside each group, including when a high score belongs to a registration. */
    fun eventOrder(byDate: Boolean = false, past: Boolean = false): Comparator<EventUi> {
        val dateOrder = if (past) compareByDescending<EventUi> { it.startDate ?: LocalDate.MIN }
            else compareBy<EventUi> { it.startDate ?: LocalDate.MAX }
        val scoreOrder = compareByDescending<EventUi> { it.item.rating }
        return compareBy<EventUi> { it.item.isRegistered }
            .then(if (byDate) dateOrder.then(scoreOrder) else scoreOrder.then(dateOrder))
    }

    fun cancelled(status: String) = status.trim().lowercase(Locale.ROOT) in setOf("canceled", "cancelled")

    private fun endDate(ev: EventItem, start: LocalDate?) =
        parseLocalDate(ev.endDate)?.takeIf { start == null || it >= start }

    private fun isPast(ev: EventItem, today: LocalDate): Boolean {
        val start = parseLocalDate(ev.startDate)
        return ev.eventStatus.trim().equals("Expired", true) || cancelled(ev.eventStatus) ||
            (parseLocalDate(ev.endDate) ?: start)?.isBefore(today) == true
    }

    private fun isClosed(item: InternshipItem, today: LocalDate): Boolean =
        item.listingStatus.trim().lowercase(Locale.ROOT) in setOf("expired", "closed") ||
            cancelled(item.listingStatus) || parseLocalDate(item.deadline)?.isBefore(today) == true

    private fun registrationOpen(ev: EventItem, today: LocalDate): Boolean =
        ev.canRegister && !isPast(ev, today) && !registrationClosed(ev, today)

    private fun registrationClosed(ev: EventItem, today: LocalDate): Boolean =
        ev.eventStatus.trim().lowercase(Locale.ROOT) in setOf("closed", "registration closed", "sold out", "sold-out", "registrations closed") ||
            parseLocalDate(ev.deadline)?.isBefore(today) == true

    /** Start date is a fallback only when there's no confirmed registration deadline. */
    fun eventActionDate(ev: EventItem, today: LocalDate): LocalDate? {
        if (!registrationOpen(ev, today)) return null
        return (parseLocalDate(ev.deadline) ?: parseLocalDate(ev.startDate))?.takeUnless { it.isBefore(today) }
    }

    fun internshipActionDate(item: InternshipItem, today: LocalDate): LocalDate? =
        if (item.canApply && !isClosed(item, today)) parseLocalDate(item.deadline) else null

    fun toEventUi(ev: EventItem, today: LocalDate): EventUi {
        val start = parseLocalDate(ev.startDate)
        val end = endDate(ev, start)
        val dl = parseLocalDate(ev.deadline)
        val isPast = isPast(ev, today)
        val open = registrationOpen(ev, today)
        val daysToDl = if (open && dl != null) ChronoUnit.DAYS.between(today, dl) else null
        val isClosingSoon = open && (ev.eventStatus.equals("Closing Soon", true) || daysToDl != null && daysToDl in 0L..7L)
        val feesLower = ev.fees.lowercase(Locale.ROOT)
        val cityLower = ev.city.lowercase(Locale.ROOT)
        val shortFees = ev.fees.ifBlank { "Unconfirmed" }
            .replace(Regex("\\s*\\([^)]*\\)"), "")
            .trim()
            .let { if (it.isBlank()) "Unconfirmed" else if (it.length > 22) it.take(20).trimEnd() + "…" else it }
        val meta = buildList {
            add(ev.startDate.ifBlank { "Date TBD" })
            if (ev.city.isNotBlank() && !ev.city.equals("Unconfirmed", true)) add(ev.city)
            add(shortFees)
        }.joinToString(" • ")

        val whyBullets = toBullets(ev.description, maxItems = 5)
        val cardBullets = buildList {
            if (ev.venue.isNotBlank() && !ev.venue.equals("Unconfirmed", true)) {
                add(ev.venue.replace(PAREN_NOTE_REGEX, "").trim())
            }
            if (open && dl != null && dl != start) add("Deadline: ${ev.deadline.take(10)}")
            whyBullets.firstOrNull()?.let { first ->
                add(if (first.length > 90) first.take(88).trimEnd() + "…" else first)
            }
        }.take(3)

        return EventUi(
            item = ev,
            startDate = start,
            endDate = end,
            deadlineDate = dl,
            ratingText = String.format(Locale.US, "%.1f/10", ev.rating),
            isPast = isPast,
            isClosingSoon = isClosingSoon,
            daysUntilDeadline = daysToDl,
            urgencyLabel = when {
                cancelled(ev.eventStatus) -> "Cancelled"
                isPast -> "Past"
                ev.canRegister && registrationClosed(ev, today) -> "Closed"
                else -> urgencyLabel(daysToDl, isClosingSoon)
            },
            registrationClosed = !isPast && registrationClosed(ev, today),
            isFree = Discovery.rupees(feesLower) == 0,
            isMumbai = cityLower.contains("mumbai") || cityLower.contains("thane"),
            isPune = cityLower.contains("pune"),
            cardMeta = meta,
            cardBullets = cardBullets,
            whyBullets = whyBullets,
            whoToMeetBullets = splitTopLevel(ev.companiesPeople, ','),
            mapsDirectionsUrl = buildMapsDirectionsUrl(ev.venue, ev.city),
            searchBlob = listOf(
                ev.name, ev.city, ev.venue, ev.fees, ev.description,
                ev.companiesPeople, ev.projectToPitch, ev.openingLine,
                ev.eventStatus, ev.myStatus, ev.startDate, ev.userNotes
            ).joinToString(" ").lowercase(Locale.ROOT)
        )
    }

    fun toInternshipUi(item: InternshipItem, today: LocalDate): InternshipUi {
        val dl = parseLocalDate(item.deadline)
        val isClosed = isClosed(item, today)
        val daysToDl = if (item.canApply && !isClosed && dl != null) ChronoUnit.DAYS.between(today, dl) else null
        val locLower = item.location.lowercase(Locale.ROOT)
        val modeLower = item.workMode.lowercase(Locale.ROOT)
        val isRemote = !negatedRemote.containsMatchIn(modeLower) &&
            (remote.containsMatchIn(modeLower) || remote.containsMatchIn(locLower.replace(negatedRemote, "")))
        val meta = buildList {
            if (item.workMode.isNotBlank() && !item.workMode.equals("Unconfirmed", true)) add(item.workMode)
            if (item.location.isNotBlank() && !item.location.equals("Unconfirmed", true)) add(item.location)
            add(item.stipend.ifBlank { "Stipend Unconfirmed" })
        }.joinToString(" • ")

        val whyBullets = toBullets(item.whyItFits, maxItems = 5)
        val cardBullets = buildList {
            if (daysToDl != null) add("Deadline: ${item.deadline.take(10)}")
            if (item.matchingProject.isNotBlank() && !item.matchingProject.equals("Unconfirmed", true)) {
                add("Match: ${item.matchingProject}")
            }
            if (size < 3) {
                whyBullets.firstOrNull()?.let { first ->
                    add(if (first.length > 90) first.take(88).trimEnd() + "…" else first)
                }
            }
        }.take(3)

        val mapsUrl = if ((!isRemote || modeLower.contains("hybrid")) && item.location.isNotBlank() && !item.location.equals("Unconfirmed", true)
        ) buildMapsDirectionsUrl("", item.location) else null

        return InternshipUi(
            item = item,
            deadlineDate = dl,
            ratingText = String.format(Locale.US, "%.1f/10", item.rating),
            isClosed = isClosed,
            daysUntilDeadline = daysToDl,
            urgencyLabel = if (isClosed) "Closed" else urgencyLabel(daysToDl, item.canApply && item.listingStatus.equals("Closing Soon", true)),
            isRemote = isRemote,
            isMumbai = locLower.contains("mumbai") || locLower.contains("thane"),
            isPune = locLower.contains("pune"),
            cardMeta = meta,
            cardBullets = cardBullets,
            whyBullets = whyBullets,
            mapsDirectionsUrl = mapsUrl,
            searchBlob = listOf(
                item.role, item.company, item.workMode, item.location, item.stipend,
                item.duration, item.whyItFits, item.matchingProject, item.pitchAngle,
                item.listingStatus, item.myStatus, item.deadline, item.userNotes
            ).joinToString(" ").lowercase(Locale.ROOT)
        )
    }
}
