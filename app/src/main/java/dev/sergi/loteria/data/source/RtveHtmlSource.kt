package dev.sergi.loteria.data.source

import dev.sergi.loteria.data.net.HttpFetcher
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay as coroutineDelay

/**
 * Fallback results source that reads RTVE's 20 rendered prize-table pages.
 *
 * Pages are fetched sequentially, at most one per second, and every page must
 * parse cleanly. There is no upstream timestamp on these pages, so accepted
 * tables use `updatedAt = null` and rely on the local `fetchedAt`.
 */
class RtveHtmlSource(
    private val fetcher: HttpFetcher,
    private val pageDelayMillis: Long = DEFAULT_PAGE_DELAY_MILLIS,
    private val delay: suspend (Long) -> Unit = { delayMillis -> coroutineDelay(delayMillis) },
) : ResultsSource {
    init {
        require(pageDelayMillis >= 0L) { "pageDelayMillis must not be negative" }
    }

    override val id: String = ResultSourceIds.RTVE

    override suspend fun fetch(): SourceResult {
        val majors = linkedMapOf<Int, MutableList<Int>>()
        val allMajors = HashSet<Int>()
        val pedrea = HashSet<Int>()

        for (page in 0 until PAGE_COUNT) {
            if (page > 0) delay.invoke(pageDelayMillis)
            val pageStart = page * PAGE_SIZE
            val pageEnd = pageStart + PAGE_SIZE - 1
            val url = pageUrl(pageStart)

            val response = try {
                fetcher.get(url)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                return SourceResult.Unavailable(
                    sourceId = id,
                    reason = "No se pudo conectar con RTVE (página $pageStart): " +
                        (error.message ?: error::class.simpleName ?: "error de red"),
                )
            }
            if (response.code != 200) {
                return SourceResult.Unavailable(
                    sourceId = id,
                    reason = "RTVE respondió HTTP ${response.code} en la página $pageStart",
                )
            }

            when (val parsed = RtveHtmlParser.parse(response.body, pageStart, pageEnd)) {
                RtvePageParse.Empty -> return SourceResult.Unavailable(
                    sourceId = id,
                    reason = "RTVE devolvió una tabla vacía en la página $pageStart",
                )

                is RtvePageParse.Malformed -> return SourceResult.Unavailable(
                    sourceId = id,
                    reason = "Respuesta inválida de RTVE en la página $pageStart: ${parsed.reason}",
                )

                is RtvePageParse.Parsed -> {
                    for ((rank, numbers) in parsed.page.majorsByRank) {
                        val list = majors.getOrPut(rank) { mutableListOf() }
                        for (number in numbers) {
                            if (!allMajors.add(number)) {
                                return SourceResult.Unavailable(
                                    sourceId = id,
                                    reason = "RTVE repite el número $number entre premios mayores",
                                )
                            }
                            list += number
                        }
                    }
                    for (number in parsed.page.pedrea) {
                        if (!pedrea.add(number)) {
                            return SourceResult.Unavailable(
                                sourceId = id,
                                reason = "RTVE repite el número $number en la pedrea",
                            )
                        }
                    }
                }
            }
        }

        if (pedrea.isEmpty() && allMajors.isEmpty()) {
            return SourceResult.Unavailable(
                sourceId = id,
                reason = "RTVE no contiene premios",
            )
        }
        val majorOverlap = pedrea.firstOrNull { it in allMajors }
        if (majorOverlap != null) {
            return SourceResult.Unavailable(
                sourceId = id,
                reason = "RTVE solapa el premio mayor $majorOverlap con la pedrea",
            )
        }

        val primeros = buildList<Int?>(13) {
            add(majors[1]?.firstOrNull())
            add(majors[2]?.firstOrNull())
            add(majors[3]?.firstOrNull())
            val cuartos = majors[4].orEmpty()
            for (index in 0 until 2) add(cuartos.getOrNull(index))
            val quintos = majors[5].orEmpty()
            for (index in 0 until 8) add(quintos.getOrNull(index))
        }

        return SourceResult.Table(
            primeros = primeros,
            pedrea = pedrea.sorted(),
            updatedAt = null,
            sourceId = id,
        )
    }

    companion object {
        const val PAGE_COUNT = 20
        const val PAGE_SIZE = 5_000
        const val DEFAULT_PAGE_DELAY_MILLIS = 1_000L

        fun pageUrl(pageStart: Int): String = String.format(
            Locale.ROOT,
            "https://www.rtve.es/loterias/loteria-navidad/Loteria_%05d.shtml",
            pageStart,
        )
    }
}
