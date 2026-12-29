package com.amaxoniaerp.features.kiosk.data

import com.amaxoniaerp.core.database.dbQuery
import com.amaxoniaerp.features.companies.data.PriceDecimals
import com.amaxoniaerp.features.kiosk.domain.FINAL_CONSUMER_CODE
import com.amaxoniaerp.features.kiosk.domain.KioskConfigResponse
import com.amaxoniaerp.features.kiosk.domain.KioskCurrency
import com.amaxoniaerp.features.kiosk.domain.KioskCurrencyConfig
import com.amaxoniaerp.features.kiosk.domain.KioskMediaItem
import com.amaxoniaerp.features.kiosk.domain.KioskPaymentMethod
import org.jetbrains.exposed.sql.Database
import java.net.URLEncoder

/**
 * Configuración del kiosco: ajustes defensivos de `parametros_generales` ([KioskSettingsRepository]),
 * medios del attract loop desde los banners del ERP y multimoneda. `version` la calcula
 * [com.amaxoniaerp.features.kiosk.application.KioskService] a partir del contenido.
 */
class KioskConfigRepository(
    private val settingsRepository: KioskSettingsRepository = KioskSettingsRepository(),
) {
    suspend fun getKioskConfig(
        database: Database,
        countryCode: String,
        companyDb: String,
    ): KioskConfigResponse {
        val settings = settingsRepository.load(database)
        // Flow tiene empresas de varios países en el mismo servidor: con otro país se cobraría en la moneda equivocada.
        check(settings.paisId != PAIS_ID_VENEZUELA || countryCode.equals("VE", ignoreCase = true)) {
            "Esta empresa es de Venezuela. Cierre sesión y entre de nuevo eligiendo Venezuela como país."
        }
        val (currency, priceDecimals) = dbQuery(database) { KioskCurrencyReader.read(countryCode) to PriceDecimals.current() }
        val normalizedCountry = countryCode.uppercase()

        return KioskConfigResponse(
            version = 0,
            brandColor = null,
            logoUrl = null,
            media = settings.mediaFiles.map { toMediaItem(it, normalizedCountry, companyDb) },
            diningModes = settings.diningModes,
            dispatch = settings.dispatch,
            defaultCustomerId = settings.defaultCodClienteFactura ?: FINAL_CONSUMER_CODE,
            currency = currency.toConfig(),
            country = normalizedCountry,
            paymentMethods = listOf(KioskPaymentMethod.CARD),
            decimalesPrecio = priceDecimals,
        )
    }

    private fun toMediaItem(
        storedValue: String,
        countryCode: String,
        companyDb: String,
    ): KioskMediaItem {
        val filename = storedValue.replace('\\', '/').substringAfterLast('/').ifBlank { storedValue }
        val isVideo = filename.substringAfterLast('.', "").lowercase() in VIDEO_EXTENSIONS
        val encoded = URLEncoder.encode(filename, Charsets.UTF_8).replace("+", "%20")
        return KioskMediaItem(
            type = if (isVideo) MEDIA_VIDEO else MEDIA_IMAGE,
            url = "/api/data/$countryCode/$companyDb/banners/$encoded",
            durationSec = if (isVideo) 0 else IMAGE_DURATION_SEC,
        )
    }

    private fun KioskCurrency.toConfig(): KioskCurrencyConfig =
        KioskCurrencyConfig(
            base = priceSymbol,
            secondary = chargeSymbol.takeIf { exchange != null },
            rate = exchange?.rate?.stripTrailingZeros()?.toPlainString() ?: NO_EXCHANGE_RATE,
        )
}

private const val PAIS_ID_VENEZUELA = 232
private const val NO_EXCHANGE_RATE = "1.0000"
private const val MEDIA_IMAGE = "IMAGE"
private const val MEDIA_VIDEO = "VIDEO"
private const val IMAGE_DURATION_SEC = 8
private val VIDEO_EXTENSIONS = setOf("mp4", "webm", "mkv", "mov")
