package com.amaxonia.kiosk.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.amaxonia.kiosk.data.db.PendingPayment
import com.amaxonia.kiosk.domain.checkout.PaymentReviewUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PaymentReviewUiState(
    val payments: List<PendingPayment> = emptyList(),
    val isBusy: Boolean = false,
    val error: String? = null,
)

/** Staff list of card charges whose answer was lost; each one is settled after looking at the terminal. */
class PaymentReviewViewModel(
    private val review: PaymentReviewUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(PaymentReviewUiState())
    val uiState: StateFlow<PaymentReviewUiState> = _uiState.asStateFlow()

    fun refresh() {
        viewModelScope.launch { reload(error = null) }
    }

    fun confirmCharged(
        payment: PendingPayment,
        reference: String,
    ) = settle { review.confirmCharged(payment, reference) }

    fun confirmNotCharged(payment: PendingPayment) = settle { review.confirmNotCharged(payment) }

    private fun settle(action: suspend () -> Result<Unit>) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch { reload(error = action().exceptionOrNull()?.message) }
    }

    private suspend fun reload(error: String?) {
        _uiState.value = PaymentReviewUiState(payments = review.pending(), error = error)
    }
}
