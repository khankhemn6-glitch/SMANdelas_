package com.smandelas.batam.cbt.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.smandelas.batam.cbt.R
import com.smandelas.batam.cbt.data.ExamItem

class SubjectAdapter(
    private val onItemClick: (ExamItem) -> Unit
) : RecyclerView.Adapter<SubjectAdapter.SubjectViewHolder>() {

    private val items = ArrayList<ExamItem>()

    fun submitList(newItems: List<ExamItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SubjectViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_mapel, parent, false)
        return SubjectViewHolder(view)
    }

    override fun onBindViewHolder(holder: SubjectViewHolder, position: Int) {
        holder.bind(items[position], onItemClick)
    }

    override fun getItemCount(): Int = items.size

    class SubjectViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvMapel: TextView = itemView.findViewById(R.id.tvItemMapel)
        private val tvMeta: TextView = itemView.findViewById(R.id.tvItemMeta)

        fun bind(item: ExamItem, onItemClick: (ExamItem) -> Unit) {
            tvMapel.text = item.mapel
            tvMeta.text = "Kelas ${item.kelas} • ${item.displayDurationMinutes} menit"
            IosMotion.attachPressScale(itemView)
            itemView.setOnClickListener { onItemClick(item) }
        }
    }
}
