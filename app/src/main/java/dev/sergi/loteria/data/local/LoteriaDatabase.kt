package dev.sergi.loteria.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [DecimoEntity::class, DrawSnapshotEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class LoteriaDatabase : RoomDatabase() {
    abstract fun decimoDao(): DecimoDao

    abstract fun drawSnapshotDao(): DrawSnapshotDao

    companion object {
        const val DATABASE_NAME = "loteria.db"

        /**
         * Adds persisted results snapshots without dropping the existing saved
         * decimos. The SQL deliberately matches Room's generated schema for
         * [DrawSnapshotEntity].
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `draw_snapshots` (
                        `drawYear` INTEGER NOT NULL,
                        `primerosJson` TEXT NOT NULL,
                        `pedreaJson` TEXT NOT NULL,
                        `sourceId` TEXT NOT NULL,
                        `updatedAtEpochMillis` INTEGER,
                        `fetchedAtEpochMillis` INTEGER NOT NULL,
                        `isFinal` INTEGER NOT NULL,
                        PRIMARY KEY(`drawYear`)
                    )
                    """.trimIndent(),
                )
            }
        }

        fun create(context: Context): LoteriaDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                LoteriaDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
