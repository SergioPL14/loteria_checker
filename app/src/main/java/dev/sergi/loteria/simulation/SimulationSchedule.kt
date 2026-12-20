package dev.sergi.loteria.simulation

/** One deterministic step of the 60-second simulation timeline. */
sealed interface ScheduleStep {
    val atMillis: Long

    data class RevealMajor(
        val slot: Int,
        val number: Int,
        override val atMillis: Long,
    ) : ScheduleStep

    data class RevealPedrea(
        val numbers: List<Int>,
        override val atMillis: Long,
    ) : ScheduleStep

    data class Tick(override val atMillis: Long) : ScheduleStep
}

/**
 * Deterministic 60-second replay schedule.
 *
 * Major prizes are revealed in the fixture's documented order (slots 0..12:
 * Gordo, 2º, 3º, 4ºs and 5ºs) at fixed times. The 1,794 official pedrea
 * numbers are revealed in sorted batches of [PEDREA_BATCH_SIZE] starting at
 * [PEDREA_FIRST_BATCH_AT_MILLIS]. The printed 2025 PDF gives no reliable
 * reveal order for the pedrea, so the official sorted order is used as an
 * illustrative progressive order.
 */
object SimulationSchedule {
    const val DURATION_MILLIS = 60_000L

    val MAJOR_REVEAL_TIMES_MILLIS: List<Long> = listOf(
        2_000L, // Gordo
        5_000L, // 2º
        8_000L, // 3º
        11_000L, // 4º A
        14_000L, // 4º B
        18_000L, // 5ºs, one every 4 seconds
        22_000L,
        26_000L,
        30_000L,
        34_000L,
        38_000L,
        42_000L,
        46_000L,
    )

    const val PEDREA_FIRST_BATCH_AT_MILLIS = 7_000L
    const val PEDREA_BATCH_INTERVAL_MILLIS = 1_000L
    const val PEDREA_BATCH_SIZE = 36

    fun build(fixture: SimulationFixture): List<ScheduleStep> {
        val steps = ArrayList<ScheduleStep>(13 + fixture.pedrea.size / PEDREA_BATCH_SIZE + 62)

        for (slot in 0..12) {
            steps += ScheduleStep.RevealMajor(
                slot = slot,
                number = fixture.primeros[slot],
                atMillis = MAJOR_REVEAL_TIMES_MILLIS[slot],
            )
        }

        fixture.pedrea.chunked(PEDREA_BATCH_SIZE).forEachIndexed { batchIndex, batch ->
            steps += ScheduleStep.RevealPedrea(
                numbers = batch,
                atMillis = PEDREA_FIRST_BATCH_AT_MILLIS +
                    batchIndex.toLong() * PEDREA_BATCH_INTERVAL_MILLIS,
            )
        }

        var tickMillis = 0L
        while (tickMillis <= DURATION_MILLIS) {
            steps += ScheduleStep.Tick(tickMillis)
            tickMillis += 1_000L
        }

        return steps.sortedWith(
            compareBy<ScheduleStep> { it.atMillis }
                .thenBy { step ->
                    when (step) {
                        is ScheduleStep.RevealMajor -> 0
                        is ScheduleStep.RevealPedrea -> 1
                        is ScheduleStep.Tick -> 2
                    }
                },
        )
    }
}
