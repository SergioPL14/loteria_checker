package dev.sergi.loteria.simulation

import dev.sergi.loteria.data.model.Decimo
import dev.sergi.loteria.domain.Category
import dev.sergi.loteria.domain.DrawTable
import dev.sergi.loteria.domain.EventKey
import dev.sergi.loteria.domain.PrizeEngine
import dev.sergi.loteria.notifications.DedupeScopes
import dev.sergi.loteria.notifications.MajorAnnouncement
import dev.sergi.loteria.notifications.MajorNotifier
import dev.sergi.loteria.notifications.NotificationDedupe
import dev.sergi.loteria.notifications.NotificationTexts
import dev.sergi.loteria.notifications.PrizeNotifier
import dev.sergi.loteria.notifications.PrizeWon
import dev.sergi.loteria.notifications.StatusNotice
import dev.sergi.loteria.notifications.StatusNotifier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class SimulationInput(
    val fixture: SimulationFixture,
    val decimos: List<Decimo>,
    val runId: String,
) {
    init {
        require(runId.isNotBlank()) { "runId must not be blank" }
    }
}

sealed interface SimulationEvent {
    val runId: String
    val elapsedMillis: Long

    data class Started(
        override val runId: String,
        val durationMillis: Long,
    ) : SimulationEvent {
        override val elapsedMillis: Long get() = 0L
    }

    data class Progress(
        override val runId: String,
        override val elapsedMillis: Long,
        val revealedMajors: Int,
        val revealedPedrea: Int,
    ) : SimulationEvent

    data class Major(
        override val runId: String,
        override val elapsedMillis: Long,
        val announcement: MajorAnnouncement,
    ) : SimulationEvent

    data class Prize(
        override val runId: String,
        override val elapsedMillis: Long,
        val prize: PrizeWon,
    ) : SimulationEvent

    data class Finished(
        override val runId: String,
        override val elapsedMillis: Long,
        val prizesFound: Int,
    ) : SimulationEvent
}

/**
 * Replays the 2025 draw over the fixed [SimulationSchedule] timeline.
 *
 * The engine is UI/Android independent; tests inject a virtual-time dispatcher,
 * a fake clock, a recording [NotificationSink], and an in-memory dedupe.
 * Each run uses its own `SIM_<runId>` dedupe scope, reset at run start, so live
 * keys (scope `LIVE`) and other runs are never modified.
 */
class SimulationEngine(
    private val prizeNotifier: PrizeNotifier,
    private val majorNotifier: MajorNotifier,
    private val statusNotifier: StatusNotifier,
    private val dedupe: NotificationDedupe,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun run(
        input: SimulationInput,
        onEvent: suspend (SimulationEvent) -> Unit,
    ) {
        val scope = DedupeScopes.simulation(input.runId)
        val steps = SimulationSchedule.build(input.fixture)
        val tickets = aggregateTickets(input.decimos)
        val primeros = MutableList<Int?>(DrawTable.PRIMEROS_SIZE) { null }
        val revealedPedrea = ArrayList<Int>()
        var revealedMajors = 0
        var revealedPedreaCount = 0
        var prizesFound = 0
        var currentMillis = 0L

        withContext(dispatcher) {
            dedupe.resetScope(scope)
            statusNotifier.notify(
                StatusNotice(
                    tag = scope,
                    id = STATUS_STARTED_ID,
                    title = "[SIMULACIÓN] Simulación iniciada",
                    text = "Reproduciendo el Sorteo de Navidad 2025 (60 s).",
                ),
            )
            onEvent(SimulationEvent.Started(input.runId, SimulationSchedule.DURATION_MILLIS))

            for (step in steps) {
                val waitMillis = step.atMillis - currentMillis
                if (waitMillis > 0L) delay(waitMillis)
                currentMillis = step.atMillis
                ensureActive()

                when (step) {
                    is ScheduleStep.Tick -> {
                        onEvent(
                            SimulationEvent.Progress(
                                runId = input.runId,
                                elapsedMillis = step.atMillis,
                                revealedMajors = revealedMajors,
                                revealedPedrea = revealedPedreaCount,
                            ),
                        )
                    }

                    is ScheduleStep.RevealMajor -> {
                        primeros[step.slot] = step.number
                        revealedMajors += 1
                        val announcement = MajorAnnouncement(
                            drawId = input.fixture.drawId,
                            slot = step.slot,
                            category = categoryForSlot(step.slot),
                            number = step.number,
                            simulated = true,
                            runId = input.runId,
                            emittedAtEpochMillis = clock(),
                        )
                        if (dedupe.claim(scope, majorDedupeKey(step.slot, step.number))) {
                            majorNotifier.notify(announcement)
                            onEvent(SimulationEvent.Major(input.runId, step.atMillis, announcement))
                        }

                        val draw = partialDraw(input.fixture, primeros, revealedPedrea)
                        val prizes = evaluateNewPrizes(draw, tickets, input, scope)
                        for (prize in prizes) {
                            prizesFound += 1
                            prizeNotifier.notify(prize)
                            onEvent(SimulationEvent.Prize(input.runId, step.atMillis, prize))
                        }
                    }

                    is ScheduleStep.RevealPedrea -> {
                        revealedPedrea += step.numbers
                        revealedPedreaCount += step.numbers.size
                        val draw = partialDraw(input.fixture, primeros, revealedPedrea)
                        val prizes = evaluateNewPrizes(draw, tickets, input, scope)
                        for (prize in prizes) {
                            prizesFound += 1
                            prizeNotifier.notify(prize)
                            onEvent(SimulationEvent.Prize(input.runId, step.atMillis, prize))
                        }
                    }
                }
            }

            ensureActive()
            statusNotifier.notify(
                StatusNotice(
                    tag = scope,
                    id = STATUS_FINISHED_ID,
                    title = "[SIMULACIÓN] Simulación finalizada",
                    text = "$prizesFound premio(s) detectado(s). ${NotificationTexts.CHECK_OFFICIAL_POINT}",
                ),
            )
            onEvent(
                SimulationEvent.Finished(
                    runId = input.runId,
                    elapsedMillis = SimulationSchedule.DURATION_MILLIS,
                    prizesFound = prizesFound,
                ),
            )
        }
    }

    private fun aggregateTickets(decimos: List<Decimo>): List<TicketStake> {
        // Two saved decimos with the same number are one stake for notification
        // and prize purposes: sums are exact integer cents and the engine then
        // scales once for that number.
        val totals = LinkedHashMap<Int, Long>()
        for (decimo in decimos) {
            val number = decimo.numberAsInt
            totals[number] = Math.addExact(totals[number] ?: 0L, decimo.amountPlayedCents)
        }
        return totals.entries
            .sortedBy { it.key }
            .map { TicketStake(it.key, it.value) }
    }

    private fun partialDraw(
        fixture: SimulationFixture,
        primeros: List<Int?>,
        pedrea: List<Int>,
    ): DrawTable = DrawTable(
        primeros = primeros.toList(),
        pedrea = pedrea.toList(),
        updatedAt = clock(),
        source = "simulation:${fixture.drawId}",
    )

    private fun evaluateNewPrizes(
        draw: DrawTable,
        tickets: List<TicketStake>,
        input: SimulationInput,
        scope: String,
    ): List<PrizeWon> {
        if (tickets.isEmpty()) return emptyList()
        val prizes = ArrayList<PrizeWon>()
        for (ticket in tickets) {
            val awards = PrizeEngine.evaluate(draw, ticket.number, ticket.playedCents)
            for (award in awards) {
                val eventKey = EventKey.forAward(
                    drawId = input.fixture.drawId,
                    number = ticket.number,
                    category = award.category,
                    ordinal = award.ordinal,
                )
                if (dedupe.claim(scope, eventKey.value)) {
                    prizes += PrizeWon(
                        drawId = input.fixture.drawId,
                        number = ticket.number,
                        category = award.category,
                        ordinal = award.ordinal,
                        eventKey = eventKey,
                        playedCents = ticket.playedCents,
                        perDecimoCents = award.perDecimoCents.cents,
                        scaledCents = award.scaledCents.cents,
                        simulated = true,
                        runId = input.runId,
                        emittedAtEpochMillis = clock(),
                    )
                }
            }
        }
        return prizes
    }

    private data class TicketStake(
        val number: Int,
        val playedCents: Long,
    )

    companion object {
        private const val STATUS_STARTED_ID = 1
        private const val STATUS_FINISHED_ID = 2
        private const val MAJOR_DEDUPE_PREFIX = "major"

        private fun categoryForSlot(slot: Int): Category = when (slot) {
            0 -> Category.GORDO
            1 -> Category.SEGUNDO
            2 -> Category.TERCERO
            3, 4 -> Category.CUARTO
            in 5..12 -> Category.QUINTO
            else -> error("Invalid major slot: $slot")
        }

        private fun majorDedupeKey(slot: Int, number: Int): String =
            "$MAJOR_DEDUPE_PREFIX:$slot:$number"
    }
}
