package dev.sergi.loteria

import android.content.Context
import dev.sergi.loteria.data.DecimoRepository
import dev.sergi.loteria.data.RoomDecimoRepository
import dev.sergi.loteria.data.local.LoteriaDatabase

/**
 * Manual dependency container for the MVP.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val clock: () -> Long = { System.currentTimeMillis() }

    private val database: LoteriaDatabase by lazy { LoteriaDatabase.create(appContext) }

    val decimoRepository: DecimoRepository by lazy {
        RoomDecimoRepository(database.decimoDao())
    }
}
