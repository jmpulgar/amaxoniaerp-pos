package com.amaxoniaerp.features.auth.domain

import com.amaxoniaerp.JwtConfig
import com.amaxoniaerp.core.database.CompanyDirectory
import com.amaxoniaerp.core.security.md5Hash
import com.amaxoniaerp.features.auth.data.UsersTable
import com.amaxoniaerp.features.companies.data.CompaniesTable
import com.amaxoniaerp.features.companies.domain.CompanyService
import com.auth0.jwt.JWT
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.transactions.transaction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Venezuela tiene empresas en dos directorios: el del ERP viejo y el de Flow (compartido con Panamá). */
class DirectoryLoginTest {
    private val jwt = JwtConfig(secret = "secreto-de-prueba-de-mas-de-32-caracteres", domain = "d", audience = "a", realm = "r")
    private val legacy = directory("viejo")
    private val flow = directory("flow")
    private val directories =
        listOf(
            CompanyDirectory("VE", "VE", { legacy }),
            CompanyDirectory("VE_FLOW", "PA", { flow }, { setOf("crunch_db") }),
        )
    private val auth = AuthService(jwt) { directories }
    private val companies = CompanyService(jwt, { directories }) { _, _, _ -> "J-1" }

    @Test
    fun `junta las empresas de los dos directorios y oculta las de otros paises`() =
        runBlocking {
            user(legacy, id = 5, name = "admin", companies = "1")
            company(legacy, id = 1, db = "vieja_db")
            user(flow, id = 435, name = "admin", companies = "110,7")
            company(flow, id = 110, db = "crunch_db")
            company(flow, id = 7, db = "panama_db")

            val login = auth.login("admin", "clave", "VE")

            assertEquals(listOf(1, 110), login.companies.map { it.id })
            assertEquals(5, login.user.id)
        }

    @Test
    fun `cada empresa se abre con el usuario de su directorio`() =
        runBlocking {
            user(legacy, id = 5, name = "admin", companies = "1")
            company(legacy, id = 1, db = "vieja_db")
            user(flow, id = 435, name = "admin", companies = "110")
            company(flow, id = 110, db = "crunch_db")
            val users = directoryUsers(auth.login("admin", "clave", "VE").token)
            assertEquals(mapOf("VE" to 5, "VE_FLOW" to 435), users)

            assertEquals(435, tokenUser(companies.selectCompany(5, 110, "VE", users).token))
            assertEquals(5, tokenUser(companies.selectCompany(5, 1, "VE", users).token))
        }

    @Test
    fun `un usuario solo de Flow entra por Venezuela`() =
        runBlocking {
            user(flow, id = 458, name = "Mrcrunch", companies = "110")
            company(flow, id = 110, db = "crunch_db")

            val login = auth.login("Mrcrunch", "clave", "VE")
            val selected = companies.selectCompany(login.user.id, 110, "VE", directoryUsers(login.token))

            assertEquals("crunch_db", selected.currentCompany.adminDb)
            assertEquals("VE", selected.countryCode)
        }

    @Test
    fun `no abre una empresa de otro pais ni una sin permiso`() {
        user(flow, id = 435, name = "admin", companies = "7")
        company(flow, id = 7, db = "panama_db")
        company(flow, id = 110, db = "crunch_db")
        val users = mapOf("VE_FLOW" to 435)

        assertFailsWith<NotFoundException> { runBlocking { companies.selectCompany(435, 7, "VE", users) } }
        assertFailsWith<AuthorizationException> { runBlocking { companies.selectCompany(435, 110, "VE", users) } }
    }

    @Test
    fun `un token anterior sigue abriendo las empresas del directorio principal`() =
        runBlocking {
            user(legacy, id = 5, name = "admin", companies = "1")
            company(legacy, id = 1, db = "vieja_db")
            assertEquals(5, tokenUser(companies.selectCompany(5, 1, "VE").token))
        }

    @Test
    fun `si un directorio falla se entra a las empresas del otro`() {
        user(flow, id = 435, name = "admin", companies = "110")
        company(flow, id = 110, db = "crunch_db")
        val service = AuthService(jwt) { listOf(CompanyDirectory("VE", "VE", { error("caído") }), directories[1]) }

        assertEquals(listOf(110), runBlocking { service.login("admin", "clave", "VE") }.companies.map { it.id })
        assertFailsWith<IllegalStateException> { runBlocking { service.login("nadie", "clave", "VE") } }
        assertFailsWith<AuthenticationException> { runBlocking { auth.login("nadie", "clave", "VE") } }
    }

    private fun directoryUsers(token: String): Map<String, Int> =
        JWT
            .decode(token)
            .getClaim(AuthService.CLAIM_DIRECTORY_USERS)
            .asMap()
            .mapValues { (it.value as Number).toInt() }

    private fun tokenUser(token: String): Int = JWT.decode(token).getClaim("user_id").asInt()

    private fun directory(name: String): Database =
        Database.connect("jdbc:h2:mem:dir_${name}_${System.nanoTime()};MODE=MySQL;DB_CLOSE_DELAY=-1", "org.h2.Driver").also {
            transaction(it) { SchemaUtils.create(UsersTable, CompaniesTable) }
        }

    private fun user(
        database: Database,
        id: Int,
        name: String,
        companies: String,
    ) = transaction(database) {
        UsersTable.insert {
            it[codUsuario] = id
            it[usuario] = name
            it[clave] = md5Hash("clave")
            it[status] = "A"
            it[codEmpresas] = companies
            it[perfil] = 1
            it[nivelId] = 1
        }
    }

    private fun company(
        database: Database,
        id: Int,
        db: String,
    ) = transaction(database) {
        CompaniesTable.insert {
            it[codigo] = id
            it[nombre] = "Empresa $id"
            it[bd] = db
            it[bdContabilidad] = ""
            it[bdNomina] = ""
            it[admisActivo] = true
        }
    }
}
