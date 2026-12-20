package dev.sergi.loteria.data.net

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * OkHttp-backed [HttpFetcher] with the project's conservative network policy:
 * 10 second connect/read timeouts, no hidden retries, and a capped response
 * body so a misbehaving upstream cannot exhaust app memory.
 */
class OkHttpFetcher(
    private val client: OkHttpClient = createDefaultClient(),
    private val maxBodyBytes: Int = DEFAULT_MAX_BODY_BYTES,
) : HttpFetcher {
    init {
        require(maxBodyBytes > 0) { "maxBodyBytes must be positive: $maxBodyBytes" }
    }

    override suspend fun get(
        url: String,
        headers: Map<String, String>,
    ): HttpResult = withContext(Dispatchers.IO) {
        val requestBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", REFERER)
            .header("Accept", "application/javascript, text/html;q=0.9, */*;q=0.5")
        for ((name, value) in headers) {
            requestBuilder.header(name, value)
        }

        client.newCall(requestBuilder.build()).execute().use { response ->
            val bytes = if (response.code == HTTP_NOT_MODIFIED) {
                ByteArray(0)
            } else {
                response.body.byteStream().use { readCapped(it, maxBodyBytes) }
            }
            HttpResult(
                code = response.code,
                body = String(bytes, charsetFrom(response.header("Content-Type"))),
                etag = response.header("ETag"),
                lastModified = response.header("Last-Modified"),
            )
        }
    }

    companion object {
        const val USER_AGENT = "LoteriaNavidadChecker/0.1 (personal, non-commercial)"
        const val REFERER = "https://www.rtve.es/"
        const val DEFAULT_MAX_BODY_BYTES = 2 * 1024 * 1024
        private const val HTTP_NOT_MODIFIED = 304

        private val CHARSET_PATTERN = Regex(
            """charset\s*=\s*"?([^";\s]+)""",
            RegexOption.IGNORE_CASE,
        )

        fun createDefaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()

        private fun charsetFrom(contentType: String?): Charset {
            val declared = contentType
                ?.let { CHARSET_PATTERN.find(it)?.groupValues?.getOrNull(1) }
                ?: return Charsets.UTF_8
            return runCatching { Charset.forName(declared) }.getOrDefault(Charsets.UTF_8)
        }

        private fun readCapped(stream: InputStream, maxBodyBytes: Int): ByteArray {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBodyBytes) {
                    throw IOException("HTTP response body exceeds $maxBodyBytes bytes")
                }
                output.write(buffer, 0, read)
            }
            return output.toByteArray()
        }
    }
}
