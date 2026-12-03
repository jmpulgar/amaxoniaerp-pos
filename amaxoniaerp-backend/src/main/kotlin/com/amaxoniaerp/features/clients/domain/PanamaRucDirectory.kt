package com.amaxoniaerp.features.clients.domain

/**
 * Port: consulta de RUC/cédula y DV contra el registro de la DGI de Panamá
 * (hoy vía `ConsultarRucDV` de The Factory HKA).
 */
interface PanamaRucDirectory {
    /**
     * @param taxpayerTypeId 1 = natural, 2 = jurídico (`tipoRuc` del PAC).
     * @return [RucDvResult.Found] / [RucDvResult.NotFound]; `Result.failure` si el
     * servicio no respondió o respondió algo ilegible.
     */
    suspend fun consultarRucDv(
        credentials: HkaRucCredentials,
        taxpayerTypeId: Int,
        ruc: String,
    ): Result<RucDvResult>
}

/** Credenciales y endpoint SOAP de la empresa (`parametros_generales`). */
data class HkaRucCredentials(
    val serviceUrl: String,
    val tokenEmpresa: String,
    val tokenPassword: String,
)

sealed interface RucDvResult {
    data class Found(
        val dv: String,
        val razonSocial: String,
    ) : RucDvResult

    data class NotFound(
        val message: String,
    ) : RucDvResult
}
