package dev.sergi.loteria.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DecimoDao {
    @Query("SELECT * FROM decimos ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<DecimoEntity>>

    @Query("SELECT * FROM decimos WHERE id = :id")
    suspend fun getById(id: Long): DecimoEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: DecimoEntity): Long

    @Update
    suspend fun update(entity: DecimoEntity)

    @Delete
    suspend fun delete(entity: DecimoEntity)
}
