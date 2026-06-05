package com.emc.emc_shippingscanner

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class ShipmentAdapter(
    private val onItemClick: (Shipment) -> Unit
) : RecyclerView.Adapter<ShipmentAdapter.ViewHolder>() {

    private var items = listOf<Shipment>()

    fun submitList(list: List<Shipment>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(android.R.layout.simple_list_item_2, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position], onItemClick)
    }

    override fun getItemCount() = items.size

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val text1: TextView = itemView.findViewById(android.R.id.text1)
        private val text2: TextView = itemView.findViewById(android.R.id.text2)

        fun bind(shipment: Shipment, onItemClick: (Shipment) -> Unit) {
            text1.text = shipment.number
            text2.text = "Прогресс: ${shipment.progress}% | Дата: ${shipment.date}"
            itemView.setOnClickListener { onItemClick(shipment) }
        }
    }
}