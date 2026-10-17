package com.example.bamocolapp2.adapter

import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.bamocolapp2.DetalleRemisionActivity
import com.example.bamocolapp2.R
import com.example.bamocolapp2.api.Remision // Aseguramos usar el modelo correcto

class RemisionAdapter(
    private var remisiones: List<Remision> // Cambio clave: ahora recibe List<Remision>
) : RecyclerView.Adapter<RemisionAdapter.RemisionViewHolder>() {

    class RemisionViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvNumeroRm: TextView = view.findViewById(R.id.tvNumeroRm)
        val tvClienteSitio: TextView = view.findViewById(R.id.tvClienteSitio)
        val tvEstado: TextView = view.findViewById(R.id.tvEstado)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RemisionViewHolder {
        val layoutInflater = LayoutInflater.from(parent.context)
        val view = layoutInflater.inflate(R.layout.item_remision, parent, false)
        return RemisionViewHolder(view)
    }

    override fun onBindViewHolder(holder: RemisionViewHolder, position: Int) {
        val remision = remisiones[position]

        holder.tvNumeroRm.text = remision.id
        holder.tvClienteSitio.text = "${remision.cliente}\n${remision.sitio}"
        holder.tvEstado.text = remision.estado

        // Al hacer clic en la tarjeta
        holder.itemView.setOnClickListener {
            val context = it.context
            val intent = Intent(context, DetalleRemisionActivity::class.java)

            // Enviamos los datos vitales a la pantalla de detalle
            intent.putExtra("NUMERO_RM", remision.id)
            intent.putExtra("CLIENTE", remision.cliente)
            intent.putExtra("DIRECCION", remision.direccion)
            intent.putExtra("SITIO", remision.sitio)
            intent.putExtra("TELEFONO", remision.telefono)
            intent.putExtra("CANTIDAD", remision.cantidad)

            context.startActivity(intent)
        }
    }

    override fun getItemCount(): Int = remisiones.size

    // Función por si necesitamos actualizar los datos de golpe
    fun actualizarDatos(nuevasRemisiones: List<Remision>) {
        remisiones = nuevasRemisiones
        notifyDataSetChanged()
    }
}