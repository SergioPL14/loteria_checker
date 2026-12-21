package dev.sergi.loteria.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DrawSnapshotDao {
    @Query("SELECT * FROM draw_snapshots WHERE drawYear = :drawYear")
    suspend fun load(drawYear: Int): DrawSnapshotEntity?

    @Query("SELECT * FROM draw_snapshots WHERE drawYear = :drawYear")
    fun observe(drawYear: Int): Flow<DrawSnapshotEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DrawSnapshotEntity)
}
