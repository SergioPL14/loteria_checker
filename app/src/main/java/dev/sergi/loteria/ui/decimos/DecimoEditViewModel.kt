package dev.sergi.loteria.ui.decimos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.sergi.loteria.data.DecimoRepository
import dev.sergi.loteria.data.model.Decimo
import dev.sergi.loteria.domain.formatEuroInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DecimoEditUiState(
    val decimoId: Long? = null,
    val isLoading: Boolean = false,
    val loadError: String? = null,
    val numberInput: String = "",
    val amountInput: String = formatEuroInput(DecimoFormValidator.DEFAULT_AMOUNT_CENTS),
    val selectedPresetCents: Long? = DecimoFormValidator.DEFAULT_AMOUNT_CENTS,
    val commentInput: String = "",
    val numberError: String? = null,
    val amountError: String? = null,
    val commentError: String? = null,
    val formError: String? = null,
    val isSaving: Boolean = false,
    val saved: Boolean = false,
    val deleted: Boolean = false,
    val originalCreatedAt: Long = 0L,
)

class DecimoEditViewModel(
    private val repository: DecimoRepository,
    private val decimoId: Long?,
    private val clock: () -> Long,
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        DecimoEditUiState(
            decimoId = decimoId,
            isLoading = decimoId != null,
        ),
    )
    val uiState: StateFlow<DecimoEditUiState> = _uiState.asStateFlow()

    init {
        if (decimoId != null) {
            viewModelScope.launch {
                try {
                    val existing = repository.getById(decimoId)
                    if (existing == null) {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                loadError = "No se encontró el décimo.",
                            )
                        }
                    } else {
                        val amountInput = formatEuroInput(existing.amountPlayedCents)
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                decimoId = existing.id,
                                numberInput = existing.number,
                                amountInput = amountInput,
                                selectedPresetCents = selectedPresetFor(amountInput),
                                commentInput = existing.comment.orEmpty(),
                                originalCreatedAt = existing.createdAt,
                            )
                        }
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            loadError = "No se pudo cargar el décimo.",
                        )
                    }
                }
            }
        }
    }

    fun onNumberChange(value: String) {
        _uiState.update {
            it.copy(
                // Keep the string state so leading zeros are preserved; a sixth
                // digit is kept so validation can reject it with an inline error.
                numberInput = value.filter { char -> char in '0'..'9' }.take(6),
                numberError = null,
                formError = null,
            )
        }
    }

    fun onAmountChange(value: String) {
        val filtered = value
            .filter { char -> char in '0'..'9' || char == ',' || char == '.' }
            .take(12)
        _uiState.update {
            it.copy(
                amountInput = filtered,
                selectedPresetCents = selectedPresetFor(filtered),
                amountError = null,
                formError = null,
            )
        }
    }

    fun onPresetAmount(cents: Long) {
        _uiState.update {
            it.copy(
                amountInput = formatEuroInput(cents),
                selectedPresetCents = cents,
                amountError = null,
                formError = null,
            )
        }
    }

    private fun selectedPresetFor(amountInput: String): Long? {
        val cents = (DecimoFormValidator.parseEuroInput(amountInput)
            as? DecimoFormValidator.EuroParseResult.Valid)
            ?.cents
            ?: return null
        return cents.takeIf { it in DecimoFormValidator.AMOUNT_PRESETS_CENTS }
    }

    fun onCommentChange(value: String) {
        _uiState.update {
            it.copy(
                commentInput = value,
                commentError = DecimoFormValidator.validateComment(value),
                formError = null,
            )
        }
    }

    fun save() {
        val snapshot = _uiState.value
        if (snapshot.isLoading || snapshot.isSaving || snapshot.loadError != null) return

        val numberError = DecimoFormValidator.validateNumber(snapshot.numberInput)
        val amountResult = DecimoFormValidator.parseEuroInput(snapshot.amountInput)
        val amountError = (amountResult as? DecimoFormValidator.EuroParseResult.Invalid)?.message
        val commentError = DecimoFormValidator.validateComment(snapshot.commentInput)
        if (numberError != null || amountError != null || commentError != null) {
            _uiState.update {
                it.copy(
                    numberError = numberError,
                    amountError = amountError,
                    commentError = commentError,
                )
            }
            return
        }

        val cents = (amountResult as DecimoFormValidator.EuroParseResult.Valid).cents
        val normalizedComment = DecimoFormValidator.normalizeComment(snapshot.commentInput)
        _uiState.update {
            it.copy(
                isSaving = true,
                numberError = null,
                amountError = null,
                commentError = null,
                formError = null,
            )
        }

        viewModelScope.launch {
            try {
                val existingId = snapshot.decimoId
                if (existingId != null) {
                    repository.update(
                        Decimo(
                            id = existingId,
                            number = snapshot.numberInput,
                            amountPlayedCents = cents,
                            comment = normalizedComment,
                            createdAt = snapshot.originalCreatedAt,
                        ),
                    )
                } else {
                    repository.add(
                        number = snapshot.numberInput,
                        amountPlayedCents = cents,
                        comment = normalizedComment,
                        createdAt = clock(),
                    )
                }
                _uiState.update { it.copy(isSaving = false, saved = true) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        formError = "No se pudo guardar el décimo. Inténtalo de nuevo.",
                    )
                }
            }
        }
    }

    fun delete() {
        val id = _uiState.value.decimoId ?: return
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true, formError = null) }
        viewModelScope.launch {
            try {
                repository.delete(id)
                _uiState.update { it.copy(isSaving = false, deleted = true) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        formError = "No se pudo eliminar el décimo. Inténtalo de nuevo.",
                    )
                }
            }
        }
    }

    companion object {
        fun factory(
            repository: DecimoRepository,
            decimoId: Long?,
            clock: () -> Long,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { DecimoEditViewModel(repository, decimoId, clock) }
        }
    }
}
