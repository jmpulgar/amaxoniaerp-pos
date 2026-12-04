package com.amaxonia.pos.domain.usecase.payment

class ValidatePaymentUseCase {
    fun validatePaymentCondition(
        condition: PaymentCondition,
        clientAllowsCredit: Boolean,
    ): PaymentValidationFailure? =
        if (condition == PaymentCondition.CREDITO && !clientAllowsCredit) {
            PaymentValidationFailure.CreditNotAllowed
        } else {
            null
        }

    fun validateAmount(isPaymentEnough: Boolean): PaymentValidationFailure? =
        if (isPaymentEnough) null else PaymentValidationFailure.InsufficientAmount

    fun validatePaymentMethods(detailCount: Int): PaymentValidationFailure? =
        if (detailCount > 0) null else PaymentValidationFailure.MissingPaymentMethod

    fun validateSaleContext(
        itemCount: Int,
        hasClient: Boolean,
        hasCaja: Boolean,
        hasValidClientId: Boolean = true,
    ): PaymentValidationFailure? =
        when {
            itemCount == 0 -> PaymentValidationFailure.EmptyCart
            !hasClient || !hasValidClientId -> PaymentValidationFailure.MissingClient
            !hasCaja -> PaymentValidationFailure.MissingCaja
            else -> null
        }

    fun validateClientBranch(
        availableBranchCount: Int,
        hasSelectedBranch: Boolean,
    ): PaymentValidationFailure? =
        if (availableBranchCount > 0 && !hasSelectedBranch) {
            PaymentValidationFailure.MissingClientBranch
        } else {
            null
        }

    fun validateSaleReadiness(
        isOnline: Boolean,
        hasCajaSequence: Boolean,
        invalidItemCount: Int,
    ): PaymentValidationFailure? =
        when {
            isOnline && !hasCajaSequence -> PaymentValidationFailure.MissingCajaSequence
            invalidItemCount > 0 -> PaymentValidationFailure.UnsynchronizedItems
            else -> null
        }
}

sealed class PaymentValidationFailure(
    val message: String,
) {
    data object CreditNotAllowed : PaymentValidationFailure("El cliente seleccionado no permite ventas a crédito")

    data object InsufficientAmount : PaymentValidationFailure("El monto recibido no cubre el total")

    data object MissingPaymentMethod : PaymentValidationFailure("Debes indicar al menos una forma de pago válida")

    data object EmptyCart : PaymentValidationFailure("No hay artículos en el carrito")

    data object MissingClient : PaymentValidationFailure("Debes seleccionar un cliente")

    data object MissingCaja : PaymentValidationFailure("Debes seleccionar una caja")

    data object MissingClientBranch : PaymentValidationFailure("Debes seleccionar la sucursal del cliente")

    data object MissingCajaSequence : PaymentValidationFailure("La caja no está abierta o no tiene secuencia activa")

    data object UnsynchronizedItems :
        PaymentValidationFailure("Hay artículos manuales o sin sincronizar que aún no se pueden facturar")
}
