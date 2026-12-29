package com.amaxoniaerp.features.electronicinvoice.pac.thefactory

import com.amaxoniaerp.features.electronicinvoice.domain.FEClienteData
import com.amaxoniaerp.features.electronicinvoice.domain.FEConfigData
import com.amaxoniaerp.features.electronicinvoice.domain.FEDetalleData
import com.amaxoniaerp.features.electronicinvoice.domain.FEFacturaData
import com.amaxoniaerp.features.electronicinvoice.domain.FEFormaPagoData
import com.amaxoniaerp.features.electronicinvoice.domain.FEValidacionException
import com.amaxoniaerp.features.electronicinvoice.domain.InvoiceFEContext
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TheFactoryHkaPayloadBuilderTest {
    @Test
    fun `cash overpayment adds change to paid installment value`() {
        val payload =
            TheFactoryHkaPayloadBuilder().build(
                context(
                    totalFactura = 65.0,
                    montoCancelar = 65.0,
                    vuelto = 35.0,
                    formasPago =
                        listOf(
                            FEFormaPagoData(
                                siglas = "EFECTIVO",
                                formaPagoFact = "02",
                                descripcion = "EFECTIVO",
                                monto = 65.0,
                                esCash = true,
                            ),
                        ),
                ),
            )

        val totales = payload.documento.totalesSubTotales
        assertEquals("65.00", totales.totalFactura)
        assertEquals("100.00", totales.totalValorRecibido)
        assertEquals("35.00", totales.vuelto)
        assertEquals("100.00", totales.listaFormaPago.single().valorCuotaPagada)
        assertEquals(
            "5411",
            payload.documento.listaItems
                .single()
                .codigoCPBS,
        )
        assertEquals(
            "54",
            payload.documento.listaItems
                .single()
                .codigoCPBSAbrev,
        )
    }

    @Test
    fun `100 percent credit sale sets tiempoPago 2, totalValorRecibido, and listaPagoPlazo without infoPagoCuota`() {
        val payload =
            TheFactoryHkaPayloadBuilder().build(
                context(
                    totalFactura = 23.0,
                    montoCancelar = 23.0,
                    vuelto = null,
                    formasPago =
                        listOf(
                            FEFormaPagoData(
                                siglas = "CXC",
                                formaPagoFact = "01",
                                descripcion = "CUENTAS POR COBRAR",
                                monto = 23.0,
                                esCash = false,
                            ),
                        ),
                ),
            )

        val totales = payload.documento.totalesSubTotales
        assertEquals("23.00", totales.totalFactura)
        assertEquals("23.00", totales.totalValorRecibido)
        assertEquals("2", totales.tiempoPago)
        assertEquals("01", totales.listaFormaPago.single().formaPagoFact)
        assertEquals("23.00", totales.listaFormaPago.single().valorCuotaPagada)
        assertEquals(null, totales.listaFormaPago.single().descFormaPago)
        assertEquals(1, totales.listaPagoPlazo?.size)
        assertEquals("23.00", totales.listaPagoPlazo?.single()?.valorCuota)
        assertEquals("CUOTA 1 DE 1 - CREDITO 30 DIAS", totales.listaPagoPlazo?.single()?.infoPagoCuota)
    }

    @Test
    fun `mixed sale sets tiempoPago 3, full totalValorRecibido, and listaPagoPlazo with credit portion only`() {
        val payload =
            TheFactoryHkaPayloadBuilder().build(
                context(
                    totalFactura = 100.0,
                    montoCancelar = 100.0,
                    vuelto = null,
                    formasPago =
                        listOf(
                            FEFormaPagoData(
                                siglas = "EFECTIVO",
                                formaPagoFact = "02",
                                descripcion = "EFECTIVO",
                                monto = 20.0,
                                esCash = true,
                            ),
                            FEFormaPagoData(
                                siglas = "CXC",
                                formaPagoFact = "01",
                                descripcion = "CUENTAS POR COBRAR",
                                monto = 80.0,
                                esCash = false,
                            ),
                        ),
                ),
            )

        val totales = payload.documento.totalesSubTotales
        assertEquals("100.00", totales.totalFactura)
        assertEquals("100.00", totales.totalValorRecibido)
        assertEquals("3", totales.tiempoPago)
        assertEquals(2, totales.listaFormaPago.size)
        assertEquals("02", totales.listaFormaPago[0].formaPagoFact)
        assertEquals("20.00", totales.listaFormaPago[0].valorCuotaPagada)
        assertEquals("01", totales.listaFormaPago[1].formaPagoFact)
        assertEquals("80.00", totales.listaFormaPago[1].valorCuotaPagada)
        assertEquals(1, totales.listaPagoPlazo?.size)
        assertEquals("80.00", totales.listaPagoPlazo?.single()?.valorCuota)
        assertEquals("CUOTA 1 DE 1 - CREDITO 30 DIAS", totales.listaPagoPlazo?.single()?.infoPagoCuota)
    }

    @Test
    fun `contingencia 02 usa la hora actual como inicio de contingencia y no la fecha de la factura`() {
        val payload = builderFijo().build(context(tipoEmision = "02"))
        val datos = payload.documento.datosTransaccion

        assertEquals("02", datos.tipoEmision)
        assertEquals("2026-09-03T14:00:00-05:00", datos.fechaInicioContingencia)
        assertEquals("Problemas de comunicación interna.", datos.motivoContingencia)
        assertEquals("2026-06-10T00:00:00-05:00", datos.fechaEmision)
    }

    @Test
    fun `emision 04 conserva la fecha de contingencia configurada`() {
        val payload =
            builderFijo().build(
                context(
                    tipoEmision = "04",
                    fechaInicioContingencia = "2026-09-01T08:00:00-05:00",
                    motivoContingencia = "Caida del enlace",
                ),
            )
        val datos = payload.documento.datosTransaccion

        assertEquals("04", datos.tipoEmision)
        assertEquals("2026-09-01T08:00:00-05:00", datos.fechaInicioContingencia)
        assertEquals("Caida del enlace", datos.motivoContingencia)
    }

    @Test
    fun `emision normal 01 no informa contingencia`() {
        val payload = builderFijo().build(context(tipoEmision = "01"))

        assertEquals("01", payload.documento.datosTransaccion.tipoEmision)
        assertEquals(null, payload.documento.datosTransaccion.fechaInicioContingencia)
        assertEquals(null, payload.documento.datosTransaccion.motivoContingencia)
    }

    @Test
    fun `cliente gobierno sin CPBS rechaza el payload antes de enviarlo al PAC`() {
        val ex =
            runCatching {
                builderFijo().build(
                    context(
                        tipoClienteFE = "03",
                        detalles = listOf(detalleConCpbs(null, null)),
                    ),
                )
            }.exceptionOrNull()

        assertIs<FEValidacionException>(ex)
        assertTrue(ex.message?.contains("CPBS") == true, "el mensaje debe identificar el CPBS faltante: ${ex.message}")
    }

    @Test
    fun `cliente gobierno con CPBS en los detalles construye el payload`() {
        val payload =
            builderFijo().build(
                context(
                    tipoClienteFE = "03",
                    detalles = listOf(detalleConCpbs("541100", "54")),
                ),
            )

        val item = payload.documento.listaItems.single()
        assertEquals("541100", item.codigoCPBS)
        assertEquals("54", item.codigoCPBSAbrev)
        assertEquals("und", item.unidadMedidaCPBS)
    }

    @Test
    fun `long address exceeding 100 characters is safely truncated to 100`() {
        val longAddress = "A".repeat(150)
        val ctx =
            context().let {
                it.copy(cliente = it.cliente.copy(direccion = longAddress))
            }
        val payload = builderFijo().build(ctx)
        val direccion = payload.documento.datosTransaccion.cliente.direccion
        assertEquals(100, direccion?.length)
        assertEquals("A".repeat(100), direccion)
    }

    @Test
    fun `short address below 4 characters is padded to minimum 4 characters`() {
        val ctx =
            context().let {
                it.copy(cliente = it.cliente.copy(direccion = "Av"))
            }
        val payload = builderFijo().build(ctx)
        val direccion = payload.documento.datosTransaccion.cliente.direccion
        assertEquals("Av..", direccion)
    }

    @Test
    fun `consumidor final with blank address produces null direccion`() {
        val ctx =
            context(tipoClienteFE = "02").let {
                it.copy(cliente = it.cliente.copy(direccion = "   "))
            }
        val payload = builderFijo().build(ctx)
        val direccion = payload.documento.datosTransaccion.cliente.direccion
        assertEquals(null, direccion)
    }

    @Test
    fun `contribuyente with blank address falls back to valid default PANAMA`() {
        val ctx =
            context(tipoClienteFE = "01").let {
                it.copy(cliente = it.cliente.copy(direccion = null))
            }
        val payload = builderFijo().build(ctx)
        val direccion = payload.documento.datosTransaccion.cliente.direccion
        assertEquals("PANAMA", direccion)
    }

    @Test
    fun `single digit sucursal and punto facturacion are padded with leading zeroes`() {
        val ctx =
            context().copy(
                codigoSucursalEmisor = "1",
                puntoFacturacionFiscal = "1",
            )
        val payload = builderFijo().build(ctx)
        assertEquals("0001", payload.documento.codigoSucursalEmisor)
        assertEquals("001", payload.documento.datosTransaccion.puntoFacturacionFiscal)
    }

    @Test
    fun `already formatted sucursal and punto facturacion preserve format`() {
        val ctx =
            context().copy(
                codigoSucursalEmisor = "0001",
                puntoFacturacionFiscal = "001",
            )
        val payload = builderFijo().build(ctx)
        assertEquals("0001", payload.documento.codigoSucursalEmisor)
        assertEquals("001", payload.documento.datosTransaccion.puntoFacturacionFiscal)
    }

    @Test
    fun `linea al 7 por ciento envia tasa 01 con ITBMS sobre el neto`() {
        val item = itemDe(lineaConItbms(piva = 7.0, neto = 9.30, conIva = 9.95))

        assertEquals("01", item.tasaITBMS)
        assertEquals("9.30", item.precioItem)
        assertEquals("0.65", item.valorITBMS)
        assertEquals("9.95", item.valorTotal)
    }

    @Test
    fun `tasa no estandar derivada de precios redondeados no se envia como exento con ITBMS (DGI 2152)`() {
        // POS: producto con iva = 0 y precio 0.50 / con ITBMS 0.54 → tasa derivada (0.04 / 0.50) = 8 %.
        // Antes se enviaba tasaITBMS "00" (exento) con valorITBMS 0.04 y la DGI rechazaba con 2152.
        val item = itemDe(lineaConItbms(piva = 8.0, neto = 0.50, conIva = 0.54))

        assertEquals("01", item.tasaITBMS)
        assertEquals("0.04", item.valorITBMS)
        assertEquals("0.50", item.precioItem)
        assertEquals("0.54", item.valorTotal)
    }

    @Test
    fun `tasa derivada 6_98 por ciento cuadra con el 7 por ciento del catalogo`() {
        // precio 0.43 / con ITBMS 0.46 → (0.03 / 0.43) = 6.98 %; antes caía en "00".
        val item = itemDe(lineaConItbms(piva = 6.98, neto = 0.43, conIva = 0.46))

        assertEquals("01", item.tasaITBMS)
        assertEquals("0.03", item.valorITBMS)
    }

    @Test
    fun `ITBMS que no cuadra con ninguna tasa DGI se rechaza antes de enviarlo al PAC`() {
        // 8 % sobre 9.30 = 0.74; al 7 % la DGI espera 0.65 y al 10 % 0.93.
        val ex =
            runCatching { itemDe(lineaConItbms(piva = 8.0, neto = 9.30, conIva = 10.04)) }
                .exceptionOrNull()

        assertIs<FEValidacionException>(ex)
        assertTrue(ex.message?.contains("Item 1 (P001)") == true, "debe identificar el item: ${ex.message}")
        assertTrue(ex.message?.contains("8.00 %") == true, "debe mostrar la tasa guardada: ${ex.message}")
    }

    @Test
    fun `linea exenta con ITBMS cero envia tasa 00`() {
        val item = itemDe(lineaConItbms(piva = 0.0, neto = 5.00, conIva = 5.00))

        assertEquals("00", item.tasaITBMS)
        assertEquals("0.00", item.valorITBMS)
    }

    private fun itemDe(detalle: FEDetalleData): TheFactoryHkaItem =
        builderFijo()
            .build(context(totalFactura = detalle.totalConIva, detalles = listOf(detalle)))
            .documento
            .listaItems
            .single()

    private fun lineaConItbms(
        piva: Double,
        neto: Double,
        conIva: Double,
    ): FEDetalleData = buildFEDetalle(neto).copy(piva = piva, totalConIva = conIva)

    private fun builderFijo(): TheFactoryHkaPayloadBuilder =
        TheFactoryHkaPayloadBuilder(
            Clock.fixed(Instant.parse("2026-09-03T19:00:00Z"), ZoneId.of("America/Panama")),
        )

    @Test
    fun `unit price keeps 2 decimals unless the line amount needs more`() {
        assertEquals("65.00", formatPrecioUnitario(BigDecimal("1.0"), BigDecimal("65.0")))
        assertEquals("0.50", formatPrecioUnitario(BigDecimal("3.0"), BigDecimal("0.50")))
        // 100 x 0.01 = 1.00 no llega a 1.40.
        assertEquals("0.01400", formatPrecioUnitario(BigDecimal("100.0"), BigDecimal("0.014")))
        // 1 x 0.01 = 1 x 0.014 en centavos: alcanza con 2.
        assertEquals("0.01", formatPrecioUnitario(BigDecimal("1.0"), BigDecimal("0.014")))
    }

    private fun context(
        totalFactura: Double = 100.0,
        montoCancelar: Double? = null,
        vuelto: Double? = null,
        formasPago: List<FEFormaPagoData>? = null,
        tipoEmision: String = "01",
        fechaInicioContingencia: String? = null,
        motivoContingencia: String? = null,
        tipoClienteFE: String = "02",
        detalles: List<FEDetalleData>? = null,
    ) = InvoiceFEContext(
        config =
            buildFEConfig().copy(
                tipoEmision = tipoEmision,
                fechaInicioContingencia = fechaInicioContingencia,
                motivoContingencia = motivoContingencia,
            ),
        factura = buildFEFactura(totalFactura),
        cliente = buildFECliente(tipoClienteFE),
        detalles = detalles ?: listOf(buildFEDetalle(totalFactura)),
        formasPago =
            formasPago
                ?: listOf(
                    FEFormaPagoData(
                        siglas = "EFECTIVO",
                        formaPagoFact = "02",
                        descripcion = "EFECTIVO",
                        monto = totalFactura,
                        esCash = true,
                    ),
                ),
        retencion = null,
        montoCancelar = montoCancelar ?: totalFactura,
        codigoSucursalEmisor = "0000",
        puntoFacturacionFiscal = "001",
        vuelto = vuelto,
    )

    private fun detalleConCpbs(
        codigoCPBS: String?,
        codigoCPBSAbrev: String?,
    ): FEDetalleData = buildFEDetalle(100.0).copy(codigoCPBS = codigoCPBS, codigoCPBSAbrev = codigoCPBSAbrev)

    private fun buildFEConfig() =
        FEConfigData(
            tokenEmpresa = "usuario",
            tokenPassword = "clave",
            apiTheFactoryHka = "https://example.com",
            tipoEmision = "01",
            destinoOperacion = "1",
            procesoGeneracion = "1",
            codigoSucursalEmisorFallback = "0000",
            puntoFacturacionFiscalFallback = "001",
            fechaInicioContingencia = null,
            motivoContingencia = null,
            tipoFacturacion = 3,
        )

    private fun buildFEFactura(totalFactura: Double) =
        FEFacturaData(
            idFactura = "factura-1",
            codFactura = "001-00001",
            numeroDocumentoFiscal = "1",
            fechaFactura = "2026-06-10",
            tipoDocumento = "1",
            naturalezaOperacion = "01",
            tipoOperacion = "1",
            formatoCAFE = "1",
            entregaCAFE = "1",
            envioContenedor = "1",
            tipoVenta = "1",
            tipoFactura = "1",
            observacion = null,
            montoItemsFactura = totalFactura,
            ivaTotalFactura = 0.0,
            totalTotalFactura = totalFactura,
            totalizarDescuentoGlobal = 0.0,
            cajaId = "caja-1",
        )

    private fun buildFECliente(tipoClienteFE: String = "02") =
        FEClienteData(
            tipoClienteFE = tipoClienteFE,
            tipoContribuyente = "1",
            identificacion = "00000",
            dv = "",
            nombre = "CONSUMIDOR FINAL",
            codigoUbicacion = null,
            telefono = null,
            correo = null,
            direccion = null,
            paisIso = "PA",
            paisExtranjeroIso = null,
        )

    private fun buildFEDetalle(totalFactura: Double) =
        FEDetalleData(
            descripcion = "Producto de prueba",
            codigo = "P001",
            unidadMedida = null,
            codigoCPBS = null,
            codigoCPBSAbrev = null,
            cantidad = 1.0,
            precioSinIva = totalFactura,
            montoDescuento = 0.0,
            piva = 0.0,
            totalSinIva = totalFactura,
            totalConIva = totalFactura,
            porcentajeIsc = null,
            importeIsc = null,
            idOti = null,
            importeOti = null,
        )
}
