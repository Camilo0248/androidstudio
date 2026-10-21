package com.example.bamocolapp2

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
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

class DetalleRemisionActivity : AppCompatActivity() {

    private var latitudActual = "Buscando..."
    private var longitudActual = "Buscando..."

    private var cantidadBanos = 1
    private var numeroRm = "Desconocido"
    private var cliente = "Desconocido"
    private var sitioTrabajo = ""
    private var placaVehiculo = "LFL553"

    // Mapas de control fotográfico y de estado por cada baño
    private val fotosTomadasUris = mutableMapOf<String, Uri>()
    private val imageViewsMapa = mutableMapOf<String, ImageView>()
    private val botonesMapa = mutableMapOf<String, Button>()
    private val banoBloqueadoMapa = mutableMapOf<Int, CheckBox>()
    private val motivoBloqueoBanoMapa = mutableMapOf<Int, EditText>()

    private var uriFotoActual: Uri? = null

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
                    val bloqueado = banoBloqueadoMapa[banoActivo]?.isChecked == true
                    val etiqueta = if (bloqueado) {
                        "BAÑO $banoActivo - NO ASEADO (BLOQUEO)"
                    } else {
                        "BAÑO $banoActivo - ${tipoActivo.uppercase()}"
                    }
                    val fotoMarcada = agregarMarcaDeAgua(bitmapOriginal, etiqueta)

                    val outputStream = contentResolver.openOutputStream(uriFotoActual!!)
                    fotoMarcada.compress(Bitmap.CompressFormat.JPEG, 75, outputStream!!)
                    outputStream.close()

                    val llave = "${banoActivo}_${tipoActivo}"
                    fotosTomadasUris[llave] = uriFotoActual!!

                    runOnUiThread {
                        val ivObjetivo = imageViewsMapa[llave]
                        ivObjetivo?.setImageURI(null)
                        ivObjetivo?.setImageURI(uriFotoActual)
                        ivObjetivo?.visibility = ImageView.VISIBLE

                        val btnObjetivo = botonesMapa[llave]
                        if (bloqueado) {
                            btnObjetivo?.text = "✅ Evidencia Bloqueo Lista"
                        } else {
                            btnObjetivo?.text = if (tipoActivo == "antes") "✅ Antes Listo" else "✅ Después Listo"
                        }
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
        val etObservaciones = findViewById<EditText>(R.id.etObservaciones)
        val cbSinEncargado = findViewById<CheckBox>(R.id.cbSinEncargado)
        val llMotivoSinFirma = findViewById<LinearLayout>(R.id.llMotivoSinFirma)
        val etMotivoSinFirma = findViewById<EditText>(R.id.etMotivoSinFirma)
        val llSeccionFirmaCliente = findViewById<LinearLayout>(R.id.llSeccionFirmaCliente)
        val etNombreRecibe = findViewById<EditText>(R.id.etNombreRecibe)
        val etCedulaRecibe = findViewById<EditText>(R.id.etCedulaRecibe)
        val signaturePad = findViewById<SignaturePad>(R.id.signaturePad)
        val btnLimpiarFirma = findViewById<Button>(R.id.btnLimpiarFirma)
        val btnGuardar = findViewById<Button>(R.id.btnGuardar)

        signaturePad.isSaveEnabled = false

        cbSinEncargado.setOnCheckedChangeListener { _, sinEncargado ->
            if (sinEncargado) {
                llSeccionFirmaCliente.visibility = View.GONE
                llMotivoSinFirma.visibility = View.VISIBLE
                signaturePad.clear()
            } else {
                llSeccionFirmaCliente.visibility = View.VISIBLE
                llMotivoSinFirma.visibility = View.GONE
            }
        }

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
        tvCliente.text = "Cliente: $cliente\nTeléfono: $telefono\nDirección: $direccion\nUnidades programadas: $cantidadBanos"

        btnLimpiarFirma.setOnClickListener { signaturePad.clear() }

        for (i in 1..cantidadBanos) {
            dibujarSeccionBano(i, llContenedorDinamico)
        }

        repoblarFotosGuardadas()

        btnGuardar.setOnClickListener {
            var banosAseadosReal = 0
            val detallesNoAseados = mutableListOf<String>()

            // 1. Validar baño por baño según si fue aseado o si estaba bloqueado
            for (i in 1..cantidadBanos) {
                val estaBloqueado = banoBloqueadoMapa[i]?.isChecked == true
                if (estaBloqueado) {
                    val motivoBano = motivoBloqueoBanoMapa[i]?.text?.toString()?.trim() ?: ""
                    if (motivoBano.isEmpty()) {
                        Toast.makeText(this, "⚠️ Escriba por qué no se pudo asear el Baño #$i", Toast.LENGTH_LONG).show()
                        return@setOnClickListener
                    }
                    if (!fotosTomadasUris.containsKey("${i}_antes")) {
                        Toast.makeText(this, "📷 Tome la foto de evidencia del bloqueo en el Baño #$i", Toast.LENGTH_LONG).show()
                        return@setOnClickListener
                    }
                    detallesNoAseados.add("Baño #$i: $motivoBano")
                } else {
                    if (!fotosTomadasUris.containsKey("${i}_antes") || !fotosTomadasUris.containsKey("${i}_despues")) {
                        Toast.makeText(this, "⚠️ Faltan las fotos de Antes/Después del Baño #$i", Toast.LENGTH_LONG).show()
                        return@setOnClickListener
                    }
                    banosAseadosReal++
                }
            }

            // 2. Validar firma o cierre sin encargado
            val sinEncargado = cbSinEncargado.isChecked
            val nombreRecibe = etNombreRecibe.text.toString().trim()
            val cedulaRecibe = etCedulaRecibe.text.toString().trim()
            val motivoSinFirma = etMotivoSinFirma.text.toString().trim()
            val obsUsuario = etObservaciones.text.toString().trim()

            if (sinEncargado) {
                if (motivoSinFirma.isEmpty()) {
                    Toast.makeText(this, "Por favor escriba el motivo por el que no hay quién firme", Toast.LENGTH_SHORT).show()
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

            // Consolidar resumen de unidades aseadas vs bloqueadas
            val resumenUnidades = if (detallesNoAseados.isNotEmpty()) {
                "Aseados: $banosAseadosReal de $cantidadBanos | No aseados (${detallesNoAseados.joinToString("; ")})"
            } else {
                "Aseados: $cantidadBanos de $cantidadBanos"
            }

            val observacionesFinales = if (obsUsuario.isNotEmpty()) {
                "$resumenUnidades | Obs: $obsUsuario"
            } else {
                resumenUnidades
            }

            btnGuardar.isEnabled = false
            Toast.makeText(this, "Procesando remisión...", Toast.LENGTH_SHORT).show()
            val firmaUri = if (!sinEncargado) guardarFirmaTemporal(signaturePad.signatureBitmap) else null

            enviarDatosAlServidor(
                numeroRm = numeroRm,
                cliente = cliente,
                uriFirma = firmaUri,
                nombreRecibe = if (sinEncargado) "SIN ENCARGADO EN SITIO" else nombreRecibe,
                cedulaRecibe = if (sinEncargado) "N/A" else cedulaRecibe,
                motivoSinFirma = if (sinEncargado) motivoSinFirma else "",
                observaciones = observacionesFinales,
                banosAseadosReal = banosAseadosReal
            )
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
                    botonesMapa[llave]?.text = if (tipo == "antes") "✅ Antes Listo" else "✅ Después Listo"
                }
            }
        }
    }

    private fun limpiarArchivosTemporalesLocales() {
        try {
            val directorioFotos = File(cacheDir, "camera_images")
            if (directorioFotos.exists()) {
                directorioFotos.listFiles { f -> f.name.startsWith("foto_${numeroRm}_") }?.forEach { it.delete() }
            }
            val archivoFirma = File(File(cacheDir, "firmas"), "firma_${numeroRm}.png")
            if (archivoFirma.exists()) archivoFirma.delete()
        } catch (_: Exception) {}
    }

    private fun dibujarSeccionBano(numeroBano: Int, contenedorCentral: LinearLayout) {
        val contexto = this

        val tarjetaBano = LinearLayout(contexto).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 32, 36, 32)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 28) }
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 32f
                setStroke(3, Color.parseColor("#C5D6CB"))
            }
        }

        val titulo = TextView(contexto).apply {
            text = "🚽 SANITARIO PORTÁTIL #$numeroBano"
            textSize = 15f
            setTextColor(Color.parseColor("#0B5D2A"))
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, 12)
        }
        tarjetaBano.addView(titulo)

        // Casilla para reportar si este baño específico no se pudo limpiar
        val cbBloqueado = CheckBox(contexto).apply {
            text = "⚠️ No se pudo asear este baño (Bloqueado / Bajo llave)"
            setTextColor(Color.parseColor("#B45309"))
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 4, 0, 12)
        }
        tarjetaBano.addView(cbBloqueado)
        banoBloqueadoMapa[numeroBano] = cbBloqueado

        val etMotivoBano = EditText(contexto).apply {
            hint = "Motivo Baño #$numeroBano (Ej: Con candado / Sin acceso) *"
            setBackgroundColor(Color.parseColor("#FEF3C7"))
            setTextColor(Color.parseColor("#78350F"))
            setHintTextColor(Color.parseColor("#B45309"))
            textSize = 14f
            setPadding(28, 24, 28, 24)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 20) }
            visibility = View.GONE
        }
        tarjetaBano.addView(etMotivoBano)
        motivoBloqueoBanoMapa[numeroBano] = etMotivoBano

        val filaBotones = LinearLayout(contexto).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        fun crearBotonModerno(texto: String, colorHex: String): Button {
            return Button(contexto).apply {
                text = texto
                setTextColor(Color.WHITE)
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                isAllCaps = false
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(colorHex))
                    cornerRadius = 24f
                }
            }
        }

        val btnAntes = crearBotonModerno("📷 Foto Antes", "#0B5D2A").apply {
            layoutParams = LinearLayout.LayoutParams(0, 115, 1f).apply { setMargins(0, 0, 10, 0) }
            setOnClickListener { iniciarProcesoFoto(numeroBano, "antes") }
        }

        val btnDespues = crearBotonModerno("✨ Foto Después", "#58A618").apply {
            layoutParams = LinearLayout.LayoutParams(0, 115, 1f).apply { setMargins(10, 0, 0, 0) }
            setOnClickListener { iniciarProcesoFoto(numeroBano, "despues") }
        }

        filaBotones.addView(btnAntes)
        filaBotones.addView(btnDespues)
        tarjetaBano.addView(filaBotones)

        val filaImagenes = LinearLayout(contexto).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 16, 0, 0)
        }
        val ivAntes = ImageView(contexto).apply {
            layoutParams = LinearLayout.LayoutParams(0, 280, 1f).apply { setMargins(0, 0, 10, 0) }
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        val ivDespues = ImageView(contexto).apply {
            layoutParams = LinearLayout.LayoutParams(0, 280, 1f).apply { setMargins(10, 0, 0, 0) }
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        filaImagenes.addView(ivAntes)
        filaImagenes.addView(ivDespues)
        tarjetaBano.addView(filaImagenes)

        // Comportamiento dinámico al marcar/desmarcar "No se pudo asear este baño"
        cbBloqueado.setOnCheckedChangeListener { _, bloqueado ->
            if (bloqueado) {
                etMotivoBano.visibility = View.VISIBLE
                btnDespues.visibility = View.GONE
                ivDespues.visibility = View.GONE
                fotosTomadasUris.remove("${numeroBano}_despues")
                btnAntes.text = if (fotosTomadasUris.containsKey("${numeroBano}_antes")) {
                    "✅ Evidencia Bloqueo Lista"
                } else {
                    "📷 Foto Evidencia Bloqueo"
                }
                btnAntes.background = GradientDrawable().apply {
                    setColor(Color.parseColor("#B45309"))
                    cornerRadius = 24f
                }
            } else {
                etMotivoBano.visibility = View.GONE
                btnDespues.visibility = View.VISIBLE
                if (fotosTomadasUris.containsKey("${numeroBano}_despues")) {
                    ivDespues.visibility = View.VISIBLE
                }
                btnAntes.text = if (fotosTomadasUris.containsKey("${numeroBano}_antes")) {
                    "✅ Antes Listo"
                } else {
                    "📷 Foto Antes"
                }
                btnAntes.background = GradientDrawable().apply {
                    setColor(Color.parseColor("#0B5D2A"))
                    cornerRadius = 24f
                }
            }
        }

        contenedorCentral.addView(tarjetaBano)

        imageViewsMapa["${numeroBano}_antes"] = ivAntes
        imageViewsMapa["${numeroBano}_despues"] = ivDespues
        botonesMapa["${numeroBano}_antes"] = btnAntes
        botonesMapa["${numeroBano}_despues"] = btnDespues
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
            textSize = original.width * 0.036f
        }
        canvas.drawText(etiqueta, original.width * 0.45f, textY, paintEtiqueta)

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

    private fun enviarDatosAlServidor(
        numeroRm: String,
        cliente: String,
        uriFirma: Uri?,
        nombreRecibe: String,
        cedulaRecibe: String,
        motivoSinFirma: String,
        observaciones: String,
        banosAseadosReal: Int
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
            payload.put("linea_servicio", "Aseo Sanitario")
            payload.put("observaciones", observaciones)
            payload.put("unidades_ejecutadas", banosAseadosReal)
            payload.put("estado", "Cerrada")

            val fechaActual = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault()).format(Date())
            payload.put("hora_inicial", fechaActual)
            payload.put("hora_final", fechaActual)

            val fotosArray = JSONArray()
            for ((llave, uriFoto) in fotosTomadasUris) {
                val partes = llave.split("_")
                val numBano = partes[0].toIntOrNull() ?: 1
                val tipo = partes[1]
                val bloqueado = banoBloqueadoMapa[numBano]?.isChecked == true

                val etiquetaFoto = if (bloqueado) {
                    val mot = motivoBloqueoBanoMapa[numBano]?.text?.toString()?.trim() ?: "Bloqueado"
                    "Baño $numBano (NO ASEADO: $mot)"
                } else {
                    "Baño $numBano ($tipo)"
                }

                val fotoObj = JSONObject()
                fotoObj.put("id", "foto-$llave")
                fotoObj.put("tipo", etiquetaFoto)
                fotoObj.put("bano_numero", numBano.toString())
                fotoObj.put("fecha_hora", fechaActual)
                fotoObj.put("lat", latitudActual.toDoubleOrNull() ?: 0.0)
                fotoObj.put("lon", longitudActual.toDoubleOrNull() ?: 0.0)
                fotoObj.put("base64_data", uriToBase64(uriFoto, false))
                fotosArray.put(fotoObj)
            }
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
                    Toast.makeText(this, "✅ Remisión cerrada y enviada con éxito", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        this,
                        "📦 Sin señal: Guardada en el teléfono. Se enviará sola al recuperar internet.",
                        Toast.LENGTH_LONG
                    ).show()
                }
                finish()
            }
        } catch (e: Exception) {
            findViewById<Button>(R.id.btnGuardar).isEnabled = true
            Toast.makeText(this, "Error preparando remisión: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}