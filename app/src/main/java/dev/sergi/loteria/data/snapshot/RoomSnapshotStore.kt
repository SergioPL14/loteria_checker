package dev.sergi.loteria.data.snapshot

import dev.sergi.loteria.data.local.DrawSnapshotDao
import dev.sergi.loteria.data.local.toDomain
import dev.sergi.loteria.data.local.toEntity

/** Room-backed [SnapshotStore]. */
class RoomSnapshotStore(
    private val dao: DrawSnapshotDao,
) : SnapshotStore {
    override suspend fun load(drawYear: Int): DrawSnapshot? = dao.load(drawYear)?.toDomain()

    override suspend fun save(snapshot: DrawSnapshot) {
        dao.upsert(snapshot.toEntity())
    }
}
