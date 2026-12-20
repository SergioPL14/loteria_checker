package dev.sergi.loteria.ui.decimos

import dev.sergi.loteria.domain.Money

/**
 * Pure input validation and integer-only amount parsing for the decimo form.
 *
 * Numbers must be entered as exactly five digits so leading zeros are never
 * lost. A short input such as `82` is rejected rather than guessed; the field
 * keeps the user's string state and shows a Spanish inline error.
 */
object DecimoFormValidator {
    const val NUMBER_LENGTH = 5
    const val MAX_COMMENT_LENGTH = 200
    const val DEFAULT_AMOUNT_CENTS: Long = 2_000L
    const val MIN_AMOUNT_CENTS: Long = 1L
    const val MAX_AMOUNT_CENTS: Long = 99_999_999L

    val AMOUNT_PRESETS_CENTS: List<Long> = listOf(500L, 1_000L, 2_000L, 5_000L)

    const val NUMBER_ERROR = "El número debe tener exactamente 5 cifras (00000–99999)."
    const val AMOUNT_EMPTY_ERROR = "Introduce un importe."
    const val AMOUNT_FORMAT_ERROR =
        "Importe no válido. Usa por ejemplo 20, 20,5 o 20.50 (máximo dos decimales)."
    const val AMOUNT_RANGE_ERROR =
        "El importe debe estar entre 0,01 € y 999.999,99 €."
    const val COMMENT_ERROR = "El comentario no puede superar los 200 caracteres."

    /** Returns a Spanish error message, or `null` when [input] is valid. */
    fun validateNumber(input: String): String? =
        if (input.length == NUMBER_LENGTH && input.all { it in '0'..'9' }) {
            null
        } else {
            NUMBER_ERROR
        }

    /** Converts an already validated five-digit [input] to its integer. */
    fun parseNumber(input: String): Int {
        require(validateNumber(input) == null) { "Invalid lottery number: $input" }
        return input.toInt()
    }

    /** Returns a Spanish error message, or `null` when [input] is valid. */
    fun validateComment(input: String): String? =
        if (input.length > MAX_COMMENT_LENGTH) COMMENT_ERROR else null

    /** Trims a valid comment; blank strings become `null`. */
    fun normalizeComment(input: String): String? {
        require(validateComment(input) == null) { "Comment exceeds $MAX_COMMENT_LENGTH characters" }
        return input.trim().ifEmpty { null }
    }

    sealed interface EuroParseResult {
        data class Valid(val cents: Long) : EuroParseResult
        data class Invalid(val message: String) : EuroParseResult
    }

    /**
     * Parses a euro input such as `20`, `20,5` or `20.50` into cents using
     * string/integer arithmetic only. Zero, negative values, more than two
     * decimals and values above [MAX_AMOUNT_CENTS] are rejected.
     */
    fun parseEuroInput(raw: String): EuroParseResult {
        val input = raw.trim()
        if (input.isEmpty()) return EuroParseResult.Invalid(AMOUNT_EMPTY_ERROR)

        var separatorIndex = -1
        for ((index, char) in input.withIndex()) {
            when {
                char in '0'..'9' -> Unit
                char == ',' || char == '.' -> {
                    if (separatorIndex != -1) {
                        return EuroParseResult.Invalid(AMOUNT_FORMAT_ERROR)
                    }
                    separatorIndex = index
                }
                else -> return EuroParseResult.Invalid(AMOUNT_FORMAT_ERROR)
            }
        }

        val wholePart: String
        val fractionPart: String
        if (separatorIndex == -1) {
            wholePart = input
            fractionPart = ""
        } else {
            wholePart = input.substring(0, separatorIndex)
            fractionPart = input.substring(separatorIndex + 1)
            if (wholePart.isEmpty() || fractionPart.isEmpty() || fractionPart.length > 2) {
                return EuroParseResult.Invalid(AMOUNT_FORMAT_ERROR)
            }
        }

        if (wholePart.length > 18) return EuroParseResult.Invalid(AMOUNT_RANGE_ERROR)
        val wholeEuros = wholePart.toLongOrNull()
            ?: return EuroParseResult.Invalid(AMOUNT_FORMAT_ERROR)
        val fractionCents = when (fractionPart.length) {
            0 -> 0L
            1 -> (fractionPart[0] - '0') * 10L
            else -> (fractionPart[0] - '0') * 10L + (fractionPart[1] - '0')
        }
        val cents = try {
            Math.addExact(Math.multiplyExact(wholeEuros, 100L), fractionCents)
        } catch (_: ArithmeticException) {
            return EuroParseResult.Invalid(AMOUNT_RANGE_ERROR)
        }

        if (cents < MIN_AMOUNT_CENTS || cents > MAX_AMOUNT_CENTS) {
            return EuroParseResult.Invalid(AMOUNT_RANGE_ERROR)
        }
        return EuroParseResult.Valid(cents)
    }

    /** Convenience constant kept next to the validator for default form values. */
    val DEFAULT_AMOUNT: Money = Money(DEFAULT_AMOUNT_CENTS)
}
