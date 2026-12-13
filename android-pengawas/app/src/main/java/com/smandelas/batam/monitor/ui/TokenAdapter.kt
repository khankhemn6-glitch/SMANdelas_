package com.smandelas.batam.monitor.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.smandelas.batam.monitor.R
import com.smandelas.batam.monitor.data.TokenItem

class TokenAdapter(
    private val onCopy: (TokenItem) -> Unit
) : RecyclerView.Adapter<TokenAdapter.ViewHolder>() {

    private val items = ArrayList<TokenItem>()

    fun submitList(newItems: List<TokenItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_token_mapel, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position], onCopy)
    }

    override fun getItemCount(): Int = items.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val tvMapel: TextView = view.findViewById(R.id.tvTokenMapel)
        private val tvMeta: TextView = view.findViewById(R.id.tvTokenMeta)
        private val tvCode: TextView = view.findViewById(R.id.tvTokenCode)
        private val btnCopy: Button = view.findViewById(R.id.btnCopyToken)

        fun bind(item: TokenItem, onCopy: (TokenItem) -> Unit) {
            tvMapel.text = item.mapel.ifBlank { "Ujian SMAN 18 Batam" }
            val linkStatus = if (item.hasLink) "Link siap" else "Link belum diisi"
            val hariText = item.hari.ifBlank { "Aktif" }
            val sesiText = item.sesi.ifBlank { "1" }
            tvMeta.text = "$hariText • Sesi $sesiText • ${item.durasiMenit} mnt • $linkStatus"
            tvCode.text = item.token
            IosMotion.attachPressScale(btnCopy)
            btnCopy.setOnClickListener { onCopy(item) }
        }
    }
}
