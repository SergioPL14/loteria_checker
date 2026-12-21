package dev.sergi.loteria.ui.decimos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.sergi.loteria.data.DecimoRepository
import dev.sergi.loteria.data.model.Decimo
import dev.sergi.loteria.data.snapshot.DrawSnapshot
import dev.sergi.loteria.data.snapshot.SnapshotStore
import dev.sergi.loteria.data.source.CheckOutcome
import dev.sergi.loteria.data.source.ResultsOrchestrator
import dev.sergi.loteria.domain.Award
import dev.sergi.loteria.domain.PrizeEngine
import dev.sergi.loteria.domain.sumScaledCents
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal const val STALE_RESULTS_WARNING =
    "No se pudo actualizar. Se muestran los últimos resultados guardados."
internal const val DEGRADED_SOURCES_WARNING =
    "Algunas fuentes no respondieron. Los resultados pueden no estar actualizados."
internal const val CHECK_ERROR_MESSAGE =
    "No se pudo comprobar el sorteo. Inténtalo de nuevo."
private const val LOAD_ERROR_MESSAGE = "No se pudieron cargar los décimos."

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

data class DecimoWithPrize(
    val decimo: Decimo,
    val awards: List<Award>,
    val totalWonCents: Long,
)

sealed interface DrawStatus {
    object Pending : DrawStatus
    object NotStarted : DrawStatus
    object InGame : DrawStatus
    object Finished : DrawStatus
    object Offline : DrawStatus
    data class Error(val message: String) : DrawStatus
}

private data class RefreshState(
    val isRefreshing: Boolean = false,
    /** Last terminal outcome when no snapshot exists; cleared by snapshot-bearing outcomes. */
    val terminalStatus: DrawStatus? = null,
    /** Warning shown alongside existing results; null when nothing is degraded. */
    val warning: String? = null,
)

class DecimosViewModel(
    private val repository: DecimoRepository,
    private val snapshotStore: SnapshotStore,
    private val orchestrator: ResultsOrchestrator,
    private val drawYear: Int,
) : ViewModel() {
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
                        errorMessage = LOAD_ERROR_MESSAGE,
                    ),
                )
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = DecimosUiState(),
            )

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

    fun deleteDecimo(id: Long) {
        viewModelScope.launch {
            try {
                repository.delete(id)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                errorMessage.value = "No se pudo eliminar el décimo. Inténtalo de nuevo."
            }
        }
    }

    fun clearError() {
        errorMessage.value = null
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

    companion object {
        fun factory(
            repository: DecimoRepository,
            snapshotStore: SnapshotStore,
            orchestrator: ResultsOrchestrator,
            drawYear: Int,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                DecimosViewModel(repository, snapshotStore, orchestrator, drawYear)
            }
        }
    }
}
