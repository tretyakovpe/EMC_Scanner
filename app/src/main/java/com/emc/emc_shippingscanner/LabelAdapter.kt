package com.emc.emc_shippingscanner

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class LabelAdapter(
    private val labels: List<String>,
    private val scannedLabels: List<String>
) : RecyclerView.Adapter<LabelAdapter.ViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_label, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(labels[position], scannedLabels.contains(labels[position]))
    }

    override fun getItemCount() = labels.size

    class ViewHolder(view: android.view.View) : RecyclerView.ViewHolder(view) {
        private val tvLabelNumber: TextView = view.findViewById(R.id.tvLabelNumber)
        private val ivStatus: ImageView = view.findViewById(R.id.ivStatus)

        fun bind(labelNumber: String, isScanned: Boolean) {
            tvLabelNumber.text = labelNumber
            ivStatus.visibility = if (isScanned) android.view.View.VISIBLE else android.view.View.INVISIBLE
        }
    }
}