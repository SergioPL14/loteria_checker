package dev.sergi.loteria.data.local

import android.database.Cursor
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.sergi.loteria.data.RoomDecimoRepository
import dev.sergi.loteria.data.snapshot.DrawSnapshot
import dev.sergi.loteria.data.snapshot.RoomSnapshotStore
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LoteriaDatabaseInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun migration1To2CreatesSnapshotsAndPreservesDecimos() {
        val dbName = "migration-${UUID.randomUUID()}.db"
        context.deleteDatabase(dbName)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(1) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL(
                                "CREATE TABLE IF NOT EXISTS `decimos` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `number` TEXT NOT NULL, `amountPlayedCents` INTEGER NOT NULL, `comment` TEXT, `createdAt` INTEGER NOT NULL)",
                            )
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    },
                )
                .build(),
        )
        try {
            val db = helper.writableDatabase
            db.execSQL(
                "INSERT INTO decimos (number, amountPlayedCents, comment, createdAt) VALUES ('12345', 6000, 'suerte', 1000)",
            )

            LoteriaDatabase.MIGRATION_1_2.migrate(db)

            db.query(
                "SELECT number, amountPlayedCents, comment, createdAt FROM decimos",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("12345", cursor.getString(0))
                assertEquals(6000L, cursor.getLong(1))
                assertEquals("suerte", cursor.getString(2))
                assertEquals(1000L, cursor.getLong(3))
                assertFalse(cursor.moveToNext())
            }

            val columns = columnNames(db, "draw_snapshots")
            assertEquals(
                setOf(
                    "drawYear",
                    "primerosJson",
                    "pedreaJson",
                    "sourceId",
                    "updatedAtEpochMillis",
                    "fetchedAtEpochMillis",
                    "isFinal",
                ),
                columns,
            )
            db.execSQL(
                "INSERT INTO draw_snapshots (drawYear, primerosJson, pedreaJson, sourceId, updatedAtEpochMillis, fetchedAtEpochMillis, isFinal) VALUES (2025, '[1]', '[]', 'rtve', NULL, 1000, 0)",
            )
            db.query(
                "SELECT drawYear, sourceId, updatedAtEpochMillis FROM draw_snapshots",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(2025, cursor.getInt(0))
                assertEquals("rtve", cursor.getString(1))
                assertTrue(cursor.isNull(2))
                assertFalse(cursor.moveToNext())
            }
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun roomDatabasesStoresDecimosAndSnapshotsTogether() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, LoteriaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val decimos = RoomDecimoRepository(db.decimoDao())
            val snapshots = RoomSnapshotStore(db.drawSnapshotDao())
            val decimoId = decimos.add(
                number = "00042",
                amountPlayedCents = 4_000L,
                comment = "suerte",
                createdAt = 2_000L,
            )

            val snapshot = DrawSnapshot(
                drawYear = 2025,
                primeros = List(13) { it + 1 },
                pedrea = listOf(21, 22),
                sourceId = "rtve",
                updatedAt = null,
                fetchedAt = Instant.ofEpochSecond(1_000L),
            )
            snapshots.save(snapshot)

            assertNotNull(decimos.getById(decimoId))
            assertEquals("00042", decimos.getById(decimoId)?.number)
            assertEquals(snapshot, snapshots.load(2025))

            val updated = snapshot.copy(
                sourceId = "europapress",
                updatedAt = Instant.ofEpochSecond(900L),
                pedrea = listOf(21, 22, 23),
            )
            snapshots.save(updated)
            assertEquals(updated, snapshots.load(2025))
        } finally {
            db.close()
        }
    }

    private fun columnNames(db: SupportSQLiteDatabase, table: String): Set<String> {
        val names = linkedSetOf<String>()
        db.query("PRAGMA table_info(`$table`)").use { cursor: Cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) {
                names += cursor.getString(nameIndex)
            }
        }
        return names
    }
}
