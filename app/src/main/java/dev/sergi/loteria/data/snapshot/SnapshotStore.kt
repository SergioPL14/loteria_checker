package dev.sergi.loteria.data.snapshot

/** Persistence boundary for the last successful table of each draw year. */
interface SnapshotStore {
    suspend fun load(drawYear: Int): DrawSnapshot?

    suspend fun save(snapshot: DrawSnapshot)
}
