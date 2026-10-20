package com.example.bamocolapp2.api

data class AsignacionesResponse(
    val estado: String,
    val vehiculo: String,
    val total_asignaciones: Int,
    val data: List<RemisionNetwork>
)

data class RemisionNetwork(
    val id: String,
    val numero_rm: String?,
    val cliente: String?,
    val sitio: String?,
    val vehiculo_placa: String?,
    val estado: String?,
    val linea_servicio: String? = "Aseo Sanitario"
)

data class Remision(
    val id: String,
    val numero_rm: String,
    val cliente: String,
    val sitio: String,
    val direccion: String,
    val estado: String,
    val telefono: String,
    val cantidad: Int,
    val linea_servicio: String,
    val vehiculo_placa: String // <- Clave para no quemar LFL553
)