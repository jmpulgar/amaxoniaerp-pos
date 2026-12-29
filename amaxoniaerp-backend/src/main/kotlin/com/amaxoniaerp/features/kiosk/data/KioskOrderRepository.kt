package com.amaxoniaerp.features.kiosk.data

import com.amaxoniaerp.core.database.dbQuery
import com.amaxoniaerp.core.time.BusinessClock
import com.amaxoniaerp.features.caja.data.CajaTableFactory
import com.amaxoniaerp.features.caja.data.SucursalTable
import com.amaxoniaerp.features.clients.data.ClientsTable
import com.amaxoniaerp.features.companies.data.ParametrosGeneralesTableFactory
import com.amaxoniaerp.features.companies.data.PriceDecimals
import com.amaxoniaerp.features.items.data.BaseItemsTable
import com.amaxoniaerp.features.items.data.ItemsTableFactory
import com.amaxoniaerp.features.kiosk.domain.FINAL_CONSUMER_CODE
import com.amaxoniaerp.features.kiosk.domain.KioskComboGroup
import com.amaxoniaerp.features.kiosk.domain.KioskComboRules
import com.amaxoniaerp.features.kiosk.domain.KioskItemTaxInfo
import com.amaxoniaerp.features.kiosk.domain.KioskOrderEstado
import com.amaxoniaerp.features.kiosk.domain.KioskOrderItemRecord
import com.amaxoniaerp.features.kiosk.domain.KioskOrderModifierRecord
import com.amaxoniaerp.features.kiosk.domain.KioskOrderRecord
import com.amaxoniaerp.features.kiosk.domain.KioskPaymentMethod
import com.amaxoniaerp.features.kiosk.domain.KioskQuoteLineModifierResponse
import com.amaxoniaerp.features.kiosk.domain.KioskQuoteLineRequest
import com.amaxoniaerp.features.kiosk.domain.KioskQuoteLineResponse
import com.amaxoniaerp.features.kiosk.domain.KioskQuoteRequest
import com.amaxoniaerp.features.kiosk.domain.KioskQuoteResponse
import com.amaxoniaerp.features.kiosk.domain.KioskRequestContext
import com.amaxoniaerp.features.kiosk.domain.KioskSalePrerequisites
import com.amaxoniaerp.features.pos.data.CajaFormaPagoTable
import com.amaxoniaerp.features.sales.data.SalesFacturaTableFactory
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.max
import org.jetbrains.exposed.sql.or
import org.jetbrains.exposed.sql.select
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class KioskOrderRepository(
    private val comboRepository: KioskComboRepository = KioskComboRepository(),
    private val chargeStore: KioskChargeStore = KioskChargeStore(),
) {
    suspend fun findQuoteById(
        database: Database,
        countryCode: String,
        orderId: String,
    ): KioskQuoteResponse? {
        val hasCharge = chargeStore.isAvailable(database)
        return dbQuery(database) {
            loadQuoteById(orderId, countryCode, hasCharge)
        }
    }

    private fun loadQuoteById(
        orderId: String,
        countryCode: String,
        hasCharge: Boolean,
    ): KioskQuoteResponse? {
        val orderRow =
            KioskOrderTable
                .selectAll()
                .where { KioskOrderTable.id eq orderId }
                .singleOrNull() ?: return null

        val itemsTable = ItemsTableFactory.getTableForCountry(countryCode)
        val defaultTax = loadDefaultTax(countryCode)
        val priceDecimals = PriceDecimals.current()

        val itemRows =
            KioskOrderItemTable
                .selectAll()
                .where { KioskOrderItemTable.idPedido eq orderId }
                .orderBy(KioskOrderItemTable.linea to SortOrder.ASC)
                .toList()

        val itemIds = itemRows.map { it[KioskOrderItemTable.idItem] }.distinct()
        val itemDetailsMap =
            if (itemIds.isNotEmpty()) {
                itemsTable
                    .selectAll()
                    .where { itemsTable.idItem inList itemIds }
                    .associateBy { it[itemsTable.idItem] }
            } else {
                emptyMap()
            }

        val modRows =
            KioskOrderItemModifierTable
                .selectAll()
                .where { KioskOrderItemModifierTable.idPedido eq orderId }
                .orderBy(
                    KioskOrderItemModifierTable.linea to SortOrder.ASC,
                    KioskOrderItemModifierTable.idModificador to SortOrder.ASC,
                ).toList()
                .groupBy { it[KioskOrderItemModifierTable.linea] }

        val linesResponse =
            itemRows.map { itemRow ->
                val linea = itemRow[KioskOrderItemTable.linea]
                val itemId = itemRow[KioskOrderItemTable.idItem]
                val qty = itemRow[KioskOrderItemTable.cantidad].toInt()
                val unitPrice = itemRow[KioskOrderItemTable.precioUnitario]
                val nota = itemRow[KioskOrderItemTable.nota]

                val itemDetail = itemDetailsMap[itemId]
                val name = itemDetail?.get(itemsTable.descripcion1)?.trim() ?: "Item $itemId"

                val lineSubtotal = (unitPrice * BigDecimal.valueOf(qty.toLong())).setScale(2, RoundingMode.HALF_UP)

                val taxRate =
                    when {
                        itemDetail == null -> defaultTax
                        itemDetail[itemsTable.montoExento] -> BigDecimal.ZERO
                        itemDetail[itemsTable.iva] > BigDecimal.ZERO -> itemDetail[itemsTable.iva]
                        else -> defaultTax
                    }
                val lineTax = (lineSubtotal * taxRate).divide(BigDecimal("100"), 2, RoundingMode.HALF_UP)
                val lineTotal = lineSubtotal + lineTax

                val lineModifiers =
                    modRows[linea]?.map { mRow ->
                        KioskQuoteLineModifierResponse(
                            id = mRow[KioskOrderItemModifierTable.idModificador],
                            name = mRow[KioskOrderItemModifierTable.nombre],
                            extraPrice =
                                mRow[KioskOrderItemModifierTable.precioAdicional]
                                    .setScale(
                                        priceDecimals,
                                        RoundingMode.HALF_UP,
                                    ).toPlainString(),
                        )
                    } ?: emptyList()

                KioskQuoteLineResponse(
                    line = linea,
                    itemId = itemId,
                    name = name,
                    qty = qty,
                    unitPrice = unitPrice.setScale(priceDecimals, RoundingMode.HALF_UP).toPlainString(),
                    subtotal = lineSubtotal.toPlainString(),
                    tax = lineTax.toPlainString(),
                    total = lineTotal.toPlainString(),
                    note = nota,
                    modifiers = lineModifiers,
                )
            }

        val subtotal = linesResponse.sumOf { BigDecimal(it.subtotal) }.setScale(2, RoundingMode.HALF_UP)
        val tax = linesResponse.sumOf { BigDecimal(it.tax) }.setScale(2, RoundingMode.HALF_UP)
        val total = orderRow[KioskOrderTable.total].setScale(2, RoundingMode.HALF_UP)

        return KioskQuoteResponse(
            orderId = orderRow[KioskOrderTable.id].trim(),
            formattedOrderNumber = orderRow[KioskOrderTable.codigoPedido],
            subtotal = subtotal.toPlainString(),
            tax = tax.toPlainString(),
            total = total.toPlainString(),
            expiresAt = orderRow[KioskOrderTable.quoteExpiraEn].storedToInstantString(countryCode),
            diningMode = orderRow[KioskOrderTable.modalidad],
            tableTent = orderRow[KioskOrderTable.portamesa],
            customerId = orderRow[KioskOrderTable.idCliente].trim(),
            lines = linesResponse,
            charge = if (hasCharge) chargeStore.find(orderId)?.toDto() else null,
        )
    }

    private fun loadDefaultTax(countryCode: String): BigDecimal {
        val params = ParametrosGeneralesTableFactory.forCountry(countryCode)
        return params
            .select(params.porcentajeImpuestoPrincipal)
            .limit(1)
            .singleOrNull()
            ?.get(params.porcentajeImpuestoPrincipal) ?: BigDecimal("7.00")
    }

    suspend fun createQuote(
        database: Database,
        kioskContext: KioskRequestContext,
        idempotencyKey: String,
        request: KioskQuoteRequest,
    ): KioskQuoteResponse {
        val comboSchema = comboRepository.schema(database)
        val hasCharge = chargeStore.isAvailable(database)
        return dbQuery(database) {
            val existing = loadQuoteById(idempotencyKey, kioskContext.countryCode, hasCharge)
            if (existing != null) {
                return@dbQuery existing
            }

            // 1. Validaciones básicas de solicitud
            val diningMode = validateQuoteRequest(request)
            val customerId = resolveCustomerId(request.customerId) ?: kioskContext.idClienteGenerico
            val tableTent = request.tableTent?.trim()?.takeIf { it.isNotBlank() }

            // 2. Parámetros generales
            val pricing = loadQuotePricingContext(kioskContext.countryCode, request, comboSchema)

            // 3-4. Validar y calcular cada línea
            val calculatedLines =
                request.lines.mapIndexed { index, lineReq ->
                    calculateQuoteLine(index + 1, lineReq, pricing)
                }

            // 5. Totales generales
            val overallSubtotal = calculatedLines.sumOf { it.subtotal }.setScale(2, RoundingMode.HALF_UP)
            val overallTax = calculatedLines.sumOf { it.tax }.setScale(2, RoundingMode.HALF_UP)
            val overallTotal = overallSubtotal + overallTax
            val charge = KioskCurrencyReader.read(kioskContext.countryCode).chargeFor(overallTotal)
            check(charge == null || hasCharge) { "Falta actualizar la base de datos del kiosco para cobrar en ${charge?.currency}" }

            // 6. Asignar número de pedido diario con prefijo de kiosco
            val today = LocalDate.now()
            val nextSeq = nextDailySequence(kioskContext.deviceId, today)
            val formattedOrderNumber = "${kioskContext.prefix}-${nextSeq.toString().padStart(3, '0')}"
            val now = LocalDateTime.now()
            val expiresAt = now.plusMinutes(10)

            // 7. Insertar en kiosco_pedido
            KioskOrderTable.insert {
                it[id] = idempotencyKey
                it[idDispositivo] = kioskContext.deviceId
                it[numeroPedidoDiario] = nextSeq
                it[codigoPedido] = formattedOrderNumber
                it[fecha] = today
                it[estado] = KioskOrderEstado.COTIZADO
                it[modalidad] = diningMode
                it[portamesa] = tableTent
                it[this.idCliente] = customerId
                it[total] = overallTotal.setScale(STORAGE_SCALE, RoundingMode.HALF_UP)
                it[quoteExpiraEn] = expiresAt
                it[creadoEn] = now
                it[actualizadoEn] = now
            }
            charge?.let { chargeStore.save(idempotencyKey, it) }

            // 8. Insertar líneas e modificadores
            insertQuoteLines(idempotencyKey, calculatedLines)

            // 9. Construir respuesta
            KioskQuoteResponse(
                orderId = idempotencyKey,
                formattedOrderNumber = formattedOrderNumber,
                subtotal = overallSubtotal.toPlainString(),
                tax = overallTax.toPlainString(),
                total = overallTotal.toPlainString(),
                expiresAt = expiresAt.toInstantString(),
                diningMode = diningMode,
                tableTent = tableTent,
                customerId = customerId,
                lines = calculatedLines.map { it.toResponse(PriceDecimals.current()) },
                charge = charge?.toDto(),
            )
        }
    }

    /**
     * `clientes.id_cliente` del cliente que envió el kiosco (por id, código o RIF). El kiosco manda
     * "CF" para Consumidor Final: eso, un valor vacío o un cliente que no existe devuelven null para
     * usar el cliente por defecto de `parametros_generales.default_cod_cliente_factura`, igual que el
     * POS, en vez de guardar en la venta un `id_cliente` que no corresponde a ningún cliente.
     */
    private fun resolveCustomerId(requested: String?): String? {
        val value = requested?.trim()?.takeIf { it.isNotBlank() && !it.equals(FINAL_CONSUMER_CODE, ignoreCase = true) }
        return value?.let {
            ClientsTable
                .select(ClientsTable.idCliente)
                .where { (ClientsTable.idCliente eq it) or (ClientsTable.codCliente eq it) or (ClientsTable.rif eq it) }
                .limit(1)
                .singleOrNull()
                ?.get(ClientsTable.idCliente)
                ?.trim()
        }
    }

    /** Valida modalidad, líneas y cantidades; devuelve la modalidad normalizada. */
    private fun validateQuoteRequest(request: KioskQuoteRequest): String {
        val diningMode = request.diningMode.trim().uppercase()
        require(diningMode == "COMER_AQUI" || diningMode == "PARA_LLEVAR") {
            "Modalidad de pedido inválida. Debe ser COMER_AQUI o PARA_LLEVAR"
        }
        require(request.lines.isNotEmpty()) { "El pedido debe contener al menos un producto" }
        for (line in request.lines) {
            require(line.qty >= 1) { "La cantidad debe ser mayor a 0 para el producto ${line.itemId}" }
        }
        return diningMode
    }

    private fun loadQuotePricingContext(
        countryCode: String,
        request: KioskQuoteRequest,
        comboSchema: KioskComboSchema?,
    ): QuotePricingContext {
        val paramsTable = ParametrosGeneralesTableFactory.forCountry(countryCode)
        val paramsRow =
            paramsTable
                .select(paramsTable.validarStock, paramsTable.porcentajeImpuestoPrincipal)
                .limit(1)
                .singleOrNull()
        val validarStock = paramsRow?.get(paramsTable.validarStock)?.trim()?.equals("SI", ignoreCase = true) == true
        val defaultTax = paramsRow?.get(paramsTable.porcentajeImpuestoPrincipal) ?: BigDecimal("7.00")

        val itemsTable = ItemsTableFactory.getTableForCountry(countryCode)

        // 3. Cargar items del pedido
        val requestedItemIds = request.lines.map { it.itemId }.distinct()
        val itemsMap =
            itemsTable
                .selectAll()
                .where { (itemsTable.idItem inList requestedItemIds) and (itemsTable.estatus eq "A") }
                .associateBy { it[itemsTable.idItem] }

        val groupsByItem =
            comboSchema
                ?.let { comboRepository.loadGroupsByItem(it, itemsTable, itemsMap.keys, validarStock) }
                .orEmpty()

        return QuotePricingContext(itemsTable, itemsMap, validarStock, defaultTax, groupsByItem)
    }

    private fun calculateQuoteLine(
        lineNumber: Int,
        lineReq: KioskQuoteLineRequest,
        pricing: QuotePricingContext,
    ): CalculatedLine {
        val itemsTable = pricing.itemsTable
        val itemRow =
            pricing.itemsMap[lineReq.itemId]
                ?: throw IllegalArgumentException("Producto ${lineReq.itemId} no encontrado o inactivo")
        val itemName = itemRow[itemsTable.descripcion1].trim()

        require(!(pricing.validarStock && itemRow[itemsTable.existenciaTotal] <= 0)) {
            "Producto '$itemName' se encuentra agotado"
        }

        val taxRate =
            when {
                itemRow[itemsTable.montoExento] -> BigDecimal.ZERO
                itemRow[itemsTable.iva] > BigDecimal.ZERO -> itemRow[itemsTable.iva]
                else -> pricing.defaultTax
            }

        // Opciones del combo (id_grupo_item): pertenencia, agotados y mínimo/máximo por grupo.
        val groups = pricing.groupsByItem[lineReq.itemId].orEmpty()
        val selected = KioskComboRules.validateSelection(itemName, groups, lineReq.modifiers)

        // Precio sin impuesto = precio1 + extras convertidos a base sin impuesto (regla del POS PHP).
        val basePrice = itemRow[itemsTable.precio1].setScale(PriceDecimals.current(), RoundingMode.HALF_UP)
        // Mismo unitario que se guarda: la venta recalcula el importe desde kiosco_pedido_item.
        val unitPrice = (basePrice + KioskComboRules.lineExtraSinIva(selected, taxRate)).setScale(STORAGE_SCALE, RoundingMode.HALF_UP)
        val qtyBd = BigDecimal.valueOf(lineReq.qty.toLong())
        val lineSubtotal = (unitPrice * qtyBd).setScale(2, RoundingMode.HALF_UP)
        val lineTax = (lineSubtotal * taxRate).divide(BigDecimal("100"), 2, RoundingMode.HALF_UP)

        return CalculatedLine(
            line = lineNumber,
            itemId = lineReq.itemId,
            name = itemName,
            qty = lineReq.qty,
            unitPrice = unitPrice,
            subtotal = lineSubtotal,
            tax = lineTax,
            total = lineSubtotal + lineTax,
            note = lineReq.note?.trim()?.takeIf { it.isNotBlank() },
            modifiers =
                selected.map { option ->
                    CalculatedModifier(
                        id = option.option.id,
                        nombre = option.displayName.take(MODIFIER_NAME_MAX_LENGTH),
                        precioAdicional = KioskComboRules.extraSinIva(option.extraConIva, taxRate),
                    )
                },
        )
    }

    private fun nextDailySequence(
        deviceId: String,
        today: LocalDate,
    ): Int {
        val maxTodayExpr = KioskOrderTable.numeroPedidoDiario.max()
        val maxToday =
            KioskOrderTable
                .select(maxTodayExpr)
                .where {
                    (KioskOrderTable.idDispositivo eq deviceId) and
                        (KioskOrderTable.fecha eq today)
                }.singleOrNull()
                ?.get(maxTodayExpr) ?: 0
        return maxToday + 1
    }

    private fun insertQuoteLines(
        orderId: String,
        calculatedLines: List<CalculatedLine>,
    ) {
        for (line in calculatedLines) {
            KioskOrderItemTable.insert {
                it[idPedido] = orderId
                it[this.linea] = line.line
                it[idItem] = line.itemId
                it[cantidad] = BigDecimal.valueOf(line.qty.toLong()).setScale(STORAGE_SCALE, RoundingMode.HALF_UP)
                it[precioUnitario] = line.unitPrice.setScale(STORAGE_SCALE, RoundingMode.HALF_UP)
                it[nota] = line.note
            }

            for (mod in line.modifiers) {
                KioskOrderItemModifierTable.insert {
                    it[idPedido] = orderId
                    it[this.linea] = line.line
                    it[idModificador] = mod.id
                    it[nombre] = mod.nombre
                    it[precioAdicional] = mod.precioAdicional.setScale(STORAGE_SCALE, RoundingMode.HALF_UP)
                }
            }
        }
    }

    suspend fun findOrderRecordById(
        database: Database,
        orderId: String,
    ): KioskOrderRecord? {
        val hasCharge = chargeStore.isAvailable(database)
        return dbQuery(database) {
            val orderRow =
                KioskOrderTable
                    .selectAll()
                    .where { KioskOrderTable.id eq orderId }
                    .singleOrNull() ?: return@dbQuery null

            val itemRows =
                KioskOrderItemTable
                    .selectAll()
                    .where { KioskOrderItemTable.idPedido eq orderId }
                    .orderBy(KioskOrderItemTable.linea to SortOrder.ASC)
                    .toList()

            val modRows =
                KioskOrderItemModifierTable
                    .selectAll()
                    .where { KioskOrderItemModifierTable.idPedido eq orderId }
                    .orderBy(
                        KioskOrderItemModifierTable.linea to SortOrder.ASC,
                        KioskOrderItemModifierTable.idModificador to SortOrder.ASC,
                    ).toList()
                    .groupBy { it[KioskOrderItemModifierTable.linea] }

            val items =
                itemRows.map { iRow ->
                    val linea = iRow[KioskOrderItemTable.linea]
                    val mods =
                        modRows[linea]?.map { mRow ->
                            KioskOrderModifierRecord(
                                idPedido = orderId,
                                linea = linea,
                                idModificador = mRow[KioskOrderItemModifierTable.idModificador],
                                nombre = mRow[KioskOrderItemModifierTable.nombre],
                                precioAdicional = mRow[KioskOrderItemModifierTable.precioAdicional],
                            )
                        } ?: emptyList()

                    KioskOrderItemRecord(
                        idPedido = orderId,
                        linea = linea,
                        idItem = iRow[KioskOrderItemTable.idItem],
                        cantidad = iRow[KioskOrderItemTable.cantidad],
                        precioUnitario = iRow[KioskOrderItemTable.precioUnitario],
                        nota = iRow[KioskOrderItemTable.nota],
                        modifiers = mods,
                    )
                }

            KioskOrderRecord(
                id = orderRow[KioskOrderTable.id].trim(),
                idDispositivo = orderRow[KioskOrderTable.idDispositivo].trim(),
                numeroPedidoDiario = orderRow[KioskOrderTable.numeroPedidoDiario],
                codigoPedido = orderRow[KioskOrderTable.codigoPedido],
                fecha = orderRow[KioskOrderTable.fecha],
                estado = orderRow[KioskOrderTable.estado],
                modalidad = orderRow[KioskOrderTable.modalidad],
                portamesa = orderRow[KioskOrderTable.portamesa],
                idCliente = orderRow[KioskOrderTable.idCliente].trim(),
                total = orderRow[KioskOrderTable.total],
                quoteExpiraEn = orderRow[KioskOrderTable.quoteExpiraEn],
                pagoReferencia = orderRow[KioskOrderTable.pagoReferencia],
                pagoAutorizacion = orderRow[KioskOrderTable.pagoAutorizacion],
                pagoUltimos4 = orderRow[KioskOrderTable.pagoUltimos4],
                pagoMarca = orderRow[KioskOrderTable.pagoMarca],
                idFactura = orderRow[KioskOrderTable.idFactura],
                motivoRechazo = orderRow[KioskOrderTable.motivoRechazo],
                creadoEn = orderRow[KioskOrderTable.creadoEn],
                actualizadoEn = orderRow[KioskOrderTable.actualizadoEn],
                items = items,
                charge = if (hasCharge) chargeStore.find(orderId) else null,
            )
        }
    }

    /**
     * Cambia el estado sólo si el pedido está en uno de [from] (en una sola sentencia, por si dos
     * peticiones llegan a la vez). Requiere la migración que agrega POR_VERIFICAR.
     */
    suspend fun changeEstado(
        database: Database,
        orderId: String,
        from: Set<String>,
        to: String,
        motivo: String,
    ): Boolean {
        check(chargeStore.isAvailable(database)) { "Falta actualizar la base de datos del kiosco (pagos por verificar)" }
        return dbQuery(database) {
            KioskOrderTable.update({ (KioskOrderTable.id eq orderId) and (KioskOrderTable.estado inList from) }) {
                it[estado] = to
                it[motivoRechazo] = motivo
                it[actualizadoEn] = LocalDateTime.now()
            } > 0
        }
    }

    /**
     * Registra la transacción Yappy vigente del pedido sin columnas nuevas:
     * `pago_marca = 'YAPPY'` y `pago_referencia = transactionId`. Solo aplica mientras el
     * pedido sigue COTIZADO; devuelve false si no se actualizó ninguna fila.
     */
    suspend fun assignYappyTransaction(
        database: Database,
        orderId: String,
        transactionId: String,
    ): Boolean =
        dbQuery(database) {
            KioskOrderTable.update({ (KioskOrderTable.id eq orderId) and (KioskOrderTable.estado eq KioskOrderEstado.COTIZADO) }) {
                it[KioskOrderTable.pagoMarca] = KioskPaymentMethod.YAPPY
                it[KioskOrderTable.pagoReferencia] = transactionId
                it[KioskOrderTable.actualizadoEn] = LocalDateTime.now()
            } > 0
        }

    /**
     * Libera la transacción Yappy [transactionId] del pedido (limpia `pago_marca` y
     * `pago_referencia`) solo si el pedido sigue COTIZADO y aún la tiene asignada.
     */
    suspend fun clearYappyTransaction(
        database: Database,
        orderId: String,
        transactionId: String,
    ): Boolean =
        dbQuery(database) {
            KioskOrderTable.update({
                (KioskOrderTable.id eq orderId) and
                    (KioskOrderTable.estado eq KioskOrderEstado.COTIZADO) and
                    (KioskOrderTable.pagoMarca eq KioskPaymentMethod.YAPPY) and
                    (KioskOrderTable.pagoReferencia eq transactionId)
            }) {
                it[KioskOrderTable.pagoMarca] = null
                it[KioskOrderTable.pagoReferencia] = null
                it[KioskOrderTable.actualizadoEn] = LocalDateTime.now()
            } > 0
        }

    suspend fun updateOrderPaymentStatus(
        database: Database,
        orderId: String,
        estado: String,
        idFactura: String?,
        pagoReferencia: String?,
        pagoAutorizacion: String?,
        pagoUltimos4: String?,
        pagoMarca: String?,
        motivoRechazo: String?,
    ): Unit =
        dbQuery(database) {
            val now = LocalDateTime.now()
            KioskOrderTable.update({ KioskOrderTable.id eq orderId }) {
                it[KioskOrderTable.estado] = estado
                if (idFactura != null) it[KioskOrderTable.idFactura] = idFactura
                if (pagoReferencia != null) it[KioskOrderTable.pagoReferencia] = pagoReferencia
                if (pagoAutorizacion != null) it[KioskOrderTable.pagoAutorizacion] = pagoAutorizacion
                if (pagoUltimos4 != null) it[KioskOrderTable.pagoUltimos4] = pagoUltimos4
                if (pagoMarca != null) it[KioskOrderTable.pagoMarca] = pagoMarca
                it[KioskOrderTable.motivoRechazo] = motivoRechazo
                it[KioskOrderTable.actualizadoEn] = now
            }
        }

    suspend fun loadSalePrerequisites(
        database: Database,
        kioskContext: KioskRequestContext,
        order: KioskOrderRecord,
        settings: KioskSettings,
    ): KioskSalePrerequisites =
        dbQuery(database) {
            val sucursalRow =
                SucursalTable
                    .selectAll()
                    .where { SucursalTable.idSucursal eq kioskContext.idSucursal }
                    .limit(1)
                    .singleOrNull()

            val sucursalSerie = sucursalRow?.get(SucursalTable.serie)?.trim()?.ifBlank { "01" } ?: "01"
            val companyName = sucursalRow?.get(SucursalTable.sucursal)?.trim()?.takeIf { it.isNotBlank() } ?: "Amaxonia"
            val companyAddress = sucursalRow?.get(SucursalTable.descripcion)?.trim() ?: ""

            val paramsTable = ParametrosGeneralesTableFactory.forCountry(kioskContext.countryCode)
            val paramsRow = paramsTable.select(paramsTable.rif, paramsTable.porcentajeImpuestoPrincipal).limit(1).singleOrNull()
            val companyRif = paramsRow?.get(paramsTable.rif)
            val defaultTaxRate = paramsRow?.get(paramsTable.porcentajeImpuestoPrincipal) ?: BigDecimal("7.00")

            val cajaTable = CajaTableFactory.forCountry(kioskContext.countryCode)
            val codigoCaja =
                cajaTable
                    .select(cajaTable.codCaja, cajaTable.serieCaja)
                    .where { cajaTable.idCaja eq kioskContext.idCaja }
                    .firstOrNull()
                    ?.let { it[cajaTable.codCaja] ?: it[cajaTable.serieCaja] } ?: "CAJA1"

            val clientRow =
                ClientsTable
                    .selectAll()
                    .where { (ClientsTable.idCliente eq order.idCliente) or (ClientsTable.codCliente eq order.idCliente) }
                    .limit(1)
                    .singleOrNull()

            val customerName = clientRow?.get(ClientsTable.nombre)?.trim()?.takeIf { it.isNotBlank() } ?: "CONSUMIDOR FINAL"
            val customerRif = clientRow?.get(ClientsTable.rif)?.trim()?.takeIf { it.isNotBlank() } ?: FINAL_CONSUMER_CODE
            val customerAddress = clientRow?.get(ClientsTable.direccion)?.trim() ?: ""
            val customerPhone = clientRow?.get(ClientsTable.telefonos)?.trim() ?: ""
            val customerDv = clientRow?.get(ClientsTable.dv)
            val customerCod = clientRow?.get(ClientsTable.codCliente) ?: FINAL_CONSUMER_CODE

            val formaPagoId =
                runCatching {
                    CajaFormaPagoTable
                        .select(CajaFormaPagoTable.idFormaPago)
                        .where { (CajaFormaPagoTable.siglas eq "TDC") or (CajaFormaPagoTable.siglas eq "TARJETA") }
                        .map { it[CajaFormaPagoTable.idFormaPago] }
                        .firstOrNull()
                }.getOrNull() ?: 2

            val yappyFormaPagoId =
                runCatching {
                    CajaFormaPagoTable
                        .select(CajaFormaPagoTable.idFormaPago)
                        .where { CajaFormaPagoTable.siglas eq KioskPaymentMethod.YAPPY }
                        .orderBy(CajaFormaPagoTable.activo to SortOrder.DESC)
                        .map { it[CajaFormaPagoTable.idFormaPago] }
                        .firstOrNull()
                }.getOrNull()

            val itemsTable = ItemsTableFactory.getTableForCountry(kioskContext.countryCode)
            val itemIds = order.items.map { it.idItem }.distinct()
            val itemDetails =
                if (itemIds.isNotEmpty()) {
                    itemsTable
                        .selectAll()
                        .where { itemsTable.idItem inList itemIds }
                        .associate { row ->
                            row[itemsTable.idItem] to
                                KioskItemTaxInfo(
                                    description = row[itemsTable.descripcion1]?.trim() ?: "Item ${row[itemsTable.idItem]}",
                                    isExempt = row[itemsTable.montoExento],
                                    ivaRate = row[itemsTable.iva],
                                )
                        }
                } else {
                    emptyMap()
                }

            KioskSalePrerequisites(
                branchSerie = sucursalSerie,
                branchName = companyName,
                branchAddress = companyAddress,
                companyRif = companyRif,
                defaultTaxRate = defaultTaxRate,
                decimalesPrecio = PriceDecimals.current(),
                cajaCode = codigoCaja,
                customerName = customerName,
                customerRif = customerRif,
                customerAddress = customerAddress,
                customerPhone = customerPhone,
                customerDv = customerDv,
                customerCod = customerCod,
                paymentMethodId = formaPagoId,
                yappyPaymentMethodId = yappyFormaPagoId,
                itemDetails = itemDetails,
                dispatchDestination = settings.dispatch,
                kitchenPrinterIp = settings.kitchenPrinterIp,
            )
        }

    suspend fun getInvoiceCode(
        database: Database,
        countryCode: String,
        idFactura: String?,
    ): String? =
        if (idFactura == null) {
            null
        } else {
            dbQuery(database) {
                val facturaTable = SalesFacturaTableFactory.forCountry(countryCode)
                facturaTable
                    .select(facturaTable.codFactura)
                    .where { facturaTable.idFactura eq idFactura }
                    .singleOrNull()
                    ?.get(facturaTable.codFactura)
            }
        }
}

private const val STORAGE_SCALE = 4
private const val MODIFIER_NAME_MAX_LENGTH = 80

private data class QuotePricingContext(
    val itemsTable: BaseItemsTable,
    val itemsMap: Map<Int, ResultRow>,
    val validarStock: Boolean,
    val defaultTax: BigDecimal,
    val groupsByItem: Map<Int, List<KioskComboGroup>>,
)

private data class CalculatedModifier(
    val id: Int,
    val nombre: String,
    val precioAdicional: BigDecimal,
)

private data class CalculatedLine(
    val line: Int,
    val itemId: Int,
    val name: String,
    val qty: Int,
    val unitPrice: BigDecimal,
    val subtotal: BigDecimal,
    val tax: BigDecimal,
    val total: BigDecimal,
    val note: String?,
    val modifiers: List<CalculatedModifier>,
)

private fun CalculatedLine.toResponse(priceDecimals: Int): KioskQuoteLineResponse =
    KioskQuoteLineResponse(
        line = line,
        itemId = itemId,
        name = name,
        qty = qty,
        unitPrice = unitPrice.setScale(priceDecimals, RoundingMode.HALF_UP).toPlainString(),
        subtotal = subtotal.toPlainString(),
        tax = tax.toPlainString(),
        total = total.toPlainString(),
        note = note,
        modifiers =
            modifiers.map { m ->
                KioskQuoteLineModifierResponse(
                    id = m.id,
                    name = m.nombre,
                    extraPrice = m.precioAdicional.setScale(priceDecimals, RoundingMode.HALF_UP).toPlainString(),
                )
            },
    )

/**
 * `quote_expira_en` se envía como instante UTC ISO-8601 (`2026-10-07T15:04:05Z`) para que el kiosco
 * lo interprete sin ambigüedad de zona horaria y sepa cuándo debe volver a cotizar.
 *
 * Al escribir, Exposed interpreta el [LocalDateTime] en la zona de la JVM y el driver MySQL lo
 * convierte a `serverTimezone` (la del país); al leer, `DATETIME` vuelve sin convertir, en hora de
 * pared del país. Por eso un valor recién generado con `LocalDateTime.now()` usa la zona de la JVM
 * ([toInstantString]) y uno leído de la base usa la del país ([storedToInstantString]); en un
 * servidor con otra zona (p. ej. -04) mezclarlas desplaza la hora y da cotizaciones ya vencidas.
 */
internal fun LocalDateTime.toInstantString(): String = atZone(ZoneId.systemDefault()).toInstant().toString()

internal fun LocalDateTime.storedToInstantString(countryCode: String): String =
    atZone(BusinessClock.zoneForCountry(countryCode)).toInstant().toString()
