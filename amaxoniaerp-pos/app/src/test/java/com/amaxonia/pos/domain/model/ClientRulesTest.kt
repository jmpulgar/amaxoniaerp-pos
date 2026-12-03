package com.amaxonia.pos.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClientRulesTest {
    private val consumidorFinal =
        Client(
            id = "",
            clientTypeId = ClientRules.CONSUMIDOR_FINAL,
            firstName = "JUAN PEREZ",
        )

    @Test
    fun `consumidor final de Panama solo necesita nombre, con o sin cedula`() {
        assertTrue(ClientRules.validate("PA", consumidorFinal).isEmpty())
        assertTrue(ClientRules.validate("PA", consumidorFinal.copy(ruc = "8-123-456")).isEmpty())
    }

    @Test
    fun `contribuyente de Panama exige cedula, DV y ubicacion`() {
        val contribuyente = consumidorFinal.copy(clientTypeId = ClientRules.CONTRIBUYENTE)
        assertEquals(
            setOf(ClientField.IDENTIFICATION, ClientField.DV, ClientField.ADDRESS_LEVEL),
            ClientRules.validate("PA", contribuyente).keys,
        )
        val completo =
            contribuyente.copy(
                ruc = "8-123-456",
                dv = "12",
                addressLevel1 = "8",
                addressLevel2 = "8-8",
                addressLevel3 = "8-8-9",
            )
        assertTrue(ClientRules.validate("PA", completo).isEmpty())
    }

    @Test
    fun `gobierno solo admite juridico y extranjero no usa natural-juridico`() {
        assertEquals(listOf(TaxpayerType.JURIDICO), ClientRules.allowedTaxpayerTypes(ClientRules.GOBIERNO))
        assertTrue(ClientRules.allowedTaxpayerTypes(ClientRules.EXTRANJERO).isEmpty())
        assertEquals(2, ClientRules.allowedTaxpayerTypes(ClientRules.CONSUMIDOR_FINAL).size)
    }

    @Test
    fun `extranjero exige documento y pais`() {
        val extranjero = consumidorFinal.copy(clientTypeId = ClientRules.EXTRANJERO)
        assertEquals(
            setOf(ClientField.IDENTIFICATION, ClientField.FOREIGN_COUNTRY),
            ClientRules.validate("PA", extranjero).keys,
        )
        assertTrue(ClientRules.validate("PA", extranjero.copy(foreignIdNumber = "X123", foreignCountryId = 233)).isEmpty())
    }

    @Test
    fun `Venezuela exige RIF con prefijo y direccion si es juridico`() {
        val cliente = Client(id = "", clientTypeId = 1, firstName = "COMERCIAL XYZ")
        assertEquals(setOf(ClientField.IDENTIFICATION), ClientRules.validate("VE", cliente).keys)
        assertEquals(setOf(ClientField.IDENTIFICATION), ClientRules.validate("VE", cliente.copy(ruc = "12345678")).keys)
        assertTrue(ClientRules.validate("VE", cliente.copy(ruc = "V-12345678")).isEmpty())
        assertEquals(setOf(ClientField.ADDRESS), ClientRules.validate("VE", cliente.copy(ruc = "J-12345678-9")).keys)
        assertTrue(ClientRules.validate("VE", cliente.copy(ruc = "J-12345678-9", addressDetail = "CARACAS")).isEmpty())
    }

    @Test
    fun `correo y telefono opcionales con formato validado`() {
        assertEquals(
            setOf(ClientField.EMAIL, ClientField.PHONE),
            ClientRules.validate("PA", consumidorFinal.copy(email = "no-es-correo", phone = "123")).keys,
        )
        assertTrue(ClientRules.validate("PA", consumidorFinal.copy(email = "a@b.com", phone = "6666-7777")).isEmpty())
    }
}
