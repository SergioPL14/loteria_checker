package dev.sergi.loteria.ui.decimos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.sergi.loteria.data.DecimoRepository
import dev.sergi.loteria.data.model.Decimo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DecimosUiState(
    val decimos: List<Decimo> = emptyList(),
    val totalPlayedCents: Long = 0L,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
)

class DecimosViewModel(
    private val repository: DecimoRepository,
) : ViewModel() {
    private val errorMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<DecimosUiState> =
        combine(repository.observeAll(), errorMessage) { decimos, error ->
            DecimosUiState(
                decimos = decimos,
                totalPlayedCents = decimos.fold(0L) { total, decimo -> total + decimo.amountPlayedCents },
                isLoading = false,
                errorMessage = error,
            )
        }
            .catch {
                emit(
                    DecimosUiState(
                        isLoading = false,
                        errorMessage = "No se pudieron cargar los décimos.",
                    ),
                )
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = DecimosUiState(),
            )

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

    companion object {
        fun factory(repository: DecimoRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { DecimosViewModel(repository) }
        }
    }
}
