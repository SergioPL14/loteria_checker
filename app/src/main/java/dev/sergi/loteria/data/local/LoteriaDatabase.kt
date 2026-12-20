package dev.sergi.loteria.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [DecimoEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class LoteriaDatabase : RoomDatabase() {
    abstract fun decimoDao(): DecimoDao

    companion object {
        const val DATABASE_NAME = "loteria.db"

        fun create(context: Context): LoteriaDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                LoteriaDatabase::class.java,
                DATABASE_NAME,
            )
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
