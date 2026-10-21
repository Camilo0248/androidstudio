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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

class AseoIndustrialActivity : AppCompatActivity() {

    private var latitudActual = "Buscando..."
    private var longitudActual = "Buscando..."

    private var numeroRm = "Desconocido"
    private var cliente = "Desconocido"
    private var sitioTrabajo = ""
    private var placaVehiculo = "LFL553"

    private var uriFotoIndustrial: Uri? = null
    private var fotoTomada = false

    private val tomarFotoLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK && uriFotoIndustrial != null) {
            val prefs = getSharedPreferences("CamaraIndPrefs", Context.MODE_PRIVATE)
            latitudActual = prefs.getString("LAT", "Buscando...") ?: "Buscando..."
            longitudActual = prefs.getString("LON", "Buscando...") ?: "Buscando..."

            try {
                val inputStream = contentResolver.openInputStream(uriFotoIndustrial!!)
                val options = BitmapFactory.Options().apply { inSampleSize = 3 }
                val bitmapOriginal = BitmapFactory.decodeStream(inputStream, null, options)
                inputStream?.close()

                if (bitmapOriginal != null) {
                    val fotoMarcada = agregarMarcaDeAgua(bitmapOriginal, "EVIDENCIA TRAMPA/POZO")

                    val outputStream = contentResolver.openOutputStream(uriFotoIndustrial!!)
                    fotoMarcada.compress(Bitmap.CompressFormat.JPEG, 75, outputStream!!)
                    outputStream.close()

                    fotoTomada = true

                    runOnUiThread {
                        val ivFoto = findViewById<ImageView>(R.id.ivFotoIndustrial)
                        val btnFoto = findViewById<Button>(R.id.btnFotoIndustrial)
                        ivFoto.setImageURI(null)
                        ivFoto.setImageURI(uriFotoIndustrial)
                        ivFoto.visibility = ImageView.VISIBLE
                        btnFoto.text = "✅ EVIDENCIA CAPTURADA (TOCAR PARA REPETIR)"
                    }
                }
            } catch (e: Exception) {
                Log.e("BAMOCOL", "Error procesando foto industrial", e)
            }
        }
    }

    private val pedirPermisosLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permisos ->
        if (permisos[Manifest.permission.CAMERA] == true && permisos[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            obtenerUbicacionYTomarFoto()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_aseo_industrial)

        val tvRm = findViewById<TextView>(R.id.tvIndRm)
        val tvCliente = findViewById<TextView>(R.id.tvIndCliente)
        val etM3 = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etMetrosCubicos)
        val etHorasSondeo = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etHorasSondeo)
        val etHorasLavado = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etHorasLavado)
        val btnFoto = findViewById<Button>(R.id.btnFotoIndustrial)
        val etObservacionesInd = findViewById<EditText>(R.id.etObservacionesInd)
        val cbSinEncargadoInd = findViewById<CheckBox>(R.id.cbSinEncargadoInd)
        val llMotivoSinFirmaInd = findViewById<LinearLayout>(R.id.llMotivoSinFirmaInd)
        val etMotivoSinFirmaInd = findViewById<EditText>(R.id.etMotivoSinFirmaInd)
        val llSeccionFirmaInd = findViewById<LinearLayout>(R.id.llSeccionFirmaInd)
        val etNombreRecibeInd = findViewById<EditText>(R.id.etNombreRecibeInd)
        val etCedulaRecibeInd = findViewById<EditText>(R.id.etCedulaRecibeInd)
        val signaturePad = findViewById<SignaturePad>(R.id.signaturePadInd)
        val btnLimpiarFirma = findViewById<Button>(R.id.btnLimpiarFirmaInd)
        val btnGuardar = findViewById<Button>(R.id.btnGuardarInd)

        signaturePad.isSaveEnabled = false

        cbSinEncargadoInd.setOnCheckedChangeListener { _, sinEncargado ->
            if (sinEncargado) {
                llSeccionFirmaInd.visibility = View.GONE
                llMotivoSinFirmaInd.visibility = View.VISIBLE
                signaturePad.clear()
            } else {
                llSeccionFirmaInd.visibility = View.VISIBLE
                llMotivoSinFirmaInd.visibility = View.GONE
            }
        }

        numeroRm = intent.getStringExtra("NUMERO_RM") ?: ""
        val prefs = getSharedPreferences("CamaraIndPrefs", Context.MODE_PRIVATE)

        if (numeroRm.isEmpty()) {
            numeroRm = prefs.getString("ULTIMO_RM", "Desconocido") ?: "Desconocido"
            cliente = prefs.getString("ULTIMO_CLIENTE", "Cliente") ?: "Cliente"
            sitioTrabajo = prefs.getString("ULTIMO_SITIO", "") ?: ""
            placaVehiculo = prefs.getString("ULTIMA_PLACA", "LFL553") ?: "LFL553"
        } else {
            cliente = intent.getStringExtra("CLIENTE") ?: "Desconocido"
            sitioTrabajo = intent.getStringExtra("SITIO") ?: ""
            placaVehiculo = intent.getStringExtra("PLACA") ?: "LFL553"
            prefs.edit()
                .putString("ULTIMO_RM", numeroRm)
                .putString("ULTIMO_CLIENTE", cliente)
                .putString("ULTIMO_SITIO", sitioTrabajo)
                .putString("ULTIMA_PLACA", placaVehiculo)
                .apply()
        }

        val direccion = intent.getStringExtra("DIRECCION") ?: "Sin dirección"
        val telefono = intent.getStringExtra("TELEFONO") ?: "No registrado"

        tvRm.text = "RM: $numeroRm (Industrial)"
        val infoProgramada = if (sitioTrabajo.isNotEmpty()) "\nProgramado Siesa: $sitioTrabajo" else ""
        tvCliente.text = "Cliente: $cliente\nTeléfono: $telefono\nDirección: $direccion$infoProgramada"

        btnLimpiarFirma.setOnClickListener { signaturePad.clear() }

        btnFoto.setOnClickListener {
            val camaraOk = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            val gpsOk = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (camaraOk && gpsOk) obtenerUbicacionYTomarFoto() else pedirPermisosLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION))
        }

        val archivoF = File(cacheDir, "foto_${numeroRm}_industrial.jpg")
        if (archivoF.exists() && archivoF.length() > 0) {
            uriFotoIndustrial = FileProvider.getUriForFile(this, "${packageName}.provider", archivoF)
            findViewById<ImageView>(R.id.ivFotoIndustrial).apply {
                setImageURI(uriFotoIndustrial)
                visibility = ImageView.VISIBLE
            }
            btnFoto.text = "✅ EVIDENCIA CAPTURADA (TOCAR PARA REPETIR)"
            fotoTomada = true
        }

        btnGuardar.setOnClickListener {
            if (etM3.text.toString().trim().isEmpty()) {
                Toast.makeText(this, "Debe ingresar los m³ succionados (o 0 si fue solo sondeo)", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!fotoTomada || uriFotoIndustrial == null) {
                Toast.makeText(this, "Debe tomar la foto de evidencia", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val sinEncargado = cbSinEncargadoInd.isChecked
            val nombreRecibe = etNombreRecibeInd.text.toString().trim()
            val cedulaRecibe = etCedulaRecibeInd.text.toString().trim()
            val motivoSinFirma = etMotivoSinFirmaInd.text.toString().trim()
            val observaciones = etObservacionesInd.text.toString().trim()

            if (sinEncargado) {
                if (motivoSinFirma.isEmpty()) {
                    Toast.makeText(this, "Escriba el motivo por el que se cierra sin firma", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
            } else {
                if (nombreRecibe.isEmpty() || cedulaRecibe.isEmpty()) {
                    Toast.makeText(this, "Ingrese Nombre y Cédula de quien recibe (o marque 'No hay encargado')", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                if (signaturePad.isEmpty) {
                    Toast.makeText(this, "Falta la firma del cliente", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
            }

            btnGuardar.isEnabled = false
            Toast.makeText(this, "Procesando servicio industrial...", Toast.LENGTH_SHORT).show()
            val firmaUri = if (!sinEncargado) guardarFirmaTemporal(signaturePad.signatureBitmap) else null

            enviarDatosAlServidor(
                numeroRm = numeroRm,
                cliente = cliente,
                uriFirma = firmaUri,
                m3 = etM3.text.toString().trim(),
                hSondeo = etHorasSondeo.text.toString().trim().ifEmpty { "0" },
                hLavado = etHorasLavado.text.toString().trim().ifEmpty { "0" },
                nombreRecibe = if (sinEncargado) "SIN ENCARGADO EN SITIO" else nombreRecibe,
                cedulaRecibe = if (sinEncargado) "N/A" else cedulaRecibe,
                motivoSinFirma = if (sinEncargado) motivoSinFirma else "",
                observaciones = observaciones
            )
        }
    }

    private fun obtenerUbicacionYTomarFoto() {
        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        try {
            fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                if (location != null) {
                    latitudActual = location.latitude.toString()
                    longitudActual = location.longitude.toString()
                }
                lanzarCamaraSegura()
            }
        } catch (e: SecurityException) {
            lanzarCamaraSegura()
        }
    }

    private fun lanzarCamaraSegura() {
        try {
            val archivo = File(cacheDir, "foto_${numeroRm}_industrial.jpg")
            uriFotoIndustrial = FileProvider.getUriForFile(this, "${packageName}.provider", archivo)

            getSharedPreferences("CamaraIndPrefs", Context.MODE_PRIVATE).edit()
                .putString("URI_ACTUAL", uriFotoIndustrial.toString())
                .putString("LAT", latitudActual)
                .putString("LON", longitudActual)
                .apply()

            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uriFotoIndustrial)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            tomarFotoLauncher.launch(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Error iniciando cámara", Toast.LENGTH_SHORT).show()
        }
    }

    private fun limpiarArchivosTemporalesLocales() {
        try {
            File(cacheDir, "foto_${numeroRm}_industrial.jpg").delete()
            File(cacheDir, "firma_ind_${numeroRm}.png").delete()
        } catch (_: Exception) {}
    }

    private fun agregarMarcaDeAgua(original: Bitmap, etiqueta: String): Bitmap {
        val bitmapResult = Bitmap.createBitmap(original.width, original.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmapResult)
        canvas.drawBitmap(original, 0f, 0f, null)

        val rectHeight = original.height * 0.15f
        val startY = original.height - rectHeight

        val paintFondo = Paint().apply { color = Color.parseColor("#77000000"); style = Paint.Style.FILL }
        canvas.drawRect(0f, startY, original.width.toFloat(), original.height.toFloat(), paintFondo)

        val paintTexto = Paint().apply { color = Color.WHITE; isAntiAlias = true; setShadowLayer(4f, 2f, 2f, Color.BLACK) }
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

        val paintEtiqueta = Paint(paintTexto).apply { color = Color.parseColor("#FFD38A"); textSize = original.width * 0.04f }
        canvas.drawText(etiqueta, original.width * 0.5f, textY, paintEtiqueta)

        return bitmapResult
    }

    private fun guardarFirmaTemporal(bitmap: Bitmap): Uri {
        val archivo = File(cacheDir, "firma_ind_${numeroRm}.png")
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

    private fun enviarDatosAlServidor(
        numeroRm: String,
        cliente: String,
        uriFirma: Uri?,
        m3: String,
        hSondeo: String,
        hLavado: String,
        nombreRecibe: String,
        cedulaRecibe: String,
        motivoSinFirma: String,
        observaciones: String
    ) {
        try {
            val payload = JSONObject()
            payload.put("id", "$numeroRm-${System.currentTimeMillis()}")
            payload.put("numero_rm", numeroRm)
            payload.put("sucursal", "CALI")
            payload.put("cliente", cliente)
            payload.put("sitio", sitioTrabajo.ifEmpty { "En Campo" })
            payload.put("contacto", nombreRecibe)
            payload.put("vehiculo_placa", placaVehiculo)
            payload.put("linea_servicio", "Aseo Industrial")
            payload.put("observaciones", observaciones)
            payload.put("estado", "Cerrada")

            payload.put("m3_succionados", m3)
            payload.put("horas_sondeo", hSondeo)
            payload.put("horas_lavado", hLavado)

            val fechaActual = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault()).format(Date())
            payload.put("hora_inicial", fechaActual)
            payload.put("hora_final", fechaActual)

            val fotosArray = JSONArray()
            val fotoObj = JSONObject()
            fotoObj.put("id", "foto-ind-$numeroRm")
            fotoObj.put("tipo", "Evidencia Trampa/Pozo")
            fotoObj.put("fecha_hora", fechaActual)
            fotoObj.put("lat", latitudActual.toDoubleOrNull() ?: 0.0)
            fotoObj.put("lon", longitudActual.toDoubleOrNull() ?: 0.0)
            fotoObj.put("base64_data", uriToBase64(uriFotoIndustrial!!, false))
            fotosArray.put(fotoObj)
            payload.put("fotos", fotosArray)

            val firmaObj = JSONObject()
            firmaObj.put("rol", "cliente")
            firmaObj.put("nombre", nombreRecibe)
            firmaObj.put("cedula", cedulaRecibe)
            firmaObj.put("cargo", "Recibe en Sitio")
            firmaObj.put("fecha_hora", fechaActual)
            if (uriFirma != null) {
                firmaObj.put("base64_data", uriToBase64(uriFirma, true))
            } else {
                firmaObj.put("sin_firma_motivo", motivoSinFirma)
            }
            payload.put("firmas", JSONArray().apply { put(firmaObj) })

            val payloadStr = payload.toString()

            limpiarArchivosTemporalesLocales()

            OfflineSyncManager.enviarOEncolarRemision(this, numeroRm, payloadStr) { enviadaAlServidor ->
                if (enviadaAlServidor) {
                    Toast.makeText(this, "✅ Servicio industrial cerrado y enviado", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        this,
                        "📦 Sin señal: Guardado en el teléfono. Se enviará solo al recuperar internet.",
                        Toast.LENGTH_LONG
                    ).show()
                }
                finish()
            }
        } catch (e: Exception) {
            findViewById<Button>(R.id.btnGuardarInd).isEnabled = true
            Toast.makeText(this, "Error preparando datos: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}