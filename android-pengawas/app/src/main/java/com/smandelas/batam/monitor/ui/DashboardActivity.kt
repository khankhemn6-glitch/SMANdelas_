package com.smandelas.batam.monitor.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.smandelas.batam.monitor.R
import com.smandelas.batam.monitor.data.ApiResult
import com.smandelas.batam.monitor.data.DashboardData
import com.smandelas.batam.monitor.data.HubClient
import com.smandelas.batam.monitor.data.StudentStatusItem
import com.smandelas.batam.monitor.data.TeacherPrefs
import com.smandelas.batam.monitor.data.TeacherSession
import com.smandelas.batam.monitor.data.TokenItem
import java.util.Locale
import java.util.concurrent.Executors

class DashboardActivity : AppCompatActivity() {

    private lateinit var prefs: TeacherPrefs
    private lateinit var session: TeacherSession
    private lateinit var serverUrl: String

    private lateinit var tvTeacherSubtitle: TextView
    private lateinit var tabSiswa: TextView
    private lateinit var tabToken: TextView
    private lateinit var tabLogs: TextView
    private lateinit var panelStudents: LinearLayout
    private lateinit var panelTokens: LinearLayout
    private lateinit var panelLogs: LinearLayout

    private lateinit var tvKpiTotal: TextView
    private lateinit var tvKpiWorking: TextView
    private lateinit var tvKpiWarned: TextView
    private lateinit var tvKpiLocked: TextView
    private lateinit var tvKpiDone: TextView
    private lateinit var tvActiveFilter: TextView
    private lateinit var etSearchStudent: EditText
    private lateinit var layoutRombelChips: LinearLayout
    private lateinit var rvStudents: RecyclerView
    private lateinit var tvEmptyStudents: TextView

    private lateinit var etSearchToken: EditText
    private lateinit var btnSyncSheet: Button
    private lateinit var rvTokens: RecyclerView

    private lateinit var rvLogs: RecyclerView
    private lateinit var tvEmptyLogs: TextView

    private lateinit var studentAdapter: StudentAdapter
    private lateinit var tokenAdapter: TokenAdapter
    private lateinit var logAdapter: LogAdapter

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var selectedRombel = "ALL"
    private var selectedStatus = "ALL"
    private var activeTab = "SISWA"
    private var allTokens: List<TokenItem> = emptyList()
    private var lastRombelSignature = ""
    private var isResumed = false

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (isResumed) {
                fetchDashboard(silent = true)
                mainHandler.postDelayed(this, 8000L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = TeacherPrefs(this)
        val saved = prefs.getSavedSession()
        if (saved == null) {
            startActivity(Intent(this, TeacherLoginActivity::class.java))
            finish()
            return
        }
        session = saved
        serverUrl = prefs.serverUrl

        setContentView(R.layout.activity_dashboard)

        bindViews()
        setupListeners()
        updateTabVisuals()
        fetchDashboard(silent = false)
        fetchTokens(forceSync = false)
    }

    private fun bindViews() {
        tvTeacherSubtitle = findViewById(R.id.tvTeacherSubtitle)
        tabSiswa = findViewById(R.id.tabSiswa)
        tabToken = findViewById(R.id.tabToken)
        tabLogs = findViewById(R.id.tabLogs)
        panelStudents = findViewById(R.id.panelStudents)
        panelTokens = findViewById(R.id.panelTokens)
        panelLogs = findViewById(R.id.panelLogs)

        tvKpiTotal = findViewById(R.id.tvKpiTotal)
        tvKpiWorking = findViewById(R.id.tvKpiWorking)
        tvKpiWarned = findViewById(R.id.tvKpiWarned)
        tvKpiLocked = findViewById(R.id.tvKpiLocked)
        tvKpiDone = findViewById(R.id.tvKpiDone)
        tvActiveFilter = findViewById(R.id.tvActiveFilter)
        etSearchStudent = findViewById(R.id.etSearchStudent)
        layoutRombelChips = findViewById(R.id.layoutRombelChips)
        rvStudents = findViewById(R.id.rvStudents)
        tvEmptyStudents = findViewById(R.id.tvEmptyStudents)

        etSearchToken = findViewById(R.id.etSearchToken)
        btnSyncSheet = findViewById(R.id.btnSyncSheet)
        rvTokens = findViewById(R.id.rvTokens)

        rvLogs = findViewById(R.id.rvLogs)
        tvEmptyLogs = findViewById(R.id.tvEmptyLogs)

        tvTeacherSubtitle.text = session.displayName.ifBlank { session.username }

        studentAdapter = StudentAdapter(
            onClick = { student -> showStudentDialog(student) },
            onQuickUnlock = { student -> performQuickUnlock(student) }
        )
        rvStudents.layoutManager = LinearLayoutManager(this)
        rvStudents.adapter = studentAdapter

        tokenAdapter = TokenAdapter { item -> copyToken(item) }
        rvTokens.layoutManager = LinearLayoutManager(this)
        rvTokens.adapter = tokenAdapter

        logAdapter = LogAdapter()
        rvLogs.layoutManager = LinearLayoutManager(this)
        rvLogs.adapter = logAdapter
    }

    private fun setupListeners() {
        val btnRefresh = findViewById<View>(R.id.btnRefresh)
        val btnResetSession = findViewById<Button>(R.id.btnResetSession)
        val btnLogout = findViewById<Button>(R.id.btnLogout)

        IosMotion.attachPressScale(
            btnRefresh, btnResetSession, btnLogout, btnSyncSheet,
            findViewById(R.id.kpiTotalCard),
            findViewById(R.id.kpiWorkingCard),
            findViewById(R.id.kpiWarnedCard),
            findViewById(R.id.kpiLockedCard),
            findViewById(R.id.kpiDoneCard)
        )

        btnRefresh.setOnClickListener {
            when (activeTab) {
                "TOKEN" -> fetchTokens(forceSync = true)
                else -> fetchDashboard(silent = false)
            }
            Toast.makeText(this, "Data diperbarui", Toast.LENGTH_SHORT).show()
        }

        btnLogout.setOnClickListener {
            IosMotion.showIosAlert(
                activity = this,
                title = "Keluar dari portal pengawas",
                message = "Akhiri sesi pengawas SMAN 18 Batam di perangkat ini?",
                confirmText = "Keluar"
            ) { _, _ ->
                prefs.clearSession()
                startActivity(Intent(this, TeacherLoginActivity::class.java))
                finish()
            }
        }

        btnResetSession.setOnClickListener { confirmResetSession() }

        tabSiswa.setOnClickListener { switchTab("SISWA") }
        tabToken.setOnClickListener { switchTab("TOKEN") }
        tabLogs.setOnClickListener { switchTab("LOGS") }

        findViewById<View>(R.id.kpiTotalCard).setOnClickListener { setStatusFilter("ALL") }
        findViewById<View>(R.id.kpiWorkingCard).setOnClickListener { setStatusFilter("WORKING") }
        findViewById<View>(R.id.kpiWarnedCard).setOnClickListener { setStatusFilter("WARNED") }
        findViewById<View>(R.id.kpiLockedCard).setOnClickListener { setStatusFilter("LOCKED") }
        findViewById<View>(R.id.kpiDoneCard).setOnClickListener { setStatusFilter("FINISHED") }

        btnSyncSheet.setOnClickListener { fetchTokens(forceSync = true) }

        etSearchStudent.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                mainHandler.removeCallbacks(searchDebounce)
                mainHandler.postDelayed(searchDebounce, 280L)
            }
        })

        etSearchToken.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                filterTokensLocally()
            }
        })
    }

    private fun switchTab(target: String) {
        if (activeTab == target) return
        val outView = when (activeTab) {
            "TOKEN" -> panelTokens
            "LOGS" -> panelLogs
            else -> panelStudents
        }
        val inView = when (target) {
            "TOKEN" -> panelTokens
            "LOGS" -> panelLogs
            else -> panelStudents
        }
        activeTab = target
        updateTabVisuals()
        IosMotion.crossfadeSections(outView, inView)
        if (target == "TOKEN" && allTokens.isEmpty()) {
            fetchTokens(forceSync = false)
        }
    }

    private fun updateTabVisuals() {
        val activeInk = ContextCompat.getColor(this, R.color.ink_primary)
        val mutedInk = ContextCompat.getColor(this, R.color.ink_secondary)
        val map = listOf(tabSiswa to "SISWA", tabToken to "TOKEN", tabLogs to "LOGS")
        for ((tv, code) in map) {
            val active = code == activeTab
            tv.setBackgroundResource(if (active) R.drawable.bg_chip_unselected else android.R.color.transparent)
            tv.setTextColor(if (active) activeInk else mutedInk)
        }
    }

    private val searchDebounce = Runnable { fetchDashboard(silent = true) }

    private fun setStatusFilter(status: String) {
        selectedStatus = status
        updateFilterLabel()
        fetchDashboard(silent = false)
    }

    private fun updateFilterLabel() {
        val label = when (selectedStatus) {
            "LOCKED" -> "Terkunci 3/3"
            "WARNED" -> "Peringatan 1-2x"
            "WORKING" -> "Sedang ujian"
            "FINISHED" -> "Selesai"
            else -> "Semua"
        }
        val rbLabel = if (selectedRombel == "ALL") "Semua kelas" else selectedRombel
        tvActiveFilter.text = "$rbLabel • $label"
    }

    private fun fetchDashboard(silent: Boolean) {
        val query = etSearchStudent.text?.toString()?.trim().orEmpty()
        val apiStatus = if (selectedStatus == "WARNED") "WORKING" else selectedStatus
        executor.execute {
            val res = HubClient.fetchDashboard(serverUrl, session.teacherToken, selectedRombel, apiStatus, query)
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                when (res) {
                    is ApiResult.Ok -> renderDashboard(res.data)
                    is ApiResult.Err -> {
                        if (res.code == 401) {
                            prefs.clearSession()
                            startActivity(Intent(this, TeacherLoginActivity::class.java))
                            finish()
                        } else if (!silent) {
                            Toast.makeText(this, res.message, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    }

    private fun fetchTokens(forceSync: Boolean) {
        btnSyncSheet.isEnabled = false
        btnSyncSheet.text = "Memuat..."
        executor.execute {
            val res = HubClient.fetchTokens(serverUrl, session.teacherToken, forceSync)
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                btnSyncSheet.isEnabled = true
                btnSyncSheet.text = "Sinkron Sheet"
                when (res) {
                    is ApiResult.Ok -> {
                        allTokens = res.data
                        filterTokensLocally()
                    }
                    is ApiResult.Err -> {
                        Toast.makeText(this, res.message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun renderDashboard(data: DashboardData) {
        tvKpiTotal.text = data.summary.total.toString()
        tvKpiWorking.text = data.summary.working.toString()
        tvKpiWarned.text = data.summary.warned.toString()
        tvKpiLocked.text = data.summary.locked.toString()
        tvKpiDone.text = data.summary.finished.toString()

        val sig = data.availableRombels.joinToString(",") + "|" + selectedRombel
        if (sig != lastRombelSignature) {
            lastRombelSignature = sig
            rebuildRombelChips(data.availableRombels)
        }

        val displayStudents = if (selectedStatus == "WARNED") {
            data.students.filter { it.status == "WORKING" && it.warningCount > 0 }
        } else {
            data.students
        }

        studentAdapter.submitList(displayStudents)
        val emptyStudents = displayStudents.isEmpty()
        rvStudents.visibility = if (emptyStudents) View.GONE else View.VISIBLE
        tvEmptyStudents.visibility = if (emptyStudents) View.VISIBLE else View.GONE

        logAdapter.submitList(data.recentLogs)
        val emptyLogs = data.recentLogs.isEmpty()
        rvLogs.visibility = if (emptyLogs) View.GONE else View.VISIBLE
        tvEmptyLogs.visibility = if (emptyLogs) View.VISIBLE else View.GONE
    }

    private fun rebuildRombelChips(rombels: List<String>) {
        layoutRombelChips.removeAllViews()
        val list = listOf("ALL") + rombels
        val dp = resources.displayMetrics.density
        val fontMedium = ResourcesCompat.getFont(this, R.font.sf_medium)
        val primaryInk = ContextCompat.getColor(this, R.color.ink_primary)

        for (rb in list) {
            val tv = TextView(this).apply {
                text = if (rb == "ALL") "Semua rombel" else rb
                textSize = 12f
                typeface = fontMedium
                setPadding((14 * dp).toInt(), (7 * dp).toInt(), (14 * dp).toInt(), (7 * dp).toInt())
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.marginEnd = (8 * dp).toInt()
                layoutParams = lp
                setOnClickListener {
                    selectedRombel = rb
                    lastRombelSignature = ""
                    updateFilterLabel()
                    fetchDashboard(silent = false)
                }
            }
            val selected = rb == selectedRombel
            tv.setBackgroundResource(if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected)
            tv.setTextColor(if (selected) Color.WHITE else primaryInk)
            IosMotion.attachPressScale(tv)
            layoutRombelChips.addView(tv)
        }
    }

    private fun filterTokensLocally() {
        val q = etSearchToken.text?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
        val filtered = allTokens.filter { item ->
            q.isEmpty() ||
                item.mapel.lowercase(Locale.US).contains(q) ||
                item.hari.lowercase(Locale.US).contains(q) ||
                item.token.lowercase(Locale.US).contains(q)
        }
        tokenAdapter.submitList(filtered)
    }

    private fun copyToken(item: TokenItem) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("token", item.token))
        Toast.makeText(this, "Token ${item.token} (${item.mapel}) disalin", Toast.LENGTH_SHORT).show()
    }

    private fun performQuickUnlock(student: StudentStatusItem) {
        IosMotion.showIosAlert(
            activity = this,
            title = "Buka kunci ujian siswa",
            message = "Hentikan alarm dan buka kunci ujian milik ${student.name} (NISN ${student.nisn}) dari jarak jauh?",
            confirmText = "Buka kunci"
        ) { _, _ ->
            executor.execute {
                val res = HubClient.unlockStudent(serverUrl, session.teacherToken, student.nisn)
                mainHandler.post {
                    if (isFinishing || isDestroyed) return@post
                    if (res is ApiResult.Ok) {
                        Toast.makeText(this, "${student.name} dibuka kuncinya", Toast.LENGTH_SHORT).show()
                        fetchDashboard(silent = true)
                    } else if (res is ApiResult.Err) {
                        Toast.makeText(this, res.message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun confirmResetSession() {
        IosMotion.showIosAlert(
            activity = this,
            title = "Reset semua status siswa",
            message = "Seluruh status kunci, peringatan 1-3x, dan ikatan perangkat siswa akan dibersihkan ke kondisi awal.",
            confirmText = "Reset sesi"
        ) { _, _ ->
            executor.execute {
                val res = HubClient.resetAllSession(serverUrl, session.teacherToken)
                mainHandler.post {
                    if (isFinishing || isDestroyed) return@post
                    if (res is ApiResult.Ok) {
                        Toast.makeText(this, "Semua status siswa direset", Toast.LENGTH_SHORT).show()
                        fetchDashboard(silent = true)
                    } else if (res is ApiResult.Err) {
                        Toast.makeText(this, res.message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun showStudentDialog(student: StudentStatusItem) {
        val msg = buildString {
            append("NISN: ${student.nisn}\n")
            append("Kelas: ${student.rombel} (${student.school})\n")
            append("Status: ${student.status}\n")
            if (student.activeMapel.isNotBlank()) append("Mapel: ${student.activeMapel}\n")
            append("Peringatan: ${student.warningCount}x • Dibuka: ${student.unlockCount}x\n")
            if (student.lockReason.isNotBlank()) {
                val timePart = if (student.lockTime.isNotBlank()) " (${student.lockTime})" else ""
                append("\nCatatan$timePart: ${student.lockReason}\n")
            }
            if (student.status == "LOCKED") {
                append("Kode buka kunci: ${HubClient.formatUnlockCode(student.unlockCode)}")
            }
        }

        val actionLabel = when {
            student.status == "LOCKED" -> "Buka kunci"
            student.hasDevice -> "Reset perangkat"
            else -> "Tutup"
        }

        IosMotion.showIosAlert(
            activity = this,
            title = student.name,
            message = msg,
            confirmText = actionLabel,
            cancelText = if (actionLabel == "Tutup") null else "Tutup"
        ) { _, _ ->
            when {
                student.status == "LOCKED" -> {
                    executor.execute {
                        val res = HubClient.unlockStudent(serverUrl, session.teacherToken, student.nisn)
                        mainHandler.post {
                            if (isFinishing || isDestroyed) return@post
                            if (res is ApiResult.Ok) {
                                Toast.makeText(this, "${student.name} dibuka kuncinya", Toast.LENGTH_SHORT).show()
                                fetchDashboard(silent = true)
                            } else if (res is ApiResult.Err) {
                                Toast.makeText(this, res.message, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
                student.hasDevice -> {
                    executor.execute {
                        val res = HubClient.resetStudentDevice(serverUrl, session.teacherToken, student.nisn, true)
                        mainHandler.post {
                            if (isFinishing || isDestroyed) return@post
                            if (res is ApiResult.Ok) {
                                Toast.makeText(this, "Perangkat ${student.name} direset", Toast.LENGTH_SHORT).show()
                                fetchDashboard(silent = true)
                            } else if (res is ApiResult.Err) {
                                Toast.makeText(this, res.message, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isResumed = true
        updateFilterLabel()
        mainHandler.post(pollRunnable)
    }

    override fun onPause() {
        isResumed = false
        mainHandler.removeCallbacks(pollRunnable)
        super.onPause()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        super.onDestroy()
    }
}
