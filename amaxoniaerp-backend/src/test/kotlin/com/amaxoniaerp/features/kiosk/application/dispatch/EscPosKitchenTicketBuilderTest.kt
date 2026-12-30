package com.amaxoniaerp.features.kiosk.application.dispatch

import com.amaxoniaerp.features.kiosk.domain.KioskOrderItemRecord
import com.amaxoniaerp.features.kiosk.domain.KioskOrderModifierRecord
import com.amaxoniaerp.features.kiosk.domain.KioskOrderRecord
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EscPosKitchenTicketBuilderTest {
    private val names = mapOf(101 to "Hamburguesa Clásica ñ", 202 to "Refresco")

    @Test
    fun `la comanda trae pedido modalidad portamesa opciones y nota`() {
        val bytes = EscPosKitchenTicketBuilder.buildTicket(createSampleOrder("K1-099", "PARA_LLEVAR", portamesa = "8"), names)

        assertEquals(listOf<Byte>(0x1B, 0x40), bytes.take(2), "empieza inicializando la impresora")
        val text = String(bytes, Charsets.US_ASCII)
        val header = listOf("COMANDA DE COCINA", "K1-099", "PARA LLEVAR", "PORTAMESA / MESA: 8")
        val lines = listOf("+ Extra Queso", "+ Bacon", "* NOTA: Sin pepinillos", "Refresco")
        (header + lines).forEach { assertTrue(it in text, "falta $it") }
    }

    @Test
    fun `lleva el nombre de la estacion`() {
        val text = String(EscPosKitchenTicketBuilder.buildTicket(createSampleOrder(), names, station = "Parrilla"), Charsets.US_ASCII)
        assertTrue("*** PARRILLA ***" in text)
        assertFalse("COMANDA DE COCINA" in text)
    }

    @Test
    fun `los acentos salen sin tilde y un texto no puede mandar ordenes a la impresora`() {
        val order = createSampleOrder()
        val injected = order.copy(items = order.items.map { it.copy(nota = "Sin ají\u001B@") })
        val bytes = EscPosKitchenTicketBuilder.buildTicket(injected, names)

        val text = String(bytes, Charsets.US_ASCII)
        assertTrue("Hamburguesa Clasica n" in text)
        assertTrue("Sin aji @" in text)
        assertTrue(bytes.all { it >= 0 }, "sólo ASCII")
    }

    private fun createSampleOrder(
        orderNumber: String = "K1-042",
        modalidad: String = "COMER_AQUI",
        portamesa: String? = null,
    ): KioskOrderRecord =
        KioskOrderRecord(
            id = "order-test-uuid-1",
            idDispositivo = "device-test-uuid-1",
            numeroPedidoDiario = 42,
            codigoPedido = orderNumber,
            fecha = LocalDate.of(2026, 10, 5),
            estado = "COTIZADO",
            modalidad = modalidad,
            portamesa = portamesa,
            idCliente = "CF",
            total = BigDecimal("12.50"),
            quoteExpiraEn = LocalDateTime.now().plusMinutes(10),
            pagoReferencia = null,
            pagoAutorizacion = null,
            pagoUltimos4 = null,
            pagoMarca = null,
            idFactura = null,
            motivoRechazo = null,
            creadoEn = LocalDateTime.now(),
            actualizadoEn = LocalDateTime.now(),
            items =
                listOf(
                    KioskOrderItemRecord(
                        idPedido = "order-test-uuid-1",
                        linea = 1,
                        idItem = 101,
                        cantidad = BigDecimal("2.0000"),
                        precioUnitario = BigDecimal("5.5000"),
                        nota = "Sin pepinillos",
                        modifiers =
                            listOf(
                                KioskOrderModifierRecord(
                                    idPedido = "order-test-uuid-1",
                                    linea = 1,
                                    idModificador = 1,
                                    nombre = "Extra Queso",
                                    precioAdicional = BigDecimal("0.7500"),
                                ),
                                KioskOrderModifierRecord(
                                    idPedido = "order-test-uuid-1",
                                    linea = 1,
                                    idModificador = 2,
                                    nombre = "Bacon",
                                    precioAdicional = BigDecimal("1.0000"),
                                ),
                            ),
                    ),
                    KioskOrderItemRecord(
                        idPedido = "order-test-uuid-1",
                        linea = 2,
                        idItem = 202,
                        cantidad = BigDecimal("1.0000"),
                        precioUnitario = BigDecimal("2.0000"),
                        nota = null,
                        modifiers = emptyList(),
                    ),
                ),
        )
}
