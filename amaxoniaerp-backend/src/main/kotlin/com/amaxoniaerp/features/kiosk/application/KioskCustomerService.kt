package com.amaxoniaerp.features.kiosk.application

import com.amaxoniaerp.features.clients.domain.ClientRules
import com.amaxoniaerp.features.clients.domain.CreateClientRequest
import com.amaxoniaerp.features.clients.domain.toFiscalInput
import com.amaxoniaerp.features.kiosk.data.KioskCustomerRepository
import com.amaxoniaerp.features.kiosk.domain.KioskQuoteRequest
import org.jetbrains.exposed.sql.Database

/**
 * Cliente que pide la factura con sus datos en el kiosco. En Venezuela se busca por su cédula o RIF
 * y, si es nuevo, se registra con las mismas reglas que el POS ([ClientRules]). En los demás países
 * no se registra nadie: el pedido usa el cliente si existe o el consumidor final.
 */
class KioskCustomerService(
    private val customerRepository: KioskCustomerRepository = KioskCustomerRepository(),
) {
    /**
     * [KioskQuoteRequest.customerId] ya resuelto a `clientes.id_cliente` cuando aplica.
     * @throws IllegalArgumentException si los datos de un cliente nuevo no son válidos.
     */
    suspend fun resolve(
        database: Database,
        countryCode: String,
        request: KioskQuoteRequest,
    ): KioskQuoteRequest {
        val identification = request.customerId?.trim().orEmpty()
        val name = request.customerName?.trim().orEmpty()
        val registers = countryCode.uppercase() in COUNTRIES && name.isNotEmpty() && !request.isFinalConsumer
        if (!registers || ClientRules.isGenericIdentification(countryCode, identification)) return request

        val key = ClientRules.veRifKey(identification)
        val clientId =
            customerRepository.findByIdentification(database, countryCode, key)
                ?: register(database, countryCode, CreateClientRequest(key, name, address = request.customerAddress?.trim().orEmpty()))
        return request.copy(customerId = clientId)
    }

    private suspend fun register(
        database: Database,
        countryCode: String,
        client: CreateClientRequest,
    ): String {
        val errors = ClientRules.validate(client.toFiscalInput(countryCode))
        require(errors.isEmpty()) { errors.joinToString(". ") { it.message } }
        return customerRepository.create(database, countryCode, client)
    }

    private companion object {
        val COUNTRIES = setOf("VE")
    }
}
