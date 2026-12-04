package com.amaxonia.pos.data.remote

import com.amaxonia.pos.data.remote.dto.AddressLevelDto
import com.amaxonia.pos.data.remote.dto.ClientDto
import com.amaxonia.pos.data.remote.dto.ClientLookupDto
import com.amaxonia.pos.data.remote.dto.ClientSucursalDto
import com.amaxonia.pos.data.remote.dto.ClientTypeDto
import com.amaxonia.pos.data.remote.dto.CountryDto
import com.amaxonia.pos.data.remote.dto.CreateClientRequest
import com.amaxonia.pos.data.remote.dto.PagedResponse
import com.amaxonia.pos.domain.model.ClientAlreadyExistsException
import com.amaxonia.pos.domain.model.ClientValidationException
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess

/** Parámetros de consulta paginada y filtrado del directorio de clientes. */
data class ClientQueryParams(
    val limit: Int,
    val offset: Int,
    val search: String? = null,
    val includeTotal: Boolean? = null,
    val branchIds: List<Int>? = null,
    val sellerId: Int? = null,
    val zoneCodes: List<String>? = null,
)

/**
 * Endpoints del directorio de clientes y catálogos de dirección/tipo.
 * Extensiones sobre [ApiService]: mismos endpoints y bodies que cuando eran miembros.
 */
suspend fun ApiService.getClients(
    token: String,
    params: ClientQueryParams,
): PagedResponse<ClientDto> =
    client
        .get("clients") {
            authHeaders(token)
            url {
                parameters.append("limit", params.limit.toString())
                parameters.append("offset", params.offset.toString())
                if (!params.search.isNullOrBlank()) {
                    parameters.append("search", params.search)
                }
                if (params.includeTotal != null) {
                    parameters.append("includeTotal", params.includeTotal.toString())
                }
                if (!params.branchIds.isNullOrEmpty()) {
                    parameters.append("branchIds", params.branchIds.joinToString(","))
                }
                if (!params.zoneCodes.isNullOrEmpty()) {
                    parameters.append("zoneCodes", params.zoneCodes.joinToString(","))
                }
                if (params.sellerId != null && params.sellerId > 0) {
                    parameters.append("sellerId", params.sellerId.toString())
                }
            }
        }.body()

suspend fun ApiService.createClient(
    token: String,
    request: CreateClientRequest,
): ClientDto {
    val response =
        client
            .post("clients") {
                authHeaders(token)
                setBody(request)
            }
    if (!response.status.isSuccess()) throw response.toClientWriteException("crear")
    return response.body()
}

/** Busca una identificación en la empresa y, en Panamá, en la DGI (The Factory HKA). */
suspend fun ApiService.lookupClient(
    token: String,
    identification: String,
    taxpayerTypeId: Int?,
    clientTypeId: Int? = null,
): ClientLookupDto {
    val response =
        client.get("clients/lookup") {
            authHeaders(token)
            url {
                parameters.append("identification", identification)
                if (taxpayerTypeId != null) parameters.append("taxpayerTypeId", taxpayerTypeId.toString())
                if (clientTypeId != null) parameters.append("clientTypeId", clientTypeId.toString())
            }
        }
    if (!response.status.isSuccess()) {
        val serverMessage = runCatching { response.body<Map<String, String>>()["error"] }.getOrNull()
        error(serverMessage?.takeIf { it.isNotBlank() } ?: "No se pudo buscar el cliente: ${response.status.value}")
    }
    return response.body()
}

/**
 * 400 → [ClientValidationException] (mensaje del validador del backend);
 * 409 → [ClientAlreadyExistsException] con el id del cliente existente.
 */
private suspend fun HttpResponse.toClientWriteException(action: String): Exception {
    val errorBody = runCatching { body<Map<String, String>>() }.getOrNull().orEmpty()
    val message = errorBody["error"]?.takeIf { it.isNotBlank() } ?: "Error al $action cliente: ${status.value}"
    val existingId = errorBody["existingClientId"]
    return when {
        status == HttpStatusCode.Conflict && !existingId.isNullOrBlank() -> ClientAlreadyExistsException(message, existingId)
        status == HttpStatusCode.BadRequest -> ClientValidationException(message)
        else -> IllegalStateException(message)
    }
}

suspend fun ApiService.getDefaultClient(
    token: String,
    sucursalId: Int? = null,
): ClientDto {
    val response =
        client.get("clients/default") {
            authHeaders(token)
            if (sucursalId != null) {
                url {
                    parameters.append("sucursalId", sucursalId.toString())
                }
            }
        }
    if (!response.status.isSuccess()) {
        val errorBody = runCatching { response.body<Map<String, String>>() }.getOrNull()
        val errorMsg = errorBody?.get("error") ?: "Error al obtener cliente por defecto: ${response.status.value}"
        error(errorMsg)
    }
    val dto: ClientDto = response.body()
    if (dto.id.isNullOrBlank()) {
        error("El cliente por defecto devuelto no tiene un id válido")
    }
    return dto
}

suspend fun ApiService.getClientSucursales(
    token: String,
    clientId: String,
): List<ClientSucursalDto> =
    client
        .get("clients/$clientId/sucursales") {
            authHeaders(token)
        }.body()

suspend fun ApiService.updateClient(
    token: String,
    id: String,
    request: CreateClientRequest,
): ClientDto {
    val response =
        client
            .put("clients/$id") {
                authHeaders(token)
                setBody(request)
            }
    if (!response.status.isSuccess()) throw response.toClientWriteException("actualizar")
    return response.body()
}

suspend fun ApiService.getCountries(
    token: String,
    limit: Int,
    offset: Int,
    includeTotal: Boolean? = null,
): List<CountryDto> {
    val response =
        client
            .get("countries") {
                authHeaders(token)
                url {
                    parameters.append("limit", limit.toString())
                    parameters.append("offset", offset.toString())
                    if (includeTotal != null) {
                        parameters.append("includeTotal", includeTotal.toString())
                    }
                }
            }.body<PagedResponse<CountryDto>>()
    return response.data
}

suspend fun ApiService.getAddressLevels(
    token: String,
    level: Int,
    limit: Int,
    offset: Int,
    includeTotal: Boolean? = null,
): List<AddressLevelDto> {
    val response =
        client
            .get("address-levels/$level") {
                authHeaders(token)
                url {
                    parameters.append("limit", limit.toString())
                    parameters.append("offset", offset.toString())
                    if (includeTotal != null) {
                        parameters.append("includeTotal", includeTotal.toString())
                    }
                }
            }.body<PagedResponse<AddressLevelDto>>()
    return response.data
}

suspend fun ApiService.getClientTypes(
    token: String,
    limit: Int,
    offset: Int,
    includeTotal: Boolean? = null,
): List<ClientTypeDto> {
    val response =
        client
            .get("client-types") {
                authHeaders(token)
                url {
                    parameters.append("limit", limit.toString())
                    parameters.append("offset", offset.toString())
                    if (includeTotal != null) {
                        parameters.append("includeTotal", includeTotal.toString())
                    }
                }
            }.body<PagedResponse<ClientTypeDto>>()
    return response.data
}
