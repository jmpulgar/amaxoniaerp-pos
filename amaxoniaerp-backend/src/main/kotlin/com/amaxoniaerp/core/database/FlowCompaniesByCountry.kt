package com.amaxoniaerp.core.database

import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.statements.StatementType
import org.jetbrains.exposed.sql.transactions.TransactionManager
import org.jetbrains.exposed.sql.transactions.transaction
import org.slf4j.LoggerFactory

/**
 * Bases de empresas del directorio de Flow que son de un país (`parametros_generales.pais_id`).
 *
 * Se lee completo y se recuerda [ttlMs]: una empresa creada o migrada aparece sola en minutos. Si el
 * servidor de Flow no responde se usa lo último leído (o nada), así las empresas que viven en otro
 * servidor siguen funcionando.
 */
internal class FlowCompaniesByCountry(
    private val paisId: Int,
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val now: () -> Long = System::currentTimeMillis,
    private val load: (Int) -> Set<String>,
) {
    private val log = LoggerFactory.getLogger(FlowCompaniesByCountry::class.java)
    private var companies: Set<String> = emptySet()
    private var expiresAt: Long = 0

    @Synchronized
    fun get(): Set<String> {
        if (now() < expiresAt) return companies
        runCatching { load(paisId) }
            .onSuccess {
                companies = it
                expiresAt = now() + ttlMs
            }.onFailure {
                log.warn("No se pudo leer las empresas de Flow del país $paisId: ${it.message}")
                expiresAt = now() + RETRY_MS
            }
        return companies
    }

    companion object {
        const val PAIS_ID_VENEZUELA = 232
        private const val DEFAULT_TTL_MS = 10 * 60_000L
        private const val RETRY_MS = 30_000L
        private val DB_NAME = Regex("[A-Za-z0-9_\$-]+")

        /** Lee el país de cada empresa del directorio; las bases sin `pais_id` se ignoran. */
        fun query(
            configDatabase: Database,
            paisId: Int,
        ): Set<String> =
            transaction(configDatabase) {
                val withCountry =
                    readNames(
                        "SELECT table_schema FROM information_schema.columns " +
                            "WHERE table_name = 'parametros_generales' AND column_name = 'pais_id'",
                    ).map { it.lowercase() }.toSet()
                val companies =
                    readNames("SELECT bd FROM nomempresa WHERE bd IS NOT NULL")
                        .filter { it.lowercase() in withCountry && DB_NAME.matches(it) }
                        .distinct()
                if (companies.isEmpty()) {
                    emptySet()
                } else {
                    readNames(
                        companies.joinToString(" UNION ALL ") { db ->
                            "(SELECT '$db' FROM `$db`.parametros_generales WHERE pais_id = $paisId LIMIT 1)"
                        },
                    ).map { it.lowercase() }.toSet()
                }
            }

        // Tipo explícito: con la unión entre paréntesis Exposed no reconoce el SELECT y lo ejecuta como escritura.
        private fun readNames(sql: String): List<String> =
            TransactionManager
                .current()
                .exec(
                    sql,
                    explicitStatementType = StatementType.SELECT,
                ) { rs -> buildList { while (rs.next()) add(rs.getString(1).trim()) } }
                .orEmpty()
    }
}
