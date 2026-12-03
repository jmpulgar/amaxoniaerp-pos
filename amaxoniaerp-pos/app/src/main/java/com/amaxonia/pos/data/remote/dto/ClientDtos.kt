package com.amaxonia.pos.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
data class ClientDto(
    val id: String? = null,
    val code: String? = null,
    val identification: String? = null,
    val dv: String? = null,
    val name: String? = null,
    val lastName: String? = null,
    val address: String? = null,
    val phone: String? = null,
    val email: String? = null,
    val status: Boolean? = null,
    // --- CORRECCIONES ---
    // 1. Cambiamos String -> Int y el nombre para coincidir con Entities y Backend
    val taxpayerTypeId: Int? = null,
    // 2. Agregamos el campo para el tipo de identificación extranjera (01, 02)
    val foreignAuthTypeId: String? = null,
    // --------------------
    val countryId: Int? = null,
    val foreignCountryId: Int? = null,
    val clientTypeId: Int? = null,
    val codTipoPrecio: Int? = null,
    @kotlinx.serialization.SerialName("cod_tipo_precio")
    val codTipoPrecioSnake: Int? = null,
    val addressLevel1: String? = null,
    val addressLevel2: String? = null,
    val addressLevel3: String? = null,
    val photoFilename: String? = null,
    val permiteCredito: Boolean = false,
    val diasCredito: Int = 0,
    val codZona: String? = null,
    @kotlinx.serialization.SerialName("cod_zona")
    val codZonaSnake: String? = null,
    val idSucursal: Int? = null,
    @kotlinx.serialization.SerialName("id_sucursal")
    val idSucursalSnake: Int? = null,
)

@Serializable
data class CreateClientRequest(
    val identification: String,
    val name: String,
    val lastName: String,
    val address: String,
    val phone: String,
    val email: String,
    val clientTypeId: Int,
    // Aseguramos que al crear también se envíe como ID numérico
    val taxpayerTypeId: Int,
    // Agregamos el campo opcional para cuando creas un extranjero
    val foreignAuthTypeId: String? = null,
    /** 0 = país de la empresa (lo resuelve el backend). */
    val countryId: Int,
    val foreignCountryId: Int? = null,
    val addressLevel1: String,
    val addressLevel2: String,
    val addressLevel3: String,
    val dv: String = "",
    val sellerId: Int? = null,
)

/** Respuesta de `GET clients/lookup`: `source` = LOCAL, DGI o NONE. */
@Serializable
data class ClientLookupDto(
    val source: String = "NONE",
    val client: ClientDto? = null,
    val identification: String = "",
    val dv: String = "",
    val name: String = "",
    val taxpayerTypeId: Int? = null,
    val message: String = "",
)

@Serializable
data class ClientSucursalDto(
    val sucursalId: Int,
    val clienteCodigo: String,
    val nombreSucursal: String,
    val nombreContacto: String? = null,
    val telefonoContacto: String? = null,
    val correoContacto: String? = null,
    val direccion: String? = null,
    val observaciones: String? = null,
)
