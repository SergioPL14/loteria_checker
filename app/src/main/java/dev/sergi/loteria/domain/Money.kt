package dev.sergi.loteria.domain

/**
 * An amount of money expressed in euro cents.
 *
 * All lottery arithmetic is integer-only; floating point is never used.
 */
@JvmInline
value class Money(val cents: Long) : Comparable<Money> {
    operator fun plus(other: Money): Money = Money(Math.addExact(cents, other.cents))

    operator fun minus(other: Money): Money = Money(Math.subtractExact(cents, other.cents))

    override fun compareTo(other: Money): Int = cents.compareTo(other.cents)

    /**
     * Scales a non-negative per-decimo [Money] amount by [playedCents], the
     * amount paid for the checked ticket, where one full decimo costs
     * [DECIMO_PRICE_CENTS].
     *
     * Uses integer arithmetic only and truncates towards zero (which equals
     * floor for non-negative amounts), matching the RTVE calculator. Throws
     * [ArithmeticException] if the intermediate product overflows [Long].
     */
    fun scaledByPlayedCents(playedCents: Long): Money {
        require(playedCents >= 0) { "playedCents must not be negative: $playedCents" }
        return Money(Math.multiplyExact(cents, playedCents) / DECIMO_PRICE_CENTS)
    }

    companion object {
        /** Price of one full decimo (20 EUR) in euro cents. */
        const val DECIMO_PRICE_CENTS: Long = 2_000L

        val ZERO: Money = Money(0L)
    }
}
