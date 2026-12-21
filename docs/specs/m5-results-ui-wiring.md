# M5: Results UI Wiring, Prize Computation & MVP Completion

## 1. Problem Statement

The décimos list screen shows only the user's saved tickets, the total amount played, and a
static "Sorteo 22 dic 2026" banner. It does not display prize information, draw status,
results attribution, or a way to fetch results — the core value of the app. The M4/M5 data
layer already exists (`FallbackOrchestrator`, `SnapshotStore`, `PrizeEngine`,
`ResultsAttribution`) but nothing in the UI consumes it.

## 2. Context (verified code facts)

- `DecimosViewModel` (`ui/decimos/DecimosViewModel.kt`) takes only `DecimoRepository`, exposes
  `DecimosUiState(decimos: List<Decimo>, totalPlayedCents, isLoading, errorMessage)`, combines
  `repository.observeAll()` with an error flow, and has no snapshot, prize, or refresh logic.
- `DecimosScreen` (`ui/decimos/DecimosScreen.kt`) renders: top bar ("Mis décimos" +
  "Simulación"), FAB "Añadir décimo", static banner `Surface` with text
  `"Sorteo 22 dic 2026"`, a "Total jugado" row, an error card with "Cerrar", loading spinner,
  empty state, and `DecimoRow` (number, `"<importe> jugados"`, optional comment, delete icon),
  plus a delete confirmation dialog.
- `AppContainer` exposes `snapshotStore: SnapshotStore` and
  `resultsOrchestrator: FallbackOrchestrator` (concrete type) built from `EpFeedsSource` +
  `RtveHtmlSource`, `clock`, and the default `drawYearProvider` (current year in
  `Europe/Madrid`). It has no draw-year constant.
- `SnapshotStore` has only `suspend fun load(drawYear: Int): DrawSnapshot?` and
  `suspend fun save(snapshot: DrawSnapshot)`. `RoomSnapshotStore` delegates to
  `DrawSnapshotDao` (`load`, `upsert`). Room database is version 2 with
  `DrawSnapshotEntity` already persisted; no schema change is needed.
- `DrawSnapshot` exposes `isFinal`, `toDrawTable()`, `fetchedAt: Instant`, `updatedAt: Instant?`.
  `toDomain()` returns `null` for corrupt stored rows.
- `FallbackOrchestrator.check(): CheckOutcome` returns `Live`, `Unchanged`, `NotStarted`,
  `Stale`, or `Unavailable`, each carrying a `SourceStatus` (which has `lastError`,
  `isDegraded`, `isFinal`, timestamps). `FallbackOrchestrator` is not behind an interface.
- `PrizeEngine.evaluate(draw: DrawTable, number: Int, playedCents: Long): List<Award>`;
  `Award.scaledCents: Money`; `Iterable<Award>.sumScaledCents(): Money`;
  `Money.cents: Long`. Zero played cents is allowed and scales every award to `0`.
- `ResultsAttribution.SOURCE_LABEL = "Datos: Europa Press / RTVE"` and
  `NON_OFFICIAL_DISCLAIMER = "Información no oficial. Solo es válido el contenido publicado
  oficialmente por SELAE."` exist in `data/source/ResultsSource.kt`.
- `NotificationTexts.categoryLabel(Category)` returns "1º", "2º", "3º", "4º", "5º",
  "Aproximación", "Centena", "Terminación", "Reintegro", "Pedrea".
- Helpers: `formatEuro(cents: Long)`, `formatLotteryNumber(...)` (`domain/MoneyFormat.kt`).
- Tests: `RoomSnapshotStoreTest` uses a `FakeDrawSnapshotDao` implementing `DrawSnapshotDao`;
  `FallbackOrchestratorTest` uses a `FakeSnapshotStore : SnapshotStore`. There is no
  `DecimosViewModelTest` and no `MainDispatcherRule` yet. `kotlinx-coroutines-test` and
  `Fixture2025` (internal, test source) are available; there is no Turbine or Robolectric.
- This document previously ended mid-code-block at §2.7 with corrupted text after line 90;
  that truncation is fixed by rewriting the file in full.

## 3. Objective

After M5, opening the app shows a draw status card with a manual "Actualizar" action; saved
décimos show prize lines computed from the latest persisted `DrawSnapshot`; the screen shows
"Total jugado", "Total ganado", attribution and the non-official disclaimer when results
exist. All existing CRUD, simulation and notification behavior is unchanged. The MVP is
feature-complete.

## 4. Non-Goals / Out of Scope

Kept from the original spec:

- Periodic background polling / WorkManager / foreground service
- Real-time push notifications (M3 already has the notifier infrastructure)
- Simulation screen changes
- Dark/light theme toggle
- Any new external dependencies

Added by lead decisions:

- Automatic `check()` on screen open, app start, or resume (manual refresh only)
- Draw-year rollover after 1 January (fixed `DRAW_YEAR = 2026`; see Risks)
- Exposing raw `SourceStatus.lastError` or upstream/exception message text in the UI
- Room schema change or database version bump (stays version 2)
- Compose UI / instrumentation tests for the new screen elements
- Changing `DecimosViewModel.deleteDecimo`/`clearError` behavior, edit screen, simulation
  engine, notifications, or `PrizeEngine` rules

## 5. Inputs Used

- `docs/specs/m5-results-ui-wiring.md` (truncated partial spec)
- `app/src/main/java/dev/sergi/loteria/ui/decimos/DecimosViewModel.kt`
- `app/src/main/java/dev/sergi/loteria/ui/decimos/DecimosScreen.kt`
- `app/src/main/java/dev/sergi/loteria/ui/LoteriaApp.kt`
- `app/src/main/java/dev/sergi/loteria/AppContainer.kt`
- `app/src/main/java/dev/sergi/loteria/data/snapshot/{SnapshotStore,RoomSnapshotStore,DrawSnapshot}.kt`
- `app/src/main/java/dev/sergi/loteria/data/local/{DrawSnapshotDao,DrawSnapshotEntity,LoteriaDatabase}.kt`
- `app/src/main/java/dev/sergi/loteria/data/source/{ResultsSource,FallbackOrchestrator}.kt`
- `app/src/main/java/dev/sergi/loteria/domain/{PrizeEngine,Award,Money,MoneyFormat,DrawTable,Category}.kt`
- `app/src/main/java/dev/sergi/loteria/notifications/NotificationTexts.kt`
- `app/src/test/java/dev/sergi/loteria/data/snapshot/RoomSnapshotStoreTest.kt`
- `app/src/test/java/dev/sergi/loteria/data/source/FallbackOrchestratorTest.kt`
- `app/src/test/java/dev/sergi/loteria/domain/Fixture2025.kt`, `fixture_2025.json`
- `app/build.gradle.kts`, `gradle/libs.versions.toml`

## 6. Assumptions

- A1. `PrizeEngine`, `DrawSnapshot`, `CheckOutcome`, `SourceStatus` semantics stay unchanged.
- A2. `Fixture2025` (`internal`, test source set) stays available to unit tests in the same
  module; its table is final (`pedreaComplete = true`, `pedreaCount = 1794`,
  `expectedPlayedCents = 2000`, Gordo `79432`).
- A3. Compose BOM already provides `TextButton`, `CircularProgressIndicator`, `Surface`,
  `Card` (all already imported in `DecimosScreen`). No new icon is needed.
- A4. JVM unit tests run on JVM 21 with a tzdb that includes `Europe/Madrid`.
- A5. There is no repository-root `AGENTS.md`.
- A6. The live sources may be unavailable during manual smoke; offline behavior is verified
  with airplane mode, not by mocking the network in the app.

## 7. Requirements

- R1. `SnapshotStore` gains `fun observeLatest(drawYear: Int): Flow<DrawSnapshot?>`; a missing
  or corrupt row emits `null`. No Room schema or version change.
- R2. A `ResultsOrchestrator` interface with `suspend fun check(): CheckOutcome` is implemented
  by `FallbackOrchestrator` and exposed as `AppContainer.resultsOrchestrator`.
- R3. `AppContainer` defines `DRAW_YEAR = 2026` once and uses it for both
  `drawYearProvider = { DRAW_YEAR }` and the ViewModel's `observeLatest(DRAW_YEAR)`.
- R4. `DecimosViewModel` combines the décimos list, the latest snapshot, refresh state and the
  existing CRUD error flow into the extended `DecimosUiState`.
- R5. Prize computation uses `PrizeEngine.evaluate(snapshot.toDrawTable(), decimo.numberAsInt,
  decimo.amountPlayedCents)` with `toDrawTable()` built once per snapshot emission; awards with
  `scaledCents.cents == 0` are filtered out; per-décimo and global totals use
  `sumScaledCents()`.
- R6. `DrawStatus` precedence: existing snapshot wins (`Finished` when `isFinal`, else
  `InGame`); without a snapshot, `NotStarted`/`Offline`/`Error(message)` from the last
  terminal outcome, otherwise `Pending`.
- R7. `refreshResults()` runs exactly one `orchestrator.check()` per accepted invocation,
  guards re-entrancy, sets/clears `isRefreshing`, catches non-cancellation exceptions,
  rethrows `CancellationException`, and never hides or deletes cached results.
- R8. No `check()` runs automatically on ViewModel creation or screen open.
- R9. The draw status card replaces the static banner and shows status label, last-update
  timestamp (`dd/MM/yyyy HH:mm`, `Europe/Madrid`), warning line when present, and an
  "Actualizar" button disabled with progress while refreshing.
- R10. The screen always shows "Total jugado" and "Total ganado" (value or "—"), and shows
  attribution + disclaimer only when `hasResults`; both remain visible with zero saved décimos.
- R11. Each décimo row keeps number/played/comment and, only when `hasResults`, appends one
  line per award: `"<categoryLabel>: <formatEuro>"`; with `hasResults` and no awards, no prize
  line is rendered.
- R12. Raw `SourceStatus.lastError` text is never surfaced; warnings use the fixed Spanish
  constants in §10.8.
- R13. Existing flows are preserved: loading spinner, empty state, CRUD error card with
  "Cerrar", delete dialog, edit navigation, simulation top action and FAB.

## 8. Technical Decisions

- TD1. **Fixed draw year.** `AppContainer.DRAW_YEAR = 2026` (public `const val` in a
  `companion object`). Both the orchestrator (`drawYearProvider = { DRAW_YEAR }`) and the
  ViewModel (`drawYear` constructor parameter, passed from `LoteriaApp` as
  `AppContainer.DRAW_YEAR`) use it. The post-New-Year rollover is a known limitation for a
  later milestone.
- TD2. **Manual refresh only.** No `init { refreshResults() }`, no lifecycle-triggered check.
- TD3. **`ResultsOrchestrator` interface** in `data/source/ResultsOrchestrator.kt` with only
  `check()`. `FallbackOrchestrator` keeps its constructor, `status: StateFlow<SourceStatus>`,
  and behavior; `AppContainer.resultsOrchestrator` is typed as the interface.
- TD4. **`SnapshotStore.observeLatest`** backed by a Room `Flow` query on the existing
  `draw_snapshots` table; `toDomain()` nulls (corrupt rows) pass through as `null`. Room stays
  version 2, no migration, no entity change.
- TD5. **`DecimoWithPrize`, `DrawStatus`, extended `DecimosUiState`** live in
  `ui/decimos/DecimosViewModel.kt` next to `DecimosUiState`. `hasResults == (snapshot != null)`,
  including non-final snapshots.
- TD6. **Status derivation** is pure (`drawStatus(snapshot, refresh)`), snapshot-first, per
  §10.7. `terminalStatus` is cleared by `Live`/`Unchanged`/`Stale` outcomes so an old
  `NotStarted`/`Offline`/`Error` cannot reappear.
- TD7. **Warning text is fixed Spanish** chosen by outcome, never `SourceStatus.lastError`
  and never `Exception.message`. `DrawStatus.Error` carries the fixed
  `CHECK_ERROR_MESSAGE`, not a raw exception string.
- TD8. **`lastUpdateMillis = snapshot.fetchedAt.toEpochMilli()`**, or `null` without a
  snapshot. Rationale: it is the last successful local fetch, uniform across sources (RTVE
  has no upstream timestamp), and independent of `SourceStatus`. `snapshot.updatedAt` is not
  displayed.
- TD9. **`isRefreshing` is set synchronously before launching** via
  `MutableStateFlow.getAndUpdate`, so two rapid taps cannot start two checks. The flag is
  cleared in `finally`.
- TD10. **Zero-amount awards are filtered** (`award.scaledCents.cents > 0L`) before building
  `DecimoWithPrize`. Filtering changes neither per-décimo nor global totals because removed
  awards contribute 0. A décimo with `amountPlayedCents == 0` therefore shows no prize lines.
- TD11. **`toDrawTable()` is built once per snapshot emission** inside `buildUiState` and
  reused for every décimo.
- TD12. **UI structure**: the status card keeps the existing `Surface`
  (`secondaryContainer`, `RoundedCornerShape(12.dp)`, 16/8 dp outer padding); totals become
  two `TotalRow`s; attribution is a fixed header block placed after the totals (not a
  LazyColumn footer) so it is visible with zero décimos and does not need duplicating across
  the loading/empty/list branches; prize lines use `bodyMedium` + `colorScheme.primary`.
- TD13. **One line per award, no aggregation.** Two awards of the same category (e.g. two
  "Centena" lines from different slots) render as two lines. Accepted for MVP.
- TD14. **Timestamp formatting** is an `internal fun formatDrawTimestamp(epochMillis: Long)`
  in `DecimosScreen.kt` using `DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")` and
  `ZoneId.of("Europe/Madrid")`, unit-tested directly.
- TD15. **No new dependencies, no new icons, integer cents only**; `combine` uses the 4-flow
  overload already available in `kotlinx-coroutines-core`.

## 9. Data Layer Changes

### 9.1 `ResultsOrchestrator` interface (new file)

`app/src/main/java/dev/sergi/loteria/data/source/ResultsOrchestrator.kt`:

```kotlin
package dev.sergi.loteria.data.source

/**
 * Runs one results check across the configured sources and persists a
 * trustworthy table through the snapshot store.
 */
interface ResultsOrchestrator {
    suspend fun check(): CheckOutcome
}
```

`FallbackOrchestrator.kt`: add `: ResultsOrchestrator` to the class header and `override` on
`check()`. No other line changes; `status`, `DEFAULT_DRAW_YEAR_PROVIDER`, source order, error
aggregation, and `SourceStatus` behavior stay identical.

### 9.2 `SnapshotStore.observeLatest`

`data/snapshot/SnapshotStore.kt`:

```kotlin
interface SnapshotStore {
    suspend fun load(drawYear: Int): DrawSnapshot?

    suspend fun save(snapshot: DrawSnapshot)

    /** Emits the stored snapshot for [drawYear], or `null` when absent/corrupt. */
    fun observeLatest(drawYear: Int): Flow<DrawSnapshot?>
}
```

`data/local/DrawSnapshotDao.kt`:

```kotlin
@Query("SELECT * FROM draw_snapshots WHERE drawYear = :drawYear")
fun observe(drawYear: Int): Flow<DrawSnapshotEntity?>
```

`data/snapshot/RoomSnapshotStore.kt`:

```kotlin
override fun observeLatest(drawYear: Int): Flow<DrawSnapshot?> =
    dao.observe(drawYear).map { entity -> entity?.toDomain() }
```

Notes:

- The DAO `Flow` method is not `suspend` (Room requirement).
- `DrawSnapshotEntity`, `LoteriaDatabase` (`version = 2`, `MIGRATION_1_2`) and `toDomain()` are
  untouched. No migration, no schema bump.
- `toDomain()` returns `null` for corrupt/invalid rows; that is emitted as `null` and treated
  as "no snapshot" by the ViewModel.
- Test fakes to update: `RoomSnapshotStoreTest.FakeDrawSnapshotDao` (add `observe` backed by a
  `MutableStateFlow<DrawSnapshotEntity?>` per year, updated by `upsert`) and
  `FallbackOrchestratorTest.FakeSnapshotStore` (add
  `override fun observeLatest(drawYear: Int): Flow<DrawSnapshot?> =
  flowOf(stored?.takeIf { it.drawYear == drawYear })`).

### 9.3 `AppContainer` draw-year wiring

```kotlin
companion object {
    /**
     * Fixed MVP draw year. After 1 January the app still checks this year;
     * rollover is a known limitation for a later milestone.
     */
    const val DRAW_YEAR = 2026
}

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
```

`FallbackOrchestrator` is still the concrete implementation; the `status` flow remains
available on the concrete type for future work. `LoteriaApplication` and `MainActivity` need
no change.

## 10. State Model (`ui/decimos/DecimosViewModel.kt`)

### 10.1 `DecimosUiState`

```kotlin
data class DecimosUiState(
    val decimos: List<DecimoWithPrize> = emptyList(),
    val totalPlayedCents: Long = 0L,
    val totalWonCents: Long = 0L,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val hasResults: Boolean = false,
    val drawStatus: DrawStatus = DrawStatus.Pending,
    val statusMessage: String? = null,
    val lastUpdateMillis: Long? = null,
    val errorMessage: String? = null,
)
```

Field meanings:

- `decimos`: saved décimos with their awards, same order as `repository.observeAll()`.
- `totalPlayedCents`: sum of `amountPlayedCents` over all saved décimos (unchanged formula).
- `totalWonCents`: sum of `DecimoWithPrize.totalWonCents`; `0` when there is no snapshot.
- `isLoading`: `true` only for the initial state before the first combined emission.
- `isRefreshing`: a `check()` is in flight (drives the button progress/disabled state).
- `hasResults`: `snapshot != null` (final or partial).
- `drawStatus`: see §10.7.
- `statusMessage`: warning/degraded/error text, see §10.7; never raw source errors.
- `lastUpdateMillis`: `snapshot.fetchedAt.toEpochMilli()` or `null`.
- `errorMessage`: unchanged CRUD error channel ("No se pudo eliminar…", load failure).

### 10.2 `DecimoWithPrize`

```kotlin
data class DecimoWithPrize(
    val decimo: Decimo,
    val awards: List<Award>,
    val totalWonCents: Long,
)
```

### 10.3 `DrawStatus`

```kotlin
sealed interface DrawStatus {
    object Pending : DrawStatus
    object NotStarted : DrawStatus
    object InGame : DrawStatus
    object Finished : DrawStatus
    object Offline : DrawStatus
    data class Error(val message: String) : DrawStatus
}
```

### 10.4 Internal `RefreshState`

```kotlin
private data class RefreshState(
    val isRefreshing: Boolean = false,
    /** Last terminal outcome when no snapshot exists; cleared by snapshot-bearing outcomes. */
    val terminalStatus: DrawStatus? = null,
    /** Warning shown alongside existing results; null when nothing is degraded. */
    val warning: String? = null,
)
```

### 10.5 Flow combination

```kotlin
private val refreshState = MutableStateFlow(RefreshState())
private val errorMessage = MutableStateFlow<String?>(null)

val uiState: StateFlow<DecimosUiState> =
    combine(
        repository.observeAll(),
        snapshotStore.observeLatest(drawYear),
        refreshState,
        errorMessage,
    ) { decimos, snapshot, refresh, error ->
        buildUiState(decimos, snapshot, refresh, error)
    }
        .catch {
            emit(
                DecimosUiState(
                    isLoading = false,
                    errorMessage = LOAD_ERROR_MESSAGE, // "No se pudieron cargar los décimos."
                ),
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = DecimosUiState(),
        )
```

The `.catch` behavior is unchanged from today: an upstream failure (repository or snapshot
flow) emits a default state with the load error and `isLoading = false`.

### 10.6 Prize computation (`buildUiState`)

```kotlin
private fun buildUiState(
    decimos: List<Decimo>,
    snapshot: DrawSnapshot?,
    refresh: RefreshState,
    error: String?,
): DecimosUiState {
    val table = snapshot?.toDrawTable() // built once per snapshot emission
    val items = decimos.map { decimo ->
        val awards = if (table == null) {
            emptyList()
        } else {
            PrizeEngine.evaluate(table, decimo.numberAsInt, decimo.amountPlayedCents)
                .filter { award -> award.scaledCents.cents > 0L }
        }
        DecimoWithPrize(
            decimo = decimo,
            awards = awards,
            totalWonCents = awards.sumScaledCents().cents,
        )
    }
    return DecimosUiState(
        decimos = items,
        totalPlayedCents = decimos.fold(0L) { total, decimo -> total + decimo.amountPlayedCents },
        totalWonCents = items.fold(0L) { total, item -> total + item.totalWonCents },
        isLoading = false,
        isRefreshing = refresh.isRefreshing,
        hasResults = snapshot != null,
        drawStatus = drawStatus(snapshot, refresh),
        statusMessage = statusMessage(snapshot, refresh),
        lastUpdateMillis = snapshot?.fetchedAt?.toEpochMilli(),
        errorMessage = error,
    )
}
```

Rules:

1. No snapshot → every item has `awards = emptyList()`, `totalWonCents = 0`.
2. Snapshot present → `PrizeEngine.evaluate(table, decimo.numberAsInt,
   decimo.amountPlayedCents)`; the `DrawTable` overload is used with the single `table`.
3. Awards with `scaledCents.cents == 0L` are dropped (zero played amount, or truncation to
   zero). This is the only filtering.
4. `DecimoWithPrize.totalWonCents = awards.sumScaledCents().cents`; `totalWonCents` on the UI
   state is the sum of item totals. Per-decimo amounts are never summed.
5. `hasResults` is `snapshot != null`, so a partial (`!isFinal`) snapshot also shows awards
   computed from the partial table.

### 10.7 Status and message derivation

```kotlin
private fun drawStatus(snapshot: DrawSnapshot?, refresh: RefreshState): DrawStatus = when {
    snapshot != null && snapshot.isFinal -> DrawStatus.Finished
    snapshot != null -> DrawStatus.InGame
    else -> refresh.terminalStatus ?: DrawStatus.Pending
}

private fun statusMessage(snapshot: DrawSnapshot?, refresh: RefreshState): String? =
    if (snapshot != null) {
        refresh.warning
    } else {
        (refresh.terminalStatus as? DrawStatus.Error)?.message
    }
```

Precedence table (first matching row wins):

| Snapshot | Last outcome / refresh state | `drawStatus` | `statusMessage` |
|---|---|---|---|
| exists, `isFinal == true` | any | `Finished` | `refresh.warning` or `null` |
| exists, `isFinal == false` | any | `InGame` | `refresh.warning` or `null` |
| none | initial / refreshing, no terminal outcome | `Pending` | `null` |
| none | `CheckOutcome.NotStarted` | `NotStarted` | `null` |
| none | `CheckOutcome.Unavailable` | `Offline` | `null` |
| none | thrown non-cancellation exception | `Error(CHECK_ERROR_MESSAGE)` | `CHECK_ERROR_MESSAGE` |

Warning rules when a snapshot exists: a stale/failed/degraded refresh never hides cached
results; it only sets `statusMessage`:

| Outcome | `terminalStatus` | `warning` |
|---|---|---|
| `Live` | `null` | `DEGRADED_SOURCES_WARNING` if `outcome.status.isDegraded`, else `null` |
| `Unchanged` | `null` | `DEGRADED_SOURCES_WARNING` if `outcome.status.isDegraded`, else `null` |
| `Stale` | `null` | `STALE_RESULTS_WARNING` |
| `NotStarted` | `NotStarted` | `null` |
| `Unavailable` | `Offline` | `STALE_RESULTS_WARNING` (only visible if a snapshot exists; the orchestrator returns `Stale` in that case) |
| thrown non-cancellation exception | `Error(CHECK_ERROR_MESSAGE)` | `STALE_RESULTS_WARNING` (visible only when a snapshot exists) |

`NotStarted` while a snapshot exists keeps the snapshot status (`InGame`/`Finished`) and sets
no warning.

### 10.8 Message constants (top-level `internal` in `DecimosViewModel.kt`)

```kotlin
internal const val STALE_RESULTS_WARNING =
    "No se pudo actualizar. Se muestran los últimos resultados guardados."
internal const val DEGRADED_SOURCES_WARNING =
    "Algunas fuentes no respondieron. Los resultados pueden no estar actualizados."
internal const val CHECK_ERROR_MESSAGE =
    "No se pudo comprobar el sorteo. Inténtalo de nuevo."
private const val LOAD_ERROR_MESSAGE = "No se pudieron cargar los décimos."
```

`internal` so tests assert the exact strings without duplicating literals. `SourceStatus.lastError`
and `Exception.message` are never placed in any UI field.

## 11. `refreshResults()` Contract

```kotlin
fun refreshResults() {
    val wasRefreshing = refreshState.getAndUpdate { state ->
        if (state.isRefreshing) state else state.copy(isRefreshing = true)
    }.isRefreshing
    if (wasRefreshing) return

    viewModelScope.launch {
        try {
            applyOutcome(orchestrator.check())
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            applyFailure()
        } finally {
            refreshState.update { state -> state.copy(isRefreshing = false) }
        }
    }
}

private fun applyOutcome(outcome: CheckOutcome) {
    refreshState.update { state ->
        when (outcome) {
            is CheckOutcome.Live -> state.copy(
                terminalStatus = null,
                warning = if (outcome.status.isDegraded) DEGRADED_SOURCES_WARNING else null,
            )
            is CheckOutcome.Unchanged -> state.copy(
                terminalStatus = null,
                warning = if (outcome.status.isDegraded) DEGRADED_SOURCES_WARNING else null,
            )
            is CheckOutcome.Stale -> state.copy(
                terminalStatus = null,
                warning = STALE_RESULTS_WARNING,
            )
            is CheckOutcome.NotStarted -> state.copy(
                terminalStatus = DrawStatus.NotStarted,
                warning = null,
            )
            is CheckOutcome.Unavailable -> state.copy(
                terminalStatus = DrawStatus.Offline,
                warning = STALE_RESULTS_WARNING,
            )
        }
    }
}

private fun applyFailure() {
    refreshState.update { state ->
        state.copy(
            terminalStatus = DrawStatus.Error(CHECK_ERROR_MESSAGE),
            warning = STALE_RESULTS_WARNING,
        )
    }
}
```

Contract points:

- Exactly one `orchestrator.check()` per accepted invocation.
- `isRefreshing` becomes `true` synchronously (before `launch`); a second call while
  refreshing returns immediately without calling `check()`.
- `CancellationException` is rethrown; every other `Exception` (including `Error`/runtime
  failures from the orchestrator or a throwing `SnapshotStore`) is converted to
  `applyFailure()`. The app never crashes from a refresh.
- `isRefreshing` is cleared in `finally`, including on cancellation and failure.
- Cached results are never deleted or hidden; `Stale`/failure only set `statusMessage`.
- `refreshState` updates are applied on the main dispatcher (unconfined-safe); the flow
  combination recomputes the state.
- No call to `refreshResults()` from `init`, the factory, or a Compose `LaunchedEffect`.

### ViewModel constructor and factory

```kotlin
class DecimosViewModel(
    private val repository: DecimoRepository,
    private val snapshotStore: SnapshotStore,
    private val orchestrator: ResultsOrchestrator,
    private val drawYear: Int,
) : ViewModel() {
    // ...
    companion object {
        fun factory(
            repository: DecimoRepository,
            snapshotStore: SnapshotStore,
            orchestrator: ResultsOrchestrator,
            drawYear: Int,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { DecimosViewModel(repository, snapshotStore, orchestrator, drawYear) }
        }
    }
}
```

`LoteriaApp.kt` (décimos destination) passes:

```kotlin
factory = DecimosViewModel.factory(
    repository = container.decimoRepository,
    snapshotStore = container.snapshotStore,
    orchestrator = container.resultsOrchestrator,
    drawYear = AppContainer.DRAW_YEAR,
),
```

## 12. UI Specification (`ui/decimos/DecimosScreen.kt`)

### 12.1 Screen structure

The existing `Scaffold` (top bar, FAB) and `Column` are kept. Inside the `Column`, in order:

1. `DrawStatusCard(state, onRefresh = viewModel::refreshResults)` — replaces the static banner.
2. `TotalRow(label = "Total jugado", value = formatEuro(state.totalPlayedCents))`.
3. `TotalRow(label = "Total ganado", value = if (state.hasResults) formatEuro(state.totalWonCents) else "—")`.
4. `if (state.hasResults) ResultsAttributionText()`.
5. `state.errorMessage?.let { ... }` — unchanged error card with "Cerrar".
6. `when { isLoading -> spinner; decimos.isEmpty() -> EmptyDecimosState; else -> LazyColumn }`
   — unchanged except the item type.

The header block (items 1–4) is outside the `when`, so the status card, both totals and (when
`hasResults`) attribution stay visible with zero saved décimos and during loading.

`TotalRow` is a private composable extracted from the existing "Total jugado" `Row` with the
same styling: `Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)`,
`bodyMedium` label in `onSurfaceVariant`, `Spacer(Modifier.weight(1f))`, `titleMedium` value.

### 12.2 Draw status card

Private composable `DrawStatusCard(state: DecimosUiState, onRefresh: () -> Unit)`, keeping the
existing banner container: `Surface(color = MaterialTheme.colorScheme.secondaryContainer,
shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal =
16.dp, vertical = 8.dp))`, content padding `start = 16.dp, top = 12.dp, bottom = 8.dp,
end = 8.dp`.

```
Column
├── Row (verticalAlignment = CenterVertically)
│   ├── Text(statusLabel(state.drawStatus))            weight(1f), titleSmall, onSecondaryContainer
│   └── TextButton(onClick = onRefresh, enabled = !state.isRefreshing,
│                  colors = textButtonColors(contentColor = onSecondaryContainer))
│         ├── if (state.isRefreshing): CircularProgressIndicator(Modifier.size(16.dp),
│         │                              strokeWidth = 2.dp) + Spacer(Modifier.width(8.dp))
│         └── Text("Actualizar")
├── Text(lastUpdateText(state.lastUpdateMillis))       bodySmall, onSecondaryContainer
└── state.statusMessage?.let { Text(it) }              bodySmall, colorScheme.error, preceded by 4.dp spacer
```

- The button text "Actualizar" stays visible while refreshing; the spinner precedes it. The
  spinner is decorative (`contentDescription` not applicable; no icon).
- `statusLabel(status)` mapping is in §12.5; `is DrawStatus.Error -> "Error al comprobar"`
  (the message is shown in the warning line, not the label).
- `lastUpdateText(millis)`:
  - `null` → `"Sin datos todavía"`
  - non-null → `"Última actualización: " + formatDrawTimestamp(millis)`
- `formatDrawTimestamp(epochMillis: Long): String` (internal, in `DecimosScreen.kt`):

```kotlin
private val DRAW_TIMESTAMP_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
private val SPAIN_ZONE: ZoneId = ZoneId.of("Europe/Madrid")

internal fun formatDrawTimestamp(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(SPAIN_ZONE).format(DRAW_TIMESTAMP_FORMATTER)
```

(`java.time.Instant`, `ZoneId`, `DateTimeFormatter` imports are added to `DecimosScreen.kt`;
`minSdk = 26` makes them available without desugaring.)

### 12.3 Attribution block

Private composable `ResultsAttributionText()` (do not name it `ResultsAttribution`, which is
the existing object): `Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical =
4.dp))` with two `bodySmall`, `onSurfaceVariant` texts, 2.dp apart:

1. `ResultsAttribution.SOURCE_LABEL` → "Datos: Europa Press / RTVE"
2. `ResultsAttribution.NON_OFFICIAL_DISCLAIMER` → "Información no oficial. Solo es válido el
   contenido oficial publicado por SELAE."

Rendered only when `state.hasResults`.

### 12.4 Décimo rows

`DecimoRow` signature becomes:

```kotlin
@Composable
private fun DecimoRow(
    item: DecimoWithPrize,
    hasResults: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
)
```

Inside, `val decimo = item.decimo`; number (`formatLotteryNumber`, monospace `titleLarge`),
`"${formatEuro(decimo.amountPlayedCents)} jugados"`, optional comment and the delete
`IconButton` (content description unchanged) are untouched. After the comment, inside the same
`Column`:

```kotlin
if (hasResults) {
    item.awards.forEach { award ->
        Spacer(Modifier.height(2.dp))
        Text(
            text = "${NotificationTexts.categoryLabel(award.category)}: " +
                formatEuro(award.scaledCents.cents),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}
```

Examples: `"Pedrea: 100 €"`, `"1º: 400.000 €"`, `"Aproximación: 2.000 €"`,
`"Reintegro: 20 €"`. When `hasResults` is true and `item.awards` is empty, nothing is added
(no "Sin premio" text). When `hasResults` is false, no prize lines.

List call site:

```kotlin
items(state.decimos, key = { item -> item.decimo.id }) { item ->
    DecimoRow(
        item = item,
        hasResults = state.hasResults,
        onClick = { onEdit(item.decimo) },
        onDelete = { pendingDelete = item.decimo },
    )
}
```

`pendingDelete` remains `Decimo?` and the existing `AlertDialog` is unchanged.

### 12.5 Exact Spanish copy

| Element | String |
|---|---|
| Status `Pending` label | `Sorteo 22 dic 2026` |
| Status `NotStarted` label | `El sorteo aún no ha comenzado` |
| Status `InGame` label | `Sorteo en curso` |
| Status `Finished` label | `Sorteo finalizado` |
| Status `Offline` label | `Sin conexión` |
| Status `Error` label | `Error al comprobar` |
| No timestamp | `Sin datos todavía` |
| Timestamp prefix | `Última actualización: ` + `dd/MM/yyyy HH:mm` |
| Refresh button | `Actualizar` |
| Stale/failure warning | `No se pudo actualizar. Se muestran los últimos resultados guardados.` |
| Degraded warning | `Algunas fuentes no respondieron. Los resultados pueden no estar actualizados.` |
| Check error message | `No se pudo comprobar el sorteo. Inténtalo de nuevo.` |
| Played total label | `Total jugado` (existing) |
| Won total label | `Total ganado` |
| Won total placeholder | `—` (em dash) |
| Award line | `<categoryLabel>: <formatEuro(scaledCents.cents)>` |
| Attribution | `Datos: Europa Press / RTVE` |
| Disclaimer | `Información no oficial. Solo es válido el contenido oficial publicado por SELAE.` |

Existing strings preserved verbatim: `Mis décimos`, `Simulación`, `Añadir décimo`,
`Eliminar décimo`, `¿Seguro que quieres eliminar el décimo <número>?`, `Eliminar`, `Cancelar`,
`Cerrar`, `Aún no has añadido ningún décimo`, the empty-state body, `No se pudo eliminar el
décimo. Inténtalo de nuevo.`, `No se pudieron cargar los décimos.`.

### 12.6 Visibility rules

| State | Status card | Timestamp | Warning line | Total jugado | Total ganado | Attribution | Prize lines |
|---|---|---|---|---|---|---|---|
| `isLoading` | shown (Pending) | "Sin datos todavía" | no | `0 €` | `—` | no | n/a |
| no snapshot, zero décimos | shown | "Sin datos todavía" | only for `Error` | `0 €` | `—` | no | n/a |
| no snapshot, décimos exist | shown | "Sin datos todavía" | only for `Error` | sum | `—` | no | no |
| snapshot, `hasResults`, no awards | shown (InGame/Finished) | fetchedAt | only if warning | sum | `0 €` | yes | no lines |
| snapshot, `hasResults`, awards | shown | fetchedAt | only if warning | sum | sum | yes | one line per award |
| refreshing | button disabled + spinner | as above | as above | as above | as above | as above | as above |

### 12.7 Preserved flows

- Loading: centered `CircularProgressIndicator` when `state.isLoading`.
- Empty state: unchanged text and layout when `state.decimos.isEmpty()`.
- CRUD error card: unchanged, dismiss with "Cerrar" (`viewModel::clearError`).
- Delete: dialog unchanged; `deleteDecimo` and its error handling unchanged.
- Edit: card click calls `onEdit(item.decimo)`; navigation unchanged.
- Simulation: top-bar "Simulación" action and "Añadir décimo" FAB unchanged.
- New: only the "Actualizar" button triggers `refreshResults()`.

## 13. Atomic Implementation Tasks

Each task leaves the project compiling and the unit suite green.

### Task 1 — `SnapshotStore.observeLatest`

- Goal: reactive latest-snapshot access with no schema change.
- Files: `data/snapshot/SnapshotStore.kt`, `data/snapshot/RoomSnapshotStore.kt`,
  `data/local/DrawSnapshotDao.kt`, `data/snapshot/DrawSnapshot.kt` (unchanged, reference only).
- Fakes: `RoomSnapshotStoreTest.FakeDrawSnapshotDao` (add `observe` with per-year
  `MutableStateFlow<DrawSnapshotEntity?>` updated by `upsert`),
  `FallbackOrchestratorTest.FakeSnapshotStore` (add `observeLatest` returning `flowOf(...)`).
- Tests (in `RoomSnapshotStoreTest`):
  - `observeLatest emits null when no snapshot is stored`
  - `observeLatest emits the stored snapshot and later replacements` (collect into a list in
    `backgroundScope`, `runCurrent()` between saves, expect `[null, first, replacement]`)
  - `observeLatest isolates draw years` (2025/2026 stored; 2026 emits its own, 2024 emits null)
  - `observeLatest emits null for a corrupt stored row` (write the corrupt entity through the
    fake's `upsert`/`put` so the per-year flow emits it; assert the store emits `null`)
- Done when: the new tests and all existing `RoomSnapshotStoreTest` and
  `FallbackOrchestratorTest` cases pass.

### Task 2 — `ResultsOrchestrator` interface and container wiring

- Goal: the ViewModel depends on an interface; the app pins draw year 2026.
- Files: new `data/source/ResultsOrchestrator.kt`, `data/source/FallbackOrchestrator.kt`,
  `AppContainer.kt`.
- Changes: `FallbackOrchestrator : ResultsOrchestrator` + `override suspend fun check()`;
  `AppContainer.DRAW_YEAR = 2026`; `resultsOrchestrator: ResultsOrchestrator` with
  `drawYearProvider = { DRAW_YEAR }`.
- Tests (`FallbackOrchestratorTest`): add
  `FallbackOrchestrator is usable through the ResultsOrchestrator interface` (assign to
  `ResultsOrchestrator`, call `check()`, assert the outcome). Existing cases unchanged.
- Done when: the full `FallbackOrchestratorTest` suite passes and `AppContainer` compiles.

### Task 3 — ViewModel state, prizes, status and refresh

- Goal: all ViewModel behavior of §10–§11, with tests.
- Files: `ui/decimos/DecimosViewModel.kt`, new
  `app/src/test/java/dev/sergi/loteria/testutil/MainDispatcherRule.kt`, new
  `app/src/test/java/dev/sergi/loteria/ui/decimos/DecimosViewModelTest.kt`, plus the
  compile-keeping edits: `ui/LoteriaApp.kt` (new factory arguments) and `ui/decimos/DecimosScreen.kt`
  (use `DecimoWithPrize` and `item.decimo` for key/onClick/onDelete; **no visual change yet**).
- Changes: `DecimosUiState`, `DecimoWithPrize`, `DrawStatus`, `RefreshState`,
  `buildUiState`, `drawStatus`, `statusMessage`, `refreshResults`, `applyOutcome`,
  `applyFailure`, message constants, factory signature. No `init` check.
- Tests: see §15.1 (`DecimosViewModelTest`, `MainDispatcherRule`). Use fakes:
  `FakeDecimoRepository` (`MutableStateFlow<List<Decimo>>`, optional delete failure),
  `FakeSnapshotStore` (`MutableStateFlow<DrawSnapshot?>`, records `requestedYears`),
  `FakeOrchestrator` (call counter, injectable `suspend () -> CheckOutcome`, optional
  `CompletableDeferred` gate).
- Done when: `DecimosViewModelTest` passes, existing tests pass, `:app:assembleDebug`
  succeeds, and the screen has no visual change beyond the item type.

### Task 4 — Status card, totals and attribution

- Goal: §12.1–§12.3 UI.
- Files: `ui/decimos/DecimosScreen.kt`, new
  `app/src/test/java/dev/sergi/loteria/ui/decimos/DecimosTimestampFormatTest.kt`.
- Changes: remove the static "Sorteo 22 dic 2026" `Surface`; add `DrawStatusCard`,
  `TotalRow` (two instances), `ResultsAttributionText`, `statusLabel`,
  `lastUpdateText`, `formatDrawTimestamp`. Preserve loading/empty/error branches.
- Tests: timestamp formatting (see §15.1).
- Done when: timestamp test passes and manual smoke steps 1–4 (§15.4) behave as specified.

### Task 5 — Award lines in décimo rows

- Goal: §12.4 UI.
- Files: `ui/decimos/DecimosScreen.kt`.
- Changes: `DecimoRow(item, hasResults, ...)` renders one `Text` per award using
  `NotificationTexts.categoryLabel` and `formatEuro`; no line when there are no awards.
- Tests: no new unit test (pure Compose layout); verified by manual smoke step 5.
- Done when: code matches §12.4 and manual smoke step 5 passes.

### Task 6 — Final verification

- Goal: confirm the whole slice.
- Steps: run the full unit suite and `:app:assembleDebug`; run manual smoke §15.4; confirm
  `LoteriaDatabase` version is still 2 and no dependency/version catalog entry changed;
  confirm `DecimosScreen` has no remaining reference to the static banner; confirm no
  `init`/lifecycle call to `refreshResults()`.
- Done when: all commands pass and the smoke checklist is recorded.

Optional split for a smaller review: **Phase A = Tasks 1–3** (data layer + ViewModel + tests,
screen only mechanically adapted), **Phase B = Tasks 4–6** (UI wiring + smoke). Phase A alone
is shippable and leaves the visible UI unchanged.

## 14. Acceptance Criteria

- [ ] AC1. `SnapshotStore.observeLatest(2026)` emits `null` with no row, the stored snapshot
  after a save, updates after replacement, and `null` for a corrupt row; other years are
  unaffected.
- [ ] AC2. `LoteriaDatabase` is still `version = 2`; `DrawSnapshotEntity` and
  `MIGRATION_1_2` are unchanged; no new dependency appears in `app/build.gradle.kts` or
  `libs.versions.toml`.
- [ ] AC3. `ResultsOrchestrator` exists with `suspend fun check(): CheckOutcome`;
  `FallbackOrchestrator` implements it; `AppContainer.resultsOrchestrator` has the interface
  type and uses `drawYearProvider = { AppContainer.DRAW_YEAR }` with `DRAW_YEAR = 2026`.
- [ ] AC4. `DecimosViewModel` constructor and factory take `repository`, `snapshotStore`,
  `orchestrator`, `drawYear`; `LoteriaApp` passes `AppContainer.DRAW_YEAR`; the ViewModel
  observes `observeLatest(drawYear)` exactly once per instance.
- [ ] AC5. With no snapshot and no refresh, `uiState` has `isLoading = false`,
  `hasResults = false`, `drawStatus = Pending`, `statusMessage = null`, `totalWonCents = 0`,
  `lastUpdateMillis = null`, and `totalPlayedCents` equal to the sum of saved amounts.
- [ ] AC6. With a final snapshot, `drawStatus = Finished`; with a partial snapshot,
  `InGame`; in both cases `hasResults = true`, awards come from `PrizeEngine` on
  `snapshot.toDrawTable()`, and `lastUpdateMillis = snapshot.fetchedAt.toEpochMilli()`.
- [ ] AC7. Awards with `scaledCents.cents == 0` are absent from `DecimoWithPrize.awards`; a
  décimo with `amountPlayedCents = 0` has empty awards and contributes 0 to
  `totalWonCents`; `totalWonCents` equals the sum of `scaledCents.cents` of all awards.
- [ ] AC8. `refreshResults()` calls `orchestrator.check()` once, sets `isRefreshing = true`
  before launching, ignores a second call while refreshing, clears `isRefreshing` in all
  paths, rethrows `CancellationException`, and converts other exceptions to
  `DrawStatus.Error(CHECK_ERROR_MESSAGE)`.
- [ ] AC9. Without a snapshot: `NotStarted` → `DrawStatus.NotStarted`; `Unavailable` →
  `Offline`; thrown exception → `Error(CHECK_ERROR_MESSAGE)` with
  `statusMessage = CHECK_ERROR_MESSAGE`; `statusMessage` is `null` for `Unavailable` even
  when `SourceStatus.lastError` is non-null.
- [ ] AC10. With a cached snapshot: `Stale` or a thrown exception keeps `Finished`/`InGame`,
  keeps the décimos and awards visible, and sets `statusMessage = STALE_RESULTS_WARNING`; a
  degraded `Live`/`Unchanged` sets `DEGRADED_SOURCES_WARNING`; a clean `Live`/`Unchanged`
  clears the warning.
- [ ] AC11. The static "Sorteo 22 dic 2026" banner is gone; `DrawStatusCard` shows the label
  for the current `DrawStatus`, `"Sin datos todavía"` or
  `"Última actualización: dd/MM/yyyy HH:mm"` in `Europe/Madrid`, the warning line when
  `statusMessage != null`, and "Actualizar" disabled with a 16.dp spinner while
  `isRefreshing`.
- [ ] AC12. "Total jugado" and "Total ganado" are always visible; "Total ganado" shows
  `formatEuro(totalWonCents)` when `hasResults`, otherwise `—`. Attribution and disclaimer
  appear only when `hasResults`. Both totals, the status card, and (when `hasResults`)
  attribution remain visible with zero saved décimos.
- [ ] AC13. Award lines appear only when `hasResults`; each is
  `"<categoryLabel>: <formatEuro(scaledCents)>"`; no "Sin premio" text and no placeholder
  line when there are no awards.
- [ ] AC14. `formatDrawTimestamp(Instant.parse("2026-12-22T09:05:00Z").toEpochMilli())` is
  `"22/12/2026 10:05"` and a summer instant uses CEST (`+2`).
- [ ] AC15. No `check()` runs on ViewModel creation, screen open, or resume; the only trigger
  is the "Actualizar" button.
- [ ] AC16. Loading spinner, empty state, error card + "Cerrar", delete dialog, edit
  navigation, "Simulación" action, "Añadir décimo" FAB, `deleteDecimo` and its error message
  behave exactly as before.
- [ ] AC17. `:app:testDebugUnitTest` passes in full (all existing tests plus the new ones)
  and `:app:assembleDebug` succeeds.

## 15. Validation Plan

### 15.1 Unit tests

Testing decisions (9):

1. `MainDispatcherRule` defaults to `UnconfinedTestDispatcher()`; tests run
   `runTest(mainDispatcherRule.dispatcher)` so `viewModelScope` shares the test scheduler.
2. `WhileSubscribed(5_000L)` is kept; every ViewModel test subscribes with
   `backgroundScope.launch(...) { viewModel.uiState.collect() }` before reading `.value`.
3. The Room test fake emulates invalidation with a per-year `MutableStateFlow`; no Robolectric
   and no schema change are introduced.
4. `FallbackOrchestratorTest`'s fake uses a simple `flowOf(...)` for `observeLatest` because the
   orchestrator never collects it.
5. `Fixture2025.expected` is the ground truth for ViewModel award/total assertions (a final
   snapshot with `expectedPlayedCents = 2000`).
6. Refresh tests use a `CompletableDeferred` gate in `FakeOrchestrator` to observe
   `isRefreshing` and re-entrancy deterministically.
7. Tests assert the `internal` message constants (`STALE_RESULTS_WARNING`,
   `DEGRADED_SOURCES_WARNING`, `CHECK_ERROR_MESSAGE`) instead of duplicating literals.
8. `CancellationException` rethrow is not unit-tested (no injectable handler on
   `viewModelScope`) and is verified by inspection against §11.
9. Timestamp formatting is tested with fixed `Instant`s in winter (CET), summer (CEST) and at
   epoch 0.

**`RoomSnapshotStoreTest`** (extend): the four `observeLatest` cases in Task 1. The fake DAO
keeps `rows` and adds a per-year `MutableStateFlow<DrawSnapshotEntity?>`; `upsert` updates
both; `observe(year)` returns the flow. Collect with
`backgroundScope.launch { store.observeLatest(2025).collect { emissions += it } }` and
`runCurrent()` between steps so the test is deterministic under `runTest`.

**`FallbackOrchestratorTest`** (extend): add the interface-assignment case; update
`FakeSnapshotStore` with `observeLatest` (`flowOf`). All existing assertions stay untouched.

**`MainDispatcherRule`** (new, `dev.sergi.loteria.testutil`):

```kotlin
class MainDispatcherRule(
    val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) { Dispatchers.setMain(dispatcher) }
    override fun finished(description: Description) { Dispatchers.resetMain() }
}
```

**`DecimosViewModelTest`** (new): `@get:Rule val mainDispatcherRule = MainDispatcherRule()`;
each test runs `runTest(mainDispatcherRule.dispatcher)`. Because `uiState` uses
`SharingStarted.WhileSubscribed`, every test must keep a collector alive:

```kotlin
backgroundScope.launch(mainDispatcherRule.dispatcher) { viewModel.uiState.collect() }
advanceUntilIdle()
val state = viewModel.uiState.value
```

Cases:

1. `observes the configured draw year` — `FakeSnapshotStore.requestedYears == listOf(2026)`.
2. `no snapshot yields pending status and zero won total` — AC5.
3. `final snapshot yields finished status and fixture awards` — build
   `DrawSnapshot(drawYear = 2026, primeros = fixture.primeros, pedrea = fixture.pedrea, ...)`;
   create one `Decimo` per `fixture.expected` case with `amountPlayedCents = 2000`; assert
   `drawStatus == Finished`, `hasResults`, `awards.map { it.category to it.scaledCents.cents }`
   equals the fixture's `awards`, `totalWonCents == expected.sumOf { it.totalPerDecimoCents }`.
4. `partial snapshot yields in-game status and still evaluates awards` — primeros with slot 0
   set to Gordo and the rest null, empty pedrea; a décimo matching the Gordo gets the GORDO
   award, `drawStatus == InGame`.
5. `zero played amount drops zero scaled awards` — snapshot with Gordo `12345`; décimo
   `12345` with `amountPlayedCents = 0` → `awards` empty, `totalWonCents = 0`, `hasResults`,
   `drawStatus == Finished`.
6. `décimo without awards keeps hasResults true and no award lines` — snapshot with Gordo
   `12345`, empty pedrea; décimo `00001` → `awards` empty, `totalWonCents = 0`.
7. `refresh calls check once and clears isRefreshing` — `FakeOrchestrator` gated by a
   `CompletableDeferred<CheckOutcome>`; after `refreshResults()` assert `calls == 1` and
   `isRefreshing`; complete the gate; `advanceUntilIdle()`; assert `!isRefreshing`.
8. `second refresh while running is ignored` — two calls with the gate open → `calls == 1`.
9. `not started outcome yields not started without snapshot` — `CheckOutcome.NotStarted` →
   `drawStatus == NotStarted`, `statusMessage == null`.
10. `unavailable outcome yields offline and hides source error` —
    `CheckOutcome.Unavailable(SourceStatus(lastError = "europapress: HTTP 500"))` →
    `drawStatus == Offline`, `statusMessage == null`, no state field contains `"HTTP 500"`.
11. `thrown exception yields error status without snapshot` — orchestrator throws
    `IOException("boom")` → `drawStatus == Error(CHECK_ERROR_MESSAGE)`,
    `statusMessage == CHECK_ERROR_MESSAGE`, `isRefreshing == false`.
12. `thrown exception keeps cached results with stale warning` — snapshot present; orchestrator
    throws → `drawStatus == Finished`, décimos/awards intact, `statusMessage ==
    STALE_RESULTS_WARNING`.
13. `stale outcome keeps cached results with stale warning` — `CheckOutcome.Stale(snapshot,
    SourceStatus(isDegraded = true))` → `drawStatus == Finished`,
    `statusMessage == STALE_RESULTS_WARNING`.
14. `degraded live outcome sets degraded warning` — `CheckOutcome.Live(snapshot,
    SourceStatus(isDegraded = true))` → `statusMessage == DEGRADED_SOURCES_WARNING`.
15. `clean live outcome clears a previous warning` — after a stale outcome, a clean
    `Live`/`Unchanged` → `statusMessage == null`.
16. `delete failure keeps the existing error message` — repository `delete` throws →
    `errorMessage == "No se pudo eliminar el décimo. Inténtalo de nuevo."`;
    `clearError()` resets it.
17. `repository failure yields the load error state` — `observeAll()` throws →
    `isLoading == false`, `errorMessage == "No se pudieron cargar los décimos."`.

Cancellation rethrow (AC8) is not unit-tested because `viewModelScope` has no injectable
exception handler; it is verified by code inspection against §11.

**`DecimosTimestampFormatTest`** (new, `ui/decimos`):
- `formatDrawTimestamp(Instant.parse("2026-12-22T09:05:00Z").toEpochMilli()) == "22/12/2026 10:05"`
- `formatDrawTimestamp(Instant.parse("2026-07-01T10:00:00Z").toEpochMilli()) == "01/07/2026 12:00"`
- `formatDrawTimestamp(0L) == "01/01/1970 01:00"`

### 15.2 Hostile / edge cases covered

- Duplicate taps on "Actualizar" (cases 7, 8).
- Zero-played and non-winning décimos (cases 5, 6).
- Partial snapshot / in-progress draw (case 4).
- Corrupt persisted snapshot row (Task 1 test 4) — treated as no snapshot, no crash.
- Snapshot for another year (Task 1 test 3) — ignored.
- Source failure with cached results vs. without cache (cases 10–13).
- Source error strings leaking into UI state (case 10).
- Throwing orchestrator (cases 11, 12) — no crash, flag cleared.
- Delete failure regression (case 16).

Not reachable through the app and not guarded: a décimo with an absurd `amountPlayedCents`
(> ~4.6e14) would make `Money.scaledByPlayedCents` throw `ArithmeticException`; the form caps
amounts at `DecimoFormValidator.MAX_AMOUNT_CENTS = 99_999_999`. The combine `.catch` would
turn such a failure into the load-error state.

### 15.3 Commands

From the repository root (Windows PowerShell):

```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
```

Focused runs while implementing:

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests "dev.sergi.loteria.data.snapshot.RoomSnapshotStoreTest" --tests "dev.sergi.loteria.data.source.FallbackOrchestratorTest" --tests "dev.sergi.loteria.ui.decimos.DecimosViewModelTest" --tests "dev.sergi.loteria.ui.decimos.DecimosTimestampFormatTest"
```

Optional/informational (may surface pre-existing findings):

```powershell
.\gradlew.bat :app:lintDebug
```

### 15.4 Manual smoke (emulator or device, debug build)

1. Fresh install (or clear app data). Open the app. Expected: status card shows
   "Sorteo 22 dic 2026" and "Sin datos todavía"; "Total jugado 0 €"; "Total ganado —";
   no attribution; empty state; no network activity on open.
2. Add décimo `79432` with 20 € and comment "prueba". Expected: row shows `79432`,
   `20 € jugados`, comment; no prize lines; "Total jugado 20 €".
3. Tap "Actualizar" with network. Expected: button disabled with spinner while running; then
   a status label (`Sorteo en curso` or `Sorteo finalizado`), a timestamp
   `Última actualización: dd/MM/yyyy HH:mm`, attribution "Datos: Europa Press / RTVE" and the
   disclaimer. If the draw table contains `79432` (Gordo), the row shows
   `1º: 400.000 €` and "Total ganado 400.000 €"; otherwise no prize line and "Total ganado 0 €".
4. Enable airplane mode and tap "Actualizar" again. Expected: cached status, totals, prize
   lines and attribution remain; a warning line appears
   ("No se pudo actualizar. Se muestran los últimos resultados guardados." or
   "Algunas fuentes no respondieron. Los resultados pueden no estar actualizados.").
5. With results present, confirm a winning number shows one line per award and a
   non-winning number shows no extra line (no "Sin premio").
6. Clear app data, keep airplane mode, tap "Actualizar". Expected: status "Sin conexión",
   "Sin datos todavía", no attribution, no prize lines, "Total ganado —".
7. Delete the décimo via the dialog, cancel once and confirm once; edit a décimo and return;
   open "Simulación" from the top bar and add a décimo from the FAB. All behave as before.
8. Rotate the device on the décimos screen. Expected: state is restored from the ViewModel
   (no automatic `check()`; no crash).

## 16. Risks and Assumptions

- **Draw-year rollover (accepted).** After 1 January 2027 the app still checks and observes
  2026 because `DRAW_YEAR` is fixed. A later milestone must derive the year or move the
  constant. Documented in the `AppContainer` comment.
- **`lastUpdateMillis` is the local fetch time.** RTVE provides no upstream timestamp, so
  `fetchedAt` is the only uniform value; users see when the app last retrieved the table, not
  when the source last updated it.
- **Duplicate award labels.** Two awards of the same category (e.g. two "Centena" lines)
  render identically. Accepted; aggregation is out of scope.
- **Corrupt-row semantics.** `toDomain()` maps corrupt rows to `null`, so a corrupt cached row
  looks like "no results" (no warning). Matches existing `load()` behavior; no change.
- **Fake DAO fidelity.** The JVM test fake approximates Room invalidation with a
  `MutableStateFlow`; real Room `Flow` behavior is not exercised by JVM tests. The existing
  `LoteriaDatabaseInstrumentedTest` covers the database itself and is not modified.
- **External sources in smoke.** Live results depend on Europa Press / RTVE availability;
  steps 3–5 may show only `NotStarted` or a stale/unavailable state if the sources are down.
  Offline behavior is still verifiable with steps 4 and 6.
- **Status label wording.** `Pending` reuses the old banner text "Sorteo 22 dic 2026" so the
  screen stays neutral before the first manual check; it is not a "loading" claim.
- **Integer overflow.** Not reachable via the form (see §15.2); no extra guard added.
- **Assumption A1–A6** in §6 hold; if `Fixture2025` or `PrizeEngine` change, the ViewModel
  tests must be revisited.

## 17. Auto-Forecast

- `estimated_scope`: **medium** (main code roughly 200–300 changed lines; tests roughly
  250–350 lines).
- `affected_files`:
  - `app/src/main/java/dev/sergi/loteria/data/source/ResultsOrchestrator.kt` (new)
  - `app/src/main/java/dev/sergi/loteria/data/source/FallbackOrchestrator.kt`
  - `app/src/main/java/dev/sergi/loteria/data/snapshot/SnapshotStore.kt`
  - `app/src/main/java/dev/sergi/loteria/data/snapshot/RoomSnapshotStore.kt`
  - `app/src/main/java/dev/sergi/loteria/data/local/DrawSnapshotDao.kt`
  - `app/src/main/java/dev/sergi/loteria/AppContainer.kt`
  - `app/src/main/java/dev/sergi/loteria/ui/LoteriaApp.kt`
  - `app/src/main/java/dev/sergi/loteria/ui/decimos/DecimosViewModel.kt`
  - `app/src/main/java/dev/sergi/loteria/ui/decimos/DecimosScreen.kt`
  - `app/src/test/java/dev/sergi/loteria/data/snapshot/RoomSnapshotStoreTest.kt`
  - `app/src/test/java/dev/sergi/loteria/data/source/FallbackOrchestratorTest.kt`
  - `app/src/test/java/dev/sergi/loteria/ui/decimos/DecimosViewModelTest.kt` (new)
  - `app/src/test/java/dev/sergi/loteria/ui/decimos/DecimosTimestampFormatTest.kt` (new)
  - `app/src/test/java/dev/sergi/loteria/testutil/MainDispatcherRule.kt` (new)
- `suggested_phases`: none required, but offer the optional split **A = Tasks 1–3**
  (data + ViewModel, screen mechanically adapted) and **B = Tasks 4–6** (UI wiring + smoke) if
  the reviewer wants smaller diffs.
- `implementation_decisions_count`: 15
- `testing_decisions_count`: 9
- `slices_defined`: 6

## 18. Task Contract

- `objective`: the décimos screen shows draw status, manual refresh, per-décimo prizes,
  "Total jugado"/"Total ganado", and attribution/disclaimer from the persisted snapshot,
  with no automatic network check and no schema or dependency change.
- `success_criteria`: AC1–AC17 in §14 are true; `:app:testDebugUnitTest` and
  `:app:assembleDebug` pass; manual smoke §15.4 steps 1–8 behave as specified.
- `non_goals`: background polling, WorkManager, push notifications, automatic check on open,
  year rollover, raw source error text, Room version bump, new dependencies, simulation/edit/
  notification changes, Compose UI tests.
- `assumptions`: A1–A6 in §6; `Fixture2025` is final with `expectedPlayedCents = 2000`; no
  repository-root `AGENTS.md`.
- `open_questions`: none (lead decisions 1–6 adopted; see §8).
- `accepted_tradeoffs`: fixed draw year 2026; `lastUpdateMillis` is `fetchedAt`; duplicate
  award category labels not aggregated; `Pending` label reuses "Sorteo 22 dic 2026";
  attribution placed above the list instead of as a footer; cancellation rethrow verified by
  inspection only.
- `validation`: `.\gradlew.bat :app:testDebugUnitTest`, `.\gradlew.bat :app:assembleDebug`,
  manual smoke §15.4.
- `ask_abort_triggers`: a Room schema/version change appears necessary; a new dependency is
  needed; `PrizeEngine` or `DrawSnapshot` semantics must change; a test cannot be made
  deterministic without changing production behavior; the live sources' `CheckOutcome`
  contract does not match §10.7.

## 19. Result Contract

- `status`: `pass`
- `summary`: completed and rewrote `docs/specs/m5-results-ui-wiring.md` from the truncated
  partial spec; fixed the corruption after §2.7; added data-layer, state-model, refresh,
  UI-copy, task, acceptance-criteria, validation, risk, and forecast sections aligned with the
  verified code facts and the six lead decisions.
- `artifacts`: `docs/specs/m5-results-ui-wiring.md` (only file written; no application code
  or tests touched).
- `next_recommended`: `developer` (Task 1 first; optional Phase A/B split if `reviewer`
  prefers smaller diffs), then `reviewer` with `oak-adversarial-review`.
- `suggested_next_steps`:
  1. `developer` executes Tasks 1–3 (Phase A) and runs the focused unit tests.
  2. `developer` executes Tasks 4–5 (Phase B UI) and the timestamp test.
  3. `developer` runs full `:app:testDebugUnitTest`, `:app:assembleDebug`, and manual smoke
     §15.4.
  4. `reviewer` verifies AC1–AC17 against the diff.
- `risks`: draw-year rollover after 1 January 2027; `fetchedAt`-based timestamp; duplicate
  award labels; JVM fake does not exercise real Room invalidation; live sources may be
  unavailable during smoke.
- `skill_resolution`: used `oak-enrich-task` as a completeness checklist (reuse list, hostile
  cases, affected files, explicit decisions instead of silent open questions). No
  `Skill Resolution` block was present, so the global skill list was used. Skipped
  `security-and-hardening` (no new untrusted input or storage surface beyond an existing Room
  read), `test-driven-development` (owned by `developer`), and `documentation-and-adrs` (the
  spec itself records the decisions; no ADR requested).
