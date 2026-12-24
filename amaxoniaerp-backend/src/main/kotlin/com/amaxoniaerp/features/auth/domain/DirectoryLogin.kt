package com.amaxoniaerp.features.auth.domain

import com.amaxoniaerp.core.database.CompanyDirectory
import com.amaxoniaerp.features.auth.data.AuthRepository
import com.amaxoniaerp.features.companies.domain.CompanyResponse
import com.amaxoniaerp.features.companies.domain.parseCompanyCodes
import org.slf4j.LoggerFactory

/** Usuario reconocido en un directorio del país y las empresas que puede abrir ahí. */
internal data class DirectoryAccess(
    val directoryKey: String,
    val user: UserRecord,
    val companies: List<CompanyResponse>,
)

/**
 * Inicio de sesión contra todos los directorios del país con el mismo usuario y clave.
 *
 * Un directorio caído no impide entrar a las empresas de los demás; si ninguno reconoce al usuario y
 * alguno falló, se informa la falla en vez de "credenciales inválidas".
 */
internal class DirectoryLogin(
    private val directories: List<CompanyDirectory>,
    private val loadCompanies: suspend (CompanyDirectory, List<Int>) -> List<CompanyResponse>,
) {
    private val log = LoggerFactory.getLogger(DirectoryLogin::class.java)

    suspend fun accesses(
        username: String,
        password: String,
    ): List<DirectoryAccess> {
        val attempts = directories.map { directory -> runCatching { access(directory, username, password) } }
        val accesses = attempts.mapNotNull { it.getOrNull() }
        attempts.mapNotNull { it.exceptionOrNull() }.forEach { failure ->
            if (accesses.isEmpty()) throw failure
            log.warn("Un directorio de empresas no respondió en el login: ${failure.message}")
        }
        return accesses
    }

    private suspend fun access(
        directory: CompanyDirectory,
        username: String,
        password: String,
    ): DirectoryAccess? {
        val user = AuthRepository(directory.configDatabase).authenticate(username, password) ?: return null
        return DirectoryAccess(directory.key, user, loadCompanies(directory, parseCompanyCodes(user.companyCodesRaw)))
    }
}
