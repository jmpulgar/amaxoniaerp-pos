package com.amaxonia.pos.composition

import com.amaxonia.pos.BuildConfig
import com.amaxonia.pos.ui.clients.ClientFormViewModel
import com.amaxonia.pos.ui.clients.ClientListViewModel

/**
 * Grafo del feature clientes (TASK-051/052): listado, formulario y selección.
 * La selección de cliente reutiliza el ViewModel del listado.
 */
object ClientsGraph {
    fun clientListViewModel(): ClientListViewModel =
        ClientListViewModel(
            DependencyContainer.clientRepository,
            DependencyContainer.posConfigurationRepository,
            DependencyContainer.imageUrlResolver,
            DependencyContainer.cartRepository,
        )

    fun clientFormViewModel(): ClientFormViewModel =
        ClientFormViewModel(
            clientRepository = DependencyContainer.clientRepository,
            addressCatalogRepository = DependencyContainer.addressCatalogRepository,
            catalogSource = DependencyContainer.clientFormCatalogSource,
            countryCodeProvider = {
                DependencyContainer.posConfigurationRepository.currentCountry()?.code
                    ?: BuildConfig.DEFAULT_COUNTRY_CODE
            },
            sellerIdProvider = {
                DependencyContainer.cartRepository.currentSeller.value
                    ?.id
            },
        )
}
