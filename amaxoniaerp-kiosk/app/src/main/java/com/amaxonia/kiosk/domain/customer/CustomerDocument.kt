package com.amaxonia.kiosk.domain.customer

private const val VENEZUELA = "VE"
private const val MIN_VE_DIGITS = 5
private const val MAX_VE_DIGITS = 10
private const val MAX_FREE_LENGTH = 20

/**
 * Documents a customer can give for an invoice, by country. In Venezuela the [letter] is part of the
 * number (V12345678) and new customers are registered, so what they type has to be complete.
 */
enum class CustomerDocument(
    val letter: Char? = null,
    val hasDv: Boolean = false,
    /** False when it may have letters: typed with the system keyboard, not the numeric keypad. */
    val numeric: Boolean = true,
    val needsAddress: Boolean = false,
) {
    CEDULA(hasDv = true),
    RUC(hasDv = true),
    PASAPORTE(numeric = false),
    VE_CEDULA(letter = 'V'),
    VE_EXTRANJERO(letter = 'E'),
    VE_JURIDICO(letter = 'J', needsAddress = true),
    VE_GOBIERNO(letter = 'G', needsAddress = true),
    VE_PASAPORTE(letter = 'P'),
    ;

    /** What stays of [typed] in the number field. */
    fun clean(typed: String): String = if (letter == null) typed.take(MAX_FREE_LENGTH) else typed.filter(Char::isDigit).take(MAX_VE_DIGITS)

    fun isComplete(number: String): Boolean = if (letter == null) number.isNotBlank() else number.length >= MIN_VE_DIGITS

    fun format(
        number: String,
        dv: String,
    ): String =
        when {
            letter != null -> "$letter$number"
            hasDv && dv.isNotBlank() -> "${number.trim()}-${dv.trim()}"
            else -> number.trim()
        }

    companion object {
        fun of(countryCode: String?): List<CustomerDocument> {
            val venezuelan = countryCode.equals(VENEZUELA, ignoreCase = true)
            return entries.filter { (it.letter != null) == venezuelan }
        }
    }
}
