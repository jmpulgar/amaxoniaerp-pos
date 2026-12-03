package com.amaxonia.pos.data.repository

import com.amaxonia.pos.data.remote.dto.ClientDto
import com.amaxonia.pos.data.remote.dto.CompanyDetailsDto
import com.amaxonia.pos.data.remote.dto.CompanyDto
import com.amaxonia.pos.data.remote.dto.CreateClientRequest
import com.amaxonia.pos.data.remote.dto.CreateProductRequest
import com.amaxonia.pos.data.remote.dto.PriceDto
import com.amaxonia.pos.data.remote.dto.ProductDto
import com.amaxonia.pos.data.remote.dto.ProductOptionGroupDto
import com.amaxonia.pos.data.remote.dto.ProductOptionItemDto
import com.amaxonia.pos.data.remote.dto.ProductStockResponseDto
import com.amaxonia.pos.domain.model.Client
import com.amaxonia.pos.domain.model.ClientRules
import com.amaxonia.pos.domain.model.Company
import com.amaxonia.pos.domain.model.CompanySummary
import com.amaxonia.pos.domain.model.ForeignIdType
import com.amaxonia.pos.domain.model.PriceLevel
import com.amaxonia.pos.domain.model.Product
import com.amaxonia.pos.domain.model.ProductStock
import com.amaxonia.pos.domain.model.ProductWarehouseStock
import com.amaxonia.pos.domain.model.SelectedCompany
import com.amaxonia.pos.domain.model.TaxpayerType
import com.amaxonia.pos.domain.model.generateDefaultPrices
import com.amaxonia.pos.domain.model.options.ProductOptionGroup
import com.amaxonia.pos.domain.model.options.ProductOptionItem
import com.amaxonia.pos.domain.repository.ImageUrlResolver
import java.util.UUID

private const val PERCENT_MULTIPLIER = 100.0
private const val DEFAULT_TAX_RATE = 7.0

private fun priceByLabel(
    prices: List<PriceLevel>,
    label: String,
): PriceLevel =
    prices.firstOrNull {
        it.label.equals(label, ignoreCase = true)
    } ?: PriceLevel(label = label)

/** Default numérico del wire: null se interpreta como 0.0. */
private fun Double?.orZero(): Double = this ?: 0.0

// --- Company Mappers ---
fun CompanyDto.toDomainCompany(): Company =
    Company(
        id = id.toString(),
        name = name,
        ruc = rif.orEmpty(),
        address = "",
    )

fun CompanyDto.toSummary(): CompanySummary = CompanySummary(id = id, name = name)

fun CompanyDetailsDto.toSelectedCompany(): SelectedCompany =
    SelectedCompany(
        id = id,
        name = name,
        adminDb = adminDb,
        accountingDb = accountingDb,
        payrollDb = payrollDb,
        rif = rif.orEmpty(),
    )

private fun resolveEffectiveTaxRate(
    resolvedIsExempt: Boolean,
    rawTaxRate: Double?,
    prices: List<PriceLevel>,
): Double {
    if (resolvedIsExempt) return 0.0
    val derivedTax =
        prices.firstNotNullOfOrNull { p ->
            if (p.pricePlusTax > p.price && p.price > 0.0) {
                ((p.pricePlusTax - p.price) / p.price) * PERCENT_MULTIPLIER
            } else {
                null
            }
        }
    return when {
        rawTaxRate != null && rawTaxRate > 0.0 -> rawTaxRate
        derivedTax != null && derivedTax > 0.0 -> derivedTax
        else -> DEFAULT_TAX_RATE
    }
}

private fun ProductDto.resolvePoseeCombo(): Boolean =
    poseeProductoCombo.equals("si", ignoreCase = true) ||
        tipoArticulo.equals("C", ignoreCase = true) ||
        tipoArticulo.equals("K", ignoreCase = true)

private fun ProductDto.resolveIsService(): Boolean =
    isService ?: (tipoProd == 1) ?: (codItemForma == 2) ?: false

// --- Product Mappers ---
fun ProductDto.toDomain(): Product {
    val mappedPrices =
        if (prices.isNotEmpty()) {
            prices.map { it.toDomain() }
        } else {
            generateDefaultPrices()
        }
    val rawTaxRate = taxRate ?: taxRateSnake ?: iva
    val resolvedIsExempt = isExempt ?: isExemptSnake ?: exento ?: false
    val effectiveTaxRate = resolveEffectiveTaxRate(resolvedIsExempt, rawTaxRate, mappedPrices)
    return Product(
        id = id ?: UUID.randomUUID().toString(),
        code = code.orEmpty(),
        reference = reference.orEmpty(),
        description = description.orEmpty(),
        barcode1 = barcode1.orEmpty(),
        barcode2 = barcode2.orEmpty(),
        barcode3 = barcode3.orEmpty(),
        photoUrl = photoUrl.orEmpty(),
        department = department.orEmpty(),
        section = section.orEmpty(),
        family = family.orEmpty(),
        subFamily = subFamily.orEmpty(),
        brand = brand.orEmpty(),
        line = line.orEmpty(),
        gobSegment = gobSegment.orEmpty(),
        gobFamily = gobFamily.orEmpty(),
        isExempt = resolvedIsExempt,
        taxRate = effectiveTaxRate,
        costActual = costActual.orZero(),
        costAverage = costAverage.orZero(),
        costPrevious = costPrevious.orZero(),
        costCIF = costCIF.orZero(),
        costFOB = costFOB.orZero(),
        costProcessed = costProcessed.orZero(),
        commissionPercent = commissionPercent.orZero(),
        costEuroOrigin = costEuroOrigin.orZero(),
        costFranco = costFranco.orZero(),
        unitPackage = unitPackage.orEmpty(),
        bulkQuantity = bulkQuantity?.takeIf { it > 0.0 } ?: 1.0,
        portionUnit = portionUnit,
        unitOrPackage = unitOrPackage.orEmpty().ifBlank { "UNIDAD" },
        isService = resolveIsService(),
        prices = mappedPrices,
        poseeProductoCombo = resolvePoseeCombo(),
        idCombo = idCombo,
        tipoArticulo = tipoArticulo,
        poseeVariantes = poseeVariantes.equals("si", ignoreCase = true),
        variantesTotal = variantesTotal ?: 0,
    )
}

fun PriceDto.toDomain(): PriceLevel =
    PriceLevel(
        label = label,
        price = price,
        utilityPercent = utilityPercent,
        pricePlusUtility = if (pricePlusUtility > 0.0) pricePlusUtility else price,
        pricePlusTax = pricePlusTax,
        unitPrice = unitPrice,
        unitPricePlusTax = unitPricePlusTax,
        discountPercent = discountPercent,
    )

fun Product.toCreateRequest(): CreateProductRequest =
    CreateProductRequest(
        code = code,
        name = description,
        description = description,
        reference = reference,
        barcode = barcode1,
        barcode2 = barcode2,
        barcode3 = barcode3,
        departmentId = department.toIntOrNull() ?: 0,
        sectionId = section.toIntOrNull() ?: 0,
        familyId = family.toIntOrNull() ?: 0,
        subfamilyId = subFamily.toIntOrNull() ?: 0,
        brandId = brand.toIntOrNull() ?: 0,
        lineId = line.toIntOrNull() ?: 0,
        price1 = priceByLabel(prices, "A").price,
        utility1 = priceByLabel(prices, "A").utilityPercent,
        priceWithTax1 = if (isExempt) priceByLabel(prices, "A").price else priceByLabel(prices, "A").pricePlusTax,
        price2 = priceByLabel(prices, "B").price,
        utility2 = priceByLabel(prices, "B").utilityPercent,
        priceWithTax2 = if (isExempt) priceByLabel(prices, "B").price else priceByLabel(prices, "B").pricePlusTax,
        price3 = priceByLabel(prices, "C").price,
        utility3 = priceByLabel(prices, "C").utilityPercent,
        priceWithTax3 = if (isExempt) priceByLabel(prices, "C").price else priceByLabel(prices, "C").pricePlusTax,
        price4 = priceByLabel(prices, "D").price,
        utility4 = priceByLabel(prices, "D").utilityPercent,
        priceWithTax4 = if (isExempt) priceByLabel(prices, "D").price else priceByLabel(prices, "D").pricePlusTax,
        price5 = priceByLabel(prices, "E").price,
        utility5 = priceByLabel(prices, "E").utilityPercent,
        priceWithTax5 = if (isExempt) priceByLabel(prices, "E").price else priceByLabel(prices, "E").pricePlusTax,
        currentCost = costActual,
        isTaxExempt = isExempt,
        taxRate = if (isExempt) 0.0 else taxRate,
        totalStock = 0,
    )

fun ProductStockResponseDto.toDomain(): ProductStock =
    ProductStock(
        itemId = itemId.toString(),
        stockTotalDisponible = stockTotalDisponible,
        almacenes =
            almacenes.map {
                ProductWarehouseStock(
                    almacenId = it.almacenId,
                    almacenNombre = it.almacenNombre,
                    almacenTipo = it.almacenTipo,
                    cantidad = it.cantidad,
                    cantidadMuestra = it.cantidadMuestra,
                    cantidadPrecomprometida = it.cantidadPrecomprometida,
                    cantidadDisponible = it.cantidadDisponible,
                    stockMinimo = it.stockMinimo,
                    stockMaximo = it.stockMaximo,
                )
            },
    )

// --- Client Mappers (CORREGIDOS) ---

fun ClientDto.toDomain(): Client =
    Client(
        id = id.orEmpty(),
        code = code.orEmpty(),
        ruc = identification.orEmpty(),
        dv = dv.orEmpty(),
        firstName = name.orEmpty(),
        lastName = lastName.orEmpty(),
        email = email.orEmpty(),
        phone = phone.orEmpty(),
        addressDetail = address.orEmpty(),
        status = status ?: true,
        // CORRECCIÓN 1: Usamos taxpayerTypeId (Int) que viene del backend
        taxpayerType = taxpayerTypeId.toTaxpayerType(),
        countryId = countryId ?: 0,
        foreignCountryId = foreignCountryId,
        clientTypeId = clientTypeId ?: 1,
        addressLevel1 = addressLevel1.orEmpty(),
        addressLevel2 = addressLevel2.orEmpty(),
        addressLevel3 = addressLevel3.orEmpty(),
        permiteCredito = permiteCredito,
        diasCredito = diasCredito,
        codTipoPrecio = codTipoPrecio ?: codTipoPrecioSnake ?: 2,
        // CORRECCIÓN 2: Mapear tipo de identificación extranjera
        foreignIdType = foreignAuthTypeId.toForeignIdType(),
        foreignIdNumber = if (clientTypeId == 4) identification.orEmpty() else "",
        photoFilename = photoFilename.orEmpty(),
        idSucursal = idSucursal ?: idSucursalSnake,
        codZona = codZona ?: codZonaSnake ?: "",
    )

fun Client.toCreateRequest(sellerId: Int? = null): CreateClientRequest =
    CreateClientRequest(
        identification = ClientRules.identificationOf(this),
        name = firstName.trim(),
        lastName = lastName.trim(),
        address = addressDetail.trim(),
        phone = phone.trim(),
        email = email.trim(),
        clientTypeId = clientTypeId,
        // CORRECCIÓN 3: El campo ahora se llama taxpayerTypeId y espera un Int
        taxpayerTypeId = taxpayerType.toApiValue(),
        // CORRECCIÓN 4: Enviar el código de extranjero si aplica
        foreignAuthTypeId = if (clientTypeId == 4) foreignIdType.toApiCode() else null,
        countryId = countryId,
        foreignCountryId = if (clientTypeId == ClientRules.EXTRANJERO) foreignCountryId else null,
        addressLevel1 = addressLevel1,
        addressLevel2 = addressLevel2,
        addressLevel3 = addressLevel3,
        dv = dv.trim(),
        sellerId = sellerId,
    )

// --- Helpers para conversión de Tipos ---

// Convierte el INT del Backend (1, 2) a Enum del App
private fun Int?.toTaxpayerType(): TaxpayerType =
    when (this) {
        2 -> TaxpayerType.JURIDICO
        else -> TaxpayerType.NATURAL // 1 o null es Natural
    }

// Convierte el Enum del App a INT para el Backend (1, 2)
private fun TaxpayerType.toApiValue(): Int =
    when (this) {
        TaxpayerType.NATURAL -> 1
        TaxpayerType.JURIDICO -> 2
    }

// Convierte String "01"/"02" a Enum
private fun String?.toForeignIdType(): ForeignIdType =
    when (this) {
        "02" -> ForeignIdType.PASAPORTE
        else -> ForeignIdType.TRIBUTARIA // "01" por defecto
    }

// Convierte Enum a String "01"/"02"
private fun ForeignIdType.toApiCode(): String =
    when (this) {
        ForeignIdType.PASAPORTE -> "02"
        ForeignIdType.TRIBUTARIA -> "01"
    }

fun ProductOptionGroupDto.toDomain(
    adminDb: String = "",
    imageUrlResolver: ImageUrlResolver? = null,
): ProductOptionGroup {
    val rawOptions = if (opciones.isNotEmpty()) opciones else items
    val effectiveName = nombre.ifBlank { nombreGrupo.orEmpty() }
    val effectiveMax = if (maximo > 0) maximo else if (maximoVeces > 0) maximoVeces else 1
    return ProductOptionGroup(
        idGrupo = idGrupo,
        tipo = tipo,
        nombre = effectiveName,
        minimo = minimo,
        maximo = effectiveMax,
        opciones = rawOptions.map { it.toDomain(adminDb = adminDb, imageUrlResolver = imageUrlResolver) },
    )
}

fun ProductOptionItemDto.toDomain(
    adminDb: String = "",
    imageUrlResolver: ImageUrlResolver? = null,
): ProductOptionItem {
    val effectiveName = nombre.ifBlank { nombreOpcion ?: descripcion1.orEmpty() }
    val effectivePrice = if (precioExtra != null && precioExtra > 0.0) precioExtra else precio
    val rawPhoto = foto?.takeIf { it.isNotBlank() } ?: foto1?.takeIf { it.isNotBlank() }
    val resolvedPhoto =
        when {
            rawPhoto.isNullOrBlank() -> null
            rawPhoto.startsWith("http://") || rawPhoto.startsWith("https://") -> rawPhoto
            imageUrlResolver != null && adminDb.isNotBlank() -> imageUrlResolver.product(adminDb, rawPhoto)
            else -> rawPhoto
        }
    return ProductOptionItem(
        idGrupoItem = idGrupoItem,
        idItem = idItem,
        codItem = codItem,
        nombre = effectiveName,
        precioExtra = effectivePrice,
        cantidad = cantidad,
        isDefault = porDefecto == 1,
        isSoldOut = agotado == 1,
        photoUrl = resolvedPhoto,
    )
}

