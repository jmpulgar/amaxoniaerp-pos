package com.amaxoniaerp.features.clients.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClientRulesTest {
    private val panamaContribuyente =
        ClientFiscalInput(
            countryCode = "PA",
            clientTypeId = ClientRules.CONTRIBUYENTE,
            taxpayerTypeId = ClientRules.TAXPAYER_JURIDICO,
            identification = "155612345-2-2019",
            dv = "45",
            name = "EMPRESA DEMO S.A.",
            addressLevel1 = "8",
            addressLevel2 = "8-8",
            addressLevel3 = "8-8-9",
        )

    private fun fields(input: ClientFiscalInput): Set<String> = ClientRules.validate(input).map { it.field }.toSet()

    // ─── Panamá ────────────────────────────────────────────────────────────

    @Test
    fun `contribuyente completo es valido`() {
        assertTrue(ClientRules.validate(panamaContribuyente).isEmpty())
    }

    @Test
    fun `contribuyente exige identificacion, DV y ubicacion`() {
        val errors =
            fields(
                panamaContribuyente.copy(
                    identification = "00000",
                    dv = "",
                    addressLevel3 = "",
                ),
            )
        assertEquals(setOf("identification", "dv", "addressLevel"), errors)
    }

    @Test
    fun `gobierno debe ser juridico`() {
        val errors =
            fields(
                panamaContribuyente.copy(
                    clientTypeId = ClientRules.GOBIERNO,
                    taxpayerTypeId = ClientRules.TAXPAYER_NATURAL,
                ),
            )
        assertEquals(setOf("taxpayerTypeId"), errors)
    }

    @Test
    fun `consumidor final solo con nombre es valido`() {
        val input =
            ClientFiscalInput(
                countryCode = "PA",
                clientTypeId = ClientRules.CONSUMIDOR_FINAL,
                taxpayerTypeId = ClientRules.TAXPAYER_NATURAL,
                identification = "",
                name = "JUAN PEREZ",
            )
        assertTrue(ClientRules.validate(input).isEmpty())
    }

    @Test
    fun `consumidor final con cedula es valido sin DV ni ubicacion`() {
        val input =
            ClientFiscalInput(
                countryCode = "PA",
                clientTypeId = ClientRules.CONSUMIDOR_FINAL,
                taxpayerTypeId = ClientRules.TAXPAYER_NATURAL,
                identification = "8-123-456",
                name = "JUAN PEREZ",
            )
        assertTrue(ClientRules.validate(input).isEmpty())
    }

    @Test
    fun `extranjero exige identificacion, tipo y pais`() {
        val input =
            ClientFiscalInput(
                countryCode = "PA",
                clientTypeId = ClientRules.EXTRANJERO,
                taxpayerTypeId = 0,
                identification = "",
                name = "JOHN DOE",
            )
        assertEquals(setOf("identification", "foreignAuthTypeId", "foreignCountryId"), fields(input))

        val valid = input.copy(identification = "X1234567", foreignAuthTypeId = "02", foreignCountryId = 233)
        assertTrue(ClientRules.validate(valid).isEmpty())
    }

    @Test
    fun `nombre vacio y tipo invalido se rechazan`() {
        val errors = fields(panamaContribuyente.copy(name = " ", clientTypeId = 9))
        assertEquals(setOf("name", "clientTypeId"), errors)
    }

    @Test
    fun `correo y telefono son opcionales pero se valida su formato`() {
        assertTrue(ClientRules.validate(panamaContribuyente.copy(email = "", phone = "")).isEmpty())
        assertTrue(ClientRules.validate(panamaContribuyente.copy(email = "a.b@empresa.com.pa", phone = "66667777")).isEmpty())
        assertEquals(
            setOf("email", "phone"),
            fields(panamaContribuyente.copy(email = "sin-arroba", phone = "12")),
        )
        assertEquals(setOf("email"), fields(panamaContribuyente.copy(email = "x".repeat(45) + "@a.com")))
    }

    @Test
    fun `telefono de Panama se normaliza al formato del PAC`() {
        assertEquals("6666-7777", ClientRules.normalizePhone("PA", "66667777"))
        assertEquals("222-3333", ClientRules.normalizePhone("PA", " 2223333 "))
        assertEquals("6666-7777", ClientRules.normalizePhone("PA", "6666-7777"))
        assertEquals("+58 212 5551234", ClientRules.normalizePhone("VE", "+58 212 5551234"))
        assertEquals("", ClientRules.normalizePhone("PA", ""))
    }

    // ─── Venezuela ─────────────────────────────────────────────────────────

    private val venezuelaNatural =
        ClientFiscalInput(
            countryCode = "VE",
            clientTypeId = 1,
            taxpayerTypeId = 0,
            identification = "V-12345678",
            name = "MARIA GOMEZ",
        )

    @Test
    fun `persona natural venezolana solo exige nombre y cedula`() {
        assertTrue(ClientRules.validate(venezuelaNatural).isEmpty())
    }

    @Test
    fun `RIF sin prefijo valido o generico se rechaza`() {
        assertEquals(setOf("identification"), fields(venezuelaNatural.copy(identification = "12345678")))
        assertEquals(setOf("identification"), fields(venezuelaNatural.copy(identification = "V000000000")))
        assertEquals(setOf("identification"), fields(venezuelaNatural.copy(identification = "")))
    }

    @Test
    fun `persona juridica venezolana exige direccion fiscal`() {
        val juridica = venezuelaNatural.copy(identification = "J-12345678-9", name = "COMERCIAL XYZ C.A.")
        assertEquals(setOf("address"), fields(juridica))
        assertTrue(ClientRules.validate(juridica.copy(address = "AV. PRINCIPAL, CARACAS")).isEmpty())
    }

    @Test
    fun `tipo de contribuyente venezolano sale del prefijo`() {
        assertEquals(ClientRules.TAXPAYER_JURIDICO, ClientRules.veTaxpayerType("j-12345678-9"))
        assertEquals(ClientRules.TAXPAYER_JURIDICO, ClientRules.veTaxpayerType("G200000001"))
        assertEquals(ClientRules.TAXPAYER_NATURAL, ClientRules.veTaxpayerType("V12345678"))
        assertEquals("J123456789", ClientRules.veRifKey("j-12345678-9"))
    }

    @Test
    fun `identificaciones genericas`() {
        assertTrue(ClientRules.isGenericIdentification("PA", "00000"))
        assertTrue(ClientRules.isGenericIdentification("PA", " "))
        assertFalse(ClientRules.isGenericIdentification("PA", "8-123-456"))
        assertTrue(ClientRules.isGenericIdentification("VE", "V-000000000"))
        assertFalse(ClientRules.isGenericIdentification("VE", "V-12345678"))
    }

    // ─── Edición ───────────────────────────────────────────────────────────

    @Test
    fun `en edicion los campos en blanco toman el valor actual`() {
        val existing =
            Client(
                id = "c1",
                code = "000000010",
                identification = "155612345-2-2019",
                dv = "45",
                name = "EMPRESA DEMO S.A.",
                lastName = "",
                address = "CALLE 50",
                addressLevel1 = "8",
                addressLevel2 = "8-8",
                addressLevel3 = "8-8-9",
                phone = "",
                email = "",
                status = true,
                clientTypeId = ClientRules.CONTRIBUYENTE,
                taxpayerTypeId = ClientRules.TAXPAYER_JURIDICO,
                countryId = 170,
            )
        val request =
            CreateClientRequest(
                name = "EMPRESA DEMO S.A.",
                dv = "45",
                clientTypeId = 0,
                taxpayerTypeId = 0,
            )
        assertTrue(ClientRules.validate(request.toFiscalInput("PA", existing)).isEmpty())
    }
}
