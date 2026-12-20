package dev.sergi.loteria.simulation

import dev.sergi.loteria.data.model.Decimo
import dev.sergi.loteria.domain.Category
import dev.sergi.loteria.notifications.AppNotification
import dev.sergi.loteria.notifications.DedupeScopes
import dev.sergi.loteria.notifications.InMemoryNotificationDedupe
import dev.sergi.loteria.notifications.MajorNotifier
import dev.sergi.loteria.notifications.NotificationSink
import dev.sergi.loteria.notifications.PrizeNotifier
import dev.sergi.loteria.notifications.SpanishMajorNotifier
import dev.sergi.loteria.notifications.SpanishPrizeNotifier
import dev.sergi.loteria.notifications.SpanishStatusNotifier
import dev.sergi.loteria.notifications.StatusNotifier
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SimulationEngineTest {
    private class RecordingNotificationSink : NotificationSink {
        val notifications = mutableListOf<AppNotification>()

        override fun post(notification: AppNotification): Boolean {
            notifications += notification
            return true
        }
    }

    private data class EngineHarness(
        val sink: RecordingNotificationSink,
        val dedupe: InMemoryNotificationDedupe,
        val engine: SimulationEngine,
    )

    private fun fixture(): SimulationFixture {
        val text = checkNotNull(
            javaClass.classLoader?.getResourceAsStream("fixture_2025.json"),
        ) { "fixture_2025.json missing from test resources" }
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        return Fixture2025Loader.parseJson(text)
    }

    private fun decimo(number: String, playedCents: Long = 2_000L): Decimo = Decimo(
        id = 1L,
        number = number,
        amountPlayedCents = playedCents,
        comment = null,
        createdAt = 0L,
    )

    private fun TestScope.harness(): EngineHarness {
        val sink = RecordingNotificationSink()
        val dedupe = InMemoryNotificationDedupe()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val engine = SimulationEngine(
            prizeNotifier = SpanishPrizeNotifier(sink),
            majorNotifier = SpanishMajorNotifier(sink),
            statusNotifier = SpanishStatusNotifier(sink),
            dedupe = dedupe,
            dispatcher = dispatcher,
            clock = { 1_700_000_000_000L },
        )
        return EngineHarness(sink, dedupe, engine)
    }

    @Test
    fun `fixture loader parses the complete official 2025 fixture`() {
        val parsed = fixture()
        assertEquals("navidad-2025", parsed.drawId)
        assertEquals("2025-12-22", parsed.drawDate)
        assertEquals(2, parsed.reintegroDigit)
        assertEquals(13, parsed.primeros.size)
        assertEquals(
            listOf(79432, 70048, 90693, 78477, 25508, 23112, 60649, 77715, 25412, 61366, 94273, 41716, 18669),
            parsed.primeros,
        )
        assertEquals(1_794, parsed.pedrea.size)
        assertEquals(parsed.pedrea.sorted(), parsed.pedrea)
        assertTrue(parsed.pedrea.contains(119))
        assertTrue(parsed.source.contains("prensaiberica.es"))
    }

    @Test
    fun `schedule reveals majors in documented order and all pedrea progressively`() {
        val fixture = fixture()
        val steps = SimulationSchedule.build(fixture)
        val majors = steps.filterIsInstance<ScheduleStep.RevealMajor>()
        assertEquals((0..12).toList(), majors.map { it.slot })
        assertEquals(fixture.primeros, majors.map { it.number })
        assertEquals(SimulationSchedule.MAJOR_REVEAL_TIMES_MILLIS, majors.map { it.atMillis })

        val pedreaSteps = steps.filterIsInstance<ScheduleStep.RevealPedrea>()
        assertEquals(fixture.pedrea, pedreaSteps.flatMap { it.numbers })
        assertTrue(pedreaSteps.first().atMillis == SimulationSchedule.PEDREA_FIRST_BATCH_AT_MILLIS)
        assertTrue(pedreaSteps.last().atMillis <= SimulationSchedule.DURATION_MILLIS)

        val ticks = steps.filterIsInstance<ScheduleStep.Tick>()
        assertEquals(0L, ticks.first().atMillis)
        assertEquals(SimulationSchedule.DURATION_MILLIS, ticks.last().atMillis)
        assertEquals(61, ticks.size)
        assertTrue(steps.zipWithNext().all { (first, second) -> first.atMillis <= second.atMillis })
    }

    @Test
    fun `gordo announcement and user gordo prize are emitted once at reveal`() = runTest {
        val fixture = fixture()
        val harness = harness()
        val events = mutableListOf<SimulationEvent>()
        val majorTitle = "[SIMULACIÓN] 1er premio (Gordo): 79432"
        val prizeTitle = "[SIMULACIÓN] ¡Premio! 79432 — 1º: 400.000 €"

        val job = launch {
            harness.engine.run(
                SimulationInput(fixture, listOf(decimo("79432")), "run-gordo"),
            ) { event -> events += event }
        }

        runCurrent()
        advanceTimeBy(1_999L)
        runCurrent()
        assertTrue(harness.sink.notifications.none { it.title == majorTitle })
        assertTrue(harness.sink.notifications.none { it.title == prizeTitle })

        advanceTimeBy(1L)
        runCurrent()

        val majorNotifications = harness.sink.notifications.filter { it.title == majorTitle }
        assertEquals(1, majorNotifications.size)
        assertEquals("SIM_run-gordo", majorNotifications.single().tag)
        assertEquals("premios", majorNotifications.single().channelId)
        assertTrue(majorNotifications.single().text.contains("Verifica en un punto de venta oficial."))

        val prizeNotifications = harness.sink.notifications.filter { it.title == prizeTitle }
        assertEquals(1, prizeNotifications.size)
        assertEquals("SIM_run-gordo", prizeNotifications.single().tag)
        assertEquals("premios", prizeNotifications.single().channelId)
        assertTrue(prizeNotifications.single().text.contains("Verifica en un punto de venta oficial."))

        val gordoPrizeEvents = events
            .filterIsInstance<SimulationEvent.Prize>()
            .filter { it.prize.category == Category.GORDO }
        assertEquals(1, gordoPrizeEvents.size)
        assertEquals(40_000_000L, gordoPrizeEvents.single().prize.scaledCents)
        assertEquals("navidad-2025:79432:GORDO:0", gordoPrizeEvents.single().prize.eventKey.value)

        advanceUntilIdle()
        assertTrue(job.isCompleted)

        assertEquals(1, harness.sink.notifications.count { it.title == majorTitle })
        assertEquals(1, harness.sink.notifications.count { it.title == prizeTitle })
        assertEquals(13, harness.sink.notifications.count { it.channelId == "premios" && !it.title.contains("¡Premio!") })
        assertEquals(14, harness.sink.notifications.count { it.channelId == "premios" })
        assertEquals(1, events.filterIsInstance<SimulationEvent.Finished>().size)
        assertEquals(1, events.filterIsInstance<SimulationEvent.Finished>().single().prizesFound)
    }

    @Test
    fun `pedrea number gets its award when its batch is revealed`() = runTest {
        val fixture = fixture()
        val harness = harness()
        val events = mutableListOf<SimulationEvent>()
        val prizeTitle = "[SIMULACIÓN] ¡Premio! 00119 — Pedrea: 100 €"
        val steps = SimulationSchedule.build(fixture)
        val pedreaStep = steps.filterIsInstance<ScheduleStep.RevealPedrea>()
            .single { 119 in it.numbers }
        assertEquals(7_000L, pedreaStep.atMillis)

        val job = launch {
            harness.engine.run(
                SimulationInput(fixture, listOf(decimo("00119")), "run-pedrea"),
            ) { event -> events += event }
        }

        runCurrent()
        advanceTimeBy(pedreaStep.atMillis - 1L)
        runCurrent()
        assertTrue(harness.sink.notifications.none { it.title == prizeTitle })

        advanceTimeBy(1L)
        runCurrent()
        val pedreaNotifications = harness.sink.notifications.filter { it.title == prizeTitle }
        assertEquals(1, pedreaNotifications.size)
        assertEquals("premios", pedreaNotifications.single().channelId)
        assertTrue(pedreaNotifications.single().text.contains("Verifica en un punto de venta oficial."))

        val pedreaEvents = events
            .filterIsInstance<SimulationEvent.Prize>()
            .filter { it.prize.category == Category.PEDREA }
        assertEquals(1, pedreaEvents.size)
        assertEquals(10_000L, pedreaEvents.single().prize.scaledCents)
        assertEquals("navidad-2025:00119:PEDREA:0", pedreaEvents.single().prize.eventKey.value)

        advanceUntilIdle()
        assertTrue(job.isCompleted)
        assertEquals(1, harness.sink.notifications.count { it.title == prizeTitle })
    }

    @Test
    fun `simulation dedupe resets only SIM scope and never affects live scope`() = runTest {
        val fixture = fixture()
        val harness = harness()
        val gordoMajorTitle = "[SIMULACIÓN] 1er premio (Gordo): 79432"
        val reintegroTitle = "[SIMULACIÓN] ¡Premio! 00082 — Reintegro: 20 €"
        val pedreaTitle = "[SIMULACIÓN] ¡Premio! 00082 — Pedrea: 100 €"
        val user = decimo("00082")
        val liveKey = "navidad-2025:00082:PEDREA:0"
        val liveOnlyKey = "live-only-key"

        assertTrue(harness.dedupe.claim(DedupeScopes.LIVE, liveKey))
        assertTrue(harness.dedupe.claim(DedupeScopes.LIVE, liveOnlyKey))
        // Stale simulation keys must be cleared by resetScope at run start.
        assertTrue(harness.dedupe.claim("SIM_run-a", "navidad-2025:00082:PEDREA:0"))
        assertTrue(harness.dedupe.claim("SIM_run-a", "major:0:79432"))

        val eventsA = mutableListOf<SimulationEvent>()
        val jobA = launch {
            harness.engine.run(SimulationInput(fixture, listOf(user), "run-a")) { eventsA += it }
        }
        advanceUntilIdle()
        assertTrue(jobA.isCompleted)

        assertTrue(harness.dedupe.isClaimed("SIM_run-a", "navidad-2025:00082:PEDREA:0"))
        assertTrue(harness.dedupe.isClaimed(DedupeScopes.LIVE, liveKey))
        assertTrue(harness.dedupe.isClaimed(DedupeScopes.LIVE, liveOnlyKey))
        assertEquals(13 + 2, harness.sink.notifications.count { it.channelId == "premios" })

        val eventsB = mutableListOf<SimulationEvent>()
        val jobB = launch {
            harness.engine.run(SimulationInput(fixture, listOf(user), "run-b")) { eventsB += it }
        }
        advanceUntilIdle()
        assertTrue(jobB.isCompleted)

        val premios = harness.sink.notifications.filter { it.channelId == "premios" }
        for (tag in listOf("SIM_run-a", "SIM_run-b")) {
            val runNotifications = premios.filter { it.tag == tag }
            assertEquals(15, runNotifications.size)
            assertEquals(1, runNotifications.count { it.title == gordoMajorTitle })
            assertEquals(1, runNotifications.count { it.title == reintegroTitle })
            assertEquals(1, runNotifications.count { it.title == pedreaTitle })
            assertEquals(
                "no duplicated notification per tag/id within a run",
                runNotifications.size,
                runNotifications.map { it.tag to it.id }.toSet().size,
            )
        }
        assertEquals(2, premios.count { it.title == gordoMajorTitle })
        assertEquals(2, premios.count { it.title == reintegroTitle })
        assertEquals(2, premios.count { it.title == pedreaTitle })

        // Reusing a run id resets that run's scope and notifies once again.
        val eventsC = mutableListOf<SimulationEvent>()
        val jobC = launch {
            harness.engine.run(SimulationInput(fixture, listOf(user), "run-a")) { eventsC += it }
        }
        advanceUntilIdle()
        assertTrue(jobC.isCompleted)
        assertEquals(2, harness.sink.notifications.count { it.tag == "SIM_run-a" && it.title == pedreaTitle })
        assertTrue(harness.dedupe.isClaimed(DedupeScopes.LIVE, liveKey))
        assertTrue(harness.dedupe.isClaimed(DedupeScopes.LIVE, liveOnlyKey))
        assertEquals(1, eventsA.filterIsInstance<SimulationEvent.Prize>().count { it.prize.category == Category.PEDREA })
        assertEquals(1, eventsB.filterIsInstance<SimulationEvent.Prize>().count { it.prize.category == Category.PEDREA })
    }

    @Test
    fun `cancelling the run stops further notifications and never finishes`() = runTest {
        val fixture = fixture()
        val harness = harness()
        val events = mutableListOf<SimulationEvent>()
        val job = launch {
            harness.engine.run(
                SimulationInput(fixture, listOf(decimo("79432"), decimo("00119")), "run-stop"),
            ) { event -> events += event }
        }

        runCurrent()
        advanceTimeBy(2_000L)
        runCurrent()
        val premiosCountAtGordo = harness.sink.notifications.count { it.channelId == "premios" }
        val totalAtGordo = harness.sink.notifications.size
        assertTrue(premiosCountAtGordo > 0)
        assertTrue(events.none { it is SimulationEvent.Finished })

        job.cancel()
        job.join()
        val premiosCountAfterStop = harness.sink.notifications.count { it.channelId == "premios" }
        val totalAfterStop = harness.sink.notifications.size
        assertEquals(premiosCountAtGordo, premiosCountAfterStop)
        assertEquals(totalAtGordo, totalAfterStop)

        advanceTimeBy(30_000L)
        runCurrent()
        assertEquals(premiosCountAtGordo, harness.sink.notifications.count { it.channelId == "premios" })
        assertEquals(totalAtGordo, harness.sink.notifications.size)
        assertTrue(events.none { it is SimulationEvent.Finished })
        assertTrue(events.none { it is SimulationEvent.Prize && it.prize.category == Category.PEDREA })
        assertTrue(job.isCancelled)
        assertFalse(job.isActive)
    }
}
