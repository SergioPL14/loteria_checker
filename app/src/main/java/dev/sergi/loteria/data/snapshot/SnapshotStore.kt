package dev.sergi.loteria.data.snapshot

import kotlinx.coroutines.flow.Flow

/** Persistence boundary for the last successful table of each draw year. */
interface SnapshotStore {
    suspend fun load(drawYear: Int): DrawSnapshot?

    suspend fun save(snapshot: DrawSnapshot)

    /** Emits the stored snapshot for [drawYear], or `null` when absent/corrupt. */
    fun observeLatest(drawYear: Int): Flow<DrawSnapshot?>
}
