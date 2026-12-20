package dev.sergi.loteria.domain

/**
 * Formats a non-negative amount in euro cents as Spanish text without using
 * floating point arithmetic.
 *
 * Whole euro amounts omit decimals (`2000` -> `20 €`); amounts with cents use
 * a comma (`4050` -> `40,50 €`) and integer parts are grouped with dots
 * (`40000000` -> `400.000 €`).
 */
fun formatEuro(cents: Long): String {
    require(cents >= 0) { "cents must not be negative: $cents" }
    val euros = cents / 100
    val remainder = cents % 100
    val grouped = groupThousands(euros)
    val body = if (remainder == 0L) {
        grouped
    } else {
        "$grouped,${remainder.toString().padStart(2, '0')}"
    }
    return "$body €"
}

/** Formats an amount in cents for an editable euro input (`20` or `20,50`). */
fun formatEuroInput(cents: Long): String {
    require(cents >= 0) { "cents must not be negative: $cents" }
    val euros = cents / 100
    val remainder = cents % 100
    return if (remainder == 0L) {
        euros.toString()
    } else {
        "$euros,${remainder.toString().padStart(2, '0')}"
    }
}

/** Formats an integer lottery number with exactly five digits. */
fun formatLotteryNumber(number: Int): String {
    require(number in 0..99_999) { "number must be in 0..99999: $number" }
    return number.toString().padStart(5, '0')
}

/** Formats a stored number string with exactly five digits. */
fun formatLotteryNumber(number: String): String = number.padStart(5, '0')

private fun groupThousands(value: Long): String =
    value.toString().reversed().chunked(3).joinToString(".").reversed()
