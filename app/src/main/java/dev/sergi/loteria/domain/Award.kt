package dev.sergi.loteria.domain

/**
 * One prize line earned by a number in a draw.
 *
 * @property category prize category.
 * @property ordinal source slot in the draw table:
 *   - 0..12 for major prizes ([Category.GORDO] .. [Category.QUINTO]);
 *   - source slot 0..2 for [Category.APROXIMACION] and [Category.TERMINACION];
 *   - source slot 0..4 for [Category.CENTENA] (the combined fourth-prize rule
 *     uses ordinal 3, or 4 when only the second fourth prize matches, and 3
 *     when both fourth prizes share the same centena);
 *   - 0 for [Category.REINTEGRO] and [Category.PEDREA].
 * @property perDecimoCents prize for one full 20 EUR decimo, in euro cents.
 * @property scaledCents prize after applying the played amount, in euro cents.
 */
data class Award(
    val category: Category,
    val ordinal: Int,
    val perDecimoCents: Money,
    val scaledCents: Money,
) {
    init {
        require(ordinal >= 0) { "ordinal must not be negative: $ordinal" }
        require(perDecimoCents.cents >= 0) {
            "perDecimoCents must not be negative: ${perDecimoCents.cents}"
        }
        require(scaledCents.cents >= 0) {
            "scaledCents must not be negative: ${scaledCents.cents}"
        }
    }
}

/** Sums the played-amount amounts of every award, never the per-decimo amounts. */
fun Iterable<Award>.sumScaledCents(): Money {
    var total = Money.ZERO
    for (award in this) {
        total += award.scaledCents
    }
    return total
}
