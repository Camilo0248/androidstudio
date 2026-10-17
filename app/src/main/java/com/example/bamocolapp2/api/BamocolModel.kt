package com.example.bamocolapp2.api

// Este es el cascarón principal que responde tu FastAPI
data class AsignacionesResponse(
    val estado: String,
    val vehiculo: String,
    val total_asignaciones: Int,
    val data: List<RemisionNetwork>
)

// Esta es la estructura de cada remisión individual que viene en la lista
data class RemisionNetwork(
    val id: String,
    val numero_rm: String?,
    val cliente: String?,
    val sitio: String?,
    val vehiculo_placa: String?,
    val estado: String?
)

data class Remision(
    val id: String,
    val cliente: String,
    val sitio: String,
    val direccion: String,
    val estado: String,
    val telefono: String, // NUEVO
    val cantidad: Int     // NUEVO
)