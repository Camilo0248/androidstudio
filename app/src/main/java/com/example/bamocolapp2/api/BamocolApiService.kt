package com.example.bamocolapp2.api

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path

interface BamocolApiService {
    // Apuntamos al endpoint exacto que construimos en FastAPI
    @GET("api/asignaciones/{vehiculo_placa}")
    suspend fun obtenerRuta(
        @Path("vehiculo_placa") placa: String
    ): AsignacionesResponse

    companion object {
        // OJO: 10.0.2.2 es la forma en que el emulador de Android ve el "127.0.0.1" de tu computadora
        private const val BASE_URL = "http://10.0.2.2:8000/"

        fun create(): BamocolApiService {
            return Retrofit.Builder()
                .baseUrl(BASE_URL)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(BamocolApiService::class.java)
        }
    }
}