package dev.sergi.loteria.data.source

internal data class RtvePage(
    val majorsByRank: Map<Int, List<Int>>,
    val pedrea: List<Int>,
)

internal sealed interface RtvePageParse {
    data class Parsed(val page: RtvePage) : RtvePageParse

    data object Empty : RtvePageParse

    data class Malformed(val reason: String) : RtvePageParse
}

/**
 * Extracts prize rows from one RTVE "Loteria_XXXXX.shtml" page.
 *
 * RTVE renders one outer `table#millares` with ordinary prize rows and
 * `tr.p1`..`tr.p5` rows for the major prizes. Pedrea presence is encoded by a
 * `P` in the row code (for example `P`, `PT` or `PC`).
 */
internal object RtveHtmlParser {
    private const val TABLE_START_MARKER = "id=\"millares\""
    private const val TABLE_END_MARKER = "<!-- Fin 'TABLA PREMIOS' LOTERIA -->"

    private val MAJOR_ROW = Regex(
        """<tr[^>]*class="p([1-5])"[^>]*>\s*<td[^>]*>\s*<b[^>]*class="n"[^>]*>([^<]*)</b>.*?</td>\s*</tr>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val PRIZE_ROW = Regex(
        """<tr(?:\s[^>]*)?>\s*<td[^>]*class="n"[^>]*>([^<]*)</td>\s*<td[^>]*>([^<]*)</td>\s*<td[^>]*class="p"[^>]*>.*?</td>\s*</tr>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val NUMBER_CELL = Regex(
        """<td[^>]*class="n"[^>]*>""",
        RegexOption.IGNORE_CASE,
    )
    private val MAJOR_ROW_MARKER = Regex(
        """<tr[^>]*class="p[1-5]"""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(html: String, pageStart: Int, pageEnd: Int): RtvePageParse {
        val tableStart = html.indexOf(TABLE_START_MARKER)
        if (tableStart < 0) return RtvePageParse.Malformed("tabla de premios no encontrada")
        val tableEnd = html.indexOf(TABLE_END_MARKER, tableStart)
        if (tableEnd <= tableStart) {
            return RtvePageParse.Malformed("fin de la tabla de premios no encontrado")
        }
        val table = html.substring(tableStart, tableEnd)

        val majorRows = MAJOR_ROW.findAll(table).toList()
        val prizeRows = PRIZE_ROW.findAll(table).toList()

        val declaredNumberCells = NUMBER_CELL.findAll(table).count()
        if (declaredNumberCells != prizeRows.size) {
            return RtvePageParse.Malformed("hay una fila de premio con formato no reconocido")
        }
        val declaredMajorRows = MAJOR_ROW_MARKER.findAll(table).count()
        if (declaredMajorRows != majorRows.size) {
            return RtvePageParse.Malformed("hay una fila de premio mayor con formato no reconocido")
        }
        if (majorRows.isEmpty() && prizeRows.isEmpty()) {
            return RtvePageParse.Empty
        }

        val majors = linkedMapOf<Int, MutableList<Int>>()
        val allMajors = HashSet<Int>()
        for (row in majorRows) {
            val rank = row.groupValues[1].toInt()
            val number = parseDisplayNumber(row.groupValues[2], pageStart, pageEnd)
                ?: return RtvePageParse.Malformed("número de premio mayor inválido: ${row.groupValues[2]}")
            val list = majors.getOrPut(rank) { mutableListOf() }
            list += number
            if (!allMajors.add(number)) {
                return RtvePageParse.Malformed("número de premio mayor repetido: $number")
            }
            val maxInCategory = when (rank) {
                1, 2, 3 -> 1
                4 -> 2
                5 -> 8
                else -> 0
            }
            if (list.size > maxInCategory) {
                return RtvePageParse.Malformed("demasiados premios de categoría $rank")
            }
        }

        val pedrea = HashSet<Int>()
        for (row in prizeRows) {
            val number = parseDisplayNumber(row.groupValues[1], pageStart, pageEnd)
                ?: return RtvePageParse.Malformed("número de premio inválido: ${row.groupValues[1]}")
            val code = row.groupValues[2].trim().uppercase()
            if (code.isEmpty() || code.any { it !in 'A'..'Z' }) {
                return RtvePageParse.Malformed("código de premio inválido: ${row.groupValues[2]}")
            }
            if ('P' in code && !pedrea.add(number)) {
                return RtvePageParse.Malformed("número de pedrea repetido: $number")
            }
        }

        return RtvePageParse.Parsed(
            RtvePage(
                majorsByRank = majors.mapValues { (_, values) -> values.toList() },
                pedrea = pedrea.sorted(),
            ),
        )
    }

    private fun parseDisplayNumber(text: String, pageStart: Int, pageEnd: Int): Int? {
        val cleaned = text
            .replace("&nbsp;", "")
            .replace('\u00A0', ' ')
            .replace(".", "")
            .trim()
        if (cleaned.isEmpty() || cleaned.any { it !in '0'..'9' }) return null
        val number = cleaned.toIntOrNull() ?: return null
        return number.takeIf { it in pageStart..pageEnd }
    }
}
