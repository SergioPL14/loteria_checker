package dev.sergi.loteria.domain

/**
 * Stable identifier for one award event of a number in a draw.
 *
 * The text format is a persistence contract for future notification and
 * deduplication layers:
 *
 * `<drawId>:<five-digit number>:<CATEGORY>:<ordinal>`
 *
 * For example: `navidad-2025:79432:GORDO:0`.
 */
@JvmInline
value class EventKey private constructor(val value: String) {
    companion object {
        fun forAward(drawId: String, number: Int, category: Category, ordinal: Int): EventKey {
            require(drawId.isNotBlank()) { "drawId must not be blank" }
            require(':' !in drawId) { "drawId must not contain ':': $drawId" }
            require(number in 0..99_999) { "number must be in 0..99999: $number" }
            require(ordinal >= 0) { "ordinal must not be negative: $ordinal" }
            val paddedNumber = number.toString().padStart(5, '0')
            return EventKey("$drawId:$paddedNumber:${category.name}:$ordinal")
        }
    }
}
