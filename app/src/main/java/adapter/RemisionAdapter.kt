package com.example.bamocolapp2.adapter

import android.content.Intent
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.bamocolapp2.AseoIndustrialActivity
import com.example.bamocolapp2.DetalleRemisionActivity
import com.example.bamocolapp2.R
import com.example.bamocolapp2.api.Remision

class RemisionAdapter(
    private var remisiones: List<Remision>
) : RecyclerView.Adapter<RemisionAdapter.RemisionViewHolder>() {

    class RemisionViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvNumeroRm: TextView = view.findViewById(R.id.tvNumeroRm)
        val tvClienteSitio: TextView = view.findViewById(R.id.tvClienteSitio)
        val tvEstado: TextView = view.findViewById(R.id.tvEstado)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RemisionViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_remision, parent, false)
        return RemisionViewHolder(view)
    }

    override fun onBindViewHolder(holder: RemisionViewHolder, position: Int) {
        val ruta = remisiones[position]

        // 1. PINTAR LOS DATOS EN LA TARJETA (Esto te faltaba y salían en blanco/default)
        holder.tvNumeroRm.text = "${ruta.numero_rm} · ${ruta.linea_servicio}"

        val detalleUbicacion = if (ruta.sitio.isNotEmpty()) "${ruta.sitio} - ${ruta.direccion}" else ruta.direccion
        holder.tvClienteSitio.text = "${ruta.cliente}\n📍 $detalleUbicacion\n📞 ${ruta.telefono}"

        holder.tvEstado.text = if (ruta.linea_servicio.equals("Aseo Industrial", ignoreCase = true)) {
            "${ruta.estado} (Industrial)"
        } else {
            "${ruta.estado} (${ruta.cantidad} Baños)"
        }

        // Diferenciación visual rápida para el operario
        if (ruta.linea_servicio.equals("Aseo Industrial", ignoreCase = true)) {
            holder.tvEstado.setTextColor(Color.parseColor("#4F46E5")) // Azul/Índigo para Industrial
        } else {
            holder.tvEstado.setTextColor(Color.parseColor("#D97706")) // Ámbar para Sanitario
        }

        // 2. NAVEGACIÓN BIFURCADA SEGÚN LÍNEA DE SERVICIO
        holder.itemView.setOnClickListener {
            val context = holder.itemView.context
            val esIndustrial = ruta.linea_servicio.trim().equals("Aseo Industrial", ignoreCase = true)

            val intent = if (esIndustrial) {
                Intent(context, AseoIndustrialActivity::class.java)
            } else {
                Intent(context, DetalleRemisionActivity::class.java)
            }

            intent.putExtra("NUMERO_RM", ruta.numero_rm)
            intent.putExtra("CLIENTE", ruta.cliente)
            intent.putExtra("SITIO", ruta.sitio)
            intent.putExtra("DIRECCION", ruta.direccion)
            intent.putExtra("TELEFONO", ruta.telefono)
            intent.putExtra("CANTIDAD", ruta.cantidad)
            intent.putExtra("PLACA", ruta.vehiculo_placa)
            intent.putExtra("LINEA_SERVICIO", ruta.linea_servicio)

            context.startActivity(intent)
        }
    }

    override fun getItemCount(): Int = remisiones.size

    fun actualizarDatos(nuevasRemisiones: List<Remision>) {
        remisiones = nuevasRemisiones
        notifyDataSetChanged()
    }
}