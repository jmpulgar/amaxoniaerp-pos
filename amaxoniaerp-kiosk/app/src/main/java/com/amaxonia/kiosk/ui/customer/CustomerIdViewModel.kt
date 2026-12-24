package com.amaxonia.kiosk.ui.customer

import androidx.lifecycle.ViewModel
import com.amaxonia.kiosk.domain.cart.OrderGraph
import com.amaxonia.kiosk.domain.customer.CustomerDocument
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

private const val MAX_DV_LENGTH = 4
private const val MAX_NAME_LENGTH = 80
private const val MAX_ADDRESS_LENGTH = 120
private const val MIN_ADDRESS_LENGTH = 4

/** Which field the on-screen numeric keypad is typing into. */
enum class CustomerField { DOC_NUMBER, DV }

/** First thing missing in the invoice form. */
enum class CustomerFormError { DOCUMENT, NAME, ADDRESS }

data class CustomerIdUiState(
    val documents: List<CustomerDocument> = CustomerDocument.of(null),
    val isCustomBilling: Boolean = false,
    val document: CustomerDocument = documents.first(),
    val docNumber: String = "",
    val dv: String = "",
    val name: String = "",
    val address: String = "",
    val error: CustomerFormError? = null,
    val activeField: CustomerField = CustomerField.DOC_NUMBER,
) {
    val missing: CustomerFormError?
        get() =
            when {
                !document.isComplete(docNumber) -> CustomerFormError.DOCUMENT
                name.isBlank() -> CustomerFormError.NAME
                document.needsAddress && address.trim().length < MIN_ADDRESS_LENGTH -> CustomerFormError.ADDRESS
                else -> null
            }

    val isValid: Boolean
        get() = !isCustomBilling || missing == null
}

class CustomerIdViewModel(
    private val orderGraph: OrderGraph,
    countryCode: String? = null,
) : ViewModel() {
    private val _uiState = MutableStateFlow(CustomerIdUiState(documents = CustomerDocument.of(countryCode)))
    val uiState: StateFlow<CustomerIdUiState> = _uiState.asStateFlow()

    fun toggleCustomBilling(enabled: Boolean) {
        _uiState.update { it.copy(isCustomBilling = enabled, error = null) }
    }

    fun onDocumentChanged(document: CustomerDocument) {
        _uiState.update {
            it.copy(
                document = document,
                docNumber = document.clean(it.docNumber),
                error = null,
                activeField = if (document.hasDv) it.activeField else CustomerField.DOC_NUMBER,
            )
        }
    }

    fun onActiveFieldChanged(field: CustomerField) {
        _uiState.update { it.copy(activeField = field) }
    }

    /** Appends a keypad character to the active field (DV accepts digits only). */
    fun onKeypadInput(char: Char) {
        val current = _uiState.value
        when (current.activeField) {
            CustomerField.DOC_NUMBER -> onDocNumberChanged(current.docNumber + char)
            CustomerField.DV -> if (char.isDigit()) onDvChanged(current.dv + char)
        }
    }

    fun onKeypadBackspace() {
        val current = _uiState.value
        when (current.activeField) {
            CustomerField.DOC_NUMBER -> onDocNumberChanged(current.docNumber.dropLast(1))
            CustomerField.DV -> onDvChanged(current.dv.dropLast(1))
        }
    }

    fun onDocNumberChanged(number: String) {
        _uiState.update { it.copy(docNumber = it.document.clean(number), error = null) }
    }

    fun onDvChanged(dv: String) {
        _uiState.update { it.copy(dv = dv.take(MAX_DV_LENGTH)) }
    }

    fun onNameChanged(name: String) {
        _uiState.update { it.copy(name = name.take(MAX_NAME_LENGTH), error = null) }
    }

    fun onAddressChanged(address: String) {
        _uiState.update { it.copy(address = address.take(MAX_ADDRESS_LENGTH), error = null) }
    }

    fun selectConsumidorFinal(onSuccess: () -> Unit) {
        orderGraph.setCustomer(id = "CF", name = "Consumidor Final")
        onSuccess()
    }

    fun submitCustomCustomer(onSuccess: () -> Unit) {
        val current = _uiState.value
        current.missing?.let { missing ->
            _uiState.update { it.copy(error = missing) }
            return
        }
        orderGraph.setCustomer(
            id = current.document.format(current.docNumber, current.dv),
            name = current.name.trim(),
            address = if (current.document.needsAddress) current.address.trim() else "",
        )
        onSuccess()
    }
}
