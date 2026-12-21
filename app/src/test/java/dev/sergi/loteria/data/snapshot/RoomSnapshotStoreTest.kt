package dev.sergi.loteria.data.snapshot

import dev.sergi.loteria.data.local.DrawSnapshotDao
import dev.sergi.loteria.data.local.DrawSnapshotEntity
import dev.sergi.loteria.domain.Fixture2025
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomSnapshotStoreTest {
    private val fixture = Fixture2025.data
    private val dao = FakeDrawSnapshotDao()
    private val store = RoomSnapshotStore(dao)

    @Test
    fun `saves and loads a full snapshot`() = runTest {
        val snapshot = buildSnapshot(
            sourceId = "europapress",
            updatedAt = Instant.parse("2025-12-22T09:20:30Z"),
        )

        store.save(snapshot)

        assertEquals(snapshot, store.load(2025))
        val entity = dao.rows.getValue(2025)
        assertEquals("europapress", entity.sourceId)
        assertEquals(Instant.parse("2025-12-22T09:20:30Z").toEpochMilli(), entity.updatedAtEpochMillis)
        assertTrue(entity.isFinal)
    }

    @Test
    fun `null upstream timestamp round trips for RTVE snapshots`() = runTest {
        val snapshot = buildSnapshot(sourceId = "rtve", updatedAt = null)

        store.save(snapshot)

        val loaded = store.load(2025)!!
        assertNull(loaded.updatedAt)
        assertNull(dao.rows.getValue(2025).updatedAtEpochMillis)
        assertEquals(snapshot, loaded)
    }

    @Test
    fun `partial snapshot preserves null slots and non-final flag`() = runTest {
        val snapshot = buildSnapshot(
            sourceId = "europapress",
            updatedAt = null,
            primeros = fixture.primeros.toMutableList().also {
                it[0] = null
                it[12] = 12345
            },
        )
        assertFalse(snapshot.isFinal)

        store.save(snapshot)

        val loaded = store.load(2025)!!
        assertEquals(snapshot, loaded)
        assertNull(loaded.primeros[0])
        assertEquals(12345, loaded.primeros[12])
        assertFalse(loaded.isFinal)
        assertFalse(dao.rows.getValue(2025).isFinal)
    }

    @Test
    fun `snapshots are isolated by draw year and replaced on conflict`() = runTest {
        val first = buildSnapshot(
            drawYear = 2025,
            sourceId = "europapress",
            updatedAt = Instant.parse("2025-12-22T09:20:30Z"),
        )
        val second = buildSnapshot(
            drawYear = 2026,
            sourceId = "rtve",
            updatedAt = null,
        )
        store.save(first)
        store.save(second)

        assertEquals(first, store.load(2025))
        assertEquals(second, store.load(2026))
        assertNull(store.load(2024))

        val replacement = first.copy(sourceId = "rtve", fetchedAt = first.fetchedAt.plusSeconds(60))
        store.save(replacement)
        assertEquals(replacement, store.load(2025))
        assertEquals(2, dao.rows.size)
    }

    @Test
    fun `corrupt or invalid stored rows are treated as absent`() = runTest {
        dao.rows[2025] = DrawSnapshotEntity(
            drawYear = 2025,
            primerosJson = "not-json",
            pedreaJson = "[]",
            sourceId = "europapress",
            updatedAtEpochMillis = null,
            fetchedAtEpochMillis = 1_000L,
            isFinal = false,
        )
        assertNull(store.load(2025))

        dao.rows[2026] = DrawSnapshotEntity(
            drawYear = 2026,
            primerosJson = "[1,2,3]",
            pedreaJson = "[1]",
            sourceId = "europapress",
            updatedAtEpochMillis = null,
            fetchedAtEpochMillis = 1_000L,
            isFinal = false,
        )
        assertNull(store.load(2026))

        dao.rows[2027] = DrawSnapshotEntity(
            drawYear = 2027,
            primerosJson = "[]",
            pedreaJson = "[2,1]",
            sourceId = "europapress",
            updatedAtEpochMillis = null,
            fetchedAtEpochMillis = 1_000L,
            isFinal = false,
        )
        assertNull(store.load(2027))
    }

    @Test
    fun `observeLatest emits null when no snapshot is stored`() = runTest {
        val emissions = mutableListOf<DrawSnapshot?>()

        backgroundScope.launch { store.observeLatest(2026).collect { emissions += it } }
        runCurrent()

        assertEquals(listOf<DrawSnapshot?>(null), emissions)
    }

    @Test
    fun `observeLatest emits the stored snapshot and later replacements`() = runTest {
        val first = buildSnapshot(
            drawYear = 2026,
            sourceId = "europapress",
            updatedAt = Instant.parse("2025-12-22T09:20:30Z"),
        )
        val replacement = first.copy(
            sourceId = "rtve",
            fetchedAt = first.fetchedAt.plusSeconds(60),
        )
        val emissions = mutableListOf<DrawSnapshot?>()

        backgroundScope.launch { store.observeLatest(2026).collect { emissions += it } }
        runCurrent()
        store.save(first)
        runCurrent()
        store.save(replacement)
        runCurrent()

        assertEquals(listOf(null, first, replacement), emissions)
    }

    @Test
    fun `observeLatest isolates draw years`() = runTest {
        val snapshot2025 = buildSnapshot(
            drawYear = 2025,
            sourceId = "europapress",
            updatedAt = null,
        )
        val snapshot2026 = buildSnapshot(
            drawYear = 2026,
            sourceId = "rtve",
            updatedAt = null,
        )
        val emissions2026 = mutableListOf<DrawSnapshot?>()
        val emissions2024 = mutableListOf<DrawSnapshot?>()

        backgroundScope.launch { store.observeLatest(2026).collect { emissions2026 += it } }
        backgroundScope.launch { store.observeLatest(2024).collect { emissions2024 += it } }
        runCurrent()
        store.save(snapshot2025)
        store.save(snapshot2026)
        runCurrent()

        assertEquals(listOf(null, snapshot2026), emissions2026)
        assertEquals(listOf<DrawSnapshot?>(null), emissions2024)
    }

    @Test
    fun `observeLatest emits null for a corrupt stored row`() = runTest {
        dao.upsert(
            DrawSnapshotEntity(
                drawYear = 2025,
                primerosJson = "not-json",
                pedreaJson = "[]",
                sourceId = "europapress",
                updatedAtEpochMillis = null,
                fetchedAtEpochMillis = 1_000L,
                isFinal = false,
            ),
        )
        val emissions = mutableListOf<DrawSnapshot?>()

        backgroundScope.launch { store.observeLatest(2025).collect { emissions += it } }
        runCurrent()

        assertEquals(listOf<DrawSnapshot?>(null), emissions)
    }

    private fun buildSnapshot(
        drawYear: Int = 2025,
        sourceId: String,
        updatedAt: Instant?,
        primeros: List<Int?> = fixture.primeros,
    ): DrawSnapshot = DrawSnapshot(
        drawYear = drawYear,
        primeros = primeros,
        pedrea = fixture.pedrea,
        sourceId = sourceId,
        updatedAt = updatedAt,
        fetchedAt = Instant.parse("2026-12-22T10:00:00Z"),
    )

    private class FakeDrawSnapshotDao : DrawSnapshotDao {
        val rows = linkedMapOf<Int, DrawSnapshotEntity>()
        private val observed = mutableMapOf<Int, MutableStateFlow<DrawSnapshotEntity?>>()

        override suspend fun load(drawYear: Int): DrawSnapshotEntity? = rows[drawYear]

        override fun observe(drawYear: Int): Flow<DrawSnapshotEntity?> = flowFor(drawYear)

        override suspend fun upsert(entity: DrawSnapshotEntity) {
            rows[entity.drawYear] = entity
            flowFor(entity.drawYear).value = entity
        }

        private fun flowFor(drawYear: Int): MutableStateFlow<DrawSnapshotEntity?> =
            observed.getOrPut(drawYear) { MutableStateFlow(rows[drawYear]) }
    }
}
