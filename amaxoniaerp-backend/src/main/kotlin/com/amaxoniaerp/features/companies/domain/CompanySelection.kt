package com.amaxoniaerp.features.companies.domain

import com.amaxoniaerp.core.database.CompanyDirectory
import com.amaxoniaerp.features.auth.domain.AuthenticationException
import com.amaxoniaerp.features.auth.domain.AuthorizationException
import com.amaxoniaerp.features.auth.domain.NotFoundException
import com.amaxoniaerp.features.auth.domain.UserRecord
import com.amaxoniaerp.features.companies.data.CompanyRepository

/** Empresa elegida y el usuario con que se entra a ella (cada directorio tiene los suyos). */
internal data class SelectedCompany(
    val directory: CompanyDirectory,
    val user: UserRecord,
    val company: CompanyConfig,
)

/**
 * Busca la empresa en los directorios donde el usuario inició sesión.
 *
 * @param userIds id del usuario por directorio ([CompanyDirectory.key]), firmado en el token de identidad.
 */
internal class CompanySelection(
    private val directories: List<CompanyDirectory>,
    private val userIds: Map<String, Int>,
    private val loadUser: suspend (CompanyDirectory, Int) -> UserRecord?,
) {
    suspend fun select(companyId: Int): SelectedCompany {
        val allowed = loadUsers().filter { (_, user) -> companyId in parseCompanyCodes(user.companyCodesRaw) }
        if (allowed.isEmpty()) throw AuthorizationException("Usuario no tiene acceso a esta empresa")

        return allowed.firstNotNullOfOrNull { (directory, user) ->
            CompanyRepository(directory.configDatabase)
                .loadCompanyConfig(companyId)
                ?.takeIf { directory.includes(it.adminDb) }
                ?.let { SelectedCompany(directory, user, it) }
        } ?: throw NotFoundException("Empresa no encontrada")
    }

    private suspend fun loadUsers(): List<Pair<CompanyDirectory, UserRecord>> =
        directories
            .mapNotNull { directory ->
                val userId = userIds[directory.key] ?: return@mapNotNull null
                loadUser(directory, userId)?.let { directory to it }
            }.ifEmpty { throw AuthenticationException("Token inválido o usuario no encontrado") }
}
