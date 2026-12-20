package dev.sergi.loteria.data

import dev.sergi.loteria.data.model.Decimo
import kotlinx.coroutines.flow.Flow

/** Persistence boundary for the user's saved decimos. */
interface DecimoRepository {
    /** All saved decimos, newest first. */
    fun observeAll(): Flow<List<Decimo>>

    suspend fun getById(id: Long): Decimo?

    suspend fun add(
        number: String,
        amountPlayedCents: Long,
        comment: String?,
        createdAt: Long,
    ): Long

    suspend fun update(decimo: Decimo)

    suspend fun delete(id: Long)
}
