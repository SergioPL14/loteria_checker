package dev.sergi.loteria.domain

/**
 * Prize categories paid by the Spanish Christmas lottery.
 *
 * [PrizeEngine] emits awards in the same order as the RTVE calculator:
 * top-three prize slots first, then the two fourth prizes, the eight fifth
 * prizes, and the pedrea last.
 */
enum class Category {
    /** First prize ("El Gordo"). */
    GORDO,

    /** Second prize. */
    SEGUNDO,

    /** Third prize. */
    TERCERO,

    /** One of the two fourth prizes. */
    CUARTO,

    /** One of the eight fifth prizes. */
    QUINTO,

    /** Number immediately before or after a top-three prize. */
    APROXIMACION,

    /** Same first three digits as a top-five prize. */
    CENTENA,

    /** Same last two digits as a top-three prize. */
    TERMINACION,

    /** Refund for numbers ending in the first prize's last digit. */
    REINTEGRO,

    /** Prize for a number in the published pedrea list. */
    PEDREA,
}
