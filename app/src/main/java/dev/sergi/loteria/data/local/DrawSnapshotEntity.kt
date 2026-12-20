package dev.sergi.loteria.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import dev.sergi.loteria.data.snapshot.DrawSnapshot
import java.time.Instant
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Room row holding the last successful results table for one draw year. */
@Entity(tableName = "draw_snapshots")
data class DrawSnapshotEntity(
    @PrimaryKey val drawYear: Int,
    val primerosJson: String,
    val pedreaJson: String,
    val sourceId: String,
    val updatedAtEpochMillis: Long?,
    val fetchedAtEpochMillis: Long,
    val isFinal: Boolean,
)

internal object SnapshotJson {
    private val json = Json { ignoreUnknownKeys = true }
    private val primerosSerializer = ListSerializer(Int.serializer().nullable)
    private val pedreaSerializer = ListSerializer(Int.serializer())

    fun encodePrimeros(primeros: List<Int?>): String = json.encodeToString(primerosSerializer, primeros)

    fun encodePedrea(pedrea: List<Int>): String = json.encodeToString(pedreaSerializer, pedrea)

    fun decodePrimeros(value: String): List<Int?> = json.decodeFromString(primerosSerializer, value)

    fun decodePedrea(value: String): List<Int> = json.decodeFromString(pedreaSerializer, value)
}

internal fun DrawSnapshot.toEntity(): DrawSnapshotEntity = DrawSnapshotEntity(
    drawYear = drawYear,
    primerosJson = SnapshotJson.encodePrimeros(primeros),
    pedreaJson = SnapshotJson.encodePedrea(pedrea),
    sourceId = sourceId,
    updatedAtEpochMillis = updatedAt?.toEpochMilli(),
    fetchedAtEpochMillis = fetchedAt.toEpochMilli(),
    isFinal = isFinal,
)

internal fun DrawSnapshotEntity.toDomain(): DrawSnapshot? = try {
    DrawSnapshot(
        drawYear = drawYear,
        primeros = SnapshotJson.decodePrimeros(primerosJson),
        pedrea = SnapshotJson.decodePedrea(pedreaJson),
        sourceId = sourceId,
        updatedAt = updatedAtEpochMillis?.let(Instant::ofEpochMilli),
        fetchedAt = Instant.ofEpochMilli(fetchedAtEpochMillis),
    )
} catch (_: SerializationException) {
    null
} catch (_: IllegalArgumentException) {
    null
}
