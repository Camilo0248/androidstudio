package com.example.bamocolapp2

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.github.gcacace.signaturepad.views.SignaturePad
import com.google.android.gms.location.LocationServices
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.*

class DetalleRemisionActivity : AppCompatActivity() {

    private var latitudActual = "Buscando..."
    private var longitudActual = "Buscando..."

    private var cantidadBanos = 1
    private var numeroRm = "Desconocido"
    private var cliente = "Desconocido"
    private var sitioTrabajo = ""
    private var placaVehiculo = "LFL553"

    private val fotosTomadasUris = mutableMapOf<String, Uri>()
    private val imageViewsMapa = mutableMapOf<String, ImageView>()
    private var uriFotoActual: Uri? = null

    // LANZADOR MANUAL CON INTENT EXPLÍCITO (Inmune al error de Parcel Blob)
    private val tomarFotoLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK && uriFotoActual != null) {
            val prefs = getSharedPreferences("CamaraPrefs", Context.MODE_PRIVATE)
            val banoActivo = prefs.getInt("BANO_ACTIVO", 1)
            val tipoActivo = prefs.getString("TIPO_ACTIVO", "antes") ?: "antes"

            latitudActual = prefs.getString("LAT", "Buscando...") ?: "Buscando..."
            longitudActual = prefs.getString("LON", "Buscando...") ?: "Buscando..."

            try {
                val inputStream = contentResolver.openInputStream(uriFotoActual!!)
                val options = BitmapFactory.Options().apply { inSampleSize = 3 }
                val bitmapOriginal = BitmapFactory.decodeStream(inputStream, null, options)
                inputStream?.close()

                if (bitmapOriginal != null) {
                    val etiqueta = "BAÑO $banoActivo - ${tipoActivo.uppercase()}"
                    val fotoMarcada = agregarMarcaDeAgua(bitmapOriginal, etiqueta)

                    val outputStream = contentResolver.openOutputStream(uriFotoActual!!)
                    fotoMarcada.compress(Bitmap.CompressFormat.JPEG, 75, outputStream!!)
                    outputStream.close()

                    val llave = "${banoActivo}_${tipoActivo}"
                    fotosTomadasUris[llave] = uriFotoActual!!

                    runOnUiThread {
                        val ivObjetivo = imageViewsMapa[llave]
                        ivObjetivo?.setImageURI(null) // Refrescar vista
                        ivObjetivo?.setImageURI(uriFotoActual)
                        ivObjetivo?.visibility = ImageView.VISIBLE
                    }
                }
            } catch (e: Exception) {
                Log.e("BAMOCOL", "Error procesando foto", e)
            }
        }
    }

    private val pedirPermisosLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permisos ->
        val camaraOk = permisos[Manifest.permission.CAMERA] ?: false
        val gpsOk = permisos[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        if (camaraOk && gpsOk) {
            val prefs = getSharedPreferences("CamaraPrefs", Context.MODE_PRIVATE)
            val bano = prefs.getInt("BANO_ACTIVO", 1)
            val tipo = prefs.getString("TIPO_ACTIVO", "antes") ?: "antes"
            obtenerUbicacionYTomarFoto(bano, tipo)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_detalle_remision)

        val tvRm = findViewById<TextView>(R.id.tvDetalleRm)
        val tvCliente = findViewById<TextView>(R.id.tvDetalleCliente)
        val llContenedorDinamico = findViewById<LinearLayout>(R.id.llContenedorDinamico)
        val btnGuardar = findViewById<Button>(R.id.btnGuardar)
        val signaturePad = findViewById<SignaturePad>(R.id.signaturePad)
        val btnLimpiarFirma = findViewById<Button>(R.id.btnLimpiarFirma)

        // Evitamos que SignaturePad intente guardar estados en el Bundle del sistema
        signaturePad.isSaveEnabled = false

        numeroRm = intent.getStringExtra("NUMERO_RM") ?: ""
        val prefs = getSharedPreferences("CamaraPrefs", Context.MODE_PRIVATE)

        if (numeroRm.isEmpty()) {
            numeroRm = prefs.getString("ULTIMO_RM", "Desconocido") ?: "Desconocido"
            cliente = prefs.getString("ULTIMO_CLIENTE", "Cliente") ?: "Cliente"
            cantidadBanos = prefs.getInt("ULTIMA_CANTIDAD", 1)
            sitioTrabajo = prefs.getString("ULTIMO_SITIO", "") ?: ""
            placaVehiculo = prefs.getString("ULTIMA_PLACA", "LFL553") ?: "LFL553"
        } else {
            cliente = intent.getStringExtra("CLIENTE") ?: "Desconocido"
            sitioTrabajo = intent.getStringExtra("SITIO") ?: ""
            cantidadBanos = intent.getIntExtra("CANTIDAD", 1)
            placaVehiculo = intent.getStringExtra("PLACA") ?: "LFL553"

            prefs.edit()
                .putString("ULTIMO_RM", numeroRm)
                .putString("ULTIMO_CLIENTE", cliente)
                .putInt("ULTIMA_CANTIDAD", cantidadBanos)
                .putString("ULTIMO_SITIO", sitioTrabajo)
                .putString("ULTIMA_PLACA", placaVehiculo)
                .apply()
        }

        val direccion = intent.getStringExtra("DIRECCION") ?: "Sin dirección"
        val telefono = intent.getStringExtra("TELEFONO") ?: "No registrado"

        tvRm.text = "RM: $numeroRm (Sanitario)"
        tvCliente.text = "Cliente: $cliente\nTeléfono: $telefono\nDirección: $direccion\nUnidades a asear: $cantidadBanos"

        btnLimpiarFirma.setOnClickListener { signaturePad.clear() }

        for (i in 1..cantidadBanos) {
            dibujarSeccionBano(i, llContenedorDinamico)
        }

        repoblarFotosGuardadas()

        btnGuardar.setOnClickListener {
            val fotosExigidas = cantidadBanos * 2
            if (fotosTomadasUris.size < fotosExigidas) {
                Toast.makeText(this, "⚠️ Faltan fotos. Tomadas: ${fotosTomadasUris.size} de $fotosExigidas", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (signaturePad.isEmpty) {
                Toast.makeText(this, "Falta la firma del cliente", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            Toast.makeText(this, "Sincronizando...", Toast.LENGTH_SHORT).show()
            val firmaUri = guardarFirmaTemporal(signaturePad.signatureBitmap)
            enviarDatosAlServidor(numeroRm, cliente, firmaUri)
        }
    }

    private fun repoblarFotosGuardadas() {
        val directorio = File(cacheDir, "camera_images")
        if (!directorio.exists()) return

        val tipos = listOf("antes", "despues")
        for (i in 1..cantidadBanos) {
            for (tipo in tipos) {
                val archivo = File(directorio, "foto_${numeroRm}_${i}_${tipo}.jpg")
                val llave = "${i}_${tipo}"
                if (archivo.exists() && archivo.length() > 0) {
                    val uri = FileProvider.getUriForFile(this, "${packageName}.provider", archivo)
                    fotosTomadasUris[llave] = uri
                    imageViewsMapa[llave]?.setImageURI(uri)
                    imageViewsMapa[llave]?.visibility = ImageView.VISIBLE
                }
            }
        }
    }

    private fun dibujarSeccionBano(numeroBano: Int, contenedorCentral: LinearLayout) {
        val contexto = this
        val titulo = TextView(contexto).apply {
            text = "Sanitario Portátil #$numeroBano"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 40, 0, 10)
        }
        contenedorCentral.addView(titulo)

        val filaBotones = LinearLayout(contexto).apply { orientation = LinearLayout.HORIZONTAL }
        val btnAntes = Button(contexto).apply {
            text = "📷 ANTES"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { iniciarProcesoFoto(numeroBano, "antes") }
        }
        val btnDespues = Button(contexto).apply {
            text = "📷 DESPUÉS"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { iniciarProcesoFoto(numeroBano, "despues") }
        }
        filaBotones.addView(btnAntes)
        filaBotones.addView(btnDespues)
        contenedorCentral.addView(filaBotones)

        val filaImagenes = LinearLayout(contexto).apply { orientation = LinearLayout.HORIZONTAL }
        val ivAntes = ImageView(contexto).apply {
            layoutParams = LinearLayout.LayoutParams(0, 300, 1f)
            setPadding(8, 8, 8, 8)
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        val ivDespues = ImageView(contexto).apply {
            layoutParams = LinearLayout.LayoutParams(0, 300, 1f)
            setPadding(8, 8, 8, 8)
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        filaImagenes.addView(ivAntes)
        filaImagenes.addView(ivDespues)
        contenedorCentral.addView(filaImagenes)

        imageViewsMapa["${numeroBano}_antes"] = ivAntes
        imageViewsMapa["${numeroBano}_despues"] = ivDespues
    }

    private fun iniciarProcesoFoto(bano: Int, tipo: String) {
        getSharedPreferences("CamaraPrefs", Context.MODE_PRIVATE).edit()
            .putInt("BANO_ACTIVO", bano)
            .putString("TIPO_ACTIVO", tipo)
            .apply()

        val camaraOk = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val gpsOk = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (camaraOk && gpsOk) {
            obtenerUbicacionYTomarFoto(bano, tipo)
        } else {
            pedirPermisosLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION))
        }
    }

    private fun obtenerUbicacionYTomarFoto(bano: Int, tipo: String) {
        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        try {
            fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                if (location != null) {
                    latitudActual = location.latitude.toString()
                    longitudActual = location.longitude.toString()
                }
                lanzarCamaraSegura(bano, tipo)
            }
        } catch (e: SecurityException) {
            lanzarCamaraSegura(bano, tipo)
        }
    }

    private fun lanzarCamaraSegura(bano: Int, tipo: String) {
        try {
            val directorio = File(cacheDir, "camera_images")
            if (!directorio.exists()) directorio.mkdirs()
            val archivo = File(directorio, "foto_${numeroRm}_${bano}_${tipo}.jpg")
            uriFotoActual = FileProvider.getUriForFile(this, "${packageName}.provider", archivo)

            getSharedPreferences("CamaraPrefs", Context.MODE_PRIVATE).edit()
                .putString("URI_ACTUAL", uriFotoActual.toString())
                .putInt("BANO_ACTIVO", bano)
                .putString("TIPO_ACTIVO", tipo)
                .putString("LAT", latitudActual)
                .putString("LON", longitudActual)
                .apply()

            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uriFotoActual)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            tomarFotoLauncher.launch(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Error cámara: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun agregarMarcaDeAgua(original: Bitmap, etiqueta: String): Bitmap {
        val bitmapResult = Bitmap.createBitmap(original.width, original.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmapResult)
        canvas.drawBitmap(original, 0f, 0f, null)

        val rectHeight = original.height * 0.15f
        val startY = original.height - rectHeight

        val paintFondo = Paint().apply {
            color = Color.parseColor("#77000000")
            style = Paint.Style.FILL
        }
        canvas.drawRect(0f, startY, original.width.toFloat(), original.height.toFloat(), paintFondo)

        val paintTexto = Paint().apply {
            color = Color.WHITE
            isAntiAlias = true
            setShadowLayer(4f, 2f, 2f, Color.BLACK)
        }

        val marginX = original.width * 0.03f

        paintTexto.textSize = original.width * 0.06f
        paintTexto.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        val hora = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        var textY = startY + (rectHeight * 0.4f)
        canvas.drawText(hora, marginX, textY, paintTexto)

        paintTexto.textSize = original.width * 0.035f
        val fecha = SimpleDateFormat("dd MMM yyyy", Locale("es", "CO")).format(Date())
        canvas.drawText("| $fecha", marginX + (original.width * 0.22f), textY, paintTexto)

        paintTexto.textSize = original.width * 0.025f
        paintTexto.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textY += paintTexto.textSize * 1.5f
        canvas.drawText("GPS: $latitudActual, $longitudActual", marginX, textY, paintTexto)

        paintTexto.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textY += paintTexto.textSize * 1.5f
        canvas.drawText("Empresa: BAMOCOL S.A.", marginX, textY, paintTexto)

        val paintEtiqueta = Paint(paintTexto).apply {
            color = Color.parseColor("#FFD38A")
            textSize = original.width * 0.04f
        }
        canvas.drawText(etiqueta, original.width * 0.5f, textY, paintEtiqueta)

        return bitmapResult
    }

    private fun guardarFirmaTemporal(bitmap: Bitmap): Uri {
        val directorio = File(cacheDir, "firmas")
        if (!directorio.exists()) directorio.mkdirs()
        val archivo = File(directorio, "firma_${numeroRm}.png")
        val outputStream = FileOutputStream(archivo)
        bitmap.compress(Bitmap.CompressFormat.PNG, 90, outputStream)
        outputStream.flush()
        outputStream.close()
        return FileProvider.getUriForFile(this, "${packageName}.provider", archivo)
    }

    private fun uriToBase64(uri: Uri, esPng: Boolean = false): String {
        val inputStream = contentResolver.openInputStream(uri)
        val bytes = inputStream?.readBytes() ?: ByteArray(0)
        inputStream?.close()
        val base64Str = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        return if (esPng) "data:image/png;base64,$base64Str" else "data:image/jpeg;base64,$base64Str"
    }

    private fun enviarDatosAlServidor(numeroRm: String, cliente: String, uriFirma: Uri) {
        val urlServidor = "http://192.168.2.202:8000/api/sync/remision_completa"
        try {
            val payload = JSONObject()
            payload.put("id", "$numeroRm-${System.currentTimeMillis()}")
            payload.put("numero_rm", numeroRm)
            payload.put("sucursal", "CALI")
            payload.put("cliente", cliente)
            payload.put("sitio", sitioTrabajo.ifEmpty { "En Campo" })
            payload.put("contacto", "Firma Cliente")
            payload.put("vehiculo_placa", placaVehiculo)
            payload.put("linea_servicio", "Aseo Sanitario")
            payload.put("estado", "Cerrada")

            val fechaActual = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault()).format(Date())
            payload.put("hora_inicial", fechaActual)
            payload.put("hora_final", fechaActual)

            val fotosArray = JSONArray()
            for ((llave, uriFoto) in fotosTomadasUris) {
                val partes = llave.split("_")
                val numBano = partes[0]
                val tipo = partes[1]

                val fotoObj = JSONObject()
                fotoObj.put("id", "foto-$llave")
                fotoObj.put("tipo", tipo)
                fotoObj.put("bano_numero", numBano)
                fotoObj.put("fecha_hora", fechaActual)
                fotoObj.put("lat", latitudActual.toDoubleOrNull() ?: 0.0)
                fotoObj.put("lon", longitudActual.toDoubleOrNull() ?: 0.0)
                fotoObj.put("base64_data", uriToBase64(uriFoto, false))
                fotosArray.put(fotoObj)
            }
            payload.put("fotos", fotosArray)

            val firmaObj = JSONObject()
            firmaObj.put("rol", "cliente")
            firmaObj.put("nombre", "Cliente App")
            firmaObj.put("cargo", "Recibe")
            firmaObj.put("fecha_hora", fechaActual)
            firmaObj.put("base64_data", uriToBase64(uriFirma, true))
            payload.put("firmas", JSONArray().apply { put(firmaObj) })

            val requestBody = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
            val request = Request.Builder().url(urlServidor).post(requestBody).build()

            OkHttpClient().newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    runOnUiThread { Toast.makeText(this@DetalleRemisionActivity, "Error de Red: ${e.message}", Toast.LENGTH_LONG).show() }
                }
                override fun onResponse(call: Call, response: Response) {
                    runOnUiThread {
                        if (response.isSuccessful) {
                            Toast.makeText(this@DetalleRemisionActivity, "Cerrada exitosamente", Toast.LENGTH_SHORT).show()
                            finish()
                        } else {
                            Toast.makeText(this@DetalleRemisionActivity, "Error de sistema: ${response.code}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            })
        } catch (e: Exception) {
            Toast.makeText(this, "Error de datos: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}