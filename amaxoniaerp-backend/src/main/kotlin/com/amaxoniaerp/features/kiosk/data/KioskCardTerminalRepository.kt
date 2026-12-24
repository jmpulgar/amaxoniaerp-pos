package com.amaxoniaerp.features.kiosk.data

import com.amaxoniaerp.core.database.dbQuery
import com.amaxoniaerp.features.kiosk.domain.KioskCardTerminal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.Table
import org.slf4j.LoggerFactory
import com.amaxoniaerp.core.database.SchemaDimensions as S

/** Proyección de `caja.punto_pago` (migración 2026-12-23-ALTER-TABLE-CAJA-PUNTO-PAGO). */
object KioskCardTerminalTable : Table("caja") {
    val idCaja = varchar("id", S.VARCHAR_LENGTH_36)
    val puntoPago = text("punto_pago").nullable()
}

/**
 * Punto de pago configurado en Flow › Caja › Punto de pago. El JSON lo valida y guarda el
 * administrativo (`puntopago/Dominio/ConfiguracionPuntoPago.php`); aquí sólo se lee.
 */
class KioskCardTerminalRepository(
    private val schemaInspector: KioskSchemaInspector = KioskSchemaInspector(),
) {
    private val logger = LoggerFactory.getLogger(KioskCardTerminalRepository::class.java)
    private val json = Json { ignoreUnknownKeys = true }

    /** null si el país no usa punto de pago por caja, la caja no tiene uno o falta la migración. */
    suspend fun find(
        database: Database,
        countryCode: String,
        idCaja: String,
    ): KioskCardTerminal? {
        if (countryCode.uppercase() !in COUNTRIES) return null
        if (COLUMN !in schemaInspector.columns(database, KioskCardTerminalTable.tableName)) return null
        val stored =
            dbQuery(database) {
                KioskCardTerminalTable
                    .select(KioskCardTerminalTable.puntoPago)
                    .where { KioskCardTerminalTable.idCaja eq idCaja }
                    .singleOrNull()
                    ?.get(KioskCardTerminalTable.puntoPago)
            }
        return stored?.takeIf { it.isNotBlank() }?.let { parse(it, idCaja) }
    }

    private fun parse(
        stored: String,
        idCaja: String,
    ): KioskCardTerminal? =
        try {
            json.decodeFromString<StoredTerminal>(stored).let {
                KioskCardTerminal(driver = it.terminal, host = it.host, port = it.puerto, idFormaPago = it.formaPago)
            }
        } catch (e: SerializationException) {
            logger.warn("[KIOSK] Punto de pago mal guardado en la caja {}: {}", idCaja, e.javaClass.simpleName)
            null
        }

    @Serializable
    private data class StoredTerminal(
        val terminal: String,
        val host: String? = null,
        val puerto: Int? = null,
        @SerialName("forma_pago") val formaPago: Int,
    )

    companion object {
        /** Países donde la tarjeta sólo se cobra con el punto de la caja (nunca "sin pasarela"). */
        val COUNTRIES = setOf("VE")
        private const val COLUMN = "punto_pago"
    }
}
