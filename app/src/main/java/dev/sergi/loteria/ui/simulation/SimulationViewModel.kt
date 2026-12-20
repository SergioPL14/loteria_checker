package dev.sergi.loteria.ui.simulation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.sergi.loteria.data.DecimoRepository
import dev.sergi.loteria.data.model.Decimo
import dev.sergi.loteria.notifications.NotificationTexts
import dev.sergi.loteria.simulation.SimulationEngine
import dev.sergi.loteria.simulation.SimulationEvent
import dev.sergi.loteria.simulation.SimulationFixture
import dev.sergi.loteria.simulation.SimulationInput
import dev.sergi.loteria.simulation.SimulationSchedule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SimulationFeedEntry(
    val key: String,
    val title: String,
    val text: String,
    val isPrize: Boolean,
)

data class SavedDecimosState(
    val decimos: List<Decimo> = emptyList(),
    val totalPlayedCents: Long = 0L,
)

data class SimulationUiState(
    val runId: String? = null,
    val isRunning: Boolean = false,
    val isCompleted: Boolean = false,
    val isStopped: Boolean = false,
    val durationMillis: Long = SimulationSchedule.DURATION_MILLIS,
    val elapsedMillis: Long = 0L,
    val revealedMajors: Int = 0,
    val revealedPedrea: Int = 0,
    val prizesFound: Int = 0,
    val feed: List<SimulationFeedEntry> = emptyList(),
    val statusMessage: String? = null,
)

class SimulationViewModel(
    private val decimoRepository: DecimoRepository,
    private val engine: SimulationEngine,
    private val fixture: SimulationFixture,
    private val runIdFactory: () -> String,
) : ViewModel() {
    val savedDecimos: StateFlow<SavedDecimosState> = decimoRepository.observeAll()
        .map { decimos ->
            SavedDecimosState(
                decimos = decimos,
                totalPlayedCents = decimos.fold(0L) { total, decimo ->
                    total + decimo.amountPlayedCents
                },
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SavedDecimosState(),
        )

    private val _uiState = MutableStateFlow(SimulationUiState())
    val uiState: StateFlow<SimulationUiState> = _uiState.asStateFlow()

    private var simulationJob: Job? = null

    fun startSimulation() {
        if (_uiState.value.isRunning || simulationJob?.isActive == true) return
        val runId = runIdFactory()
        _uiState.value = SimulationUiState(
            runId = runId,
            isRunning = true,
            durationMillis = SimulationSchedule.DURATION_MILLIS,
        )
        simulationJob = viewModelScope.launch {
            val decimos = try {
                decimoRepository.observeAll().first()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _uiState.value = SimulationUiState(
                    statusMessage = "No se pudieron cargar los décimos.",
                )
                return@launch
            }
            if (decimos.isEmpty()) {
                _uiState.value = SimulationUiState(
                    statusMessage = "Añade un décimo para simular",
                )
                return@launch
            }
            try {
                engine.run(SimulationInput(fixture = fixture, decimos = decimos, runId = runId)) { event ->
                    handleEvent(event)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isRunning = false,
                        statusMessage = "No se pudo completar la simulación.",
                    )
                }
            }
        }
    }

    fun stopSimulation() {
        val job = simulationJob
        simulationJob = null
        job?.cancel()
        _uiState.update {
            if (it.isRunning) {
                it.copy(
                    isRunning = false,
                    isStopped = true,
                    statusMessage = "Simulación detenida.",
                )
            } else {
                it
            }
        }
    }

    private fun handleEvent(event: SimulationEvent) {
        when (event) {
            is SimulationEvent.Started -> _uiState.update {
                it.copy(
                    runId = event.runId,
                    durationMillis = event.durationMillis,
                    elapsedMillis = 0L,
                    isRunning = true,
                )
            }

            is SimulationEvent.Progress -> _uiState.update {
                it.copy(
                    elapsedMillis = event.elapsedMillis,
                    revealedMajors = event.revealedMajors,
                    revealedPedrea = event.revealedPedrea,
                )
            }

            is SimulationEvent.Major -> _uiState.update { state ->
                val major = event.announcement
                state.copy(
                    feed = state.feed + SimulationFeedEntry(
                        key = "major:${major.runId}:${major.slot}:${major.number}",
                        title = NotificationTexts.majorTitle(major),
                        text = NotificationTexts.majorText(major),
                        isPrize = false,
                    ),
                )
            }

            is SimulationEvent.Prize -> _uiState.update { state ->
                val prize = event.prize
                state.copy(
                    prizesFound = state.prizesFound + 1,
                    feed = state.feed + SimulationFeedEntry(
                        key = "prize:${prize.eventKey.value}",
                        title = NotificationTexts.prizeTitle(prize),
                        text = NotificationTexts.prizeText(prize),
                        isPrize = true,
                    ),
                )
            }

            is SimulationEvent.Finished -> _uiState.update {
                it.copy(
                    isRunning = false,
                    isCompleted = true,
                    elapsedMillis = event.elapsedMillis,
                    prizesFound = event.prizesFound,
                )
            }
        }
    }

    companion object {
        fun factory(
            decimoRepository: DecimoRepository,
            engine: SimulationEngine,
            fixture: SimulationFixture,
            runIdFactory: () -> String,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                SimulationViewModel(
                    decimoRepository = decimoRepository,
                    engine = engine,
                    fixture = fixture,
                    runIdFactory = runIdFactory,
                )
            }
        }
    }
}
