package dev.sergi.loteria.data.net

import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OkHttpFetcherTest {
    @Test
    fun `sends policy and conditional headers and decodes declared charset`() = runTest {
        var captured: Request? = null
        val bodyBytes = "premios: ma\u00f1ana".toByteArray(Charsets.ISO_8859_1)
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                captured = chain.request()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("ETag", "\"v1\"")
                    .header("Last-Modified", "Mon, 21 Dec 2026 10:00:00 GMT")
                    .header("Content-Type", "application/javascript; charset=ISO-8859-1")
                    .body(bodyBytes.toResponseBody())
                    .build()
            }
            .build()
        val fetcher = OkHttpFetcher(client)

        val result = fetcher.get(
            url = "https://example.invalid/feed.js",
            headers = mapOf(
                "If-None-Match" to "\"v0\"",
                "If-Modified-Since" to "Sun, 20 Dec 2026 10:00:00 GMT",
            ),
        )

        val request = captured!!
        assertEquals("https://example.invalid/feed.js", request.url.toString())
        assertEquals(OkHttpFetcher.USER_AGENT, request.header("User-Agent"))
        assertEquals(OkHttpFetcher.REFERER, request.header("Referer"))
        assertEquals("\"v0\"", request.header("If-None-Match"))
        assertEquals("Sun, 20 Dec 2026 10:00:00 GMT", request.header("If-Modified-Since"))
        assertEquals(200, result.code)
        assertEquals("premios: ma\u00f1ana", result.body)
        assertEquals("\"v1\"", result.etag)
        assertEquals("Mon, 21 Dec 2026 10:00:00 GMT", result.lastModified)
    }

    @Test
    fun `304 responses return an empty body with validators`() = runTest {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(304)
                    .message("Not Modified")
                    .header("ETag", "\"v1\"")
                    .build()
            }
            .build()
        val fetcher = OkHttpFetcher(client)

        val result = fetcher.get("https://example.invalid/feed.js")

        assertEquals(304, result.code)
        assertEquals("", result.body)
        assertEquals("\"v1\"", result.etag)
    }

    @Test
    fun `response bodies above the cap fail with IOException`() = runTest {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("123456789".toResponseBody())
                    .build()
            }
            .build()
        val fetcher = OkHttpFetcher(client, maxBodyBytes = 8)

        val error = runCatching {
            fetcher.get("https://example.invalid/feed.js")
        }.exceptionOrNull()

        assertTrue("expected IOException, got $error", error is IOException)
        assertTrue(error?.message?.contains("exceeds 8 bytes") == true)
    }

    @Test
    fun `transport failures propagate`() = runTest {
        val client = OkHttpClient.Builder()
            .addInterceptor { throw IOException("offline") }
            .build()
        val fetcher = OkHttpFetcher(client)

        val error = runCatching {
            fetcher.get("https://example.invalid/feed.js")
        }.exceptionOrNull()

        assertTrue("expected IOException, got $error", error is IOException)
        assertEquals("offline", error?.message)
    }
}
