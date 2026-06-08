package com.emc.emc_shippingscanner

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView

class MaterialAdapter(
    private val items: List<MaterialItem>,
    private val onItemClick: (MaterialItem) -> Unit
) : RecyclerView.Adapter<MaterialAdapter.ViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_material, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position], onItemClick)
    }

    override fun getItemCount() = items.size

    class ViewHolder(view: android.view.View) : RecyclerView.ViewHolder(view) {
        private val tvMaterialCode: TextView = view.findViewById(R.id.tvMaterialCode)
        private val tvProgress: TextView = view.findViewById(R.id.tvProgress)

        fun bind(item: MaterialItem, onItemClick: (MaterialItem) -> Unit) {
            tvMaterialCode.text = item.materialCode
            tvProgress.text = "${item.scannedBoxes} / ${item.boxes}"  // scannedBoxes и boxes

            itemView.setOnClickListener {
                onItemClick(item)
            }
        }
    }
}