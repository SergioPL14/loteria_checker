package dev.sergi.loteria.data.source

import dev.sergi.loteria.data.net.HttpFetcher
import dev.sergi.loteria.data.net.HttpResult
import dev.sergi.loteria.domain.Fixture2025
import java.util.Locale
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RtveHtmlSourceTest {
    private val fixture = Fixture2025.data

    @Test
    fun `parses all 20 pages sequentially with one second pacing`() = runTest {
        val pages = pagesFromFixture()
        val fetcher = MapFetcher(pages)
        val delays = mutableListOf<Long>()
        val source = RtveHtmlSource(
            fetcher = fetcher,
            pageDelayMillis = 1_000L,
            delay = { delays += it },
        )

        val result = source.fetch() as SourceResult.Table

        val expectedPrimeros: List<Int?> =
            fixture.primeros.take(3) +
                fixture.primeros.subList(3, 5).filterNotNull().sorted() +
                fixture.primeros.subList(5, 13).filterNotNull().sorted()
        assertEquals(expectedPrimeros, result.primeros)
        assertEquals(fixture.pedrea, result.pedrea)
        assertNull(result.updatedAt)
        assertEquals(ResultSourceIds.RTVE, result.sourceId)
        assertTrue(result.isFinal)

        assertEquals(RtveHtmlSource.PAGE_COUNT, fetcher.urls.size)
        assertEquals(RtveHtmlSource.pageUrl(0), fetcher.urls.first())
        assertEquals(RtveHtmlSource.pageUrl(95_000), fetcher.urls.last())
        assertEquals(List(19) { 1_000L }, delays)
    }

    @Test
    fun `empty malformed and HTTP error pages return unavailable`() = runTest {
        val pages: Map<String, HttpResult> = buildMap {
            for (page in 0 until RtveHtmlSource.PAGE_COUNT) {
                val start = page * RtveHtmlSource.PAGE_SIZE
                put(
                    RtveHtmlSource.pageUrl(start),
                    HttpResult(200, pageHtml(start, regularRow(start, "T"))),
                )
            }
        }

        val cases = listOf(
            "empty first page" to mapOf(
                RtveHtmlSource.pageUrl(0) to HttpResult(
                    200,
                    """<table id="millares"><tr></tr></table><!-- Fin 'TABLA PREMIOS' LOTERIA -->""",
                ),
            ),
            "missing table marker" to pages + mapOf(
                RtveHtmlSource.pageUrl(5_000) to HttpResult(200, "<html>maintenance</html>"),
            ),
            "HTTP 500" to mapOf(
                RtveHtmlSource.pageUrl(0) to HttpResult(500, "error"),
            ),
            "bad row number" to pages + mapOf(
                RtveHtmlSource.pageUrl(0) to HttpResult(
                    200,
                    pageHtml(0, """<table id="millares"><tr><td class="n">oops</td><td>P</td><td class="p">1.000&euro;</td></tr></table><!-- Fin 'TABLA PREMIOS' LOTERIA -->"""),
                ),
            ),
            "major prize outside page range" to pages + mapOf(
                RtveHtmlSource.pageUrl(0) to HttpResult(
                    200,
                    pageHtml(
                        0,
                        """<table id="millares"><tr class="p1"><td colspan="3"><b class="n">05.000</b><br>1er. Premio<br><b class="p">4.000.000&euro;</b></td></tr></table><!-- Fin 'TABLA PREMIOS' LOTERIA -->""",
                    ),
                ),
            ),
        )

        for ((name, responses) in cases) {
            val source = RtveHtmlSource(
                fetcher = MapFetcher(responses),
                delay = {},
            )
            val result = source.fetch()
            assertTrue("$name should be unavailable, got $result", result is SourceResult.Unavailable)
        }
    }

    @Test
    fun `pages with only non-pedrea rows and no majors yield unavailable`() = runTest {
        val responses = buildMap {
            for (page in 0 until RtveHtmlSource.PAGE_COUNT) {
                val start = page * RtveHtmlSource.PAGE_SIZE
                put(
                    RtveHtmlSource.pageUrl(start),
                    HttpResult(200, pageHtml(start, regularRow(start, "T"))),
                )
            }
        }

        val result = RtveHtmlSource(MapFetcher(responses), delay = {}).fetch()

        assertTrue(result is SourceResult.Unavailable)
        assertTrue((result as SourceResult.Unavailable).reason.contains("no contiene premios"))
    }

    private fun pagesFromFixture(): Map<String, HttpResult> {
        val rowsByPage = mutableMapOf<Int, MutableList<String>>()
        fixture.pedrea.forEach { number ->
            rowsByPage.getOrPut(number / RtveHtmlSource.PAGE_SIZE) { mutableListOf() } +=
                regularRow(number, "P")
        }
        fixture.primeros.forEachIndexed { index, value ->
            if (value != null) {
                val rank = when (index) {
                    0 -> 1
                    1 -> 2
                    2 -> 3
                    3, 4 -> 4
                    else -> 5
                }
                rowsByPage.getOrPut(value / RtveHtmlSource.PAGE_SIZE) { mutableListOf() } +=
                    majorRow(value, rank)
            }
        }
        for (page in 0 until RtveHtmlSource.PAGE_COUNT) {
            val start = page * RtveHtmlSource.PAGE_SIZE
            rowsByPage.getOrPut(page) { mutableListOf() } += regularRow(start + 4_999, "T")
        }

        return buildMap {
            for (page in 0 until RtveHtmlSource.PAGE_COUNT) {
                val start = page * RtveHtmlSource.PAGE_SIZE
                val rows = rowsByPage.getValue(page).joinToString("\n")
                put(RtveHtmlSource.pageUrl(start), HttpResult(200, pageHtml(start, rows)))
            }
        }
    }

    private fun pageHtml(pageStart: Int, inner: String): String {
        val table = if (inner.contains("id=\"millares\"")) {
            inner
        } else {
            """
                <table id="millares"><tr><td class="col"><table>
                $inner
                </table></td></tr></table>
                <!-- Fin 'TABLA PREMIOS' LOTERIA -->
            """.trimIndent()
        }
        return "<html><body><div data-page=\"$pageStart\">$table</div></body></html>"
    }

    private fun regularRow(number: Int, code: String): String =
        """<tr><td class="n">${displayNumber(number)}</td><td>$code</td><td class="p">1.000&euro;</td></tr>"""

    private fun majorRow(number: Int, rank: Int): String {
        val label = when (rank) {
            1 -> "1er. Premio"
            2 -> "2&ordm; Premio"
            3 -> "3er. Premio"
            4 -> "4&ordm; Premio"
            else -> "5&ordm; Premio"
        }
        return """<tr class="p$rank"><td colspan="3"><b class="n">${displayNumber(number)}</b><br>$label<br><b class="p">4.000.000&euro;</b></td></tr>"""
    }

    private fun displayNumber(number: Int): String = String.format(Locale.ROOT, "%,d", number).replace(',', '.')

    private class MapFetcher(
        private val responses: Map<String, HttpResult>,
    ) : HttpFetcher {
        val urls = mutableListOf<String>()

        override suspend fun get(url: String, headers: Map<String, String>): HttpResult {
            urls += url
            return responses[url] ?: error("unexpected URL $url")
        }
    }
}
