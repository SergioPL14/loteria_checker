package dev.sergi.loteria.data.model

/**
 * A saved lottery decimo.
 *
 * @property number five-digit number, always zero-padded (`00000`..`99999`).
 * @property amountPlayedCents amount staked in euro cents (one full decimo is
 *   2000 cents).
 * @property comment optional note, at most 200 characters.
 * @property createdAt creation timestamp in epoch milliseconds.
 */
data class Decimo(
    val id: Long,
    val number: String,
    val amountPlayedCents: Long,
    val comment: String?,
    val createdAt: Long,
) {
    init {
        require(id >= 0) { "id must not be negative: $id" }
        require(number.length == 5 && number.all { it in '0'..'9' }) {
            "number must be exactly 5 digits: $number"
        }
        require(amountPlayedCents >= 0) {
            "amountPlayedCents must not be negative: $amountPlayedCents"
        }
        require(comment == null || comment.length <= MAX_COMMENT_LENGTH) {
            "comment must not exceed $MAX_COMMENT_LENGTH characters"
        }
        require(createdAt >= 0) { "createdAt must not be negative: $createdAt" }
    }

    /** Number as an integer, for use with the pure prize engine. */
    val numberAsInt: Int get() = number.toInt()

    companion object {
        const val MAX_COMMENT_LENGTH = 200
        const val DEFAULT_AMOUNT_CENTS = 2_000L
    }
}
