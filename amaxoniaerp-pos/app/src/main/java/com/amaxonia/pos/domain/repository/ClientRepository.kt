package com.amaxonia.pos.domain.repository

import com.amaxonia.pos.domain.model.Client
import com.amaxonia.pos.domain.model.ClientLookupResult
import com.amaxonia.pos.domain.model.TaxpayerType

interface ClientRepository {
    suspend fun getAllClients(
        page: Int,
        pageSize: Int,
    ): Result<List<Client>> = getAllClients(page, pageSize, sellerId = null)

    suspend fun getAllClients(
        page: Int,
        pageSize: Int,
        sellerId: Int?,
    ): Result<List<Client>> = getAllClients(page, pageSize)

    suspend fun getClientById(id: String): Result<Client>

    suspend fun getDefaultClient(sucursalId: Int? = null): Result<Client>

    suspend fun searchClients(query: String): Result<List<Client>>

    suspend fun searchClients(
        query: String,
        page: Int,
        pageSize: Int,
    ): Result<List<Client>> = searchClients(query, page, pageSize, sellerId = null)

    suspend fun searchClients(
        query: String,
        page: Int,
        pageSize: Int,
        sellerId: Int?,
    ): Result<List<Client>> =
        searchClients(query).map { clients ->
            val startIndex = ((page - 1).coerceAtLeast(0)) * pageSize
            if (startIndex >= clients.size) emptyList() else clients.drop(startIndex).take(pageSize)
        }

    suspend fun saveClient(client: Client): Result<Unit>

    /**
     * Crea el cliente tal como lo capturó el operador y lo devuelve ya creado.
     * Falla con [com.amaxonia.pos.domain.model.ClientValidationException] o
     * [com.amaxonia.pos.domain.model.ClientAlreadyExistsException].
     */
    suspend fun createClient(
        client: Client,
        sellerId: Int?,
    ): Result<Client> = Result.failure(UnsupportedOperationException("createClient not implemented"))

    /**
     * Busca la identificación en la empresa y, en Panamá, en la DGI (salvo consumidor
     * final, [clientTypeId] = 2, que no se valida contra la DGI). Requiere conexión.
     */
    suspend fun lookupClient(
        identification: String,
        taxpayerType: TaxpayerType?,
        clientTypeId: Int? = null,
    ): Result<ClientLookupResult> = Result.failure(UnsupportedOperationException("lookupClient not implemented"))

    suspend fun deleteClient(id: String): Result<Unit>
}
