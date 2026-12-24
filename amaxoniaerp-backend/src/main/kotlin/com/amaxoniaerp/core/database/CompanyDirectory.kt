package com.amaxoniaerp.core.database

import org.jetbrains.exposed.sql.Database

/**
 * Directorio de empresas de un país: el servidor MySQL donde viven sus bases y la base de
 * configuración con sus usuarios y empresas (`usuarios`, `nomempresa`).
 *
 * Panamá tiene uno solo. Venezuela tiene dos: el del ERP viejo y el de Flow, donde se van migrando
 * las empresas. El de Flow lo comparten varios países, por eso [includes] dice cuáles son de este.
 *
 * @param key identificador estable (viaja firmado en el token de identidad).
 * @param hostCountryCode país cuyo servidor web publica los archivos (fotos, banners) del directorio.
 */
class CompanyDirectory(
    val key: String,
    val hostCountryCode: String,
    private val openConfigDatabase: () -> Database,
    private val companiesOfCountry: (() -> Set<String>)? = null,
) {
    /** Base de configuración (usuarios y empresas). */
    val configDatabase: Database get() = openConfigDatabase()

    /** El directorio tiene empresas de otros países. */
    val isShared: Boolean get() = companiesOfCountry != null

    /** ¿La empresa (`nomempresa.bd`) de este directorio pertenece al país? */
    fun includes(adminDb: String?): Boolean =
        companiesOfCountry == null || (adminDb != null && adminDb.lowercase() in companiesOfCountry.invoke())
}
