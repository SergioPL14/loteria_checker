package dev.sergi.loteria.data.source

import dev.sergi.loteria.data.snapshot.DrawSnapshot
import dev.sergi.loteria.data.snapshot.SnapshotStore
import dev.sergi.loteria.domain.Fixture2025
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FallbackOrchestratorTest {
    private val fixture = Fixture2025.data
    private val nowInstant = Instant.parse("2026-12-22T10:00:00Z")
    private val nowMillis = nowInstant.toEpochMilli()
    private val updatedAt = Instant.parse("2025-12-22T09:20:30Z")

    @Test
    fun `primary table is persisted and returned live`() = runTest {
        val store = FakeSnapshotStore()
        val primary = FakeSource(ResultSourceIds.EUROPA_PRESS) { fullTable(ResultSourceIds.EUROPA_PRESS) }
        val fallback = FakeSource(ResultSourceIds.RTVE) { error("fallback should not run") }
        val orchestrator = orchestrator(listOf(primary, fallback), store)

        val outcome = orchestrator.check() as CheckOutcome.Live

        assertEquals(2026, outcome.snapshot.drawYear)
        assertEquals(ResultSourceIds.EUROPA_PRESS, outcome.snapshot.sourceId)
        assertEquals(updatedAt, outcome.snapshot.updatedAt)
        assertEquals(nowInstant, outcome.snapshot.fetchedAt)
        assertTrue(outcome.snapshot.isFinal)
        assertEquals(listOf(outcome.snapshot), store.saved)
        assertEquals(1, primary.calls)
        assertEquals(0, fallback.calls)
        assertEquals(
            SourceStatus(
                activeSourceId = ResultSourceIds.EUROPA_PRESS,
                lastSuccessSourceId = ResultSourceIds.EUROPA_PRESS,
                lastSuccessAtEpochMillis = nowMillis,
                lastCheckedAtEpochMillis = nowMillis,
                lastError = null,
                isDegraded = false,
                isFinal = true,
            ),
            outcome.status,
        )
        assertEquals(outcome.status, orchestrator.status.value)
    }

    @Test
    fun `primary failure falls through to fallback and marks status degraded`() = runTest {
        val store = FakeSnapshotStore()
        val primary = FakeSource(ResultSourceIds.EUROPA_PRESS) {
            SourceResult.Unavailable(ResultSourceIds.EUROPA_PRESS, "HTTP 500")
        }
        val fallback = FakeSource(ResultSourceIds.RTVE) {
            fullTable(ResultSourceIds.RTVE).copy(updatedAt = null)
        }
        val orchestrator = orchestrator(listOf(primary, fallback), store)

        val outcome = orchestrator.check() as CheckOutcome.Live

        assertEquals(ResultSourceIds.RTVE, outcome.snapshot.sourceId)
        assertNull(outcome.snapshot.updatedAt)
        assertEquals(nowInstant, outcome.snapshot.fetchedAt)
        assertEquals(1, store.saved.size)
        assertEquals(ResultSourceIds.RTVE, outcome.status.activeSourceId)
        assertEquals(ResultSourceIds.RTVE, outcome.status.lastSuccessSourceId)
        assertTrue(outcome.status.isDegraded)
        assertEquals("europapress: HTTP 500", outcome.status.lastError)
    }

    @Test
    fun `not started is authoritative and stops the fallback chain`() = runTest {
        val store = FakeSnapshotStore()
        val primary = FakeSource(ResultSourceIds.EUROPA_PRESS) {
            SourceResult.NotStarted(ResultSourceIds.EUROPA_PRESS)
        }
        val fallback = FakeSource(ResultSourceIds.RTVE) { error("fallback should not run") }
        val orchestrator = orchestrator(listOf(primary, fallback), store)

        val outcome = orchestrator.check() as CheckOutcome.NotStarted

        assertEquals(ResultSourceIds.EUROPA_PRESS, outcome.sourceId)
        assertFalse(outcome.status.isDegraded)
        assertFalse(outcome.status.isFinal)
        assertEquals(ResultSourceIds.EUROPA_PRESS, outcome.status.activeSourceId)
        assertEquals(nowMillis, outcome.status.lastCheckedAtEpochMillis)
        assertTrue(store.saved.isEmpty())
        assertEquals(0, fallback.calls)
    }

    @Test
    fun `unchanged returns cached snapshot and updates last check`() = runTest {
        val cached = snapshot(ResultSourceIds.EUROPA_PRESS)
        val store = FakeSnapshotStore(cached)
        val primary = FakeSource(ResultSourceIds.EUROPA_PRESS) {
            SourceResult.Unchanged(ResultSourceIds.EUROPA_PRESS)
        }
        val orchestrator = orchestrator(listOf(primary), store)

        val outcome = orchestrator.check() as CheckOutcome.Unchanged

        assertEquals(cached, outcome.snapshot)
        assertTrue(store.saved.isEmpty())
        assertEquals(ResultSourceIds.EUROPA_PRESS, outcome.status.activeSourceId)
        assertEquals(nowMillis, outcome.status.lastCheckedAtEpochMillis)
        assertEquals(nowMillis, outcome.status.lastSuccessAtEpochMillis)
        assertTrue(outcome.status.isFinal)
        assertFalse(outcome.status.isDegraded)
    }

    @Test
    fun `all sources failing returns stale cached snapshot`() = runTest {
        val cached = snapshot(
            sourceId = ResultSourceIds.RTVE,
            fetchedAt = Instant.parse("2026-12-20T10:00:00Z"),
        )
        val store = FakeSnapshotStore(cached)
        val primary = FakeSource(ResultSourceIds.EUROPA_PRESS) {
            SourceResult.Unavailable(ResultSourceIds.EUROPA_PRESS, "timeout")
        }
        val fallback = FakeSource(ResultSourceIds.RTVE) {
            SourceResult.Unavailable(ResultSourceIds.RTVE, "HTTP 503")
        }
        val orchestrator = orchestrator(listOf(primary, fallback), store)

        val outcome = orchestrator.check() as CheckOutcome.Stale

        assertEquals(cached, outcome.snapshot)
        assertTrue(outcome.status.isDegraded)
        assertEquals(ResultSourceIds.RTVE, outcome.status.activeSourceId)
        assertEquals(ResultSourceIds.RTVE, outcome.status.lastSuccessSourceId)
        assertEquals(cached.fetchedAt.toEpochMilli(), outcome.status.lastSuccessAtEpochMillis)
        assertEquals(nowMillis, outcome.status.lastCheckedAtEpochMillis)
        assertTrue(outcome.status.lastError?.contains("europapress: timeout") == true)
        assertTrue(outcome.status.lastError?.contains("rtve: HTTP 503") == true)
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun `all sources failing without cache returns unavailable`() = runTest {
        val store = FakeSnapshotStore()
        val primary = FakeSource(ResultSourceIds.EUROPA_PRESS) {
            SourceResult.Unavailable(ResultSourceIds.EUROPA_PRESS, "timeout")
        }
        val fallback = FakeSource(ResultSourceIds.RTVE) {
            SourceResult.Unavailable(ResultSourceIds.RTVE, "HTTP 503")
        }
        val orchestrator = orchestrator(listOf(primary, fallback), store)

        val outcome = orchestrator.check() as CheckOutcome.Unavailable

        assertNull(outcome.status.activeSourceId)
        assertTrue(outcome.status.isDegraded)
        assertFalse(outcome.status.isFinal)
        assertEquals(nowMillis, outcome.status.lastCheckedAtEpochMillis)
        assertTrue(outcome.status.lastError?.contains("europapress: timeout") == true)
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun `partial table is persisted with isFinal false`() = runTest {
        val store = FakeSnapshotStore()
        val partialPrimeros = fixture.primeros.toMutableList().also { it[12] = null }
        val primary = FakeSource(ResultSourceIds.EUROPA_PRESS) {
            SourceResult.Table(
                primeros = partialPrimeros,
                pedrea = fixture.pedrea,
                updatedAt = updatedAt,
                sourceId = ResultSourceIds.EUROPA_PRESS,
            )
        }
        val orchestrator = orchestrator(listOf(primary), store)

        val outcome = orchestrator.check() as CheckOutcome.Live

        assertFalse(outcome.snapshot.isFinal)
        assertFalse(outcome.status.isFinal)
        assertFalse(store.saved.single().isFinal)
    }

    @Test
    fun `throwing source is converted to unavailable and falls through`() = runTest {
        val store = FakeSnapshotStore()
        val primary = FakeSource(ResultSourceIds.EUROPA_PRESS) { throw IOException("boom") }
        val fallback = FakeSource(ResultSourceIds.RTVE) { fullTable(ResultSourceIds.RTVE) }
        val orchestrator = orchestrator(listOf(primary, fallback), store)

        val outcome = orchestrator.check() as CheckOutcome.Live

        assertEquals(ResultSourceIds.RTVE, outcome.snapshot.sourceId)
        assertTrue(outcome.status.isDegraded)
        assertTrue(outcome.status.lastError?.contains("europapress: boom") == true)
    }

    @Test
    fun `FallbackOrchestrator is usable through the ResultsOrchestrator interface`() = runTest {
        val store = FakeSnapshotStore()
        val primary = FakeSource(ResultSourceIds.EUROPA_PRESS) { fullTable(ResultSourceIds.EUROPA_PRESS) }
        val orchestrator: ResultsOrchestrator = orchestrator(listOf(primary), store)

        val outcome = orchestrator.check()

        assertTrue(outcome is CheckOutcome.Live)
        assertEquals(1, store.saved.size)
    }

    private fun orchestrator(
        sources: List<ResultsSource>,
        store: SnapshotStore,
    ): FallbackOrchestrator = FallbackOrchestrator(
        sources = sources,
        snapshotStore = store,
        clock = { nowMillis },
        drawYearProvider = { 2026 },
    )

    private fun fullTable(sourceId: String): SourceResult.Table = SourceResult.Table(
        primeros = fixture.primeros,
        pedrea = fixture.pedrea,
        updatedAt = updatedAt,
        sourceId = sourceId,
    )

    private fun snapshot(
        sourceId: String,
        fetchedAt: Instant = nowInstant,
    ): DrawSnapshot = fullTable(sourceId).toSnapshot(drawYear = 2026, fetchedAt = fetchedAt)

    private class FakeSnapshotStore(
        initial: DrawSnapshot? = null,
    ) : SnapshotStore {
        private var stored: DrawSnapshot? = initial
        val saved = mutableListOf<DrawSnapshot>()

        override suspend fun load(drawYear: Int): DrawSnapshot? =
            stored?.takeIf { it.drawYear == drawYear }

        override suspend fun save(snapshot: DrawSnapshot) {
            saved += snapshot
            stored = snapshot
        }

        override fun observeLatest(drawYear: Int): Flow<DrawSnapshot?> =
            flowOf(stored?.takeIf { it.drawYear == drawYear })
    }

    private class FakeSource(
        override val id: String,
        private val result: () -> SourceResult,
    ) : ResultsSource {
        var calls = 0

        override suspend fun fetch(): SourceResult {
            calls += 1
            return result()
        }
    }
}
