package dev.sergi.loteria.data

import dev.sergi.loteria.data.local.DecimoDao
import dev.sergi.loteria.data.local.DecimoEntity
import dev.sergi.loteria.data.local.toDomain
import dev.sergi.loteria.data.local.toEntity
import dev.sergi.loteria.data.model.Decimo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Room-backed implementation of [DecimoRepository]. */
class RoomDecimoRepository(
    private val dao: DecimoDao,
) : DecimoRepository {
    override fun observeAll(): Flow<List<Decimo>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun getById(id: Long): Decimo? = dao.getById(id)?.toDomain()

    override suspend fun add(
        number: String,
        amountPlayedCents: Long,
        comment: String?,
        createdAt: Long,
    ): Long {
        // Build the domain value first so every invariant is checked before inserting.
        Decimo(
            id = 0L,
            number = number,
            amountPlayedCents = amountPlayedCents,
            comment = comment,
            createdAt = createdAt,
        )
        return dao.insert(
            DecimoEntity(
                number = number,
                amountPlayedCents = amountPlayedCents,
                comment = comment,
                createdAt = createdAt,
            ),
        )
    }

    override suspend fun update(decimo: Decimo) {
        dao.update(decimo.toEntity())
    }

    override suspend fun delete(id: Long) {
        val row = dao.getById(id) ?: return
        dao.delete(row)
    }
}
