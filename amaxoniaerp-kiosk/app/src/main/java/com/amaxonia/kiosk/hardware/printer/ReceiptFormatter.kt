package com.amaxonia.kiosk.hardware.printer

import com.amaxonia.kiosk.core.network.KioskPaymentResponse
import com.amaxonia.kiosk.core.network.KioskReceipt
import com.amaxonia.kiosk.ui.components.displayText

object ReceiptFormatter {
    private const val LINE_WIDTH = 48

    fun formatCustomerReceipt(payment: KioskPaymentResponse): String {
        val receipt = payment.receipt
        val taxId = if (receipt.isVenezuela) "RIF" else "RUC"
        return buildString {
            appendHeader(receipt, taxId)
            appendOrder(receipt, taxId)
            appendItems(receipt)
            appendTotals(receipt)
            appendPayment(receipt)
            appendFiscalData(payment)
            appendLine("=".repeat(LINE_WIDTH))
            appendLine(center("¡Gracias por su visita!"))
        }
    }

    private val KioskReceipt.isVenezuela: Boolean
        get() = country.equals("VE", ignoreCase = true)

    private fun StringBuilder.appendHeader(
        receipt: KioskReceipt,
        taxId: String,
    ) {
        appendLine(center(receipt.companyName))
        if (!receipt.ruc.isNullOrBlank()) {
            appendLine(center(if (!receipt.dv.isNullOrBlank()) "$taxId: ${receipt.ruc}-${receipt.dv}" else "$taxId: ${receipt.ruc}"))
        }
        if (!receipt.address.isNullOrBlank()) {
            appendLine(center(receipt.address))
        }
        appendLine("=".repeat(LINE_WIDTH))
    }

    private fun StringBuilder.appendOrder(
        receipt: KioskReceipt,
        taxId: String,
    ) {
        appendLine(center("*** ORDEN: ${receipt.orderNumber} ***"))
        appendLine("MODALIDAD: ${receipt.diningMode}")
        if (!receipt.tableTent.isNullOrBlank()) {
            appendLine("PORTAMESA / MESA: #${receipt.tableTent}")
        }
        appendLine("CLIENTE: ${receipt.customerName}")
        appendLine("ID / $taxId: ${receipt.customerId}")
        appendLine("FECHA: ${receipt.date}")
        appendLine("-".repeat(LINE_WIDTH))
    }

    private fun StringBuilder.appendItems(receipt: KioskReceipt) {
        appendLine(twoColumns("DESCRIPCION", "TOTAL"))
        appendLine("-".repeat(LINE_WIDTH))
        receipt.lines.forEach { line ->
            appendLine(twoColumns("${line.qty}x ${line.description}", line.total))
            line.modifiers.forEach { mod -> appendLine("   + $mod") }
        }
        appendLine("-".repeat(LINE_WIDTH))
    }

    private fun StringBuilder.appendTotals(receipt: KioskReceipt) {
        appendLine(twoColumns("SUBTOTAL:", receipt.subtotal))
        appendLine(twoColumns("IMPUESTO:", receipt.tax))
        appendLine(twoColumns("TOTAL A PAGAR:", receipt.total))
        receipt.charge?.let { charge ->
            appendLine(twoColumns("TOTAL PAGADO:", charge.displayText()))
            appendLine(twoColumns("TASA:", charge.rate))
        }
        appendLine("-".repeat(LINE_WIDTH))
    }

    /** Some terminals (Venezuela) do not tell the card digits nor the authorization. */
    private fun StringBuilder.appendPayment(receipt: KioskReceipt) {
        val card = if (receipt.paymentLast4.isBlank()) "" else " ****${receipt.paymentLast4}"
        val authorization = if (receipt.paymentAuthCode.isBlank()) "" else "AUT: ${receipt.paymentAuthCode}   "
        appendLine("METODO DE PAGO: ${receipt.paymentBrand}$card")
        appendLine("${authorization}REF: ${receipt.paymentReference}")
        appendLine("-".repeat(LINE_WIDTH))
    }

    private fun StringBuilder.appendFiscalData(payment: KioskPaymentResponse) {
        val invoice = payment.invoice
        if (invoice == null) {
            if (payment.status == "PAID_PENDING_INVOICE") {
                appendLine(center("*** PAGO PENDIENTE DE FACTURAR ***"))
                appendLine(center("Conserve este comprobante para su factura."))
            }
            return
        }
        if (payment.receipt.isVenezuela) {
            // In Venezuela only a fiscal printer issues the fiscal invoice; this slip must not claim to be one.
            appendLine(center("CONTROL INTERNO: ${invoice.codFactura}"))
            appendLine(center("ESTE TICKET NO ES UNA FACTURA FISCAL"))
        } else {
            appendLine(center("FACTURA FISCAL: ${invoice.codFactura}"))
        }
        listOf("CUFE" to invoice.cufe, "FECHA DGI" to invoice.fechaRecepcionDGI, "N° CONTROL" to invoice.numeroControl)
            .filterNot { (_, value) -> value.isNullOrBlank() }
            .forEach { (label, value) -> appendLine("$label: $value") }
    }

    fun formatKitchenTicket(payment: KioskPaymentResponse): String {
        val sb = StringBuilder()
        val receipt = payment.receipt

        sb.appendLine("=".repeat(LINE_WIDTH))
        sb.appendLine(center("*** TICKET DE COCINA ***"))
        sb.appendLine("=".repeat(LINE_WIDTH))
        sb.appendLine(center("ORDEN: ${receipt.orderNumber}"))
        sb.appendLine("MODALIDAD: ${receipt.diningMode}")
        if (!receipt.tableTent.isNullOrBlank()) {
            sb.appendLine("MESA: #${receipt.tableTent}")
        }
        sb.appendLine("HORA: ${receipt.date}")
        sb.appendLine("-".repeat(LINE_WIDTH))

        receipt.lines.forEach { line ->
            sb.appendLine("${line.qty}x  ${line.description}")
            line.modifiers.forEach { mod ->
                sb.appendLine("   * $mod")
            }
        }

        sb.appendLine("=".repeat(LINE_WIDTH))
        return sb.toString()
    }

    fun center(
        text: String,
        width: Int = LINE_WIDTH,
    ): String {
        if (text.length >= width) return text.take(width)
        val left = (width - text.length) / 2
        val right = width - text.length - left
        return " ".repeat(left) + text + " ".repeat(right)
    }

    fun twoColumns(
        left: String,
        right: String,
        width: Int = LINE_WIDTH,
    ): String {
        val availableLeft = width - right.length - 1
        val truncatedLeft = if (left.length > availableLeft) left.take(availableLeft) else left
        val padding = width - truncatedLeft.length - right.length
        return truncatedLeft + " ".repeat(maxOf(1, padding)) + right
    }

    fun createDiagnosticReceipt(): KioskPaymentResponse {
        return KioskPaymentResponse(
            orderNumber = "TEST-999",
            status = "COMPLETED",
            invoice =
                com.amaxonia.kiosk.core.network.KioskInvoiceInfo(
                    codFactura = "DIAG-0001",
                    cufe = null,
                    qr = "https://amaxonia.com/diag",
                ),
            dispatch = "RETIRO_MOSTRADOR",
            receipt =
                com.amaxonia.kiosk.core.network.KioskReceipt(
                    companyName = "AMAXONIA KIOSK - TEST DE IMPRESIÓN",
                    ruc = "8-888-8888",
                    dv = "88",
                    address = "Terminal K2 - Verificación de Hardware",
                    orderNumber = "TEST-999",
                    diningMode = "COMER_AQUI",
                    tableTent = "01",
                    customerName = "Técnico de Servicio",
                    customerId = "0-000-000",
                    date = "2026-10-05 12:00:00",
                    lines =
                        listOf(
                            com.amaxonia.kiosk.core.network.KioskReceiptLine(
                                qty = 1,
                                description = "Verificación de Impresión 80mm",
                                price = "0.00",
                                total = "0.00",
                                modifiers = listOf("Cabezal térmico OK", "Cortador de papel OK"),
                            ),
                        ),
                    subtotal = "0.00",
                    tax = "0.00",
                    total = "0.00",
                    paymentBrand = "PRUEBA",
                    paymentLast4 = "0000",
                    paymentAuthCode = "AUTHTEST",
                    paymentReference = "REFTEST",
                    invoiceNumber = "DIAG-0001",
                    cufe = null,
                    qr = "https://amaxonia.com/diag",
                ),
        )
    }
}
