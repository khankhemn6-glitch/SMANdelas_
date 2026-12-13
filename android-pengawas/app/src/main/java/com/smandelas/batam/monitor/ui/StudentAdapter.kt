package com.smandelas.batam.monitor.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.smandelas.batam.monitor.R
import com.smandelas.batam.monitor.data.HubClient
import com.smandelas.batam.monitor.data.StudentStatusItem

class StudentAdapter(
    private val onClick: (StudentStatusItem) -> Unit,
    private val onQuickUnlock: (StudentStatusItem) -> Unit
) : RecyclerView.Adapter<StudentAdapter.ViewHolder>() {

    private val items = ArrayList<StudentStatusItem>()

    fun submitList(newItems: List<StudentStatusItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_student_status, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position], onClick, onQuickUnlock)
    }

    override fun getItemCount(): Int = items.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val tvName: TextView = view.findViewById(R.id.tvStudentName)
        private val tvMeta: TextView = view.findViewById(R.id.tvStudentMeta)
        private val tvBadge: TextView = view.findViewById(R.id.tvStatusBadge)
        private val tvMapel: TextView = view.findViewById(R.id.tvActiveMapel)
        private val layoutWarning: LinearLayout = view.findViewById(R.id.layoutWarningAlert)
        private val tvWarningTitle: TextView = view.findViewById(R.id.tvWarningTitle)
        private val tvWarningReason: TextView = view.findViewById(R.id.tvWarningReason)
        private val layoutLock: LinearLayout = view.findViewById(R.id.layoutLockAlert)
        private val tvLockReason: TextView = view.findViewById(R.id.tvLockReason)
        private val tvUnlockCode: TextView = view.findViewById(R.id.tvUnlockCode)
        private val btnQuickUnlock: Button = view.findViewById(R.id.btnQuickUnlock)

        fun bind(
            item: StudentStatusItem,
            onClick: (StudentStatusItem) -> Unit,
            onQuickUnlock: (StudentStatusItem) -> Unit
        ) {
            val ctx = itemView.context
            tvName.text = item.name.ifBlank { "Tanpa nama" }
            val seenStr = when {
                item.lastSeenSecAgo < 0 -> ""
                item.lastSeenSecAgo < 60 -> " • ${item.lastSeenSecAgo}d lalu"
                else -> " • ${item.lastSeenSecAgo / 60}m lalu"
            }
            tvMeta.text = "${item.rombel} • NISN ${item.nisn}$seenStr"

            val st = item.status.uppercase()
            val (label, bgRes, textColor) = when {
                st == "LOCKED" -> Triple("Terkunci 3/3", R.drawable.bg_pill_danger, R.color.danger_ink)
                st == "WORKING" && item.warningCount > 0 -> Triple("Peringatan ${item.warningCount}/3", R.drawable.bg_pill_amber, R.color.warn_ink)
                st == "WORKING" -> Triple("Sedang ujian", R.drawable.bg_pill_safe, R.color.safe_ink)
                st == "LOBBY" -> Triple("Di lobi", R.drawable.bg_pill_blue, R.color.apple_blue)
                st == "FINISHED" || st == "SUBMITTED" -> Triple("Selesai", R.drawable.bg_pill_blue, R.color.apple_blue)
                else -> Triple("Offline", R.drawable.bg_chip_unselected, R.color.ink_secondary)
            }
            tvBadge.text = label
            tvBadge.setBackgroundResource(bgRes)
            tvBadge.setTextColor(ContextCompat.getColor(ctx, textColor))

            if (item.activeMapel.isNotBlank()) {
                tvMapel.visibility = View.VISIBLE
                tvMapel.text = "Mapel: ${item.activeMapel}"
            } else {
                tvMapel.visibility = View.GONE
            }

            if (st == "WORKING" && item.warningCount > 0) {
                layoutWarning.visibility = View.VISIBLE
                tvWarningTitle.text = "Peringatan ${item.warningCount} dari 3 tercatat • tanpa alarm"
                tvWarningReason.text = item.lockReason.ifBlank { "Siswa terdeteksi keluar fokus layar" }
            } else {
                layoutWarning.visibility = View.GONE
            }

            if (st == "LOCKED") {
                layoutLock.visibility = View.VISIBLE
                val timePart = if (item.lockTime.isNotBlank()) " (${item.lockTime})" else ""
                tvLockReason.text = "Pelanggaran 3/3$timePart: ${item.lockReason.ifBlank { "Keamanan" }}"
                tvUnlockCode.text = HubClient.formatUnlockCode(item.unlockCode)
                IosMotion.attachPressScale(btnQuickUnlock)
                btnQuickUnlock.setOnClickListener { onQuickUnlock(item) }
            } else {
                layoutLock.visibility = View.GONE
                btnQuickUnlock.setOnClickListener(null)
            }

            IosMotion.attachPressScale(itemView)
            itemView.setOnClickListener { onClick(item) }
        }
    }
}
