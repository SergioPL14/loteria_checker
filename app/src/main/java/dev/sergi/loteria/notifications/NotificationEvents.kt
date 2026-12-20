package dev.sergi.loteria.notifications

import dev.sergi.loteria.domain.Category
import dev.sergi.loteria.domain.EventKey

/** A prize earned by one of the user's numbers in a draw. */
data class PrizeWon(
    val drawId: String,
    val number: Int,
    val category: Category,
    val ordinal: Int,
    val eventKey: EventKey,
    val playedCents: Long,
    val perDecimoCents: Long,
    val scaledCents: Long,
    val simulated: Boolean = false,
    val runId: String? = null,
    val emittedAtEpochMillis: Long = 0L,
) {
    init {
        require(playedCents >= 0) { "playedCents must not be negative: $playedCents" }
        require(perDecimoCents >= 0) { "perDecimoCents must not be negative: $perDecimoCents" }
        require(scaledCents >= 0) { "scaledCents must not be negative: $scaledCents" }
        require(!simulated || !runId.isNullOrBlank()) {
            "simulated prizes require a runId"
        }
    }
}

/** A newly revealed major-prize number, announced for any user. */
data class MajorAnnouncement(
    val drawId: String,
    val slot: Int,
    val category: Category,
    val number: Int,
    val simulated: Boolean = false,
    val runId: String? = null,
    val emittedAtEpochMillis: Long = 0L,
) {
    init {
        require(slot in 0..12) { "slot must be in 0..12: $slot" }
        require(number in 0..99_999) { "number must be in 0..99999: $number" }
        require(!simulated || !runId.isNullOrBlank()) {
            "simulated major announcements require a runId"
        }
    }
}

/** A non-prize status notification (simulation start/finish, live tracker). */
data class StatusNotice(
    val tag: String,
    val id: Int,
    val title: String,
    val text: String,
    val ongoing: Boolean = false,
)
