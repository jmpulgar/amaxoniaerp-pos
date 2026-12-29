package com.amaxonia.kiosk.core.money

import com.amaxonia.kiosk.core.network.KioskItemDto
import com.amaxonia.kiosk.domain.cart.CartLine
import com.amaxonia.kiosk.domain.cart.SelectedModifier
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal

class UnitPriceTest {
    private fun item(price: String) =
        KioskItemDto(
            id = 1,
            categoryId = 1,
            name = "Item",
            description = null,
            price = price,
            taxRate = "0.00",
            imageUrl = null,
            soldOut = false,
            modifierGroups = emptyList(),
        )

    @Test
    fun `two decimals behave and read like Money`() {
        listOf("0.00", "5.75", "1250.50").forEach { price ->
            assertEquals(Money.fromString(price).toDisplayString("$"), UnitPrice.fromString(price).toDisplayString("$"))
            assertEquals(Money.fromString(price) * 3, UnitPrice.fromString(price) * 3)
            assertEquals(
                Money.fromString(price).toSecondaryCurrency(BigDecimal("301.37"), "Bs."),
                UnitPrice.fromString(price).toSecondaryCurrency(BigDecimal("301.37"), "Bs."),
            )
        }
    }

    @Test
    fun `three decimals are only rounded in the line amount`() {
        val line = CartLine(item = item("0.014"), quantity = 100)

        assertEquals("$0.014", line.unitPrice.toDisplayString("$", 3))
        assertEquals(Money.fromString("1.40"), line.lineTotal)
        assertEquals("Bs. 421.92", line.lineTotal.toSecondaryCurrency(BigDecimal("301.37"), "Bs."))
        assertEquals("Bs. 4.219", line.unitPrice.toSecondaryCurrency(BigDecimal("301.37"), "Bs.", 3))
    }

    @Test
    fun `combo extras add to the unit price without clipping`() {
        val extra = SelectedModifier(optionId = 1, optionName = "Extra", extraPrice = UnitPrice.fromString("0.003"))
        val line = CartLine(item = item("0.014"), quantity = 100, selectedModifiers = listOf(extra))

        assertEquals(UnitPrice.fromString("0.017"), line.unitPrice)
        assertEquals(Money.fromString("1.70"), line.lineTotal)
    }

    @Test
    fun `price decimals are bounded and never hide real ones`() {
        assertEquals("$0.020", UnitPrice.fromString("0.02").toDisplayString("$", 3))
        assertEquals("$0.014", UnitPrice.fromString("0.014").toDisplayString("$", 2))
        assertEquals("$1.00000", UnitPrice.fromString("1").toDisplayString("$", 9))
    }
}
