package com.amaxonia.pos.data.remote.api

import com.amaxonia.pos.core.result.catchingResult
import com.amaxonia.pos.data.local.AppJson
import com.amaxonia.pos.data.remote.ApiClient
import com.amaxonia.pos.domain.model.caja.AperturaRequest
import com.amaxonia.pos.domain.model.caja.Caja
import com.amaxonia.pos.domain.model.caja.CajaSecuenciaCodigoResponse
import com.amaxonia.pos.domain.model.caja.CajaSecuenciaGetResponse
import com.amaxonia.pos.domain.model.caja.CajaStatusResponse
import com.amaxonia.pos.domain.model.caja.CierreCajaRequest
import com.amaxonia.pos.domain.model.caja.CierreCajaResponse
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

class CajaApiImpl(
    private val apiClient: ApiClient,
) : CajaApi {
    override suspend fun getCajas(
        authHeader: String,
        companyDb: String,
    ): Result<List<Caja>> =
        catchingResult {
            val response =
                apiClient.httpClient.get("api/cajas") {
                    header("Authorization", authHeader)
                    header("Company-DB", companyDb)
                }
            Result.success(response.body())
        }

    override suspend fun checkCajaStatus(
        cajaId: String,
        authHeader: String,
        companyDb: String,
    ): Result<CajaStatusResponse> =
        catchingResult {
            val response =
                apiClient.httpClient.get("api/cajas/$cajaId/status") {
                    header("Authorization", authHeader)
                    header("Company-DB", companyDb)
                }

            val responseText = response.bodyAsText()
            Result.success(parseCajaStatusResponse(responseText, "No se pudo validar el estado de la caja"))
        }

    override suspend fun getCajaSecuencia(
        idSecuencia: String,
        verifyFacturasTemporales: Boolean,
        authHeader: String,
        companyDb: String,
    ): Result<CajaSecuenciaGetResponse> =
        catchingResult {
            val response =
                apiClient.httpClient.get("api/cajas/secuencia") {
                    header("Authorization", authHeader)
                    header("Company-DB", companyDb)
                    parameter("id", idSecuencia)
                    if (verifyFacturasTemporales) {
                        parameter("by.verificar_facturas_temporales", "1")
                    }
                }

            val responseText = response.bodyAsText()
            val parsed =
                runCatching {
                    AppJson.decodeFromString(CajaSecuenciaGetResponse.serializer(), responseText)
                }.getOrElse {
                    val json =
                        runCatching {
                            AppJson.decodeFromString(JsonElement.serializer(), responseText)
                        }.getOrNull()
                    if (json is JsonObject) {
                        val error = json["error"]?.jsonPrimitive?.contentOrNull
                        if (!error.isNullOrBlank()) {
                            error(error)
                        }
                    }
                    error("No se pudo obtener la secuencia de caja")
                }
            Result.success(parsed)
        }

    override suspend fun getNextSecuenciaCodigo(
        idCaja: String,
        authHeader: String,
        companyDb: String,
    ): Result<CajaSecuenciaCodigoResponse> =
        catchingResult {
            val response =
                apiClient.httpClient.get("api/cajas/secuencia/codigo") {
                    header("Authorization", authHeader)
                    header("Company-DB", companyDb)
                    parameter("id", idCaja)
                }

            val responseText = response.bodyAsText()
            val parsed =
                runCatching {
                    AppJson.decodeFromString(CajaSecuenciaCodigoResponse.serializer(), responseText)
                }.getOrElse {
                    val json =
                        runCatching {
                            AppJson.decodeFromString(JsonElement.serializer(), responseText)
                        }.getOrNull()
                    if (json is JsonObject) {
                        val error = json["error"]?.jsonPrimitive?.contentOrNull
                        if (!error.isNullOrBlank()) {
                            error(error)
                        }
                    }
                    error("No se pudo obtener el correlativo de secuencia")
                }
            Result.success(parsed)
        }

    override suspend fun openCaja(
        request: AperturaRequest,
        authHeader: String,
        companyDb: String,
    ): Result<CajaStatusResponse> =
        catchingResult {
            val response =
                apiClient.httpClient.post("api/cajas/open") {
                    header("Authorization", authHeader)
                    header("Company-DB", companyDb)
                    contentType(ContentType.Application.Json)
                    setBody(request)
                }

            val responseText = response.bodyAsText()
            val parsed = parseCajaStatusResponse(responseText, "No se pudo abrir la caja")
            // Una apertura sólo es exitosa si el backend devuelve la secuencia abierta; un
            // `{"error": ...}` (400/500) también "decodifica" como CajaStatusResponse.
            if (!response.status.isSuccess() || !parsed.isOpen || parsed.cajaSecuencia == null) {
                error(parsed.error?.takeIf { it.isNotBlank() } ?: "No se pudo abrir la caja (HTTP ${response.status.value})")
            }
            Result.success(parsed)
        }

    override suspend fun closeCaja(
        request: CierreCajaRequest,
        authHeader: String,
        companyDb: String,
    ): Result<CierreCajaResponse> =
        catchingResult {
            val response =
                apiClient.httpClient.post("api/cajas/close") {
                    header("Authorization", authHeader)
                    header("Company-DB", companyDb)
                    contentType(ContentType.Application.Json)
                    setBody(request)
                }
            if (response.status.isSuccess()) {
                val responseText = response.bodyAsText()
                val parsed =
                    runCatching {
                        AppJson.decodeFromString(CierreCajaResponse.serializer(), responseText)
                    }.getOrElse {
                        CierreCajaResponse(success = true, message = "Caja cerrada correctamente")
                    }
                Result.success(parsed)
            } else {
                val bodyText = response.bodyAsText()
                val errorMsg =
                    runCatching {
                        val json = AppJson.decodeFromString(JsonElement.serializer(), bodyText)
                        (json as? JsonObject)?.get("error")?.jsonPrimitive?.contentOrNull
                    }.getOrNull() ?: "No se pudo cerrar la caja"
                Result.failure(IllegalStateException(errorMsg))
            }
        }

    private fun parseCajaStatusResponse(
        responseText: String,
        fallbackMessage: String,
    ): CajaStatusResponse =
        runCatching {
            AppJson.decodeFromString(CajaStatusResponse.serializer(), responseText).also { parsed ->
                // `{"error": "..."}` encaja en el modelo (todos sus campos tienen valor por defecto):
                // se trata como error explícito en vez de como "caja cerrada".
                if (!parsed.error.isNullOrBlank() && parsed.cajaSecuencia == null) error(parsed.error)
            }
        }.getOrElse { decodeError ->
            if (decodeError is IllegalStateException) throw decodeError
            val json =
                runCatching {
                    AppJson.decodeFromString(JsonElement.serializer(), responseText)
                }.getOrNull()

            if (json is JsonObject) {
                val error = json["error"]?.jsonPrimitive?.contentOrNull
                if (!error.isNullOrBlank()) {
                    error(error)
                }
            }

            error(fallbackMessage)
        }
}
