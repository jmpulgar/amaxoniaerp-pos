package com.amaxonia.pos.ui.clients

import com.amaxonia.pos.domain.model.AddressLevel
import com.amaxonia.pos.domain.model.Client
import com.amaxonia.pos.domain.model.ClientAlreadyExistsException
import com.amaxonia.pos.domain.model.ClientField
import com.amaxonia.pos.domain.model.ClientLookupResult
import com.amaxonia.pos.domain.model.ClientRules
import com.amaxonia.pos.domain.model.ClientTypeOption
import com.amaxonia.pos.domain.model.Country
import com.amaxonia.pos.domain.model.TaxpayerType
import com.amaxonia.pos.domain.repository.AddressCatalogRepository
import com.amaxonia.pos.domain.repository.ClientFormCatalogs
import com.amaxonia.pos.domain.repository.ClientRepository
import com.amaxonia.pos.test.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ClientFormViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val existing = Client(id = "c-1", code = "000000007", ruc = "8-123-456", firstName = "JUAN", clientTypeId = 2)

    private class FakeClientRepository(
        var lookup: Result<ClientLookupResult> = Result.success(ClientLookupResult.NotFound("")),
        var createResult: (Client) -> Result<Client> = { Result.success(it.copy(id = "new-id", code = "000000099")) },
        val byId: Map<String, Client> = emptyMap(),
    ) : ClientRepository {
        val created = mutableListOf<Client>()
        val lookups = mutableListOf<Pair<String, TaxpayerType?>>()

        override suspend fun getClientById(id: String): Result<Client> =
            byId[id]?.let { Result.success(it) } ?: Result.failure(NoSuchElementException(id))

        override suspend fun getDefaultClient(sucursalId: Int?): Result<Client> = Result.failure(UnsupportedOperationException())

        override suspend fun searchClients(query: String): Result<List<Client>> = Result.success(emptyList())

        override suspend fun saveClient(client: Client): Result<Unit> = Result.success(Unit)

        override suspend fun createClient(
            client: Client,
            sellerId: Int?,
        ): Result<Client> {
            created += client
            return createResult(client)
        }

        override suspend fun lookupClient(
            identification: String,
            taxpayerType: TaxpayerType?,
            clientTypeId: Int?,
        ): Result<ClientLookupResult> {
            lookups += identification to taxpayerType
            return lookup
        }

        override suspend fun deleteClient(id: String): Result<Unit> = Result.success(Unit)
    }

    private val noAddressRepository =
        object : AddressCatalogRepository {
            override suspend fun getCountries(): List<Country> = emptyList()

            override suspend fun getAddressLevel1(countryCode: String): List<AddressLevel> = emptyList()

            override suspend fun getAddressLevel2(
                countryCode: String,
                level1Code: String,
            ): List<AddressLevel> = emptyList()

            override suspend fun getAddressLevel3(
                countryCode: String,
                level2Code: String,
            ): List<AddressLevel> = emptyList()
        }

    private val catalogs =
        ClientFormCatalogs(
            countries = listOf(Country(170, "PA", "PANAMÁ"), Country(232, "VE", "VENEZUELA")),
            clientTypes =
                listOf(
                    ClientTypeOption(1, "CONTRIBUYENTE"),
                    ClientTypeOption(2, "CONSUMIDOR FINAL"),
                    ClientTypeOption(3, "GOBIERNO"),
                    ClientTypeOption(4, "EXTRANJERO"),
                ),
            level1 = listOf(AddressLevel("PA", "8", "PANAMÁ"), AddressLevel("PA", "1", "BOCAS")),
            level2 = listOf(AddressLevel("PA", "8-8", "PANAMÁ"), AddressLevel("PA", "10-1", "OTRA")),
            level3 = listOf(AddressLevel("PA", "8-8-9", "SAN FRANCISCO")),
        )

    private fun viewModel(
        repository: FakeClientRepository,
        country: String = "PA",
    ) = ClientFormViewModel(
        clientRepository = repository,
        addressCatalogRepository = noAddressRepository,
        catalogSource = { catalogs },
        countryCodeProvider = { country },
        sellerIdProvider = { 5 },
    )

    @Test
    fun `cliente nuevo en Panama arranca como consumidor final con ubicacion precargada`() =
        runTest {
            val vm = viewModel(FakeClientRepository())
            vm.loadClient(null)
            advanceUntilIdle()

            val client = vm.state.value.client
            assertEquals(ClientRules.CONSUMIDOR_FINAL, client.clientTypeId)
            assertEquals(170, client.countryId)
            assertEquals("8-8-9", client.addressLevel3)
            val state = vm.state.value
            assertTrue(state.addressLevel1Options.any { it.code == "8" })
            assertEquals(listOf("8-8"), state.addressLevel2Options.map { it.code })
            assertTrue(client.email.isEmpty() && client.phone.isEmpty())
        }

    @Test
    fun `guardar con datos incompletos marca campos y no llama al backend`() =
        runTest {
            val repository = FakeClientRepository()
            val vm = viewModel(repository)
            vm.loadClient(null)
            advanceUntilIdle()
            vm.onClientTypeSelected(ClientTypeOption(1, "CONTRIBUYENTE"))

            vm.saveClient { }
            advanceUntilIdle()

            val state = vm.state.value
            assertTrue(state.showFieldErrors)
            assertTrue(ClientField.NAME in state.fieldErrors)
            assertTrue(ClientField.IDENTIFICATION in state.fieldErrors)
            assertTrue(ClientField.DV in state.fieldErrors)
            assertTrue(repository.created.isEmpty())
        }

    @Test
    fun `consumidor final con nombre se crea con lo que escribio el operador`() =
        runTest {
            val repository = FakeClientRepository()
            val vm = viewModel(repository)
            vm.loadClient(null)
            advanceUntilIdle()
            vm.updateField { copy(firstName = "MARIA LOPEZ") }

            var saved: Client? = null
            vm.saveClient { saved = it }
            advanceUntilIdle()

            assertEquals("new-id", saved?.id)
            val sent = repository.created.single()
            assertEquals("MARIA LOPEZ", sent.firstName)
            assertEquals("", sent.email)
            assertEquals("", ClientRules.identificationOf(sent))
        }

    @Test
    fun `la DGI rellena DV y razon social`() =
        runTest {
            val repository =
                FakeClientRepository(
                    lookup = Result.success(ClientLookupResult.Registry("45", "EMPRESA DEMO S.A.", TaxpayerType.JURIDICO)),
                )
            val vm = viewModel(repository)
            vm.loadClient(null)
            advanceUntilIdle()
            vm.onClientTypeSelected(ClientTypeOption(1, "CONTRIBUYENTE"))
            vm.onIdentificationChange("155612345-2-2019")

            vm.lookupIdentification()
            advanceUntilIdle()

            val client = vm.state.value.client
            assertEquals("45", client.dv)
            assertEquals("EMPRESA DEMO S.A.", client.firstName)
            assertEquals(TaxpayerType.JURIDICO, client.taxpayerType)
            assertEquals("155612345-2-2019" to TaxpayerType.NATURAL, repository.lookups.single())
        }

    @Test
    fun `cliente existente se ofrece en vez de duplicarlo`() =
        runTest {
            val repository = FakeClientRepository(lookup = Result.success(ClientLookupResult.Existing(existing)))
            val vm = viewModel(repository)
            vm.loadClient(null)
            advanceUntilIdle()
            vm.onIdentificationChange("8-123-456")

            vm.lookupIdentification()
            advanceUntilIdle()

            val state = vm.state.value
            assertEquals("c-1", state.existingClient?.id)
        }

    @Test
    fun `si el backend responde que ya existe se carga ese cliente`() =
        runTest {
            val repository =
                FakeClientRepository(
                    createResult = { Result.failure(ClientAlreadyExistsException("Ya existe", "c-1")) },
                    byId = mapOf("c-1" to existing),
                )
            val vm = viewModel(repository)
            vm.loadClient(null)
            advanceUntilIdle()
            vm.updateField { copy(firstName = "JUAN", ruc = "8-123-456") }

            var saved: Client? = null
            vm.saveClient { saved = it }
            advanceUntilIdle()

            assertNull(saved)
            val state = vm.state.value
            assertEquals("c-1", state.existingClient?.id)
            assertEquals("Ya existe", state.error)
            assertFalse(state.isSaving)
        }

    @Test
    fun `sin conexion la busqueda deja capturar a mano`() =
        runTest {
            val repository = FakeClientRepository(lookup = Result.failure(IllegalStateException("offline")))
            val vm = viewModel(repository)
            vm.loadClient(null)
            advanceUntilIdle()
            vm.onIdentificationChange("8-999-111")

            vm.lookupIdentification()
            advanceUntilIdle()

            val state = vm.state.value
            assertFalse(state.isLookingUp)
            assertTrue(state.lookupMessage.orEmpty().contains("manualmente"))
        }

    @Test
    fun `en Venezuela el RIF juridico pide direccion y fija juridico`() =
        runTest {
            val vm = viewModel(FakeClientRepository(), country = "VE")
            vm.loadClient(null)
            advanceUntilIdle()
            vm.onIdentificationChange("j-12345678-9")
            vm.updateField { copy(firstName = "COMERCIAL XYZ") }

            val state = vm.state.value
            assertEquals("J-12345678-9", state.client.ruc)
            assertEquals(TaxpayerType.JURIDICO, state.client.taxpayerType)
            assertEquals(setOf(ClientField.ADDRESS), state.fieldErrors.keys)
        }
}
