package com.yashpandit.eventradar.model

import androidx.compose.runtime.Immutable
import java.time.LocalDate

enum class UpdateOutcome { SYNCED, CONFLICT_SERVER_NEWER, DROPPED_ERROR }

@Immutable
data class EventItem(
    val eventId: String,
    val name: String,
    val startDate: String,
    val endDate: String,
    val venue: String,
    val city: String,
    val fees: String,
    val description: String,
    val rating: Double,
    val deadline: String,
    val routeFromThane: String,
    val companiesPeople: String,
    val projectToPitch: String,
    val openingLine: String,
    val officialLink: String,
    val eventStatus: String,
    val myStatus: String,
    val statusChangedAt: String = "1970-01-01T00:00:00Z",
    val skipReason: String = "",
    val userNotes: String = "",
    val firstSeen: String = "",
    val lastVerified: String = "",
    val travelTime: String = "",
    val travelCost: String = "",
    val eventType: String = ""
) {
    val isRegistered: Boolean get() = myStatus.equals("Registered", true)
    val canRegister: Boolean get() = myStatus.equals("New", true) || myStatus.equals("Interested", true)
}

@Immutable
data class InternshipItem(
    val internshipId: String,
    val role: String,
    val company: String,
    val workMode: String,
    val location: String,
    val stipend: String,
    val duration: String,
    val deadline: String,
    val rating: Double,
    val whyItFits: String,
    val matchingProject: String,
    val pitchAngle: String,
    val applyLink: String,
    val listingStatus: String,
    val myStatus: String,
    val statusChangedAt: String = "1970-01-01T00:00:00Z",
    val skipReason: String = "",
    val userNotes: String = "",
    val firstSeen: String = "",
    val lastVerified: String = ""
) {
    val canApply: Boolean get() = myStatus.equals("New", true) || myStatus.equals("Saved", true)
}

@Immutable
data class ConnectionItem(
    val id: String = "",
    val name: String,
    val company: String,
    val role: String,
    val event: String,
    val dateMet: String,
    val contact: String,
    val followUpDate: String,
    val notes: String
)

@Immutable
data class FeedbackItem(
    val date: String,
    val feedback: String,
    val reason: String = "",
    val itemRef: String = ""
)

@Immutable
data class InboxLinkItem(
    val url: String,
    val title: String,
    val note: String
)

@Immutable
data class ScoutRunInfo(
    val runKey: String,
    val finishedAtIso: String,
    val eventsAdded: Int,
    val eventsUpdated: Int,
    val internshipsAdded: Int,
    val sourcesChecked: Int,
    val emailStatus: String,
    val errors: String
)

@Immutable
data class PendingStatusChange(
    val table: String,
    val idColumn: String,
    val idValue: String,
    val newStatus: String,
    val skipReason: String = "",
    val changedAtIso: String,
    val attempts: Int = 0,
    val notes: String? = null
)

@Immutable
data class EventUi(
    val item: EventItem,
    val startDate: LocalDate?,
    val endDate: LocalDate?,
    val deadlineDate: LocalDate?,
    val ratingText: String,
    val isPast: Boolean,
    val isClosingSoon: Boolean,
    val daysUntilDeadline: Long?,
    val urgencyLabel: String?,
    val registrationClosed: Boolean,
    val isFree: Boolean,
    val isMumbai: Boolean,
    val isPune: Boolean,
    val cardMeta: String,
    val cardBullets: List<String>,
    val whyBullets: List<String>,
    val whoToMeetBullets: List<String>,
    val mapsDirectionsUrl: String,
    val searchBlob: String,
    val fresh: Boolean = false
)

@Immutable
data class InternshipUi(
    val item: InternshipItem,
    val deadlineDate: LocalDate?,
    val ratingText: String,
    val isClosed: Boolean,
    val daysUntilDeadline: Long?,
    val urgencyLabel: String?,
    val isRemote: Boolean,
    val isMumbai: Boolean,
    val isPune: Boolean,
    val cardMeta: String,
    val cardBullets: List<String>,
    val whyBullets: List<String>,
    val mapsDirectionsUrl: String?,
    val searchBlob: String,
    val fresh: Boolean = false
)

@Immutable
data class CalendarEntry(
    val id: String,
    val date: LocalDate,
    val title: String,
    val meta: String,
    val rating: Double,
    val isInternship: Boolean,
    val eventUi: EventUi? = null,
    val internshipUi: InternshipUi? = null,
    val dateKind: String = "Deadline"
)
