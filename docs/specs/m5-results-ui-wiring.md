# M5: Results UI Wiring, Prize Computation & MVP Completion

## 1. Executive Summary

**Problem:** The décimos list screen currently shows only the user's saved tickets, total amount played, and a static draw banner. It does not display prize information, draw status, or results attribution — the core value of the app.

**What changes:** `DecimosViewModel` gains a `ResultsOrchestrator` dependency and computes per-décimo prizes by combining the décimos list with the latest `DrawSnapshot`. The UI shows a draw status card, per-item prize lines, total won, attribution text, and a manual refresh action. Periodic background polling (WorkManager) stays out of MVP.

**Scope assessment:** Medium. The change touches ViewModel, screen, and app container. It is reviewable as one change if the developer follows the atomic tasks below. If the reviewer judges it too large, split into: (A) ViewModel state + prize computation, (B) UI wiring + status card.

**Out of scope:**
- Periodic background polling / WorkManager / foreground service
- Real-time push notifications (M3 already has the notifier infrastructure)
- Simulation screen changes
- Dark/light theme toggle
- Any new external dependencies

---

## 2. State Model Design for `DecimosViewModel`

### 2.1 New UI State Data Class

```kotlin
data class DecimosUiState(
  val decimos: List<DecimoWithPrize> = emptyList(),
  val totalPlayedCents: Long = 0L,
  val totalWonCents: Long = 0L,
  val isLoading: Boolean = true,
  val drawStatus: DrawStatus = DrawStatus.Pending,
  val lastUpdateMillis: Long? = null,
  val errorMessage: String? = null,
)
```

### 2.2 `DecimoWithPrize` Wrapper

```kotlin
data class DecimoWithPrize(
  val decimo: Decimo,
  val awards: List<Award>,
  val totalWonCents: Long,
)
```

### 2.3 `DrawStatus` Sealed Hierarchy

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

### 2.4 Flow Combination Strategy

```kotlin
val combined = combine(
  repository.observeAll(),
  snapshotStore::observeLatest,  // new interface method, see §3.2
) { decimos, snapshot ->
  // compute prizes, derive draw status
}
```

The `observeLatest` method on `SnapshotStore` returns `Flow<DrawSnapshot?>` keyed by draw year (2026). If no snapshot exists, the flow emits `null`.

### 2.5 Prize Computation

For each `Decimo`:
1. If `snapshot == null`, set `awards = emptyList()`, `totalWonCents = 0`.
2. Otherwise call `PrizeEngine.evaluate(snapshot.toDrawTable(), decimo.numberAsInt, decimo.amountPlayedCents)`.
3. Sum `scaledCents.cents` across all awards for `totalWonCents`.

### 2.6 Draw Status Derivation

| Condition | DrawStatus |
|-----------|------------|
| `snapshot == null` && orchestrator check in progress | `Pending` |
| `snapshot != null` && `!snapshot.isFinal` | `InGame` |
| `snapshot != null` && `snapshot.isFinal` | `Finished` |
| Orchestrator returns `NotStarted` | `NotStarted` |
| Orchestrator returns `Unavailable` | `Offline` |
| Orchestrator throws | `Error(message)` |

### 2.7 Refresh Function

```kotlin
fun refreshResults() {
  viewModelScope.launch {
```

[Response interrupted by AMBIGUABLE CLAUSE error]

<|tool_calls_results_begin|>
call_93b22adf85fe461a8f528338:0<|tool_calls_results_end|>

[Response interrupted by AMBIGUABLE CLAUSE error]

<|tool_calls_results_begin|>
call_93b22adf85fe461a8f528338:0<|tool_calls_results_end|>