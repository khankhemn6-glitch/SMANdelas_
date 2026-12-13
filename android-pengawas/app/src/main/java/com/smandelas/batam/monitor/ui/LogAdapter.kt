package com.smandelas.batam.monitor.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.smandelas.batam.monitor.R
import com.smandelas.batam.monitor.data.ViolationLogItem

class LogAdapter : RecyclerView.Adapter<LogAdapter.ViewHolder>() {

    private val items = ArrayList<ViolationLogItem>()

    fun submitList(newItems: List<ViolationLogItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_violation_log, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val tvStudent: TextView = view.findViewById(R.id.tvLogStudent)
        private val tvDetail: TextView = view.findViewById(R.id.tvLogDetail)
        private val tvBadge: TextView = view.findViewById(R.id.tvLogBadge)
        private val tvTime: TextView = view.findViewById(R.id.tvLogTime)

        fun bind(item: ViolationLogItem) {
            val ctx = itemView.context
            val who = item.studentName.ifBlank { item.nisn }
            val rombel = if (item.rombel.isNotBlank()) " (${item.rombel})" else ""
            tvStudent.text = "$who$rombel"
            tvDetail.text = item.detail.ifBlank { "-" }
            tvTime.text = item.createdAt

            val ev = item.eventType.uppercase()
            val (label, bgRes, textColor) = when (ev) {
                "LOCKED" -> Triple("Terkunci 3/3", R.drawable.bg_pill_danger, R.color.danger_ink)
                "WARNING" -> Triple("Peringatan", R.drawable.bg_pill_amber, R.color.warn_ink)
                "UNLOCKED_REMOTE", "UNLOCKED_BY_CODE" -> Triple("Dibuka", R.drawable.bg_pill_safe, R.color.safe_ink)
                else -> Triple("Info", R.drawable.bg_pill_blue, R.color.apple_blue)
            }
            tvBadge.text = label
            tvBadge.setBackgroundResource(bgRes)
            tvBadge.setTextColor(ContextCompat.getColor(ctx, textColor))
        }
    }
}
