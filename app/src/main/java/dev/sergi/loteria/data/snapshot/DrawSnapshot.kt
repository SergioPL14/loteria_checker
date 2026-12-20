package dev.sergi.loteria.data.snapshot

import dev.sergi.loteria.data.source.ResultsAttribution
import dev.sergi.loteria.domain.DrawTable
import java.time.Instant

/**
 * Last successful results table persisted for one draw year.
 *
 * @property drawYear calendar year of the Christmas draw.
 * @property primeros the 13 major-prize slots in [DrawTable] order.
 * @property pedrea sorted, unique pedrea number list.
 * @property sourceId identifier of the source that supplied the table.
 * @property updatedAt upstream update time, or `null` when the source does
 *   not publish one (the RTVE HTML fallback).
 * @property fetchedAt local time at which the table was fetched.
 */
data class DrawSnapshot(
    val drawYear: Int,
    val primeros: List<Int?>,
    val pedrea: List<Int>,
    val sourceId: String,
    val updatedAt: Instant?,
    val fetchedAt: Instant,
) {
    init {
        require(drawYear > 0) { "drawYear must be positive: $drawYear" }
        requireValidResultTable(primeros, pedrea)
        require(sourceId.isNotBlank()) { "sourceId must not be blank" }
        require(fetchedAt.toEpochMilli() >= 0L) { "fetchedAt must not be before the epoch" }
    }

    /** True when all major prizes and the full 1,794-number pedrea are present. */
    val isFinal: Boolean
        get() = primeros.all { it != null } && pedrea.size == FINAL_PEDREA_COUNT

    /** Converts this snapshot into the domain table consumed by the prize engine. */
    fun toDrawTable(): DrawTable = DrawTable(
        primeros = primeros,
        pedrea = pedrea,
        updatedAt = updatedAt?.toEpochMilli() ?: 0L,
        source = ResultsAttribution.SOURCE_LABEL,
    )

    companion object {
        const val FINAL_PEDREA_COUNT = 1_794
    }
}

/**
 * Validates table data arriving from an external source or loaded from local
 * storage. Pedrea values are kept sorted and unique so snapshots and sources
 * share one canonical shape.
 */
internal fun requireValidResultTable(
    primeros: List<Int?>,
    pedrea: List<Int>,
) {
    require(primeros.size == DrawTable.PRIMEROS_SIZE) {
        "primeros must contain ${DrawTable.PRIMEROS_SIZE} slots, got ${primeros.size}"
    }
    require(primeros.all { it == null || it in DrawTable.NUMBER_RANGE }) {
        "primeros values must be null or in ${DrawTable.NUMBER_RANGE}"
    }
    require(pedrea.all { it in DrawTable.NUMBER_RANGE }) {
        "pedrea values must be in ${DrawTable.NUMBER_RANGE}"
    }
    require(pedrea.size <= DrawSnapshot.FINAL_PEDREA_COUNT) {
        "pedrea must contain at most ${DrawSnapshot.FINAL_PEDREA_COUNT} numbers"
    }
    require(pedrea.zipWithNext().all { (first, second) -> first < second }) {
        "pedrea must be sorted and unique"
    }
}
