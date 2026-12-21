package dev.sergi.loteria.data.source

import dev.sergi.loteria.data.snapshot.DrawSnapshot
import dev.sergi.loteria.data.snapshot.SnapshotStore
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Status snapshot intended for the future live-monitoring/results UI. */
data class SourceStatus(
    val activeSourceId: String? = null,
    val lastSuccessSourceId: String? = null,
    val lastSuccessAtEpochMillis: Long? = null,
    val lastCheckedAtEpochMillis: Long? = null,
    val lastError: String? = null,
    val isDegraded: Boolean = false,
    val isFinal: Boolean = false,
)

/** Result of one full fallback-aware results check. */
sealed interface CheckOutcome {
    val status: SourceStatus

    data class Live(
        val snapshot: DrawSnapshot,
        override val status: SourceStatus,
    ) : CheckOutcome {
        val table get() = snapshot.toDrawTable()
    }

    data class Unchanged(
        val snapshot: DrawSnapshot,
        override val status: SourceStatus,
    ) : CheckOutcome {
        val table get() = snapshot.toDrawTable()
    }

    data class NotStarted(
        val sourceId: String,
        override val status: SourceStatus,
    ) : CheckOutcome

    data class Stale(
        val snapshot: DrawSnapshot,
        override val status: SourceStatus,
    ) : CheckOutcome {
        val table get() = snapshot.toDrawTable()
    }

    data class Unavailable(
        override val status: SourceStatus,
    ) : CheckOutcome
}

/**
 * Tries configured sources in order and persists only trustworthy tables.
 *
 * - A [SourceResult.Table] is saved and returned as [CheckOutcome.Live].
 * - [SourceResult.NotStarted] is authoritative and stops the chain.
 * - [SourceResult.Unchanged] keeps the cached snapshot and updates status.
 * - Failures fall through to the next source; when none succeeds, the last
 *   cached snapshot is returned as [CheckOutcome.Stale], or
 *   [CheckOutcome.Unavailable] when no snapshot exists.
 */
class FallbackOrchestrator(
    private val sources: List<ResultsSource>,
    private val snapshotStore: SnapshotStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val drawYearProvider: (Long) -> Int = DEFAULT_DRAW_YEAR_PROVIDER,
) : ResultsOrchestrator {
    private val _status = MutableStateFlow(SourceStatus())
    val status: StateFlow<SourceStatus> = _status.asStateFlow()

    override suspend fun check(): CheckOutcome {
        val nowMillis = clock()
        val drawYear = drawYearProvider(nowMillis)
        val previousStatus = _status.value
        val errors = mutableListOf<String>()

        for (source in sources) {
            val result = try {
                source.fetch()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                SourceResult.Unavailable(
                    sourceId = source.id,
                    reason = error.message ?: error::class.simpleName ?: "error desconocido",
                )
            }

            when (result) {
                is SourceResult.Table -> {
                    val snapshot = result.toSnapshot(drawYear, Instant.ofEpochMilli(nowMillis))
                    snapshotStore.save(snapshot)
                    val error = errors.joinToString(separator = "; ").ifEmpty { null }
                    val status = SourceStatus(
                        activeSourceId = result.sourceId,
                        lastSuccessSourceId = result.sourceId,
                        lastSuccessAtEpochMillis = nowMillis,
                        lastCheckedAtEpochMillis = nowMillis,
                        lastError = error,
                        isDegraded = error != null,
                        isFinal = snapshot.isFinal,
                    )
                    _status.value = status
                    return CheckOutcome.Live(snapshot, status)
                }

                is SourceResult.NotStarted -> {
                    val error = errors.joinToString(separator = "; ").ifEmpty { null }
                    val status = SourceStatus(
                        activeSourceId = result.sourceId,
                        lastSuccessSourceId = previousStatus.lastSuccessSourceId,
                        lastSuccessAtEpochMillis = previousStatus.lastSuccessAtEpochMillis,
                        lastCheckedAtEpochMillis = nowMillis,
                        lastError = error,
                        isDegraded = error != null,
                        isFinal = false,
                    )
                    _status.value = status
                    return CheckOutcome.NotStarted(result.sourceId, status)
                }

                is SourceResult.Unchanged -> {
                    val snapshot = snapshotStore.load(drawYear)
                    if (snapshot == null) {
                        errors += "${result.sourceId}: respuesta sin cambios sin instantánea guardada"
                        continue
                    }
                    val error = errors.joinToString(separator = "; ").ifEmpty { null }
                    val status = SourceStatus(
                        activeSourceId = result.sourceId,
                        lastSuccessSourceId = result.sourceId,
                        lastSuccessAtEpochMillis = nowMillis,
                        lastCheckedAtEpochMillis = nowMillis,
                        lastError = error,
                        isDegraded = error != null,
                        isFinal = snapshot.isFinal,
                    )
                    _status.value = status
                    return CheckOutcome.Unchanged(snapshot, status)
                }

                is SourceResult.Unavailable -> {
                    errors += "${result.sourceId}: ${result.reason}"
                }
            }
        }

        val error = errors.joinToString(separator = "; ")
            .ifEmpty { "No hay fuentes de resultados configuradas." }
        val cached = snapshotStore.load(drawYear)
        return if (cached != null) {
            val status = SourceStatus(
                activeSourceId = cached.sourceId,
                lastSuccessSourceId = cached.sourceId,
                lastSuccessAtEpochMillis = cached.fetchedAt.toEpochMilli(),
                lastCheckedAtEpochMillis = nowMillis,
                lastError = error,
                isDegraded = true,
                isFinal = cached.isFinal,
            )
            _status.value = status
            CheckOutcome.Stale(cached, status)
        } else {
            val status = SourceStatus(
                activeSourceId = null,
                lastSuccessSourceId = previousStatus.lastSuccessSourceId,
                lastSuccessAtEpochMillis = previousStatus.lastSuccessAtEpochMillis,
                lastCheckedAtEpochMillis = nowMillis,
                lastError = error,
                isDegraded = true,
                isFinal = false,
            )
            _status.value = status
            CheckOutcome.Unavailable(status)
        }
    }

    companion object {
        private val SPAIN_ZONE: ZoneId = ZoneId.of("Europe/Madrid")

        val DEFAULT_DRAW_YEAR_PROVIDER: (Long) -> Int = { epochMillis ->
            Instant.ofEpochMilli(epochMillis).atZone(SPAIN_ZONE).year
        }
    }
}
