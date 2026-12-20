package dev.sergi.loteria

import android.content.Context
import dev.sergi.loteria.data.DecimoRepository
import dev.sergi.loteria.data.RoomDecimoRepository
import dev.sergi.loteria.data.local.LoteriaDatabase
import dev.sergi.loteria.notifications.AndroidNotificationSink
import dev.sergi.loteria.notifications.InMemoryNotificationDedupe
import dev.sergi.loteria.notifications.MajorNotifier
import dev.sergi.loteria.notifications.NotificationDedupe
import dev.sergi.loteria.notifications.NotificationSink
import dev.sergi.loteria.notifications.PrizeNotifier
import dev.sergi.loteria.notifications.SpanishMajorNotifier
import dev.sergi.loteria.notifications.SpanishPrizeNotifier
import dev.sergi.loteria.notifications.SpanishStatusNotifier
import dev.sergi.loteria.notifications.StatusNotifier
import dev.sergi.loteria.simulation.Fixture2025Loader
import dev.sergi.loteria.simulation.SimulationEngine
import dev.sergi.loteria.simulation.SimulationFixture
import java.util.UUID

/**
 * Manual dependency container for the MVP.
 *
 * Exposes the repository, fixture, dedupe and simulation engine so the UI and
 * later live-monitoring work can reuse the same notification path and scoped
 * dedupe.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val clock: () -> Long = { System.currentTimeMillis() }

    private val database: LoteriaDatabase by lazy { LoteriaDatabase.create(appContext) }

    val decimoRepository: DecimoRepository by lazy {
        RoomDecimoRepository(database.decimoDao())
    }

    val simulationFixture: SimulationFixture by lazy {
        Fixture2025Loader.loadFromAssets(appContext)
    }

    val notificationDedupe: NotificationDedupe = InMemoryNotificationDedupe()

    private val notificationSink: NotificationSink by lazy { AndroidNotificationSink(appContext) }

    val prizeNotifier: PrizeNotifier by lazy { SpanishPrizeNotifier(notificationSink) }
    val majorNotifier: MajorNotifier by lazy { SpanishMajorNotifier(notificationSink) }
    val statusNotifier: StatusNotifier by lazy { SpanishStatusNotifier(notificationSink) }

    val simulationEngine: SimulationEngine by lazy {
        SimulationEngine(
            prizeNotifier = prizeNotifier,
            majorNotifier = majorNotifier,
            statusNotifier = statusNotifier,
            dedupe = notificationDedupe,
            clock = clock,
        )
    }

    fun newRunId(): String = UUID.randomUUID().toString()
}
