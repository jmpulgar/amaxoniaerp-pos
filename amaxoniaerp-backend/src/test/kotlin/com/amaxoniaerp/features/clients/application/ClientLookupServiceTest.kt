package com.amaxoniaerp.features.clients.application

import com.amaxoniaerp.features.clients.domain.Client
import com.amaxoniaerp.features.clients.domain.HkaRucCredentials
import com.amaxoniaerp.features.clients.domain.PanamaRucDirectory
import com.amaxoniaerp.features.clients.domain.RucDvResult
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.Database
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ClientLookupServiceTest {
    private val database = Database.connect("jdbc:h2:mem:lookup_${System.nanoTime()};DB_CLOSE_DELAY=-1", "org.h2.Driver")
    private val credentials = HkaRucCredentials("https://demo/ws/obj/v1.0/Service.svc", "token", "secret")

    private val existing =
        Client(
            id = "c1",
            code = "000000007",
            identification = "8-123-456",
            dv = "00",
            name = "JUAN PEREZ",
            lastName = "",
            address = "",
            phone = "",
            email = "",
            status = true,
            clientTypeId = 2,
            taxpayerTypeId = 1,
            countryId = 170,
        )

    private class FakeStore(
        val client: Client? = null,
        val credentials: HkaRucCredentials? = null,
    ) : ClientLookupStore {
        override suspend fun findByIdentification(
            database: Database,
            countryCode: String,
            identification: String,
        ): Client? = client?.takeIf { it.identification == identification }

        override suspend fun readHkaRucCredentials(database: Database): HkaRucCredentials? = credentials
    }

    private class FakeDirectory(
        val answers: Map<Int, Result<RucDvResult>>,
    ) : PanamaRucDirectory {
        val calls = mutableListOf<Int>()

        override suspend fun consultarRucDv(
            credentials: HkaRucCredentials,
            taxpayerTypeId: Int,
            ruc: String,
        ): Result<RucDvResult> {
            calls += taxpayerTypeId
            return answers[taxpayerTypeId] ?: Result.success(RucDvResult.NotFound("No existe"))
        }
    }

    @Test
    fun `cliente existente en la empresa se devuelve sin consultar la DGI`() =
        runBlocking {
            val directory = FakeDirectory(emptyMap())
            val service = ClientLookupService(FakeStore(existing, credentials), directory)

            val result = service.lookup(database, "PA", " 8-123-456 ", 1)

            assertEquals(ClientLookupService.SOURCE_LOCAL, result.source)
            assertEquals("c1", result.client?.id)
            assertTrue(directory.calls.isEmpty())
        }

    @Test
    fun `DGI prueba el otro tipo de RUC si el indicado no aparece`() =
        runBlocking {
            val directory =
                FakeDirectory(
                    mapOf(
                        2 to Result.success(RucDvResult.NotFound("No existe")),
                        1 to Result.success(RucDvResult.Found(dv = "12", razonSocial = "ANA RUIZ")),
                    ),
                )
            val service = ClientLookupService(FakeStore(credentials = credentials), directory)

            val result = service.lookup(database, "PA", "8-999-111", 2)

            assertEquals(ClientLookupService.SOURCE_DGI, result.source)
            assertEquals("12", result.dv)
            assertEquals("ANA RUIZ", result.name)
            assertEquals(1, result.taxpayerTypeId)
            assertEquals(listOf(2, 1), directory.calls)
        }

    @Test
    fun `si HKA falla se responde NONE con mensaje para captura manual`() =
        runBlocking {
            val directory = FakeDirectory(mapOf(2 to Result.failure(IllegalStateException("timeout"))))
            val service = ClientLookupService(FakeStore(credentials = credentials), directory)

            val result = service.lookup(database, "PA", "155612345-2-2019", null)

            assertEquals(ClientLookupService.SOURCE_NONE, result.source)
            assertTrue(result.message.contains("Ingrese DV y nombre"))
            assertEquals(listOf(2), directory.calls)
        }

    @Test
    fun `sin credenciales HKA no se consulta la DGI`() =
        runBlocking {
            val directory = FakeDirectory(emptyMap())
            val service = ClientLookupService(FakeStore(), directory)

            val result = service.lookup(database, "PA", "155612345-2-2019", 2)

            assertEquals(ClientLookupService.SOURCE_NONE, result.source)
            assertTrue(directory.calls.isEmpty())
        }

    @Test
    fun `Venezuela e identificaciones genericas no consultan la DGI`() =
        runBlocking {
            val directory = FakeDirectory(emptyMap())
            val service = ClientLookupService(FakeStore(credentials = credentials), directory)

            assertEquals(ClientLookupService.SOURCE_NONE, service.lookup(database, "VE", "J123456789", 2).source)
            assertEquals(ClientLookupService.SOURCE_NONE, service.lookup(database, "PA", "00000", 1).source)
            assertTrue(directory.calls.isEmpty())
        }
}
