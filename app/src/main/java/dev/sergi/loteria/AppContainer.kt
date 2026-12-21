package dev.sergi.loteria

import android.content.Context
import dev.sergi.loteria.data.DecimoRepository
import dev.sergi.loteria.data.RoomDecimoRepository
import dev.sergi.loteria.data.local.LoteriaDatabase
import dev.sergi.loteria.data.net.HttpFetcher
import dev.sergi.loteria.data.net.OkHttpFetcher
import dev.sergi.loteria.data.snapshot.RoomSnapshotStore
import dev.sergi.loteria.data.snapshot.SnapshotStore
import dev.sergi.loteria.data.source.EpFeedsSource
import dev.sergi.loteria.data.source.FallbackOrchestrator
import dev.sergi.loteria.data.source.ResultsOrchestrator
import dev.sergi.loteria.data.source.RtveHtmlSource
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

    private val httpFetcher: HttpFetcher by lazy { OkHttpFetcher() }

    val snapshotStore: SnapshotStore by lazy {
        RoomSnapshotStore(database.drawSnapshotDao())
    }

    /**
     * Primary Europa Press feed followed by the RTVE HTML fallback. SELAE is
     * not included: its endpoint returned HTTP 403 before a schema could be
     * verified, and the approved sources never rely on an unverified adapter.
     */
    val resultsOrchestrator: ResultsOrchestrator by lazy {
        FallbackOrchestrator(
            sources = listOf(
                EpFeedsSource(httpFetcher),
                RtveHtmlSource(httpFetcher),
            ),
            snapshotStore = snapshotStore,
            clock = clock,
            drawYearProvider = { DRAW_YEAR },
        )
    }

    fun newRunId(): String = UUID.randomUUID().toString()

    companion object {
        /**
         * Fixed MVP draw year. After 1 January the app still checks this year;
         * rollover is a known limitation for a later milestone.
         */
        const val DRAW_YEAR = 2026
    }
}
