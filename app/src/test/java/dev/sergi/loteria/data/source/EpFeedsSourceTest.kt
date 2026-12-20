package dev.sergi.loteria.data.source

import dev.sergi.loteria.data.net.HttpFetcher
import dev.sergi.loteria.data.net.HttpResult
import dev.sergi.loteria.domain.Fixture2025
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpFeedsSourceTest {
    private val fixture = Fixture2025.data
    private val emptyPrimeros = resource("payloads/ep-primeros-2026-empty.js")
    private val emptyPedrea = resource("payloads/ep-pedrea-2026-empty.js")

    @Test
    fun `recorded 2026 pre-draw payloads are authoritatively not started`() = runTest {
        val fetcher = RecordingFetcher { _, url, _ ->
            when (url) {
                EpFeedsSource.PRIMEROS_URL -> HttpResult(200, emptyPrimeros, etag = "\"first\"")
                EpFeedsSource.PEDREA_URL -> HttpResult(200, emptyPedrea, etag = "\"second\"")
                else -> error("unexpected URL $url")
            }
        }

        val result = EpFeedsSource(fetcher).fetch()

        assertEquals(SourceResult.NotStarted(ResultSourceIds.EUROPA_PRESS), result)
        assertEquals(
            listOf(EpFeedsSource.PRIMEROS_URL, EpFeedsSource.PEDREA_URL),
            fetcher.calls.map { it.url },
        )
    }

    @Test
    fun `filled 2025 payload yields complete table with parsed Madrid timestamp`() = runTest {
        val primerosScript = primerosJs(fixture.primeros, "2025-12-22T10:15:00")
        val pedreaScript = pedreaJs(fixture.pedrea, "2025-12-22T10:20:30")
        val fetcher = RecordingFetcher { _, url, _ ->
            when (url) {
                EpFeedsSource.PRIMEROS_URL -> HttpResult(
                    200,
                    primerosScript,
                    etag = "\"first\"",
                    lastModified = "Mon, 22 Dec 2025 09:15:00 GMT",
                )

                EpFeedsSource.PEDREA_URL -> HttpResult(
                    200,
                    pedreaScript,
                    etag = "\"second\"",
                    lastModified = "Mon, 22 Dec 2025 09:20:30 GMT",
                )

                else -> error("unexpected URL $url")
            }
        }

        val result = EpFeedsSource(fetcher).fetch() as SourceResult.Table

        assertEquals(fixture.primeros, result.primeros)
        assertEquals(fixture.pedrea, result.pedrea)
        assertEquals(Instant.parse("2025-12-22T09:20:30Z"), result.updatedAt)
        assertEquals(ResultSourceIds.EUROPA_PRESS, result.sourceId)
        assertTrue(result.isFinal)
    }

    @Test
    fun `conditional validators are sent and 304 responses produce unchanged`() = runTest {
        val primerosScript = primerosJs(fixture.primeros, "2025-12-22T10:15:00")
        val pedreaScript = pedreaJs(fixture.pedrea, "2025-12-22T10:20:30")
        val fetcher = RecordingFetcher { callIndex, url, _ ->
            if (callIndex < 2) {
                when (url) {
                    EpFeedsSource.PRIMEROS_URL -> HttpResult(
                        200,
                        primerosScript,
                        etag = "\"first\"",
                        lastModified = "Mon, 22 Dec 2025 09:15:00 GMT",
                    )

                    EpFeedsSource.PEDREA_URL -> HttpResult(
                        200,
                        pedreaScript,
                        etag = "\"second\"",
                        lastModified = "Mon, 22 Dec 2025 09:20:30 GMT",
                    )

                    else -> error("unexpected URL $url")
                }
            } else {
                HttpResult(304, "")
            }
        }
        val source = EpFeedsSource(fetcher)

        assertTrue(source.fetch() is SourceResult.Table)
        val second = source.fetch()

        assertEquals(SourceResult.Unchanged(ResultSourceIds.EUROPA_PRESS), second)
        val conditionalCalls = fetcher.calls.drop(2)
        assertEquals(2, conditionalCalls.size)
        for (call in conditionalCalls) {
            val expectedEtag = if (call.url == EpFeedsSource.PRIMEROS_URL) {
                "\"first\""
            } else {
                "\"second\""
            }
            assertEquals(expectedEtag, call.headers["If-None-Match"])
            assertTrue(call.headers["If-Modified-Since"]?.startsWith("Mon, 22 Dec 2025") == true)
        }
    }

    @Test
    fun `identical 200 payloads are reported as unchanged`() = runTest {
        val primerosScript = primerosJs(fixture.primeros, "2025-12-22T10:15:00")
        val pedreaScript = pedreaJs(fixture.pedrea, "2025-12-22T10:20:30")
        val fetcher = RecordingFetcher { _, url, _ ->
            when (url) {
                EpFeedsSource.PRIMEROS_URL -> HttpResult(200, primerosScript, etag = "\"first\"")
                EpFeedsSource.PEDREA_URL -> HttpResult(200, pedreaScript, etag = "\"second\"")
                else -> error("unexpected URL $url")
            }
        }
        val source = EpFeedsSource(fetcher)

        assertTrue(source.fetch() is SourceResult.Table)
        assertEquals(SourceResult.Unchanged(ResultSourceIds.EUROPA_PRESS), source.fetch())
    }

    @Test
    fun `one 304 response is merged with the updated other feed`() = runTest {
        val initialPrimeros = primerosJs(
            listOf(12_345) + List(12) { null },
            "2025-12-22T10:00:00",
        )
        val initialPedrea = pedreaJs(listOf(1, 3), "2025-12-22T10:00:01")
        val updatedPedrea = pedreaJs(listOf(1, 2, 3), "2025-12-22T10:00:02")
        val fetcher = RecordingFetcher { callIndex, url, _ ->
            when {
                callIndex == 0 -> HttpResult(200, initialPrimeros, etag = "\"first\"")
                callIndex == 1 -> HttpResult(200, initialPedrea, etag = "\"second\"")
                url == EpFeedsSource.PRIMEROS_URL -> HttpResult(304, "")
                url == EpFeedsSource.PEDREA_URL -> HttpResult(200, updatedPedrea, etag = "\"second-2\"")
                else -> error("unexpected URL $url")
            }
        }
        val source = EpFeedsSource(fetcher)

        assertTrue(source.fetch() is SourceResult.Table)
        val merged = source.fetch() as SourceResult.Table

        assertEquals(listOf(12_345) + List(12) { null }, merged.primeros)
        assertEquals(listOf(1, 2, 3), merged.pedrea)
        assertEquals(Instant.parse("2025-12-22T09:00:02Z"), merged.updatedAt)
    }

    @Test
    fun `partial draw keeps null slots and accepts an empty placeholder pedrea`() = runTest {
        val primeros = listOf<Int?>(79_432, null, 90_693) + List(10) { null }
        val primerosScript = primerosJs(primeros, "2025-12-22T10:15:00")
        val pedreaScript = "var pedrea = [null];\nvar pedreaActualizacion = \"0001-01-01T00:00:00\";\n"
        val fetcher = RecordingFetcher { _, url, _ ->
            when (url) {
                EpFeedsSource.PRIMEROS_URL -> HttpResult(200, primerosScript)
                EpFeedsSource.PEDREA_URL -> HttpResult(200, pedreaScript)
                else -> error("unexpected URL $url")
            }
        }

        val result = EpFeedsSource(fetcher).fetch() as SourceResult.Table

        assertEquals(primeros, result.primeros)
        assertEquals(emptyList<Int>(), result.pedrea)
        assertEquals(Instant.parse("2025-12-22T09:15:00Z"), result.updatedAt)
        assertFalse(result.isFinal)
    }

    @Test
    fun `malformed payloads are rejected`() = runTest {
        val goodPrimeros = primerosJs(fixture.primeros, "2025-12-22T10:15:00")
        val goodPedrea = pedreaJs(fixture.pedrea, "2025-12-22T10:20:30")
        val cases = listOf(
            "wrong primeros length" to (
                primerosJs(fixture.primeros.take(12), "2025-12-22T10:15:00") to goodPedrea
                ),
            "primeros out of range" to (
                primerosJs(listOf(100_000) + List(12) { null }, "2025-12-22T10:15:00") to goodPedrea
                ),
            "pedrea unsorted" to (
                goodPrimeros to pedreaJs(listOf(100, 50), "2025-12-22T10:20:30")
                ),
            "pedrea duplicate" to (
                goodPrimeros to pedreaJs(listOf(10, 10), "2025-12-22T10:20:30")
                ),
            "pedrea mixed null" to (
                goodPrimeros to pedreaJs(listOf<Int?>(10, null), "2025-12-22T10:20:30")
                ),
            "non-JS body" to ("<html>403</html>" to goodPedrea),
            "truncated array" to (
                "var primeros = [1, 2,\nvar primerosActualizacion = \"2025-12-22T10:15:00\"" to goodPedrea
                ),
            "invalid timestamp" to (
                primerosJs(fixture.primeros, "not-a-date") to goodPedrea
                ),
            "missing pedrea timestamp" to (
                goodPrimeros to "var pedrea = [1, 2];"
                ),
        )

        for ((name, pair) in cases) {
            val (primerosScript, pedreaScript) = pair
            val fetcher = RecordingFetcher { _, url, _ ->
                when (url) {
                    EpFeedsSource.PRIMEROS_URL -> HttpResult(200, primerosScript)
                    EpFeedsSource.PEDREA_URL -> HttpResult(200, pedreaScript)
                    else -> error("unexpected URL $url")
                }
            }

            val result = EpFeedsSource(fetcher).fetch()
            assertTrue(
                "$name should be rejected, got $result",
                result is SourceResult.Unavailable && result.sourceId == ResultSourceIds.EUROPA_PRESS,
            )
        }
    }

    @Test
    fun `a failed second feed discards the first feed`() = runTest {
        val goodPrimeros = primerosJs(fixture.primeros, "2025-12-22T10:15:00")
        val fetcher = RecordingFetcher { _, url, _ ->
            when (url) {
                EpFeedsSource.PRIMEROS_URL -> HttpResult(200, goodPrimeros)
                EpFeedsSource.PEDREA_URL -> HttpResult(403, "blocked")
                else -> error("unexpected URL $url")
            }
        }

        val result = EpFeedsSource(fetcher).fetch()

        assertTrue(result is SourceResult.Unavailable)
        assertTrue((result as SourceResult.Unavailable).reason.contains("HTTP 403"))
    }

    @Test
    fun `network exception returns unavailable`() = runTest {
        val fetcher = RecordingFetcher { _, _, _ -> throw IOException("timeout") }

        val result = EpFeedsSource(fetcher).fetch()

        assertTrue(result is SourceResult.Unavailable)
        assertTrue((result as SourceResult.Unavailable).reason.contains("timeout"))
    }

    private fun primerosJs(values: List<Int?>, timestamp: String): String =
        "var primeros = " +
            values.joinToString(separator = ",", prefix = "[", postfix = "]") { value ->
                value?.toString() ?: "null"
            } +
            ";\nvar primerosActualizacion = \"$timestamp\"\n"

    private fun pedreaJs(values: List<Int?>, timestamp: String): String =
        "var pedrea = " +
            values.joinToString(separator = ",", prefix = "[", postfix = "]") { value ->
                value?.toString() ?: "null"
            } +
            ";\nvar pedreaActualizacion = \"$timestamp\";\n"

    private fun resource(name: String): String = checkNotNull(
        javaClass.classLoader?.getResourceAsStream(name),
    ) { "Missing test resource $name" }.bufferedReader(Charsets.UTF_8).use { it.readText() }

    private class RecordingFetcher(
        private val responder: (callIndex: Int, url: String, headers: Map<String, String>) -> HttpResult,
    ) : HttpFetcher {
        data class Call(val url: String, val headers: Map<String, String>)

        val calls = mutableListOf<Call>()

        override suspend fun get(url: String, headers: Map<String, String>): HttpResult {
            calls += Call(url, headers)
            return responder(calls.size - 1, url, headers)
        }
    }
}
