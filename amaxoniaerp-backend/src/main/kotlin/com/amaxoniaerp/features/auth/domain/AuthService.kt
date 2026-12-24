package com.amaxoniaerp.features.auth.domain

import com.amaxoniaerp.core.database.CompanyDirectory
import com.amaxoniaerp.core.database.DatabaseManager
import com.amaxoniaerp.features.companies.data.CompanyRepository
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm

/**
 * Servicio de autenticación Multi-Tenant.
 */
class AuthService(
    private val jwtConfig: com.amaxoniaerp.JwtConfig,
    private val directories: (String) -> List<CompanyDirectory> = DatabaseManager::directories,
) {
    /**
     * Autentica un usuario contra los directorios de empresas del país y junta las que puede abrir.
     */
    suspend fun login(
        username: String,
        password: String,
        countryCode: String,
    ): LoginResponse {
        val accesses = DirectoryLogin(directories(countryCode), ::loadCompanies).accesses(username, password)
        if (accesses.isEmpty()) throw AuthenticationException("Credenciales inválidas")

        val user = accesses.first().user
        val token = createIdentityToken(user, countryCode, accesses.associate { it.directoryKey to it.user.id })

        return LoginResponse(
            token = token,
            user =
                UserResponse(
                    id = user.id,
                    username = user.username,
                    role = user.role,
                ),
            companies = accesses.flatMap { it.companies }.distinctBy { it.id },
            countryCode = countryCode,
            schemaType = getSchemaTypeForCountry(countryCode),
        )
    }

    private suspend fun loadCompanies(
        directory: CompanyDirectory,
        companyCodes: List<Int>,
    ) = CompanyRepository(directory.configDatabase).loadCompanies(companyCodes, directory::includes)

    private fun createIdentityToken(
        user: UserRecord,
        countryCode: String,
        directoryUsers: Map<String, Int>,
    ): String =
        JWT
            .create()
            .withIssuer(jwtConfig.domain)
            .withAudience(jwtConfig.audience)
            .withClaim("token_type", "identity")
            .withClaim("user_id", user.id)
            .withClaim("username", user.username)
            .withClaim("role", user.role ?: "")
            .withClaim("level_id", user.levelId ?: 0)
            .withClaim("country_code", countryCode)
            .withClaim(CLAIM_DIRECTORY_USERS, directoryUsers)
            .withClaim("schema_type", getSchemaTypeForCountry(countryCode))
            .sign(Algorithm.HMAC256(jwtConfig.secret))

    private fun getSchemaTypeForCountry(countryCode: String): String =
        when (countryCode.uppercase()) {
            "VE" -> "TYPE_B"
            else -> "TYPE_A" // PA
        }

    companion object {
        /** Id del usuario en cada directorio de empresas donde inició sesión. */
        const val CLAIM_DIRECTORY_USERS = "directory_users"
    }
}
