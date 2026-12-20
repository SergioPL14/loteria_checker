package dev.sergi.loteria.data.source

import dev.sergi.loteria.data.net.HttpFetcher
import dev.sergi.loteria.data.net.HttpResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Primary results source backed by Europa Press's public Christmas lottery
 * JavaScript feeds.
 *
 * Both feeds are fetched and validated before anything is accepted. A failure
 * in either feed returns [SourceResult.Unavailable] so a half-updated table is
 * never applied. Conditional GET validators are remembered per feed and the
 * whole fetch is serialized to avoid request bursts from this device.
 */
class EpFeedsSource(
    private val fetcher: HttpFetcher,
) : ResultsSource {
    override val id: String = ResultSourceIds.EUROPA_PRESS

    private val mutex = Mutex()
    private var cache: EpCache? = null

    override suspend fun fetch(): SourceResult = mutex.withLock {
        val previous = cache

        val primerosResponse = request(
            url = PRIMEROS_URL,
            validators = previous?.primeros?.validators,
            label = "primeros",
        )
        val primeros = when (primerosResponse) {
            is FeedResponse.Failed -> return@withLock SourceResult.Unavailable(
                sourceId = id,
                reason = "Europa Press (primeros): ${primerosResponse.reason}",
            )

            is FeedResponse.NotModified -> {
                val cached = previous?.primeros ?: return@withLock SourceResult.Unavailable(
                    sourceId = id,
                    reason = "Europa Press devolvió 304 para primeros sin datos previos",
                )
                cached.copy(
                    validators = FeedValidators(
                        etag = primerosResponse.etag ?: cached.validators.etag,
                        lastModified = primerosResponse.lastModified ?: cached.validators.lastModified,
                    ),
                )
            }

            is FeedResponse.Payload -> when (val parsed = EpPayloadParser.parsePrimeros(primerosResponse.body)) {
                is EpParse.Invalid -> return@withLock SourceResult.Unavailable(
                    sourceId = id,
                    reason = "Respuesta inválida de Europa Press (primeros): ${parsed.reason}",
                )

                is EpParse.Parsed -> CachedFeed(
                    data = parsed.value,
                    validators = FeedValidators(
                        etag = primerosResponse.etag,
                        lastModified = primerosResponse.lastModified,
                    ),
                )
            }
        }

        val pedreaResponse = request(
            url = PEDREA_URL,
            validators = previous?.pedrea?.validators,
            label = "pedrea",
        )
        val pedrea = when (pedreaResponse) {
            is FeedResponse.Failed -> return@withLock SourceResult.Unavailable(
                sourceId = id,
                reason = "Europa Press (pedrea): ${pedreaResponse.reason}",
            )

            is FeedResponse.NotModified -> {
                val cached = previous?.pedrea ?: return@withLock SourceResult.Unavailable(
                    sourceId = id,
                    reason = "Europa Press devolvió 304 para pedrea sin datos previos",
                )
                cached.copy(
                    validators = FeedValidators(
                        etag = pedreaResponse.etag ?: cached.validators.etag,
                        lastModified = pedreaResponse.lastModified ?: cached.validators.lastModified,
                    ),
                )
            }

            is FeedResponse.Payload -> when (val parsed = EpPayloadParser.parsePedrea(pedreaResponse.body)) {
                is EpParse.Invalid -> return@withLock SourceResult.Unavailable(
                    sourceId = id,
                    reason = "Respuesta inválida de Europa Press (pedrea): ${parsed.reason}",
                )

                is EpParse.Parsed -> CachedFeed(
                    data = parsed.value,
                    validators = FeedValidators(
                        etag = pedreaResponse.etag,
                        lastModified = pedreaResponse.lastModified,
                    ),
                )
            }
        }

        val state: SourceResult = if (
            EpPayloadParser.isAuthoritativelyNotStarted(primeros.data, pedrea.data)
        ) {
            SourceResult.NotStarted(id)
        } else {
            SourceResult.Table(
                primeros = primeros.data.values,
                pedrea = pedrea.data.values,
                updatedAt = EpPayloadParser.latestInstant(
                    primeros.data.timestamp,
                    pedrea.data.timestamp,
                ),
                sourceId = id,
            )
        }

        val previousState = previous?.lastState
        cache = EpCache(primeros = primeros, pedrea = pedrea, lastState = state)

        val bothNotModified = primerosResponse is FeedResponse.NotModified &&
            pedreaResponse is FeedResponse.NotModified
        when {
            bothNotModified && previousState is SourceResult.NotStarted -> previousState

            bothNotModified -> SourceResult.Unchanged(id)

            previousState is SourceResult.Table &&
                state is SourceResult.Table &&
                previousState.sameTable(state) -> SourceResult.Unchanged(id)

            else -> state
        }
    }

    private suspend fun request(
        url: String,
        validators: FeedValidators?,
        label: String,
    ): FeedResponse {
        val headers = buildMap {
            validators?.etag?.let { put("If-None-Match", it) }
            validators?.lastModified?.let { put("If-Modified-Since", it) }
        }
        val response: HttpResult = try {
            fetcher.get(url, headers)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return FeedResponse.Failed(
                "no se pudo conectar (${error.message ?: error::class.simpleName ?: "error de red"})",
            )
        }
        return when (response.code) {
            304 -> FeedResponse.NotModified(
                etag = response.etag,
                lastModified = response.lastModified,
            )

            200 -> FeedResponse.Payload(
                body = response.body,
                etag = response.etag,
                lastModified = response.lastModified,
            )

            else -> FeedResponse.Failed("HTTP ${response.code} en $label")
        }
    }

    private data class FeedValidators(
        val etag: String? = null,
        val lastModified: String? = null,
    )

    private data class CachedFeed<T>(
        val data: T,
        val validators: FeedValidators,
    )

    private data class EpCache(
        val primeros: CachedFeed<EpPrimerosFeed>,
        val pedrea: CachedFeed<EpPedreaFeed>,
        val lastState: SourceResult,
    )

    private sealed interface FeedResponse {
        data class Payload(
            val body: String,
            val etag: String?,
            val lastModified: String?,
        ) : FeedResponse

        data class NotModified(
            val etag: String?,
            val lastModified: String?,
        ) : FeedResponse

        data class Failed(val reason: String) : FeedResponse
    }

    companion object {
        const val PRIMEROS_URL =
            "https://navidad.europapress.es/rtve/loteria-navidad/primeros.js"
        const val PEDREA_URL =
            "https://navidad.europapress.es/rtve/loteria-navidad/pedrea.js"

        private fun SourceResult.Table.sameTable(other: SourceResult.Table): Boolean =
            primeros == other.primeros &&
                pedrea == other.pedrea &&
                updatedAt == other.updatedAt
    }
}
