package dev.sergi.loteria.data.source

/**
 * Runs one results check across the configured sources and persists a
 * trustworthy table through the snapshot store.
 */
interface ResultsOrchestrator {
    suspend fun check(): CheckOutcome
}
