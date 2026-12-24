package com.amaxoniaerp.features.kiosk.data

import com.amaxoniaerp.core.database.dbQuery
import com.amaxoniaerp.features.clients.data.ClientsRepository
import com.amaxoniaerp.features.clients.data.ClientsTable
import com.amaxoniaerp.features.clients.domain.CreateClientRequest
import org.jetbrains.exposed.sql.Database

/** Clientes del kiosco: el genérico configurado en el ERP y los que piden factura con sus datos. */
class KioskCustomerRepository(
    private val clientsRepository: ClientsRepository = ClientsRepository(),
) {
    /** `clientes.id_cliente` de esa cédula o RIF, con o sin separadores; null si no existe. */
    suspend fun findByIdentification(
        database: Database,
        countryCode: String,
        identification: String,
    ): String? = clientsRepository.findByIdentification(database, countryCode, identification)?.id?.trim()

    /** Alta igual que la del POS; devuelve `clientes.id_cliente`. */
    suspend fun create(
        database: Database,
        countryCode: String,
        client: CreateClientRequest,
    ): String = clientsRepository.createClient(database, countryCode, client).id.trim()

    /**
     * `clientes.id_cliente` del cliente con `cod_cliente` = [code] (también sin ceros a la
     * izquierda, igual que `ClientsRepository.getDefaultClient`); null si no existe.
     */
    suspend fun resolveClientId(
        database: Database,
        code: String,
    ): String? {
        val candidates = listOf(code.trim(), code.trim().trimStart('0')).filter { it.isNotBlank() }.distinct()
        if (candidates.isEmpty()) return null
        return dbQuery(database) {
            ClientsTable
                .select(ClientsTable.idCliente)
                .where { ClientsTable.codCliente inList candidates }
                .orderBy(ClientsTable.codCliente)
                .limit(1)
                .singleOrNull()
                ?.get(ClientsTable.idCliente)
                ?.trim()
        }
    }
}
