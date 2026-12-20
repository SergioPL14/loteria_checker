package dev.sergi.loteria.data.source

import dev.sergi.loteria.data.snapshot.DrawSnapshot
import dev.sergi.loteria.data.snapshot.requireValidResultTable
import dev.sergi.loteria.domain.DrawTable
import java.time.Instant

/** Public attribution and disclaimer text reserved for the M5 results UI. */
object ResultsAttribution {
    const val SOURCE_LABEL = "Datos: Europa Press / RTVE"
    const val NON_OFFICIAL_DISCLAIMER =
        "Información no oficial. Solo es válido el contenido publicado oficialmente por SELAE."
}

/** Stable identifiers used to persist and display where a table came from. */
object ResultSourceIds {
    const val EUROPA_PRESS = "europapress"
    const val RTVE = "rtve"
}

/** Outcome of one attempt against one remote results source. */
sealed interface SourceResult {
    data class Table(
        val primeros: List<Int?>,
        val pedrea: List<Int>,
        val updatedAt: Instant?,
        val sourceId: String,
    ) : SourceResult {
        init {
            requireValidResultTable(primeros, pedrea)
            require(sourceId.isNotBlank()) { "sourceId must not be blank" }
        }

        val isFinal: Boolean
            get() = primeros.all { it != null } && pedrea.size == DrawSnapshot.FINAL_PEDREA_COUNT

        fun toSnapshot(drawYear: Int, fetchedAt: Instant): DrawSnapshot = DrawSnapshot(
            drawYear = drawYear,
            primeros = primeros,
            pedrea = pedrea,
            sourceId = sourceId,
            updatedAt = updatedAt,
            fetchedAt = fetchedAt,
        )

        fun toDrawTable(): DrawTable = DrawTable(
            primeros = primeros,
            pedrea = pedrea,
            updatedAt = updatedAt?.toEpochMilli() ?: 0L,
            source = ResultsAttribution.SOURCE_LABEL,
        )
    }

    /** Authoritative pre-draw state: all slots null and epoch placeholder timestamp. */
    data class NotStarted(val sourceId: String) : SourceResult

    /** Conditional request confirmed the already-fetched table has not changed. */
    data class Unchanged(val sourceId: String) : SourceResult

    /** Source could not be reached or did not return a trustworthy payload. */
    data class Unavailable(
        val sourceId: String,
        val reason: String,
    ) : SourceResult
}

/** Ordered remote source for the Christmas draw table. */
interface ResultsSource {
    val id: String

    suspend fun fetch(): SourceResult
}
