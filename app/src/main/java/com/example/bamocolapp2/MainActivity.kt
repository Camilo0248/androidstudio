package com.example.bamocolapp2

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.bamocolapp2.adapter.RemisionAdapter
import com.example.bamocolapp2.api.Remision
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import java.io.IOException

class MainActivity : AppCompatActivity() {

    private lateinit var adapter: RemisionAdapter
    private val listaRemisiones = mutableListOf<Remision>()
    private val client = OkHttpClient()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val etPlaca = findViewById<EditText>(R.id.etPlaca)
        val btnDescargar = findViewById<Button>(R.id.btnDescargar)
        val rvRemisiones = findViewById<RecyclerView>(R.id.rvRemisiones)

        // Inicializamos el RecyclerView
        rvRemisiones.layoutManager = LinearLayoutManager(this)
        adapter = RemisionAdapter(listaRemisiones)
        rvRemisiones.adapter = adapter

        btnDescargar.setOnClickListener {
            val placa = etPlaca.text.toString().trim()
            if (placa.isNotEmpty()) {
                Toast.makeText(this, "Descargando ruta de $placa...", Toast.LENGTH_SHORT).show()
                descargarRuta(placa)
            } else {
                Toast.makeText(this, "Por favor, ingresa una placa.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // --- NUEVO: Esta función hace que la lista se actualice sola al volver a esta pantalla ---
    override fun onResume() {
        super.onResume()
        val etPlaca = findViewById<EditText>(R.id.etPlaca)
        val placa = etPlaca.text.toString().trim()
        // Si el conductor ya había puesto su placa, recargamos la lista silenciosamente
        if (placa.isNotEmpty()) {
            descargarRuta(placa)
        }
    }

    private fun descargarRuta(placa: String) {
        // Conexión directa al Cerebro (FastAPI) en la PC local
        val url = "http://192.168.2.202:8000/api/rutas/${placa.uppercase()}"
        val request = Request.Builder().url(url).build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread {
                    Toast.makeText(this@MainActivity, "Error de red: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }

            override fun onResponse(call: Call, response: Response) {
                if (response.isSuccessful) {
                    val respuestaJson = response.body?.string()
                    runOnUiThread { procesarRutasJson(respuestaJson) }
                } else {
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Servidor devolvió error: ${response.code}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        })
    }

    private fun procesarRutasJson(jsonString: String?) {
        if (jsonString.isNullOrEmpty()) return

        listaRemisiones.clear()

        try {
            // FastAPI devuelve una lista de rutas []
            val jsonArray = JSONArray(jsonString)
            for (i in 0 until jsonArray.length()) {
                val orden = jsonArray.getJSONObject(i)

                // Mapeamos los campos exactos, INCLUYENDO teléfono y cantidad
                val remision = Remision(
                    id = orden.optString("numero_rm", "RM-ERROR"),
                    cliente = orden.optString("cliente_nombre", "Sin Cliente"),
                    sitio = orden.optString("sitio", ""),
                    direccion = orden.optString("direccion", "Sin Dirección"),
                    estado = orden.optString("estado", "Programada"),
                    telefono = orden.optString("telefono", "No registrado"), // Agregado
                    cantidad = orden.optInt("cantidad_unidades", 1)          // Agregado
                )
                listaRemisiones.add(remision)
            }

            adapter.notifyDataSetChanged()

            if (listaRemisiones.isNotEmpty()) {
                Toast.makeText(this, "¡${listaRemisiones.size} servicios pendientes!", Toast.LENGTH_SHORT).show()
            }

        } catch (e: Exception) {
            Toast.makeText(this, "Error leyendo los datos del servidor: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}