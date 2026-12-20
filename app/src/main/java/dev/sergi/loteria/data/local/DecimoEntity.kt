package dev.sergi.loteria.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import dev.sergi.loteria.data.model.Decimo

/** Room row for one saved decimo. */
@Entity(tableName = "decimos")
data class DecimoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val number: String,
    val amountPlayedCents: Long = Decimo.DEFAULT_AMOUNT_CENTS,
    val comment: String? = null,
    val createdAt: Long,
)

fun DecimoEntity.toDomain(): Decimo = Decimo(
    id = id,
    number = number,
    amountPlayedCents = amountPlayedCents,
    comment = comment,
    createdAt = createdAt,
)

fun Decimo.toEntity(): DecimoEntity = DecimoEntity(
    id = id,
    number = number,
    amountPlayedCents = amountPlayedCents,
    comment = comment,
    createdAt = createdAt,
)
