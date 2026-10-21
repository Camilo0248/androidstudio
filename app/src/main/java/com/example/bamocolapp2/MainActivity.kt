package com.example.bamocolapp2

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.bamocolapp2.adapter.RemisionAdapter
import com.example.bamocolapp2.api.Remision
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private lateinit var adapter: RemisionAdapter
    private val listaRemisiones = mutableListOf<Remision>()
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val etPlaca = findViewById<EditText>(R.id.etPlaca)
        val btnDescargar = findViewById<Button>(R.id.btnDescargar)
        val rvRemisiones = findViewById<RecyclerView>(R.id.rvRemisiones)

        rvRemisiones.layoutManager = LinearLayoutManager(this)
        adapter = RemisionAdapter(listaRemisiones)
        rvRemisiones.adapter = adapter

        // Restaurar la última placa consultada para comodidad del operario
        val prefs = getSharedPreferences("RutaPrefs", Context.MODE_PRIVATE)
        val ultimaPlaca = prefs.getString("PLACA_ACTIVA", "") ?: ""
        if (ultimaPlaca.isNotEmpty()) {
            etPlaca.setText(ultimaPlaca)
        }

        btnDescargar.setOnClickListener {
            val placa = etPlaca.text.toString().trim().uppercase()
            if (placa.isNotEmpty()) {
                prefs.edit().putString("PLACA_ACTIVA", placa).apply()
                Toast.makeText(this, "Consultando ruta de $placa...", Toast.LENGTH_SHORT).show()
                OfflineSyncManager.sincronizarPendientes(this) {
                    descargarRuta(placa)
                }
            } else {
                Toast.makeText(this, "Por favor, ingresa una placa.", Toast.LENGTH_SHORT).show()
            }
        }

        registrarDetectorDeInternet()
    }

    override fun onResume() {
        super.onResume()
        val etPlaca = findViewById<EditText>(R.id.etPlaca)
        val placa = etPlaca.text.toString().trim().uppercase()

        // Intentar subir remisiones pendientes en segundo plano y refrescar la lista
        OfflineSyncManager.sincronizarPendientes(this) {
            if (placa.isNotEmpty()) {
                descargarRuta(placa)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        networkCallback?.let {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.unregisterNetworkCallback(it)
        }
    }

    private fun registrarDetectorDeInternet() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                // En cuanto vuelve el Wi-Fi o los Datos Móviles, sincroniza automáticamente
                OfflineSyncManager.sincronizarPendientes(this@MainActivity) {
                    val etPlaca = findViewById<EditText>(R.id.etPlaca)
                    val placa = etPlaca.text.toString().trim().uppercase()
                    if (placa.isNotEmpty()) {
                        descargarRuta(placa)
                    }
                }
            }
        }
        cm.registerNetworkCallback(request, networkCallback!!)
    }

    private fun descargarRuta(placa: String) {
        val url = "${OfflineSyncManager.SERVER_BASE}/api/rutas/$placa"
        val request = Request.Builder().url(url).build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread {
                    // MODO OFFLINE: Si no hay internet, cargamos la ruta guardada en el teléfono
                    val cacheJson = OfflineSyncManager.leerRutaCache(this@MainActivity, placa)
                    if (!cacheJson.isNullOrEmpty()) {
                        val pendientesOffline = OfflineSyncManager.contarPendientes(this@MainActivity)
                        Toast.makeText(
                            this@MainActivity,
                            "📡 Modo Sin Señal: Mostrando ruta guardada ($pendientesOffline por subir)",
                            Toast.LENGTH_LONG
                        ).show()
                        procesarRutasJson(cacheJson, placa)
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            "Sin conexión y sin ruta previa guardada para $placa",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }

            override fun onResponse(call: Call, response: Response) {
                if (response.isSuccessful) {
                    val respuestaJson = response.body?.string()
                    if (!respuestaJson.isNullOrEmpty()) {
                        OfflineSyncManager.guardarRutaCache(this@MainActivity, placa, respuestaJson)
                    }
                    runOnUiThread { procesarRutasJson(respuestaJson, placa) }
                } else {
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Error del servidor: ${response.code}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        })
    }

    private fun procesarRutasJson(jsonString: String?, placaActual: String) {
        if (jsonString.isNullOrEmpty()) return

        listaRemisiones.clear()

        try {
            val jsonArray = JSONArray(jsonString)
            for (i in 0 until jsonArray.length()) {
                val orden = jsonArray.getJSONObject(i)
                val rmActual = orden.optString("numero_rm", "RM-ERROR")

                // Si esta remisión ya fue cerrada en modo Offline y está en cola para subir, la ocultamos
                if (OfflineSyncManager.estaEnColaOffline(this, rmActual)) {
                    continue
                }

                val remision = Remision(
                    id = rmActual,
                    numero_rm = rmActual,
                    cliente = orden.optString("cliente_nombre", "Sin Cliente"),
                    sitio = orden.optString("sitio", ""),
                    direccion = orden.optString("direccion", "Sin Dirección"),
                    estado = orden.optString("estado", "Programada"),
                    telefono = orden.optString("telefono", "No registrado"),
                    cantidad = orden.optInt("cantidad_unidades", 1),
                    linea_servicio = orden.optString("linea_servicio", "Aseo Sanitario"),
                    vehiculo_placa = placaActual
                )
                listaRemisiones.add(remision)
            }

            adapter.notifyDataSetChanged()

            val enCola = OfflineSyncManager.contarPendientes(this)
            val msgCola = if (enCola > 0) " ($enCola en cola offline)" else ""

            if (listaRemisiones.isNotEmpty()) {
                Toast.makeText(this, "${listaRemisiones.size} servicio(s) pendiente(s)$msgCola", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Ruta al día para $placaActual$msgCola", Toast.LENGTH_SHORT).show()
            }

        } catch (e: Exception) {
            Toast.makeText(this, "Error procesando datos: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}

/**
 * MOTOR CENTRAL DE COLA OFFLINE Y AUTO-SINCRONIZACIÓN BAMOCOL
 */
object OfflineSyncManager {
    const val SERVER_BASE = "http://192.168.2.202:8000"
    private const val CARPETA_COLA = "cola_pendientes"
    private const val CARPETA_RUTAS = "rutas_cache"

    @Volatile
    private var sincronizando = false

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun obtenerDirectorioCola(context: Context): File {
        val dir = File(context.filesDir, CARPETA_COLA)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun guardarEnColaOffline(context: Context, numeroRm: String, payloadJson: String) {
        val archivo = File(obtenerDirectorioCola(context), "$numeroRm.json")
        archivo.writeText(payloadJson, Charsets.UTF_8)
    }

    fun eliminarDeColaOffline(context: Context, numeroRm: String) {
        val archivo = File(obtenerDirectorioCola(context), "$numeroRm.json")
        if (archivo.exists()) archivo.delete()
    }

    fun estaEnColaOffline(context: Context, numeroRm: String): Boolean {
        return File(obtenerDirectorioCola(context), "$numeroRm.json").exists()
    }

    fun contarPendientes(context: Context): Int {
        return obtenerDirectorioCola(context).listFiles { f -> f.name.endsWith(".json") }?.size ?: 0
    }

    fun guardarRutaCache(context: Context, placa: String, jsonRuta: String) {
        val dir = File(context.filesDir, CARPETA_RUTAS)
        if (!dir.exists()) dir.mkdirs()
        File(dir, "ruta_${placa.uppercase()}.json").writeText(jsonRuta, Charsets.UTF_8)
    }

    fun leerRutaCache(context: Context, placa: String): String? {
        val archivo = File(File(context.filesDir, CARPETA_RUTAS), "ruta_${placa.uppercase()}.json")
        return if (archivo.exists()) archivo.readText(Charsets.UTF_8) else null
    }

    fun enviarOEncolarRemision(
        context: Context,
        numeroRm: String,
        payloadJson: String,
        onFinalizado: (enviadaAlServidor: Boolean) -> Unit
    ) {
        // 1. Primero aseguramos el respaldo en el teléfono por si se corta la señal a mitad de envío
        guardarEnColaOffline(context, numeroRm, payloadJson)

        val requestBody = payloadJson.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
        val request = Request.Builder()
            .url("$SERVER_BASE/api/sync/remision_completa")
            .post(requestBody)
            .build()

        httpClient.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Handler(Looper.getMainLooper()).post {
                    onFinalizado(false) // Quedó segura en el teléfono
                }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (it.isSuccessful) {
                        eliminarDeColaOffline(context, numeroRm)
                        Handler(Looper.getMainLooper()).post {
                            onFinalizado(true)
                        }
                    } else {
                        Handler(Looper.getMainLooper()).post {
                            onFinalizado(false)
                        }
                    }
                }
            }
        })
    }

    fun sincronizarPendientes(context: Context, alTerminar: (() -> Unit)? = null) {
        val archivos = obtenerDirectorioCola(context).listFiles { f -> f.name.endsWith(".json") }
        if (archivos.isNullOrEmpty() || sincronizando) {
            Handler(Looper.getMainLooper()).post { alTerminar?.invoke() }
            return
        }

        sincronizando = true
        val appContext = context.applicationContext

        Thread {
            var subidasExitosas = 0
            for (archivo in archivos) {
                try {
                    val jsonStr = archivo.readText(Charsets.UTF_8)
                    val body = jsonStr.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
                    val req = Request.Builder()
                        .url("$SERVER_BASE/api/sync/remision_completa")
                        .post(body)
                        .build()

                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            archivo.delete()
                            subidasExitosas++
                        }
                    }
                } catch (_: Exception) {
                    // Si aún no alcanza el servidor, conserva el archivo para el próximo intento
                }
            }
            sincronizando = false
            Handler(Looper.getMainLooper()).post {
                if (subidasExitosas > 0) {
                    Toast.makeText(
                        appContext,
                        "☁️ $subidasExitosas remisión(es) sincronizada(s) automáticamente y PDFs enviados.",
                        Toast.LENGTH_LONG
                    ).show()
                }
                alTerminar?.invoke()
            }
        }.start()
    }
}