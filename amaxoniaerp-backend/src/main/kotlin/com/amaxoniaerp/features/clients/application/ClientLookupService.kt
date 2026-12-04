package com.amaxoniaerp.features.clients.application

import com.amaxoniaerp.features.clients.domain.Client
import com.amaxoniaerp.features.clients.domain.ClientLookupResponse
import com.amaxoniaerp.features.clients.domain.ClientRules
import com.amaxoniaerp.features.clients.domain.HkaRucCredentials
import com.amaxoniaerp.features.clients.domain.PanamaRucDirectory
import com.amaxoniaerp.features.clients.domain.RucDvResult
import org.jetbrains.exposed.sql.Database

/** Lecturas de BD que necesita la búsqueda (implementadas por `ClientsRepository`). */
interface ClientLookupStore {
    suspend fun findByIdentification(
        database: Database,
        countryCode: String,
        identification: String,
    ): Client?

    suspend fun readHkaRucCredentials(database: Database): HkaRucCredentials?
}

/**
 * Busca una identificación antes de crear un cliente:
 *  1. en los clientes de la empresa (para no duplicar);
 *  2. sólo Panamá y si no es consumidor final: en la DGI vía The Factory HKA (`ConsultarRucDV`), que
 *     devuelve DV y razón social. Si el tipo indicado no aparece, prueba el otro
 *     (natural ↔ jurídico) y devuelve el que coincidió.
 *
 * La consulta externa ocurre después de cerrar las lecturas de BD (cada
 * `dbQuery` es una transacción corta). Si HKA no responde, el resultado es
 * `NONE` con un mensaje y el operador escribe DV y nombre a mano.
 */
class ClientLookupService(
    private val store: ClientLookupStore,
    private val rucDirectory: PanamaRucDirectory,
) {
    suspend fun lookup(
        database: Database,
        countryCode: String,
        identification: String,
        taxpayerTypeId: Int?,
        clientTypeId: Int? = null,
    ): ClientLookupResponse {
        val value = identification.trim()
        if (ClientRules.isGenericIdentification(countryCode, value)) {
            return ClientLookupResponse(source = SOURCE_NONE, identification = value)
        }

        store.findByIdentification(database, countryCode, value)?.let { existing ->
            return ClientLookupResponse(
                source = SOURCE_LOCAL,
                client = existing,
                identification = existing.identification,
                dv = existing.dv,
                name = existing.name,
                taxpayerTypeId = existing.taxpayerTypeId,
                message = "El cliente ya existe: ${existing.code} ${existing.name}".trim(),
            )
        }

        // VE no tiene registro externo; consumidor final (PA) no se valida contra la DGI.
        if (countryCode.equals("VE", ignoreCase = true) || clientTypeId == ClientRules.CONSUMIDOR_FINAL) {
            return ClientLookupResponse(source = SOURCE_NONE, identification = value)
        }

        val credentials =
            store.readHkaRucCredentials(database)
                ?: return ClientLookupResponse(
                    source = SOURCE_NONE,
                    identification = value,
                    message = "La consulta de RUC no está configurada para esta empresa. Ingrese DV y nombre.",
                )

        return consultDgi(credentials, value, taxpayerTypeId)
    }

    private suspend fun consultDgi(
        credentials: HkaRucCredentials,
        ruc: String,
        taxpayerTypeId: Int?,
    ): ClientLookupResponse {
        val first =
            taxpayerTypeId?.takeIf { it == ClientRules.TAXPAYER_JURIDICO || it == ClientRules.TAXPAYER_NATURAL }
                ?: ClientRules.TAXPAYER_JURIDICO
        val second = if (first == ClientRules.TAXPAYER_JURIDICO) ClientRules.TAXPAYER_NATURAL else ClientRules.TAXPAYER_JURIDICO

        var lastMessage = "No se encontró el RUC en la DGI. Ingrese DV y nombre."
        for (type in listOf(first, second)) {
            val result =
                rucDirectory.consultarRucDv(credentials, type, ruc).getOrElse {
                    return ClientLookupResponse(
                        source = SOURCE_NONE,
                        identification = ruc,
                        message = "No se pudo consultar la DGI en este momento. Ingrese DV y nombre.",
                    )
                }
            when (result) {
                is RucDvResult.Found ->
                    return ClientLookupResponse(
                        source = SOURCE_DGI,
                        identification = ruc,
                        dv = result.dv,
                        name = result.razonSocial,
                        taxpayerTypeId = type,
                    )
                is RucDvResult.NotFound -> lastMessage = "${result.message.trimEnd('.')}. Ingrese DV y nombre."
            }
        }
        return ClientLookupResponse(source = SOURCE_NONE, identification = ruc, message = lastMessage)
    }

    companion object {
        const val SOURCE_LOCAL = "LOCAL"
        const val SOURCE_DGI = "DGI"
        const val SOURCE_NONE = "NONE"
    }
}
