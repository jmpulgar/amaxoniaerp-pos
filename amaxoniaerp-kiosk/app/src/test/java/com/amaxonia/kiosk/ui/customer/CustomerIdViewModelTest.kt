package com.amaxonia.kiosk.ui.customer

import com.amaxonia.kiosk.domain.cart.OrderGraph
import com.amaxonia.kiosk.domain.customer.CustomerDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CustomerIdViewModelTest {
    private lateinit var orderGraph: OrderGraph
    private lateinit var viewModel: CustomerIdViewModel

    @Before
    fun setUp() {
        orderGraph = OrderGraph()
        viewModel = CustomerIdViewModel(orderGraph)
    }

    @Test
    fun `initializes with CF default state`() {
        val state = viewModel.uiState.value
        assertFalse(state.isCustomBilling)
        assertEquals(CustomerDocument.CEDULA, state.document)
        assertEquals("", state.docNumber)
        assertEquals("", state.name)
        assertTrue(state.isValid)
    }

    @Test
    fun `selectConsumidorFinal sets CF customer and invokes success`() {
        var successCalled = false
        viewModel.selectConsumidorFinal(onSuccess = { successCalled = true })

        assertTrue(successCalled)
        assertEquals("CF", orderGraph.customerId.value)
        assertEquals("Consumidor Final", orderGraph.customerName.value)
    }

    @Test
    fun `custom billing validation blocks submission when empty`() {
        viewModel.toggleCustomBilling(true)
        assertFalse(viewModel.uiState.value.isValid)

        var successCalled = false
        viewModel.submitCustomCustomer(onSuccess = { successCalled = true })

        assertFalse(successCalled)
        assertEquals(CustomerFormError.DOCUMENT, viewModel.uiState.value.error)
    }

    @Test
    fun `submitCustomCustomer formats RUC with DV and updates orderGraph`() {
        viewModel.toggleCustomBilling(true)
        viewModel.onDocumentChanged(CustomerDocument.RUC)
        viewModel.onDocNumberChanged("155688941-2-2018")
        viewModel.onDvChanged("42")
        viewModel.onNameChanged("Empresa Panameña S.A.")

        assertTrue(viewModel.uiState.value.isValid)

        var successCalled = false
        viewModel.submitCustomCustomer(onSuccess = { successCalled = true })

        assertTrue(successCalled)
        assertNull(viewModel.uiState.value.error)
        assertEquals("155688941-2-2018-42", orderGraph.customerId.value)
        assertEquals("Empresa Panameña S.A.", orderGraph.customerName.value)
    }

    @Test
    fun `submitCustomCustomer without DV uses document number directly`() {
        viewModel.toggleCustomBilling(true)
        viewModel.onDocumentChanged(CustomerDocument.CEDULA)
        viewModel.onDocNumberChanged("8-765-4321")
        viewModel.onNameChanged("Carlos Gonzalez")

        var successCalled = false
        viewModel.submitCustomCustomer(onSuccess = { successCalled = true })

        assertTrue(successCalled)
        assertEquals("8-765-4321", orderGraph.customerId.value)
        assertEquals("Carlos Gonzalez", orderGraph.customerName.value)
    }

    @Test
    fun `each country offers its own documents`() {
        assertEquals(listOf("CEDULA", "RUC", "PASAPORTE"), viewModel.uiState.value.documents.map { it.name })
        assertEquals("VEJGP", venezuela().uiState.value.documents.map { it.letter }.joinToString(""))
    }

    @Test
    fun `venezuelan cedula is sent with its letter and only digits`() {
        val viewModel = venezuela()
        "12.345-678".forEach(viewModel::onKeypadInput)
        viewModel.onNameChanged(" María Pérez ")

        assertTrue(submits(viewModel))
        assertEquals("V12345678", orderGraph.customerId.value)
        assertEquals("María Pérez", orderGraph.customerName.value)
        assertEquals("", orderGraph.customerAddress.value)
    }

    @Test
    fun `venezuelan customers must be complete because they are registered`() {
        val viewModel = venezuela()
        viewModel.onDocNumberChanged("1234")
        viewModel.onNameChanged("María")
        assertFalse(submits(viewModel))
        assertEquals(CustomerFormError.DOCUMENT, viewModel.uiState.value.error)

        viewModel.onDocNumberChanged("12345")
        viewModel.onNameChanged("")
        assertFalse(submits(viewModel))
        assertEquals(CustomerFormError.NAME, viewModel.uiState.value.error)
    }

    @Test
    fun `a venezuelan company needs its tax address and a person does not carry it`() {
        val viewModel = venezuela()
        viewModel.onDocumentChanged(CustomerDocument.VE_JURIDICO)
        viewModel.onDocNumberChanged("123456789")
        viewModel.onNameChanged("Empresa C.A.")
        assertFalse(submits(viewModel))
        assertEquals(CustomerFormError.ADDRESS, viewModel.uiState.value.error)

        viewModel.onAddressChanged("Av. Principal, Caracas")
        assertTrue(submits(viewModel))
        assertEquals("J123456789", orderGraph.customerId.value)
        assertEquals("Av. Principal, Caracas", orderGraph.customerAddress.value)

        viewModel.onDocumentChanged(CustomerDocument.VE_CEDULA)
        assertTrue(submits(viewModel))
        assertEquals("", orderGraph.customerAddress.value)
    }

    private fun venezuela() = CustomerIdViewModel(orderGraph, "VE").apply { toggleCustomBilling(true) }

    private fun submits(viewModel: CustomerIdViewModel): Boolean {
        var done = false
        viewModel.submitCustomCustomer { done = true }
        return done
    }

    @Test
    fun `limits input field lengths`() {
        viewModel.onDocNumberChanged("1".repeat(50))
        assertEquals(20, viewModel.uiState.value.docNumber.length)

        viewModel.onDvChanged("9".repeat(10))
        assertEquals(4, viewModel.uiState.value.dv.length)

        viewModel.onNameChanged("A".repeat(120))
        assertEquals(80, viewModel.uiState.value.name.length)
    }
}
