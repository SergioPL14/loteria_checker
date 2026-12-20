package dev.sergi.loteria.data.source

import dev.sergi.loteria.data.snapshot.DrawSnapshot
import dev.sergi.loteria.domain.DrawTable
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal data class EpTimestamp(
    val raw: String,
    val instant: Instant?,
    val isPlaceholder: Boolean,
)

internal data class EpPrimerosFeed(
    val values: List<Int?>,
    val timestamp: EpTimestamp,
)

internal data class EpPedreaFeed(
    val values: List<Int>,
    val timestamp: EpTimestamp,
)

internal sealed interface EpParse<out T> {
    data class Parsed<T>(val value: T) : EpParse<T>

    data class Invalid(val reason: String) : EpParse<Nothing>
}

/**
 * Defensive parsers for the two JavaScript assignments published by Europa
 * Press. The payloads are data only: no JavaScript is executed and every
 * array slot, range, count and timestamp is checked before acceptance.
 */
internal object EpPayloadParser {
    private val SPAIN_ZONE: ZoneId = ZoneId.of("Europe/Madrid")
    private val PLACEHOLDER_TIMESTAMP = Regex(
        """^0001-01-01[T ]00:00:00(?:\.0+)?Z?$""",
    )
    private val OFFSET_SUFFIX = Regex("""(?:Z|[+-]\d{2}:?\d{2})$""")

    fun parsePrimeros(script: String): EpParse<EpPrimerosFeed> {
        val array = extractArray(script, "primeros")
            ?: return EpParse.Invalid("falta la asignación var primeros")
        val timestamp = extractTimestamp(script, "primerosActualizacion")
            ?: return EpParse.Invalid("falta o es inválida primerosActualizacion")
        val tokens = splitTokens(array)
            ?: return EpParse.Invalid("primeros contiene un elemento vacío")
        if (tokens.size != DrawTable.PRIMEROS_SIZE) {
            return EpParse.Invalid(
                "primeros debe tener ${DrawTable.PRIMEROS_SIZE} posiciones, tiene ${tokens.size}",
            )
        }

        val values = ArrayList<Int?>(tokens.size)
        for (token in tokens) {
            if (token == "null") {
                values += null
            } else {
                val number = parseNumber(token)
                    ?: return EpParse.Invalid("primeros contiene un valor inválido: $token")
                values += number
            }
        }
        return EpParse.Parsed(EpPrimerosFeed(values, timestamp))
    }

    fun parsePedrea(script: String): EpParse<EpPedreaFeed> {
        val array = extractArray(script, "pedrea")
            ?: return EpParse.Invalid("falta la asignación var pedrea")
        val timestamp = extractTimestamp(script, "pedreaActualizacion")
            ?: return EpParse.Invalid("falta o es inválida pedreaActualizacion")
        val tokens = splitTokens(array)
            ?: return EpParse.Invalid("pedrea contiene un elemento vacío")
        if (tokens.isEmpty() || tokens.all { it == "null" }) {
            return EpParse.Parsed(EpPedreaFeed(emptyList(), timestamp))
        }
        if (tokens.any { it == "null" }) {
            return EpParse.Invalid("pedrea mezcla valores nulos y números")
        }
        if (tokens.size > DrawSnapshot.FINAL_PEDREA_COUNT) {
            return EpParse.Invalid(
                "pedrea supera ${DrawSnapshot.FINAL_PEDREA_COUNT} números",
            )
        }

        val values = ArrayList<Int>(tokens.size)
        for (token in tokens) {
            val number = parseNumber(token)
                ?: return EpParse.Invalid("pedrea contiene un valor inválido: $token")
            values += number
        }
        if (values.zipWithNext().any { (first, second) -> first >= second }) {
            return EpParse.Invalid("pedrea debe estar ordenada y sin duplicados")
        }
        return EpParse.Parsed(EpPedreaFeed(values, timestamp))
    }

    private fun extractArray(script: String, name: String): String? {
        val pattern = Regex(
            """(?:^|[;\s])var\s+${Regex.escape(name)}\s*=\s*\[([^\]]*)]\s*;?""",
        )
        return pattern.find(script)?.groupValues?.getOrNull(1)
    }

    private fun extractTimestamp(script: String, name: String): EpTimestamp? {
        val pattern = Regex(
            """(?:^|[;\s])var\s+${Regex.escape(name)}\s*=\s*(?:"([^"]*)"|'([^']*)')""",
        )
        val match = pattern.find(script) ?: return null
        val raw = match.groupValues[1].ifEmpty { match.groupValues[2] }
        return parseTimestamp(raw)
    }

    private fun splitTokens(raw: String): List<String>? {
        if (raw.isBlank()) return emptyList()
        val tokens = raw.split(',').map { it.trim() }
        return tokens.takeIf { list -> list.none { it.isEmpty() } }
    }

    private fun parseNumber(token: String): Int? {
        if (token.isEmpty() || token.length > 5) return null
        if (token.any { it !in '0'..'9' }) return null
        val number = token.toIntOrNull() ?: return null
        return number.takeIf { it in DrawTable.NUMBER_RANGE }
    }

    private fun parseTimestamp(raw: String): EpTimestamp? {
        val value = raw.trim()
        if (value.isEmpty()) return null
        val normalized = value.replace(' ', 'T')
        if (PLACEHOLDER_TIMESTAMP.matches(normalized)) {
            return EpTimestamp(raw = value, instant = null, isPlaceholder = true)
        }
        return try {
            val instant = if (OFFSET_SUFFIX.containsMatchIn(normalized)) {
                OffsetDateTime.parse(normalized, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant()
            } else {
                LocalDateTime.parse(normalized, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    .atZone(SPAIN_ZONE)
                    .toInstant()
            }
            EpTimestamp(raw = value, instant = instant, isPlaceholder = false)
        } catch (_: DateTimeException) {
            null
        }
    }

    fun latestInstant(first: EpTimestamp, second: EpTimestamp): Instant? =
        listOfNotNull(first.instant, second.instant).maxOrNull()

    fun isAuthoritativelyNotStarted(
        primeros: EpPrimerosFeed,
        pedrea: EpPedreaFeed,
    ): Boolean = primeros.timestamp.isPlaceholder &&
        pedrea.timestamp.isPlaceholder &&
        primeros.values.all { it == null } &&
        pedrea.values.isEmpty()
}
