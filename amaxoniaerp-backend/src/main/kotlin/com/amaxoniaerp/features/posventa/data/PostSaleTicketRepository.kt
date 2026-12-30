package com.amaxoniaerp.features.posventa.data

import com.amaxoniaerp.core.database.dbQuery
import com.amaxoniaerp.features.kiosk.data.KioskSchemaInspector
import com.amaxoniaerp.features.posventa.application.PostSaleTickets
import com.amaxoniaerp.features.posventa.domain.PostSaleAction
import com.amaxoniaerp.features.posventa.domain.PostSaleTicket
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insertIgnore
import org.jetbrains.exposed.sql.update
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant

private const val ACTION_LENGTH = 10
private const val DOCUMENT_LENGTH = 36
private const val HASH_LENGTH = 64

/** Migración 2026-12-30-KIOSCO-COMANDAS-Y-CORREO. La columna `hecho` sólo la usa Flow. */
object PostSaleTicketTable : Table("api_boleto") {
    val accion = varchar("accion", ACTION_LENGTH)
    val idDocumento = varchar("id_documento", DOCUMENT_LENGTH)
    val boleto = char("boleto", HASH_LENGTH).nullable()
    val vence = long("vence").nullable()
    val hecho = long("hecho").nullable()
    override val primaryKey = PrimaryKey(accion, idDocumento)
}

/** Emite los boletos con los que Flow atiende a la API sin sesión. */
class PostSaleTicketRepository(
    private val schemaInspector: KioskSchemaInspector = KioskSchemaInspector(),
    private val epochSeconds: () -> Long = { Instant.now().epochSecond },
) : PostSaleTickets {
    private val random = SecureRandom()

    override suspend fun issue(
        database: Database,
        companyDb: String,
        action: PostSaleAction,
        documentId: String,
    ): PostSaleTicket? {
        if (schemaInspector.columns(database, PostSaleTicketTable.tableName).isEmpty()) return null
        val secret = ByteArray(SECRET_BYTES).also(random::nextBytes).toHex()
        val hash = MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()).toHex()
        val expiresAt = epochSeconds() + TICKET_SECONDS
        dbQuery(database) {
            val updated =
                PostSaleTicketTable.update({
                    (PostSaleTicketTable.accion eq action.code) and (PostSaleTicketTable.idDocumento eq documentId)
                }) {
                    it[boleto] = hash
                    it[vence] = expiresAt
                }
            if (updated == 0) {
                PostSaleTicketTable.insertIgnore {
                    it[accion] = action.code
                    it[idDocumento] = documentId
                    it[boleto] = hash
                    it[vence] = expiresAt
                }
            }
        }
        return PostSaleTicket(companyDb, documentId, secret)
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private companion object {
        const val SECRET_BYTES = 32
        const val TICKET_SECONDS = 120L
    }
}
