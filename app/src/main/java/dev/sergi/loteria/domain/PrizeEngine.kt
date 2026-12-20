package dev.sergi.loteria.domain

/**
 * Pure prize calculator for the Spanish Christmas lottery.
 *
 * The rules mirror the RTVE 2025 calculator:
 *
 * - Exact major prize in slots 0..12: pays that slot's category only; the
 *   matching slot's approximation/centena/terminacion/reintegro block is
 *   skipped, but other slots' blocks can still pay.
 * - Slots 0..2, when the number is not that slot's exact prize: ±1
 *   approximation, same first three digits (centena), same last two digits
 *   (terminacion), and, for slot 0 only, the reintegro for matching last
 *   digits.
 * - Slots 3 and 4 share a combined block: exact either fourth prize pays
 *   [Category.CUARTO] once; otherwise a matching centena pays
 *   [Category.CENTENA] once.
 * - Slots 5..12 pay [Category.QUINTO] on the first exact match.
 * - [Category.PEDREA] pays only when the number is not an exact major prize.
 *
 * Every amount is per one 20 EUR decimo and scaled independently with integer
 * arithmetic. Floating point is never used.
 */
object PrizeEngine {
    const val MIN_NUMBER = 0
    const val MAX_NUMBER = 99_999
    const val NUMBER_COUNT = 100_000

    private const val GORDO_PER_DECIMO_CENTS = 40_000_000L
    private const val SEGUNDO_PER_DECIMO_CENTS = 12_500_000L
    private const val TERCERO_PER_DECIMO_CENTS = 5_000_000L
    private const val CUARTO_PER_DECIMO_CENTS = 2_000_000L
    private const val QUINTO_PER_DECIMO_CENTS = 600_000L
    private const val APROXIMACION_GORDO_CENTS = 200_000L
    private const val APROXIMACION_SEGUNDO_CENTS = 125_000L
    private const val APROXIMACION_TERCERO_CENTS = 96_000L
    private const val CENTENA_CENTS = 10_000L
    private const val TERMINACION_CENTS = 10_000L
    private const val REINTEGRO_CENTS = 2_000L
    private const val PEDREA_CENTS = 10_000L

    private val aproximacionBySlot =
        longArrayOf(APROXIMACION_GORDO_CENTS, APROXIMACION_SEGUNDO_CENTS, APROXIMACION_TERCERO_CENTS)

    /**
     * Evaluates [number] against a validated [draw] with the given
     * [playedCents] staked on the ticket (2000 cents is one full 20 EUR decimo).
     */
    fun evaluate(draw: DrawTable, number: Int, playedCents: Long): List<Award> =
        evaluateInternal(draw.primeros, draw::isPedrea, number, playedCents)

    /**
     * Evaluates [number] directly against raw draw data and a raw pedrea list.
     * Prefer the [DrawTable] overload when the table is reused.
     */
    fun evaluate(
        primeros: List<Int?>,
        pedrea: List<Int>,
        number: Int,
        playedCents: Long,
    ): List<Award> {
        require(primeros.size == DrawTable.PRIMEROS_SIZE) {
            "primeros must contain ${DrawTable.PRIMEROS_SIZE} slots, got ${primeros.size}"
        }
        require(primeros.all { it == null || it in MIN_NUMBER..MAX_NUMBER }) {
            "primeros values must be null or in $MIN_NUMBER..$MAX_NUMBER"
        }
        require(pedrea.all { it in MIN_NUMBER..MAX_NUMBER }) {
            "pedrea values must be in $MIN_NUMBER..$MAX_NUMBER"
        }
        val pedreaSet = pedrea.toSet()
        return evaluateInternal(primeros, { it in pedreaSet }, number, playedCents)
    }

    private fun evaluateInternal(
        primeros: List<Int?>,
        isPedrea: (Int) -> Boolean,
        number: Int,
        playedCents: Long,
    ): List<Award> {
        require(number in MIN_NUMBER..MAX_NUMBER) {
            "number must be in $MIN_NUMBER..$MAX_NUMBER: $number"
        }
        require(playedCents >= 0) { "playedCents must not be negative: $playedCents" }
        require(primeros.size == DrawTable.PRIMEROS_SIZE) {
            "primeros must contain ${DrawTable.PRIMEROS_SIZE} slots, got ${primeros.size}"
        }

        val awards = ArrayList<Award>(4)
        var exactMajor = false

        fun add(category: Category, ordinal: Int, perDecimoCents: Long) {
            val perDecimo = Money(perDecimoCents)
            awards += Award(
                category = category,
                ordinal = ordinal,
                perDecimoCents = perDecimo,
                scaledCents = perDecimo.scaledByPlayedCents(playedCents),
            )
        }

        // Slots 0..2: Gordo, second and third prizes.
        for (slot in 0..2) {
            val prize = primeros[slot] ?: continue
            if (number == prize) {
                exactMajor = true
                when (slot) {
                    0 -> add(Category.GORDO, 0, GORDO_PER_DECIMO_CENTS)
                    1 -> add(Category.SEGUNDO, 1, SEGUNDO_PER_DECIMO_CENTS)
                    2 -> add(Category.TERCERO, 2, TERCERO_PER_DECIMO_CENTS)
                }
            } else {
                if (number == prize - 1 || number == prize + 1) {
                    add(Category.APROXIMACION, slot, aproximacionBySlot[slot])
                }
                if (number / 100 == prize / 100) {
                    add(Category.CENTENA, slot, CENTENA_CENTS)
                }
                if (number % 100 == prize % 100) {
                    add(Category.TERMINACION, slot, TERMINACION_CENTS)
                }
                if (slot == 0 && number % 10 == prize % 10) {
                    add(Category.REINTEGRO, 0, REINTEGRO_CENTS)
                }
            }
        }

        // Slots 3 and 4: fourth prizes share one combined block.
        val cuartoA = primeros[3]
        val cuartoB = primeros[4]
        val isCuartoA = cuartoA != null && number == cuartoA
        val isCuartoB = cuartoB != null && number == cuartoB
        if (isCuartoA || isCuartoB) {
            exactMajor = true
            add(Category.CUARTO, if (isCuartoA) 3 else 4, CUARTO_PER_DECIMO_CENTS)
        } else {
            val sameCentenaA = cuartoA != null && number / 100 == cuartoA / 100
            val sameCentenaB = cuartoB != null && number / 100 == cuartoB / 100
            if (sameCentenaA) {
                add(Category.CENTENA, 3, CENTENA_CENTS)
            } else if (sameCentenaB) {
                add(Category.CENTENA, 4, CENTENA_CENTS)
            }
        }

        // Slots 5..12: fifth prizes, first exact hit wins.
        for (slot in 5..12) {
            val prize = primeros[slot] ?: continue
            if (number == prize) {
                exactMajor = true
                add(Category.QUINTO, slot, QUINTO_PER_DECIMO_CENTS)
                break
            }
        }

        // Pedrea: suppressed for every exact major prize.
        if (!exactMajor && isPedrea(number)) {
            add(Category.PEDREA, 0, PEDREA_CENTS)
        }

        return awards
    }
}
