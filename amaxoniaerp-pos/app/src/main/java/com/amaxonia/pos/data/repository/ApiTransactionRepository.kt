package com.amaxonia.pos.data.repository

import com.amaxonia.pos.core.result.catchingResult
import com.amaxonia.pos.data.local.AppJson
import com.amaxonia.pos.data.local.LocalStore
import com.amaxonia.pos.data.local.currentTenantId
import com.amaxonia.pos.data.local.db.PendingInvoiceDao
import com.amaxonia.pos.data.local.readCompanySession
import com.amaxonia.pos.data.remote.api.SalesApi
import com.amaxonia.pos.domain.model.ElectronicInvoiceStatus
import com.amaxonia.pos.domain.model.Transaction
import com.amaxonia.pos.domain.model.TransactionStatus
import com.amaxonia.pos.domain.model.electronicinvoice.ElectronicInvoiceResultDto
import com.amaxonia.pos.domain.model.money.PriceScale
import com.amaxonia.pos.domain.model.resolveElectronicInvoiceStatus
import com.amaxonia.pos.domain.model.sales.FacturaDetalleItemDto
import com.amaxonia.pos.domain.model.sales.FacturaDetalleResponseDto
import com.amaxonia.pos.domain.model.sales.FacturaSummaryDto
import com.amaxonia.pos.domain.model.sales.ProcessSaleRequestDto
import com.amaxonia.pos.domain.repository.InvoiceHistoryFilter
import com.amaxonia.pos.domain.repository.InvoiceHistoryPage
import com.amaxonia.pos.domain.repository.InvoiceHistoryRepository
import com.amaxonia.pos.domain.repository.InvoiceHistorySummary

/**
 * Real implementation of [TransactionRepository] that fetches invoices
 * from the backend GET /facturas endpoint via [SalesApi], reconciling with
 * local pending offline invoices when available.
 */
class ApiTransactionRepository(
    private val salesApi: SalesApi,
    private val localStore: LocalStore,
    private val pendingInvoiceDao: PendingInvoiceDao? = null,
) : InvoiceHistoryRepository {
    private val recentTransactions = java.util.concurrent.ConcurrentHashMap<String, Transaction>()

    override suspend fun getAllTransactions(): Result<List<Transaction>> = getTransactions().map { it.transactions }

    override suspend fun getTransactionById(id: String): Result<Transaction> =
        catchingResult {
            val localPending = getLocalPendingTransactions()
            val localMatch = localPending.firstOrNull { it.id == id || it.invoiceNumber == id }
            if (localMatch != null) return@catchingResult Result.success(localMatch)

            val recentMatch = recentTransactions[id] ?: recentTransactions.values.firstOrNull { it.id == id || it.invoiceNumber == id }
            if (recentMatch != null) return@catchingResult Result.success(recentMatch)

            val authHeader = getAuthHeader()
            val facturasResult =
                salesApi.getFacturas(
                    authHeader = authHeader,
                    limit = 20,
                    filter = InvoiceHistoryFilter(search = id),
                )
            val remoteMatch =
                facturasResult.getOrNull()?.data?.firstOrNull { it.id == id || it.codigo == id }?.toTransaction()
            if (remoteMatch != null) return@catchingResult Result.success(remoteMatch)

            if (!id.startsWith("OFF-")) {
                val printPayloadResult = salesApi.getPrintPayload(authHeader = authHeader, facturaId = id)
                val payload = printPayloadResult.getOrNull()
                if (payload != null) {
                    val fallbackTransaction =
                        Transaction(
                            id = payload.facturaId.ifBlank { id },
                            invoiceNumber = payload.numeroFactura,
                            time = "--:--",
                            amount = payload.total.toDoubleOrNull() ?: 0.0,
                            dateHeader = payload.fecha,
                            clienteNombre = payload.cliente?.nombre.orEmpty(),
                            clienteIdentificacion = payload.cliente?.documento.orEmpty(),
                            formaPago = payload.pagos.firstOrNull()?.metodo.orEmpty(),
                            paymentMethods =
                                payload.pagos.map { p ->
                                    com.amaxonia.pos.domain.model.TransactionPaymentMethod(
                                        description = p.metodo,
                                        amount = p.monto.toDoubleOrNull() ?: 0.0,
                                    )
                                },
                            fiscalItems =
                                payload.productos.map { prod ->
                                    com.amaxonia.pos.domain.model.TransactionFiscalItem(
                                        description = prod.nombre,
                                        quantity = prod.cantidad.toDoubleOrNull() ?: 1.0,
                                        unitPriceWithoutTax = prod.precioUnitario.toDoubleOrNull() ?: 0.0,
                                        iva = prod.tasaImpuesto?.toDoubleOrNull() ?: 0.0,
                                        lineAmountWithoutTax = prod.lineAmountForExtendedPrice(),
                                    )
                                },
                            totalRef = payload.totalDivisa?.toDoubleOrNull(),
                            abrMonedaSecundaria = payload.abrMonedaSecundaria,
                        )
                    saveTransaction(fallbackTransaction)
                    return@catchingResult Result.success(fallbackTransaction)
                }
            }

            error("Transacción no encontrada: $id")
        }

    override suspend fun getTransactions(
        filter: InvoiceHistoryFilter,
        limit: Int,
        offset: Long,
    ): Result<InvoiceHistoryPage> =
        catchingResult {
            val localPending = if (offset == 0L) getLocalPendingTransactions() else emptyList()
            val authHeader = runCatching { getAuthHeader() }.getOrNull()

            if (authHeader == null) {
                return@catchingResult Result.success(
                    InvoiceHistoryPage(
                        transactions = localPending,
                        total = localPending.size.toLong(),
                        isOffline = true,
                    ),
                )
            }

            val remoteResult =
                salesApi.getFacturas(
                    authHeader = authHeader,
                    limit = limit,
                    offset = offset,
                    filter = filter,
                )

            remoteResult.fold(
                onSuccess = { response ->
                    val remoteTransactions = response.data.map { dto -> dto.toTransaction() }
                    val remoteIds = remoteTransactions.map { it.id }.toSet()
                    val remoteCodes = remoteTransactions.map { it.invoiceNumber }.toSet()
                    val uniquePending = localPending.filter { it.id !in remoteIds && it.invoiceNumber !in remoteCodes }
                    Result.success(
                        InvoiceHistoryPage(
                            transactions = uniquePending + remoteTransactions,
                            total = response.total + uniquePending.size.toLong(),
                        ),
                    )
                },
                onFailure = { error ->
                    if (isNetworkError(error) || localPending.isNotEmpty()) {
                        Result.success(
                            InvoiceHistoryPage(
                                transactions = localPending,
                                total = localPending.size.toLong(),
                                isOffline = true,
                            ),
                        )
                    } else {
                        Result.failure(error)
                    }
                },
            )
        }

    override suspend fun getSummary(filter: InvoiceHistoryFilter): Result<InvoiceHistorySummary> =
        catchingResult {
            val authHeader = runCatching { getAuthHeader() }.getOrNull()
            if (authHeader == null) {
                val localPending = getLocalPendingTransactions()
                return@catchingResult Result.success(
                    InvoiceHistorySummary(
                        ventasNetas = localPending.sumOf { it.amount },
                        totalFacturas = localPending.size,
                        moneda = localPending.firstOrNull()?.currency ?: "USD",
                    ),
                )
            }
            salesApi.getFacturasResumen(authHeader = authHeader, filter = filter).fold(
                onSuccess = { summary ->
                    Result.success(
                        InvoiceHistorySummary(
                            ventasNetas = summary.ventasNetas,
                            totalFacturas = summary.totalFacturas,
                            moneda = summary.moneda,
                        ),
                    )
                },
                onFailure = { error ->
                    val localPending = getLocalPendingTransactions()
                    if (isNetworkError(error) || localPending.isNotEmpty()) {
                        Result.success(
                            InvoiceHistorySummary(
                                ventasNetas = localPending.sumOf { it.amount },
                                totalFacturas = localPending.size,
                                moneda = localPending.firstOrNull()?.currency ?: "USD",
                            ),
                        )
                    } else {
                        Result.failure(error)
                    }
                },
            )
        }

    override suspend fun saveTransaction(transaction: Transaction): Result<Unit> {
        if (transaction.id.isNotBlank()) {
            recentTransactions[transaction.id] = transaction
        }
        if (transaction.invoiceNumber.isNotBlank()) {
            recentTransactions[transaction.invoiceNumber] = transaction
        }
        return Result.success(Unit)
    }

    override suspend fun getInvoiceDetail(invoiceId: String): Result<FacturaDetalleResponseDto> =
        catchingResult {
            val authHeader = runCatching { getAuthHeader() }.getOrNull()
            if (authHeader != null && !invoiceId.startsWith("OFF-")) {
                val remote = salesApi.getFacturaDetalle(authHeader, invoiceId)
                if (remote.isSuccess) return@catchingResult remote
            }
            val tenantId = localStore.currentTenantId()
            if (tenantId != null && pendingInvoiceDao != null) {
                val pending = pendingInvoiceDao.getPendingForTenant(tenantId).firstOrNull { it.id == invoiceId }
                if (pending != null) {
                    val req = AppJson.decodeFromString(ProcessSaleRequestDto.serializer(), pending.payloadJson)
                    return@catchingResult Result.success(
                        FacturaDetalleResponseDto(
                            idFactura = pending.id,
                            codFactura = pending.localInvoiceNumber,
                            items =
                                req.items.map { item ->
                                    FacturaDetalleItemDto(
                                        id = item.idItem.toString(),
                                        descripcion = item.itemDescripcion,
                                        cantidad = item.itemCantidadTotal,
                                        precioUnitario = item.itemPrecioSinIva,
                                        totalConIva = item.itemTotalConIva,
                                        codigo = item.itemCodigo,
                                    )
                                },
                        ),
                    )
                }
            }
            Result.failure(IllegalStateException("No se pudo obtener el detalle de la factura $invoiceId"))
        }

    override suspend fun getInvoicePdf(invoiceId: String): Result<ByteArray> =
        catchingResult {
            val authHeader = getAuthHeader()
            salesApi.getInvoicePdf(authHeader, invoiceId)
        }

    override suspend fun resendElectronicInvoice(invoiceId: String): Result<ElectronicInvoiceResultDto> =
        catchingResult {
            val authHeader = getAuthHeader()
            salesApi.resendElectronicInvoice(authHeader, invoiceId)
        }

    private suspend fun getLocalPendingTransactions(): List<Transaction> {
        val tenantId = localStore.currentTenantId()
        val dao = pendingInvoiceDao
        if (tenantId == null || dao == null) return emptyList()
        return dao.getPendingForTenant(tenantId).mapNotNull { entity ->
            runCatching {
                val req = AppJson.decodeFromString(ProcessSaleRequestDto.serializer(), entity.payloadJson)
                Transaction(
                    id = entity.id,
                    invoiceNumber = entity.localInvoiceNumber,
                    time = "--:--",
                    amount = req.factura.totalTotalFactura,
                    currency = req.moneda?.abrMonedaBase ?: "USD",
                    status = TransactionStatus.PENDING,
                    electronicStatus = ElectronicInvoiceStatus.PENDING,
                    dateHeader = "Pendientes de sincronización",
                    clienteNombre = req.factura.facturarA,
                    clienteIdentificacion = req.factura.facturarARuc,
                    formaPago = req.factura.formaPago,
                    totalRef = req.moneda?.totalRef,
                    abrMonedaSecundaria = req.moneda?.abrMonedaSecundaria,
                )
            }.getOrNull()
        }
    }

    private suspend fun getAuthHeader(): String {
        val token =
            localStore.readCompanySession()?.token
                ?: error("No autorizado: primero selecciona una empresa")
        return "Bearer $token"
    }
}

/**
 * Maps the backend FacturaSummaryDto to the app's Transaction domain model.
 */
private fun FacturaSummaryDto.toTransaction(): Transaction {
    val status = resolveTransactionStatus(estatus)
    // Q3: criterio unificado con el Web — EXITOSA exige CUFE.
    val electronicStatus = resolveElectronicInvoiceStatus(estatus, status, codigoFiscal)

    // fecha comes as "dd/MM/yyyy" from the backend
    val dateHeader = fecha.ifBlank { "Sin fecha" }

    // Extract time from fechaCreacion (format "dd/MM/yyyy HH:mm:ss"), fallback to fechaDgi
    val time =
        extractTime(fechaCreacion)
            ?: extractTime(fechaDgi)
            ?: "--:--"

    return Transaction(
        id = id,
        invoiceNumber = codigo,
        time = time,
        amount = total,
        currency = moneda,
        status = status,
        electronicStatus = electronicStatus,
        codigoFiscal = codigoFiscal,
        numeroDocumentoFiscal = numeroDocumentoFiscal,
        fechaDgi = fechaDgi,
        dateHeader = dateHeader,
        clienteNombre = clienteNombre,
        clienteIdentificacion = clienteIdentificacion,
        formaPago = formaPago,
        totalRef = totalRef,
        abrMonedaSecundaria = abrMonedaSecundaria,
    )
}

private fun resolveTransactionStatus(estatus: String): TransactionStatus =
    when {
        estatus.equals("Anulada", ignoreCase = true) ||
            estatus.equals("Anulado", ignoreCase = true) -> TransactionStatus.CANCELLED
        estatus.equals("En Espera", ignoreCase = true) ||
            estatus.equals("Pendiente", ignoreCase = true) -> TransactionStatus.PENDING
        else -> TransactionStatus.PAID
    }

/**
 * Extracts "HH:mm" from a datetime string like "dd/MM/yyyy HH:mm:ss".
 */
private fun extractTime(dateTimeStr: String): String? {
    if (dateTimeStr.isBlank() || dateTimeStr.length <= DATE_PART_LENGTH) return null
    return dateTimeStr.substring(DATE_PART_LENGTH + 1).take(TIME_LENGTH) // "HH:mm"
}

/** Longitudes fijas del formato "dd/MM/yyyy HH:mm:ss". */
private const val DATE_PART_LENGTH = 10
private const val TIME_LENGTH = 5

private val NETWORK_ERROR_KEYWORDS =
    listOf(
        "failed to connect",
        "unable to resolve host",
        "network is unreachable",
        "connection refused",
        "timeout",
    )

private fun isNetworkError(throwable: Throwable): Boolean {
    var cause: Throwable? = throwable
    while (cause != null) {
        val msg = cause.message?.lowercase().orEmpty()
        if (cause is java.io.IOException || NETWORK_ERROR_KEYWORDS.any { msg.contains(it) }) {
            return true
        }
        cause = cause.cause
    }
    return false
}

/** Importe sin impuesto de la línea cuando el unitario trae más de 2 decimales (la impresora fiscal no los admite). */
private fun com.amaxonia.pos.domain.model.sales.ProductoPrintDto.lineAmountForExtendedPrice(): Double? {
    val hasExtendedPrice = PriceScale.of(precioUnitario.toDoubleOrNull() ?: 0.0) > PriceScale.DEFAULT
    val tax = impuesto.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO
    return total.toBigDecimalOrNull()?.takeIf { hasExtendedPrice }?.let { (it - tax).toDouble() }
}
