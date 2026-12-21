package dev.sergi.loteria.ui.decimos

import dev.sergi.loteria.data.DecimoRepository
import dev.sergi.loteria.data.model.Decimo
import dev.sergi.loteria.data.snapshot.DrawSnapshot
import dev.sergi.loteria.data.snapshot.SnapshotStore
import dev.sergi.loteria.data.source.CheckOutcome
import dev.sergi.loteria.data.source.ResultSourceIds
import dev.sergi.loteria.data.source.ResultsOrchestrator
import dev.sergi.loteria.data.source.SourceStatus
import dev.sergi.loteria.domain.Category
import dev.sergi.loteria.domain.Fixture2025
import dev.sergi.loteria.testutil.MainDispatcherRule
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DecimosViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val fixture = Fixture2025.data
    private val fetchedAt = Instant.parse("2026-12-22T10:00:00Z")
    private val updatedAt = Instant.parse("2025-12-22T09:20:30Z")

    @Test
    fun `observes the configured draw year`() = runTest(mainDispatcherRule.dispatcher) {
        val snapshotStore = FakeSnapshotStore()
        val orchestrator = FakeOrchestrator { error("unexpected check()") }

        createViewModel(
            snapshotStore = snapshotStore,
            orchestrator = orchestrator,
            drawYear = 2026,
        )

        assertEquals(listOf(2026), snapshotStore.requestedYears)
        assertEquals(0, orchestrator.calls)
    }

    @Test
    fun `no snapshot yields pending status and zero won total`() =
        runTest(mainDispatcherRule.dispatcher) {
            val repository = FakeDecimoRepository(
                initial = listOf(
                    decimo(1L, "00001", amountPlayedCents = 1_000L),
                    decimo(2L, "79432", amountPlayedCents = 2_000L),
                ),
            )

            val state = createViewModel(repository = repository).uiState.value

            assertFalse(state.isLoading)
            assertFalse(state.isRefreshing)
            assertFalse(state.hasResults)
            assertEquals(DrawStatus.Pending, state.drawStatus)
            assertNull(state.statusMessage)
            assertNull(state.lastUpdateMillis)
            assertEquals(3_000L, state.totalPlayedCents)
            assertEquals(0L, state.totalWonCents)
            assertTrue(state.decimos.all { it.awards.isEmpty() && it.totalWonCents == 0L })
        }

    @Test
    fun `final snapshot yields finished status and fixture awards`() =
        runTest(mainDispatcherRule.dispatcher) {
            val decimos = fixture.expected.mapIndexed { index, case ->
                decimo(
                    id = index.toLong() + 1L,
                    number = case.number.toString().padStart(5, '0'),
                    amountPlayedCents = fixture.expectedPlayedCents,
                )
            }
            val snapshot = finalSnapshot()

            val state = createViewModel(
                repository = FakeDecimoRepository(decimos),
                snapshotStore = FakeSnapshotStore(snapshot),
            ).uiState.value

            assertTrue(state.hasResults)
            assertEquals(DrawStatus.Finished, state.drawStatus)
            assertEquals(fetchedAt.toEpochMilli(), state.lastUpdateMillis)
            assertNull(state.statusMessage)
            assertEquals(decimos.size, state.decimos.size)
            assertEquals(fixture.expectedPlayedCents * decimos.size, state.totalPlayedCents)
            assertEquals(fixture.expected.sumOf { it.totalPerDecimoCents }, state.totalWonCents)

            state.decimos.forEachIndexed { index, item ->
                val expectedCase = fixture.expected[index]
                assertEquals(expectedCase.number, item.decimo.numberAsInt)
                assertEquals(
                    expectedCase.awards.map { it.category to it.perDecimoCents },
                    item.awards.map { it.category to it.scaledCents.cents },
                )
                assertEquals(expectedCase.totalPerDecimoCents, item.totalWonCents)
            }
        }

    @Test
    fun `partial snapshot yields in-game status and still evaluates awards`() =
        runTest(mainDispatcherRule.dispatcher) {
            val gordo = fixture.primeros[0]!!
            val primeros = List(13) { index -> if (index == 0) gordo else null }
            val snapshot = snapshot(primeros = primeros, pedrea = emptyList())
            val repository = FakeDecimoRepository(
                initial = listOf(decimo(1L, gordo.toString().padStart(5, '0'))),
            )

            val state = createViewModel(
                repository = repository,
                snapshotStore = FakeSnapshotStore(snapshot),
            ).uiState.value

            assertTrue(state.hasResults)
            assertEquals(DrawStatus.InGame, state.drawStatus)
            assertEquals(fetchedAt.toEpochMilli(), state.lastUpdateMillis)
            val item = state.decimos.single()
            val expectedGordo = fixture.expected.single { it.number == gordo }
            assertEquals(listOf(Category.GORDO), item.awards.map { it.category })
            assertEquals(
                expectedGordo.awards.single().perDecimoCents,
                item.awards.single().scaledCents.cents,
            )
            assertEquals(expectedGordo.totalPerDecimoCents, item.totalWonCents)
            assertEquals(expectedGordo.totalPerDecimoCents, state.totalWonCents)
        }

    @Test
    fun `zero played amount drops zero scaled awards`() =
        runTest(mainDispatcherRule.dispatcher) {
            val snapshot = finalSnapshot(gordo = 12345)
            val repository = FakeDecimoRepository(
                initial = listOf(decimo(1L, "12345", amountPlayedCents = 0L)),
            )

            val state = createViewModel(
                repository = repository,
                snapshotStore = FakeSnapshotStore(snapshot),
            ).uiState.value

            assertTrue(state.hasResults)
            assertEquals(DrawStatus.Finished, state.drawStatus)
            val item = state.decimos.single()
            assertTrue(item.awards.isEmpty())
            assertEquals(0L, item.totalWonCents)
            assertEquals(0L, state.totalWonCents)
        }

    @Test
    fun `decimo without awards keeps hasResults true and no award lines`() =
        runTest(mainDispatcherRule.dispatcher) {
            val snapshot = snapshot(
                primeros = List(13) { index -> if (index == 0) 12345 else null },
                pedrea = emptyList(),
            )
            val repository = FakeDecimoRepository(
                initial = listOf(decimo(1L, "00001")),
            )

            val state = createViewModel(
                repository = repository,
                snapshotStore = FakeSnapshotStore(snapshot),
            ).uiState.value

            assertTrue(state.hasResults)
            val item = state.decimos.single()
            assertTrue(item.awards.isEmpty())
            assertEquals(0L, item.totalWonCents)
            assertEquals(0L, state.totalWonCents)
        }

    @Test
    fun `refresh calls check once and clears isRefreshing`() =
        runTest(mainDispatcherRule.dispatcher) {
            val gate = CompletableDeferred<CheckOutcome>()
            val orchestrator = FakeOrchestrator { gate.await() }
            val viewModel = createViewModel(orchestrator = orchestrator)

            viewModel.refreshResults()
            advanceUntilIdle()

            assertEquals(1, orchestrator.calls)
            assertTrue(viewModel.uiState.value.isRefreshing)

            gate.complete(
                CheckOutcome.NotStarted(
                    sourceId = ResultSourceIds.EUROPA_PRESS,
                    status = SourceStatus(),
                ),
            )
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isRefreshing)
            assertEquals(DrawStatus.NotStarted, viewModel.uiState.value.drawStatus)
        }

    @Test
    fun `second refresh while running is ignored`() =
        runTest(mainDispatcherRule.dispatcher) {
            val gate = CompletableDeferred<CheckOutcome>()
            val orchestrator = FakeOrchestrator { gate.await() }
            val viewModel = createViewModel(orchestrator = orchestrator)

            viewModel.refreshResults()
            viewModel.refreshResults()
            advanceUntilIdle()

            assertEquals(1, orchestrator.calls)
            assertTrue(viewModel.uiState.value.isRefreshing)

            gate.complete(
                CheckOutcome.NotStarted(
                    sourceId = ResultSourceIds.EUROPA_PRESS,
                    status = SourceStatus(),
                ),
            )
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isRefreshing)
            assertEquals(1, orchestrator.calls)
        }

    @Test
    fun `not started outcome yields not started without snapshot`() =
        runTest(mainDispatcherRule.dispatcher) {
            val orchestrator = FakeOrchestrator {
                CheckOutcome.NotStarted(
                    sourceId = ResultSourceIds.EUROPA_PRESS,
                    status = SourceStatus(),
                )
            }
            val viewModel = createViewModel(orchestrator = orchestrator)

            viewModel.refreshResults()
            advanceUntilIdle()
            val state = viewModel.uiState.value

            assertEquals(DrawStatus.NotStarted, state.drawStatus)
            assertNull(state.statusMessage)
            assertFalse(state.hasResults)
            assertFalse(state.isRefreshing)
        }

    @Test
    fun `unavailable outcome yields offline and hides source error`() =
        runTest(mainDispatcherRule.dispatcher) {
            val orchestrator = FakeOrchestrator {
                CheckOutcome.Unavailable(
                    SourceStatus(lastError = "europapress: HTTP 500"),
                )
            }
            val viewModel = createViewModel(orchestrator = orchestrator)

            viewModel.refreshResults()
            advanceUntilIdle()
            val state = viewModel.uiState.value

            assertEquals(DrawStatus.Offline, state.drawStatus)
            assertNull(state.statusMessage)
            assertNull(state.errorMessage)
            assertFalse(state.toString().contains("HTTP 500"))
            assertFalse(state.isRefreshing)
        }

    @Test
    fun `thrown exception yields error status without snapshot`() =
        runTest(mainDispatcherRule.dispatcher) {
            val orchestrator = FakeOrchestrator { throw IOException("boom") }
            val viewModel = createViewModel(orchestrator = orchestrator)

            viewModel.refreshResults()
            advanceUntilIdle()
            val state = viewModel.uiState.value

            assertEquals(DrawStatus.Error(CHECK_ERROR_MESSAGE), state.drawStatus)
            assertEquals(CHECK_ERROR_MESSAGE, state.statusMessage)
            assertFalse(state.isRefreshing)
            assertFalse(state.toString().contains("boom"))
        }

    @Test
    fun `thrown exception keeps cached results with stale warning`() =
        runTest(mainDispatcherRule.dispatcher) {
            val gordo = fixture.primeros[0]!!
            val repository = FakeDecimoRepository(
                initial = listOf(
                    decimo(
                        id = 1L,
                        number = gordo.toString().padStart(5, '0'),
                        amountPlayedCents = fixture.expectedPlayedCents,
                    ),
                ),
            )
            val snapshot = finalSnapshot()
            val expectedGordo = fixture.expected.single { it.number == gordo }
            val orchestrator = FakeOrchestrator { throw IOException("boom") }
            val viewModel = createViewModel(
                repository = repository,
                snapshotStore = FakeSnapshotStore(snapshot),
                orchestrator = orchestrator,
            )
            val before = viewModel.uiState.value
            assertEquals(expectedGordo.totalPerDecimoCents, before.totalWonCents)
            assertTrue(before.decimos.single().awards.isNotEmpty())

            viewModel.refreshResults()
            advanceUntilIdle()
            val state = viewModel.uiState.value

            assertEquals(DrawStatus.Finished, state.drawStatus)
            assertEquals(STALE_RESULTS_WARNING, state.statusMessage)
            assertTrue(state.hasResults)
            assertEquals(before.decimos, state.decimos)
            assertEquals(before.totalWonCents, state.totalWonCents)
            assertFalse(state.isRefreshing)
        }

    @Test
    fun `stale outcome keeps cached results with stale warning`() =
        runTest(mainDispatcherRule.dispatcher) {
            val gordo = fixture.primeros[0]!!
            val repository = FakeDecimoRepository(
                initial = listOf(
                    decimo(
                        id = 1L,
                        number = gordo.toString().padStart(5, '0'),
                        amountPlayedCents = fixture.expectedPlayedCents,
                    ),
                ),
            )
            val snapshot = finalSnapshot()
            val orchestrator = FakeOrchestrator {
                CheckOutcome.Stale(snapshot, SourceStatus(isDegraded = true))
            }
            val viewModel = createViewModel(
                repository = repository,
                snapshotStore = FakeSnapshotStore(snapshot),
                orchestrator = orchestrator,
            )
            val before = viewModel.uiState.value

            viewModel.refreshResults()
            advanceUntilIdle()
            val state = viewModel.uiState.value

            assertEquals(DrawStatus.Finished, state.drawStatus)
            assertEquals(STALE_RESULTS_WARNING, state.statusMessage)
            assertEquals(before.decimos, state.decimos)
            assertEquals(before.totalWonCents, state.totalWonCents)
            assertFalse(state.isRefreshing)
        }

    @Test
    fun `degraded live outcome sets degraded warning`() =
        runTest(mainDispatcherRule.dispatcher) {
            val snapshot = finalSnapshot()
            val orchestrator = FakeOrchestrator {
                CheckOutcome.Live(snapshot, SourceStatus(isDegraded = true))
            }
            val viewModel = createViewModel(
                snapshotStore = FakeSnapshotStore(snapshot),
                orchestrator = orchestrator,
            )

            viewModel.refreshResults()
            advanceUntilIdle()
            val state = viewModel.uiState.value

            assertEquals(DrawStatus.Finished, state.drawStatus)
            assertEquals(DEGRADED_SOURCES_WARNING, state.statusMessage)
            assertTrue(state.hasResults)
        }

    @Test
    fun `clean live outcome clears a previous warning`() =
        runTest(mainDispatcherRule.dispatcher) {
            val snapshot = finalSnapshot()
            var nextOutcome: CheckOutcome =
                CheckOutcome.Stale(snapshot, SourceStatus(isDegraded = true))
            val orchestrator = FakeOrchestrator { nextOutcome }
            val viewModel = createViewModel(
                snapshotStore = FakeSnapshotStore(snapshot),
                orchestrator = orchestrator,
            )

            viewModel.refreshResults()
            advanceUntilIdle()
            assertEquals(STALE_RESULTS_WARNING, viewModel.uiState.value.statusMessage)

            nextOutcome = CheckOutcome.Live(snapshot, SourceStatus(isDegraded = false))
            viewModel.refreshResults()
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.statusMessage)

            nextOutcome = CheckOutcome.Unchanged(snapshot, SourceStatus(isDegraded = true))
            viewModel.refreshResults()
            advanceUntilIdle()
            assertEquals(DEGRADED_SOURCES_WARNING, viewModel.uiState.value.statusMessage)

            nextOutcome = CheckOutcome.Unchanged(snapshot, SourceStatus(isDegraded = false))
            viewModel.refreshResults()
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.statusMessage)
            assertFalse(viewModel.uiState.value.isRefreshing)
        }

    @Test
    fun `delete failure keeps the existing error message`() =
        runTest(mainDispatcherRule.dispatcher) {
            val repository = FakeDecimoRepository(
                initial = listOf(decimo(1L, "00001")),
                deleteFailure = IOException("delete failed"),
            )
            val viewModel = createViewModel(repository = repository)

            viewModel.deleteDecimo(1L)
            advanceUntilIdle()
            assertEquals(
                "No se pudo eliminar el décimo. Inténtalo de nuevo.",
                viewModel.uiState.value.errorMessage,
            )

            viewModel.clearError()
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.errorMessage)
        }

    @Test
    fun `repository failure yields the load error state`() =
        runTest(mainDispatcherRule.dispatcher) {
            val repository = FakeDecimoRepository(observeFailure = IOException("db"))

            val state = createViewModel(repository = repository).uiState.value

            assertFalse(state.isLoading)
            assertEquals("No se pudieron cargar los décimos.", state.errorMessage)
        }

    private fun TestScope.createViewModel(
        repository: FakeDecimoRepository = FakeDecimoRepository(),
        snapshotStore: FakeSnapshotStore = FakeSnapshotStore(),
        orchestrator: ResultsOrchestrator = FakeOrchestrator { error("unexpected check()") },
        drawYear: Int = 2026,
    ): DecimosViewModel {
        val viewModel = DecimosViewModel(
            repository = repository,
            snapshotStore = snapshotStore,
            orchestrator = orchestrator,
            drawYear = drawYear,
        )
        backgroundScope.launch(mainDispatcherRule.dispatcher) { viewModel.uiState.collect() }
        advanceUntilIdle()
        return viewModel
    }

    private fun decimo(
        id: Long,
        number: String,
        amountPlayedCents: Long = 2_000L,
        comment: String? = null,
    ): Decimo = Decimo(
        id = id,
        number = number,
        amountPlayedCents = amountPlayedCents,
        comment = comment,
        createdAt = 0L,
    )

    private fun finalSnapshot(
        gordo: Int? = null,
        drawYear: Int = 2026,
    ): DrawSnapshot = DrawSnapshot(
        drawYear = drawYear,
        primeros = if (gordo == null) {
            fixture.primeros
        } else {
            fixture.primeros.toMutableList().also { it[0] = gordo }
        },
        pedrea = fixture.pedrea,
        sourceId = ResultSourceIds.EUROPA_PRESS,
        updatedAt = updatedAt,
        fetchedAt = fetchedAt,
    )

    private fun snapshot(
        primeros: List<Int?>,
        pedrea: List<Int>,
        drawYear: Int = 2026,
    ): DrawSnapshot = DrawSnapshot(
        drawYear = drawYear,
        primeros = primeros,
        pedrea = pedrea,
        sourceId = ResultSourceIds.EUROPA_PRESS,
        updatedAt = updatedAt,
        fetchedAt = fetchedAt,
    )

    private class FakeDecimoRepository(
        initial: List<Decimo> = emptyList(),
        private val deleteFailure: Throwable? = null,
        private val observeFailure: Throwable? = null,
    ) : DecimoRepository {
        val decimos = MutableStateFlow(initial)

        override fun observeAll(): Flow<List<Decimo>> =
            if (observeFailure == null) decimos else flow { throw observeFailure }

        override suspend fun getById(id: Long): Decimo? =
            decimos.value.firstOrNull { it.id == id }

        override suspend fun add(
            number: String,
            amountPlayedCents: Long,
            comment: String?,
            createdAt: Long,
        ): Long = error("unused in DecimosViewModelTest")

        override suspend fun update(decimo: Decimo) = error("unused in DecimosViewModelTest")

        override suspend fun delete(id: Long) {
            deleteFailure?.let { throw it }
            decimos.update { list -> list.filterNot { it.id == id } }
        }
    }

    private class FakeSnapshotStore(
        initial: DrawSnapshot? = null,
    ) : SnapshotStore {
        val snapshot = MutableStateFlow(initial)
        val requestedYears = mutableListOf<Int>()

        override suspend fun load(drawYear: Int): DrawSnapshot? =
            snapshot.value?.takeIf { it.drawYear == drawYear }

        override suspend fun save(snapshot: DrawSnapshot) {
            this.snapshot.value = snapshot
        }

        override fun observeLatest(drawYear: Int): Flow<DrawSnapshot?> {
            requestedYears += drawYear
            return snapshot
        }
    }

    private class FakeOrchestrator(
        private val behavior: suspend () -> CheckOutcome,
    ) : ResultsOrchestrator {
        var calls = 0
            private set

        override suspend fun check(): CheckOutcome {
            calls += 1
            return behavior()
        }
    }
}
