package dev.sergi.loteria.data.net

/** Small HTTP response value returned by [HttpFetcher]. */
data class HttpResult(
    val code: Int,
    val body: String,
    val etag: String? = null,
    val lastModified: String? = null,
)

/**
 * Minimal HTTP boundary used by the results sources.
 *
 * Implementations must use HTTPS, avoid secrets, and let callers pass only
 * request headers needed for conditional requests.
 */
interface HttpFetcher {
    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): HttpResult
}
