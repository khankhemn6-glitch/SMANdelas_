package com.smandelas.batam.cbt.ui

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.smandelas.batam.cbt.R
import com.smandelas.batam.cbt.data.ExamHubClient
import com.smandelas.batam.cbt.data.ExamItem
import com.smandelas.batam.cbt.data.ExamLookupResult
import com.smandelas.batam.cbt.data.ExamRepository
import com.smandelas.batam.cbt.data.HubApiResult
import com.smandelas.batam.cbt.data.StudentSession
import com.smandelas.batam.cbt.data.StudentSessionPrefs
import com.smandelas.batam.cbt.data.TokenValidator
import com.smandelas.batam.cbt.security.DeviceIntegrityChecker
import com.smandelas.batam.cbt.security.SecuritySettingsNavigator
import java.util.concurrent.Executors

class TokenMapelActivity : AppCompatActivity() {

    private lateinit var tvHeaderBadge: TextView
    private lateinit var tvStudentAvatarInitial: TextView
    private lateinit var tvStudentProfileName: TextView
    private lateinit var tvStudentProfileMeta: TextView
    private lateinit var btnSwitchStudentAccount: TextView

    private lateinit var layoutViolationBanner: LinearLayout
    private lateinit var tvViolationDetail: TextView

    private lateinit var layoutAccountLockGate: View
    private lateinit var tvAccountLockDetail: TextView
    private lateinit var etLobbyUnlockCode: EditText
    private lateinit var btnVerifyLobbyUnlock: Button

    private lateinit var layoutSecurityCard: LinearLayout
    private lateinit var ivSecurityIcon: ImageView
    private lateinit var tvSecurityStatusTitle: TextView
    private lateinit var layoutSecurityIssuesContainer: LinearLayout
    private lateinit var btnRecheckSecurity: TextView

    private lateinit var layoutTokenSection: View
    private lateinit var etToken: EditText
    private lateinit var progressToken: ProgressBar
    private lateinit var btnSubmitToken: Button

    private lateinit var layoutMapelSection: LinearLayout
    private lateinit var btnBackToToken: TextView
    private lateinit var rvMapel: RecyclerView
    private lateinit var subjectAdapter: SubjectAdapter

    private lateinit var studentSession: StudentSession
    private lateinit var serverUrl: String
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var allSecurityChecksPassed = false
    private var isTopResumed = true
    private var isAccountLocked = false
    private var isLaunchingExam = false
    private var isSessionPolling = false

    private val sessionPollRunnable = object : Runnable {
        override fun run() {
            if (!isSessionPolling || isLaunchingExam || isFinishing || isDestroyed || executor.isShutdown) return
            executor.execute {
                val res = ExamHubClient.pollStatus(serverUrl, studentSession.sessionToken)
                mainHandler.post {
                    if (isFinishing || isDestroyed || !isSessionPolling || isLaunchingExam) return@post
                    if (res is HubApiResult.Err && res.httpCode == 401) {
                        handleForcedSessionReset()
                        return@post
                    }
                    if (res is HubApiResult.Ok) {
                        val remoteStatus = res.value.status
                        if (remoteStatus == "NOT_JOINED") {
                            handleForcedSessionReset()
                            return@post
                        }
                        if (remoteStatus == "LOCKED" && !isAccountLocked) {
                            StudentSessionPrefs.updateLockState(
                                this@TokenMapelActivity,
                                "LOCKED",
                                res.value.lockReason,
                                res.value.lockTime
                            )
                            studentSession = studentSession.copy(
                                status = "LOCKED",
                                lockReason = res.value.lockReason,
                                lockTime = res.value.lockTime
                            )
                            updateLockGateUi()
                        } else if (remoteStatus != "LOCKED" && isAccountLocked) {
                            StudentSessionPrefs.updateLockState(this@TokenMapelActivity, "LOBBY", "", "")
                            studentSession = studentSession.copy(status = "LOBBY", lockReason = "", lockTime = "")
                            layoutViolationBanner.visibility = View.GONE
                            Toast.makeText(this@TokenMapelActivity, "Pengawas telah membuka kunci akun Anda", Toast.LENGTH_LONG).show()
                            updateLockGateUi()
                        }
                    }
                    if (isSessionPolling && !isLaunchingExam) {
                        mainHandler.postDelayed(this, 4_000L)
                    }
                }
            }
        }
    }

    private fun handleForcedSessionReset(
        message: String = "Sesi Anda telah direset oleh pengawas. Silakan login kembali."
    ) {
        if (isFinishing || isDestroyed) return
        isSessionPolling = false
        isLaunchingExam = true
        mainHandler.removeCallbacks(sessionPollRunnable)
        StudentSessionPrefs.clearSession(this)
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        val intent = Intent(this, StudentLoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    private val examLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isLaunchingExam = false
        val data = result.data
        val violationReason = data?.getStringExtra(ExamWebViewActivity.EXTRA_VIOLATION_REASON)
        val violationTime = data?.getStringExtra(ExamWebViewActivity.EXTRA_VIOLATION_TIME)
        val finishedOk = data?.getBooleanExtra(ExamWebViewActivity.EXTRA_FINISHED_OK, false) == true

        if (!violationReason.isNullOrBlank()) {
            tvViolationDetail.text = "Alasan: $violationReason\nWaktu: ${violationTime ?: "-"}\n\nLaporan pelanggaran sudah dikirim ke Dashboard Pengawas."
            IosMotion.revealPanel(layoutViolationBanner)
            StudentSessionPrefs.updateLockState(this, "LOCKED", violationReason, violationTime ?: "")
            studentSession = studentSession.copy(status = "LOCKED", lockReason = violationReason, lockTime = violationTime ?: "")
        } else if (finishedOk) {
            layoutViolationBanner.visibility = View.GONE
            StudentSessionPrefs.updateLockState(this, "FINISHED", "", "")
            studentSession = studentSession.copy(status = "FINISHED", lockReason = "", lockTime = "")
            Toast.makeText(this, "Ujian selesai", Toast.LENGTH_LONG).show()
            showTokenSection()
        }
        updateLockGateUi()
        refreshSecurityChecks()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.setHideOverlayWindows(true)
        }
        super.onCreate(savedInstanceState)

        val saved = StudentSessionPrefs.getSession(this)
        if (saved == null) {
            startActivity(Intent(this, StudentLoginActivity::class.java))
            finish()
            return
        }
        studentSession = saved
        serverUrl = StudentSessionPrefs.getServerUrl(this)

        setContentView(R.layout.activity_token_mapel)
        val root = findViewById<View>(R.id.rootTokenMapel)
        val topBar = findViewById<View>(R.id.layoutTokenTopBar)
        val tL = topBar.paddingLeft
        val tT = topBar.paddingTop
        val tR = topBar.paddingRight
        val tB = topBar.paddingBottom
        val rB = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            topBar.setPadding(tL + bars.left, tT + bars.top, tR + bars.right, tB)
            v.setPadding(bars.left, 0, bars.right, rB + maxOf(bars.bottom, ime.bottom))
            insets
        }

        bindViews()
        setupListeners()
        IosMotion.attachPressScale(btnSubmitToken, btnVerifyLobbyUnlock)
        IosMotion.animateEntrance(findViewById(R.id.layoutStudentProfileCard), layoutSecurityCard, layoutTokenSection)
        updateLockGateUi()
        refreshSecurityChecks()
    }

    override fun onResume() {
        super.onResume()
        isLaunchingExam = false
        refreshSecurityChecks()
        reportLobbyToHub()
        isSessionPolling = true
        mainHandler.removeCallbacks(sessionPollRunnable)
        mainHandler.postDelayed(sessionPollRunnable, 4_000L)
    }

    override fun onPause() {
        isSessionPolling = false
        mainHandler.removeCallbacks(sessionPollRunnable)
        super.onPause()
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        isTopResumed = isTopResumedActivity
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun bindViews() {
        tvHeaderBadge = findViewById(R.id.tvHeaderBadge)
        tvStudentAvatarInitial = findViewById(R.id.tvStudentAvatarInitial)
        tvStudentProfileName = findViewById(R.id.tvStudentProfileName)
        tvStudentProfileMeta = findViewById(R.id.tvStudentProfileMeta)
        btnSwitchStudentAccount = findViewById(R.id.btnSwitchStudentAccount)

        layoutViolationBanner = findViewById(R.id.layoutViolationBanner)
        tvViolationDetail = findViewById(R.id.tvViolationDetail)

        layoutAccountLockGate = findViewById(R.id.layoutAccountLockGate)
        tvAccountLockDetail = findViewById(R.id.tvAccountLockDetail)
        etLobbyUnlockCode = findViewById(R.id.etLobbyUnlockCode)
        btnVerifyLobbyUnlock = findViewById(R.id.btnVerifyLobbyUnlock)

        layoutSecurityCard = findViewById(R.id.layoutSecurityCard)
        ivSecurityIcon = findViewById(R.id.ivSecurityIcon)
        tvSecurityStatusTitle = findViewById(R.id.tvSecurityStatusTitle)
        layoutSecurityIssuesContainer = findViewById(R.id.layoutSecurityIssuesContainer)
        btnRecheckSecurity = findViewById(R.id.btnRecheckSecurity)

        layoutTokenSection = findViewById(R.id.layoutTokenSection)
        etToken = findViewById(R.id.etToken)
        progressToken = findViewById(R.id.progressToken)
        btnSubmitToken = findViewById(R.id.btnSubmitToken)

        layoutMapelSection = findViewById(R.id.layoutMapelSection)
        btnBackToToken = findViewById(R.id.btnBackToToken)
        rvMapel = findViewById(R.id.rvMapel)

        tvStudentAvatarInitial.text = studentSession.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "S"
        tvStudentProfileName.text = studentSession.name
        tvStudentProfileMeta.text = "NISN ${studentSession.nisn} • ${studentSession.rombel} • ${studentSession.school}"

        subjectAdapter = SubjectAdapter { item -> confirmStartExam(item) }
        rvMapel.layoutManager = LinearLayoutManager(this)
        rvMapel.adapter = subjectAdapter
    }

    private fun setupListeners() {
        btnSwitchStudentAccount.setOnClickListener {
            if (isAccountLocked) {
                Toast.makeText(this, "Akun terkunci tidak bisa diganti sebelum dibuka pengawas.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val tokenToClear = studentSession.sessionToken
            val targetUrl = serverUrl
            Thread {
                ExamHubClient.reportStatus(targetUrl, tokenToClear, "NOT_JOINED")
            }.start()
            isSessionPolling = false
            mainHandler.removeCallbacks(sessionPollRunnable)
            StudentSessionPrefs.clearSession(this)
            startActivity(Intent(this, StudentLoginActivity::class.java))
            finish()
        }

        btnVerifyLobbyUnlock.setOnClickListener {
            val code = etLobbyUnlockCode.text?.toString()?.trim().orEmpty()
            if (code.length < 4) {
                Toast.makeText(this, "Masukkan kode 6 digit dari pengawas", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            btnVerifyLobbyUnlock.isEnabled = false
            executor.execute {
                val res = ExamHubClient.verifyUnlock(serverUrl, studentSession.sessionToken, code)
                mainHandler.post {
                    if (isFinishing || isDestroyed) return@post
                    btnVerifyLobbyUnlock.isEnabled = true
                    when (res) {
                        is HubApiResult.Err -> Toast.makeText(this, res.message, Toast.LENGTH_LONG).show()
                        is HubApiResult.Ok -> {
                            etLobbyUnlockCode.setText("")
                            StudentSessionPrefs.updateLockState(this, "LOBBY", "", "")
                            studentSession = studentSession.copy(status = "LOBBY", lockReason = "", lockTime = "")
                            layoutViolationBanner.visibility = View.GONE
                            updateLockGateUi()
                            reportLobbyToHub()
                            Toast.makeText(this, "Kunci dibuka! Silakan masukkan token ujian.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }

        btnRecheckSecurity.setOnClickListener { refreshSecurityChecks() }
        btnBackToToken.setOnClickListener { showTokenSection() }

        btnSubmitToken.setOnClickListener { submitToken() }
        etToken.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitToken()
                true
            } else {
                false
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (layoutMapelSection.visibility == View.VISIBLE && !isAccountLocked) {
                    showTokenSection()
                } else {
                    finish()
                }
            }
        })
    }

    private fun updateLockGateUi() {
        isAccountLocked = studentSession.status == "LOCKED"
        if (isAccountLocked) {
            IosMotion.revealPanel(layoutAccountLockGate)
            layoutTokenSection.visibility = View.GONE
            layoutMapelSection.visibility = View.GONE
            val reason = studentSession.lockReason.ifBlank { "Pelanggaran keamanan terdeteksi" }
            tvAccountLockDetail.text = "Alasan: $reason (${studentSession.lockTime.ifBlank { "-" }})\n\nMenghadap pengawas untuk kode 6 digit"
        } else {
            layoutAccountLockGate.visibility = View.GONE
            if (layoutMapelSection.visibility != View.VISIBLE) {
                layoutTokenSection.visibility = View.VISIBLE
            }
        }
    }

    private fun reportLobbyToHub() {
        if (isLaunchingExam || isFinishing || isDestroyed || executor.isShutdown) return
        executor.execute {
            val poll = ExamHubClient.pollStatus(serverUrl, studentSession.sessionToken)
            if (poll is HubApiResult.Err && poll.httpCode == 401) {
                mainHandler.post { handleForcedSessionReset() }
                return@execute
            }
            if (poll is HubApiResult.Ok) {
                val remoteStatus = poll.value.status
                if (remoteStatus == "NOT_JOINED") {
                    mainHandler.post { handleForcedSessionReset() }
                    return@execute
                }
                if (remoteStatus == "LOCKED") {
                    mainHandler.post {
                        if (isFinishing || isDestroyed) return@post
                        StudentSessionPrefs.updateLockState(
                            this,
                            "LOCKED",
                            poll.value.lockReason,
                            poll.value.lockTime
                        )
                        studentSession = studentSession.copy(
                            status = "LOCKED",
                            lockReason = poll.value.lockReason,
                            lockTime = poll.value.lockTime
                        )
                        updateLockGateUi()
                    }
                    return@execute
                }
                if (remoteStatus == "FINISHED" || studentSession.status == "FINISHED") {
                    mainHandler.post {
                        if (isFinishing || isDestroyed) return@post
                        StudentSessionPrefs.updateLockState(this, "FINISHED", "", "")
                        studentSession = studentSession.copy(status = "FINISHED", lockReason = "", lockTime = "")
                    }
                    return@execute
                }
            }
            if (!isLaunchingExam && studentSession.status != "FINISHED" && studentSession.status != "LOCKED") {
                val rep = ExamHubClient.reportStatus(serverUrl, studentSession.sessionToken, "LOBBY")
                if (rep is HubApiResult.Err && rep.httpCode == 401) {
                    mainHandler.post { handleForcedSessionReset() }
                }
            }
        }
    }

    private fun refreshSecurityChecks(): Boolean {
        val results = DeviceIntegrityChecker.runAllChecks(this)
        val failed = results.filter { it.isBlocking && !it.passed }
        allSecurityChecksPassed = failed.isEmpty()

        layoutSecurityIssuesContainer.removeAllViews()

        if (allSecurityChecksPassed) {
            layoutSecurityCard.setBackgroundResource(R.drawable.bg_badge_green)
            ivSecurityIcon.setImageResource(R.drawable.ic_shield_check)
            tvSecurityStatusTitle.setTextColor(ContextCompat.getColor(this, R.color.safe_ink))
            tvSecurityStatusTitle.text = "Perangkat siap ujian"
            layoutSecurityIssuesContainer.visibility = View.GONE

            tvHeaderBadge.setBackgroundResource(R.drawable.bg_pill_safe)
            tvHeaderBadge.setTextColor(ContextCompat.getColor(this, R.color.safe_ink))
            tvHeaderBadge.text = "Siap"
        } else {
            layoutSecurityCard.setBackgroundResource(R.drawable.bg_badge_red)
            ivSecurityIcon.setImageResource(R.drawable.ic_shield_alert)
            tvSecurityStatusTitle.setTextColor(ContextCompat.getColor(this, R.color.danger_ink))
            tvSecurityStatusTitle.text = "${failed.size} masalah perlu diperbaiki"
            layoutSecurityIssuesContainer.visibility = View.VISIBLE

            val inflater = layoutInflater
            for (item in failed) {
                val row = inflater.inflate(R.layout.item_security_issue, layoutSecurityIssuesContainer, false)
                row.findViewById<TextView>(R.id.tvIssueTitle).text = item.title
                row.findViewById<TextView>(R.id.tvIssueDetail).text = item.detail
                val btnFix = row.findViewById<TextView>(R.id.btnFixIssue)
                btnFix.text = "Atur →"
                btnFix.setOnClickListener {
                    SecuritySettingsNavigator.openSettingsForCheck(this, item.id)
                }
                layoutSecurityIssuesContainer.addView(row)
            }

            tvHeaderBadge.setBackgroundResource(R.drawable.bg_pill_danger)
            tvHeaderBadge.setTextColor(ContextCompat.getColor(this, R.color.danger_ink))
            tvHeaderBadge.text = "Perlu Cek"
        }

        btnSubmitToken.isEnabled = allSecurityChecksPassed
        return allSecurityChecksPassed
    }

    private fun submitToken() {
        if (isAccountLocked) {
            Toast.makeText(this, "Akun masih terkunci pengawas", Toast.LENGTH_SHORT).show()
            return
        }
        if (!refreshSecurityChecks()) {
            Toast.makeText(this, "Selesaikan masalah perangkat terlebih dahulu", Toast.LENGTH_LONG).show()
            return
        }
        val raw = etToken.text?.toString().orEmpty()
        if (raw.isBlank()) {
            Toast.makeText(this, "Token masih kosong", Toast.LENGTH_SHORT).show()
            return
        }
        val validToken = TokenValidator.validate(raw)
        if (validToken == null) {
            Toast.makeText(this, "Token hanya boleh berisi huruf, angka, '-' atau '_'", Toast.LENGTH_LONG).show()
            return
        }
        if (!isNetworkAvailable()) {
            Toast.makeText(this, "Tidak ada koneksi internet", Toast.LENGTH_SHORT).show()
            return
        }

        progressToken.visibility = View.VISIBLE
        btnSubmitToken.isEnabled = false
        etToken.isEnabled = false
        executor.execute {
            val result = ExamRepository.fetchByToken(validToken)
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                progressToken.visibility = View.GONE
                btnSubmitToken.isEnabled = allSecurityChecksPassed
                etToken.isEnabled = true
                when (result) {
                    is ExamLookupResult.Error -> Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
                    is ExamLookupResult.Success -> {
                        Toast.makeText(this, "Token Benar", Toast.LENGTH_SHORT).show()
                        subjectAdapter.submitList(result.items)
                        showMapelSection()
                    }
                }
            }
        }
    }

    private fun confirmStartExam(item: ExamItem) {
        if (isAccountLocked) {
            Toast.makeText(this, "Akun masih terkunci pengawas", Toast.LENGTH_SHORT).show()
            return
        }
        if (!refreshSecurityChecks()) {
            Toast.makeText(this, "Perangkat gagal pemeriksaan", Toast.LENGTH_LONG).show()
            return
        }

        val message = buildString {
            append("Peserta: ${studentSession.name} (${studentSession.rombel})\n")
            append("Ujian: ${item.mapel}\n")
            append("Durasi: ${item.displayDurationMinutes} menit\n\n")
            append("Setujui dialog Sematkan Aplikasi sebelum soal dimuat. Pelanggaran 1–2x tercatat ke pengawas; pelanggaran ke-3 membunyikan alarm dan mengunci ujian.")
        }

        IosMotion.showIosAlert(
            activity = this,
            title = "Mulai ujian",
            message = message,
            confirmText = "Mulai",
            cancelText = "Batal"
        ) { _, _ ->
            if (!refreshSecurityChecks()) {
                Toast.makeText(this, "Pemeriksaan perangkat gagal", Toast.LENGTH_SHORT).show()
                return@showIosAlert
            }
            if (!isTopResumed) {
                Toast.makeText(this, "Tutup semua jendela mengambang terlebih dahulu", Toast.LENGTH_LONG).show()
                return@showIosAlert
            }
            val intent = Intent(this, ExamWebViewActivity::class.java).apply {
                putExtra(ExamWebViewActivity.EXTRA_EXAM_URL, item.examUrl)
                putExtra(ExamWebViewActivity.EXTRA_MAPEL, item.mapel)
                putExtra(ExamWebViewActivity.EXTRA_KELAS, studentSession.rombel)
                putExtra(ExamWebViewActivity.EXTRA_DURATION_MS, item.durationMillis)
            }
            isLaunchingExam = true
            isSessionPolling = false
            mainHandler.removeCallbacks(sessionPollRunnable)
            examLauncher.launch(intent)
        }
    }

    private fun showTokenSection() {
        if (!isAccountLocked) {
            IosMotion.crossfadeSections(layoutMapelSection, layoutTokenSection)
        } else {
            layoutMapelSection.visibility = View.GONE
        }
    }

    private fun showMapelSection() {
        if (isAccountLocked) return
        IosMotion.crossfadeSections(layoutTokenSection, layoutMapelSection)
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
