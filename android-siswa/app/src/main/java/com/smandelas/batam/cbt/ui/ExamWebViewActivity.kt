package com.smandelas.batam.cbt.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.smandelas.batam.cbt.R
import com.smandelas.batam.cbt.data.ExamHubClient
import com.smandelas.batam.cbt.data.HubApiResult
import com.smandelas.batam.cbt.data.SheetConfig
import com.smandelas.batam.cbt.data.StudentSession
import com.smandelas.batam.cbt.data.StudentSessionPrefs
import com.smandelas.batam.cbt.security.AntiCheatAlarm
import com.smandelas.batam.cbt.security.ClipboardGuard
import com.smandelas.batam.cbt.security.DeviceIntegrityChecker
import com.smandelas.batam.cbt.security.SecureExamWebView
import com.smandelas.batam.cbt.security.SecuritySettingsNavigator
import com.smandelas.batam.cbt.security.UrlSecurityPolicy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class ExamWebViewActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_EXAM_URL = "extra_exam_url"
        const val EXTRA_MAPEL = "extra_mapel"
        const val EXTRA_KELAS = "extra_kelas"
        const val EXTRA_DURATION_MS = "extra_duration_ms"

        const val EXTRA_VIOLATION_REASON = "extra_violation_reason"
        const val EXTRA_VIOLATION_TIME = "extra_violation_time"
        const val EXTRA_FINISHED_OK = "extra_finished_ok"

        private const val PIN_POLL_INTERVAL_MS = 450L
        private const val WATCHDOG_INTERVAL_MS = 1200L
        private const val TIMER_TICK_MS = 500L
        private const val RESUME_GRACE_MS = 1800L
        private const val FOCUS_LOSS_DEBOUNCE_MS = 1800L
        private const val HEARTBEAT_INTERVAL_MS = 20_000L
        private const val SESSION_POLL_INTERVAL_MS = 4_000L
    }

    private lateinit var rootExamLayout: LinearLayout
    private lateinit var tvExamTitle: TextView
    private lateinit var tvExamTimer: TextView
    private lateinit var btnReloadExam: ImageButton
    private lateinit var btnExitExam: TextView
    private lateinit var progressWebLoad: ProgressBar
    private lateinit var webView: SecureExamWebView
    private lateinit var layoutPinGate: LinearLayout
    private lateinit var btnActivatePin: Button
    private lateinit var btnCancelPin: Button
    private lateinit var btnOpenPinSettings: TextView

    private lateinit var layoutWarningOverlay: View
    private lateinit var layoutWarningSheet: View
    private lateinit var tvWarningBadge: TextView
    private lateinit var ivWarningStatusIcon: ImageView
    private lateinit var tvWarningTitle: TextView
    private lateinit var tvWarningSpeech: TextView
    private lateinit var tvWarningReason: TextView
    private lateinit var etWarningUnlockCode: EditText
    private lateinit var btnAcknowledgeWarning: Button

    private var studentSession: StudentSession? = null
    private var serverUrl: String = StudentSessionPrefs.PRODUCTION_SERVER_URL
    private var currentMapelName: String = ""
    private val netExecutor = Executors.newSingleThreadExecutor()

    private var examEntryUrl: String = ""
    private var examDurationMs: Long = 0L
    private var examEndElapsedMs: Long = 0L

    private var hasConfirmedLockTask = false
    private var hasLoadedExamUrl = false
    private var isInternalDialogShowing = false
    private var isExitingIntentionally = false
    private var isWarningOverlayShowing = false
    private var isOverlaySupervisorLocked = false
    private var isTopResumed = true
    private var resumeGraceUntilMs = 0L
    private var violationTriggered = false
    private var isSessionResetHandled = false
    private var sessionWarningCount = 0

    private val handler = Handler(Looper.getMainLooper())
    private var displayManager: DisplayManager? = null

    private val heartbeatRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed || violationTriggered || isExitingIntentionally || isSessionResetHandled) return
            val ses = studentSession
            if (hasConfirmedLockTask && !isOverlaySupervisorLocked && ses != null && !netExecutor.isShutdown) {
                netExecutor.execute {
                    val res = ExamHubClient.reportStatus(serverUrl, ses.sessionToken, "WORKING", currentMapelName)
                    if (res is HubApiResult.Err) {
                        handler.post {
                            if (res.httpCode == 401) {
                                handleForcedSessionReset()
                            } else if (res.httpCode == 423 && !isOverlaySupervisorLocked && !violationTriggered && !isExitingIntentionally) {
                                StudentSessionPrefs.updateLockState(this@ExamWebViewActivity, "LOCKED", "Akun dikunci oleh pengawas", "")
                                showSecurityOverlay(
                                    reason = "Akun dikunci oleh server pengawas",
                                    warningNumber = maxOf(sessionWarningCount, AntiCheatAlarm.SUPERVISOR_LOCK_WARNING_THRESHOLD),
                                    requireSupervisorUnlock = true
                                )
                            }
                        }
                    }
                }
            }
            handler.postDelayed(this, HEARTBEAT_INTERVAL_MS)
        }
    }

    private val sessionPollRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed || violationTriggered || isExitingIntentionally || isSessionResetHandled) return
            val ses = studentSession
            if (ses == null || netExecutor.isShutdown) {
                handler.postDelayed(this, SESSION_POLL_INTERVAL_MS)
                return
            }
            netExecutor.execute {
                val res = ExamHubClient.pollStatus(serverUrl, ses.sessionToken)
                mainHandlerPostPoll(res)
            }
        }
    }

    private fun mainHandlerPostPoll(res: HubApiResult<com.smandelas.batam.cbt.data.PollStatus>) {
        handler.post {
            if (isFinishing || isDestroyed || violationTriggered || isExitingIntentionally || isSessionResetHandled) return@post
            if (res is HubApiResult.Err && res.httpCode == 401) {
                handleForcedSessionReset()
                return@post
            }
            if (res is HubApiResult.Ok) {
                if (res.value.status == "NOT_JOINED") {
                    handleForcedSessionReset()
                    return@post
                }
                if (isOverlaySupervisorLocked && (res.value.remoteUnlocked || res.value.status == "WORKING")) {
                    val activeViolation = DeviceIntegrityChecker.findActiveExamViolation(this)
                    if (activeViolation != null || !hasWindowFocus() || !isTopResumed) {
                        Toast.makeText(
                            this,
                            "Pengawas sudah membuka kunci, tutup jendela mengambang dulu!",
                            Toast.LENGTH_SHORT
                        ).show()
                        handler.postDelayed(sessionPollRunnable, SESSION_POLL_INTERVAL_MS)
                        return@post
                    }
                    Toast.makeText(this, "Pengawas membuka kunci ujian", Toast.LENGTH_SHORT).show()
                    unlockFromOverlay(resetWarningCycle = true)
                } else if (!isOverlaySupervisorLocked && res.value.status == "LOCKED") {
                    val reason = res.value.lockReason.ifBlank { "Akun dikunci pengawas" }
                    StudentSessionPrefs.updateLockState(this, "LOCKED", reason, res.value.lockTime)
                    showSecurityOverlay(
                        reason = reason,
                        warningNumber = maxOf(sessionWarningCount, AntiCheatAlarm.SUPERVISOR_LOCK_WARNING_THRESHOLD),
                        requireSupervisorUnlock = true
                    )
                }
            }
            handler.postDelayed(sessionPollRunnable, SESSION_POLL_INTERVAL_MS)
        }
    }

    private fun handleForcedSessionReset(
        message: String = "Sesi Anda telah direset oleh pengawas. Silakan login kembali."
    ) {
        if (isSessionResetHandled || isFinishing || isDestroyed) return
        isSessionResetHandled = true
        isExitingIntentionally = true
        handler.removeCallbacksAndMessages(null)
        AntiCheatAlarm.stopSecurityAlarm()
        webView.wipeAllData()
        ClipboardGuard.clearClipboard(this)
        safeStopLockTask()
        StudentSessionPrefs.clearSession(this)
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        val intent = Intent(this, StudentLoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    private val focusLossCheckRunnable = Runnable {
        if (isFinishing || isDestroyed || violationTriggered || isExitingIntentionally) return@Runnable
        if (!hasConfirmedLockTask || isInternalDialogShowing || isWarningOverlayShowing) return@Runnable
        if (SystemClock.elapsedRealtime() < resumeGraceUntilMs) return@Runnable
        if (!hasWindowFocus()) {
            handleSecurityIncident(
                "Panel sistem / asisten / jendela mengambang terbuka di atas layar ujian",
                severe = false
            )
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {
            if (hasConfirmedLockTask) {
                handleSecurityIncident(
                    "Layar eksternal / Screen Mirroring ditambahkan saat ujian",
                    severe = true
                )
            }
        }

        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {}
    }

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed || violationTriggered || isExitingIntentionally) return
            if (hasConfirmedLockTask) {
                val remainingMs = examEndElapsedMs - SystemClock.elapsedRealtime()
                if (remainingMs <= 0L) {
                    tvExamTimer.text = "00:00"
                    finishExamByTimeout()
                    return
                }
                updateTimerDisplay(remainingMs)
            }
            handler.postDelayed(this, TIMER_TICK_MS)
        }
    }

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed || violationTriggered || isExitingIntentionally) return

            val lockActive = DeviceIntegrityChecker.isLockTaskActive(this@ExamWebViewActivity)
            if (!hasConfirmedLockTask) {
                if (lockActive) {
                    onLockTaskConfirmed()
                }
                handler.postDelayed(this, PIN_POLL_INTERVAL_MS)
                return
            }

            if (isWarningOverlayShowing || SystemClock.elapsedRealtime() < resumeGraceUntilMs) {
                handler.postDelayed(this, WATCHDOG_INTERVAL_MS)
                return
            }

            if (DeviceIntegrityChecker.hasSecondaryOrVirtualDisplay(this@ExamWebViewActivity)) {
                handleSecurityIncident("Screen Mirroring / Cast / Virtual Display terdeteksi saat ujian", severe = true)
                return
            }
            if (DeviceIntegrityChecker.isVpnActive(this@ExamWebViewActivity)) {
                handleSecurityIncident("VPN / Proxy terdeteksi aktif saat ujian", severe = true)
                return
            }
            if (DeviceIntegrityChecker.isDebuggerOrTracerAttached(this@ExamWebViewActivity)) {
                handleSecurityIncident("Debugger atau proses inspeksi terdeteksi saat ujian", severe = true)
                return
            }

            if (!lockActive) {
                handleSecurityIncident("Kunci layar (Screen Pinning) dilepas saat ujian", severe = false)
                handler.postDelayed(this, WATCHDOG_INTERVAL_MS)
                return
            }

            if (!isTopResumed) {
                handleSecurityIncident(
                    "Jendela mengambang / aplikasi lain aktif di atas ujian",
                    severe = false
                )
                handler.postDelayed(this, WATCHDOG_INTERVAL_MS)
                return
            }

            val violation = DeviceIntegrityChecker.findActiveExamViolation(this@ExamWebViewActivity)
            if (violation != null) {
                handleSecurityIncident(violation, severe = false)
            }

            handler.postDelayed(this, WATCHDOG_INTERVAL_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.setHideOverlayWindows(true)
        }
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_exam_webview)

        val urlArg = intent.getStringExtra(EXTRA_EXAM_URL).orEmpty()
        if (!UrlSecurityPolicy.isValidExamEntryUrl(urlArg)) {
            Toast.makeText(this, "URL ujian tidak valid atau tidak menggunakan HTTPS", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        examEntryUrl = urlArg

        studentSession = StudentSessionPrefs.getSession(this)
        serverUrl = StudentSessionPrefs.getServerUrl(this)

        val mapel = intent.getStringExtra(EXTRA_MAPEL).orEmpty()
        currentMapelName = mapel
        val kelas = intent.getStringExtra(EXTRA_KELAS).orEmpty()
        examDurationMs = intent.getLongExtra(EXTRA_DURATION_MS, SheetConfig.computeDurationMillis(0))

        bindViews(mapel, kelas)
        configureWebView()
        setupControls()

        ClipboardGuard.clearClipboard(this)
        enforceImmersiveFullscreen()
        registerDisplayGuard()

        requestLockTask()
        if (DeviceIntegrityChecker.isLockTaskActive(this)) {
            onLockTaskConfirmed()
        } else {
            layoutPinGate.visibility = View.VISIBLE
            webView.visibility = View.INVISIBLE
        }

        handler.postDelayed(watchdogRunnable, PIN_POLL_INTERVAL_MS)
        handler.postDelayed(sessionPollRunnable, SESSION_POLL_INTERVAL_MS)
    }

    private fun bindViews(mapel: String, kelas: String) {
        rootExamLayout = findViewById(R.id.rootExamLayout)
        tvExamTitle = findViewById(R.id.tvExamTitle)
        tvExamTimer = findViewById(R.id.tvExamTimer)
        btnReloadExam = findViewById(R.id.btnReloadExam)
        btnExitExam = findViewById(R.id.btnExitExam)
        progressWebLoad = findViewById(R.id.progressWebLoad)
        webView = findViewById(R.id.secureWebView)
        layoutPinGate = findViewById(R.id.layoutPinGate)
        btnActivatePin = findViewById(R.id.btnActivatePin)
        btnCancelPin = findViewById(R.id.btnCancelPin)
        btnOpenPinSettings = findViewById(R.id.btnOpenPinSettings)

        layoutWarningOverlay = findViewById(R.id.layoutWarningOverlay)
        layoutWarningSheet = findViewById(R.id.layoutWarningSheet)
        tvWarningBadge = findViewById(R.id.tvWarningBadge)
        ivWarningStatusIcon = findViewById(R.id.ivWarningStatusIcon)
        tvWarningTitle = findViewById(R.id.tvWarningTitle)
        tvWarningSpeech = findViewById(R.id.tvWarningSpeech)
        tvWarningReason = findViewById(R.id.tvWarningReason)
        etWarningUnlockCode = findViewById(R.id.etWarningUnlockCode)
        btnAcknowledgeWarning = findViewById(R.id.btnAcknowledgeWarning)

        if (mapel.isNotBlank()) {
            tvExamTitle.text = if (kelas.isNotBlank() && kelas != "-") "$mapel ($kelas)" else mapel
        }
        updateTimerDisplay(examDurationMs)
    }

    private fun configureWebView() {
        webView.configureSecureSettings()
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress in 1..99) {
                    progressWebLoad.visibility = View.VISIBLE
                    progressWebLoad.progress = newProgress
                } else {
                    progressWebLoad.visibility = View.GONE
                }
            }
        }
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return handleUrlCheck(request?.url?.toString())
            }

            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                return handleUrlCheck(url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                webView.injectAntiCopyScript()
            }

            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                handler?.cancel()
                Toast.makeText(
                    this@ExamWebViewActivity,
                    "Koneksi diblokir: sertifikat SSL tidak tepercaya",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun setupControls() {
        IosMotion.attachPressScale(btnActivatePin, btnCancelPin, btnAcknowledgeWarning)
        btnActivatePin.setOnClickListener { requestLockTask() }

        btnCancelPin.setOnClickListener {
            if (!hasConfirmedLockTask) {
                isExitingIntentionally = true
                handler.removeCallbacksAndMessages(null)
                finish()
            }
        }

        btnOpenPinSettings.setOnClickListener {
            SecuritySettingsNavigator.openSettingsForCheck(this, SecuritySettingsNavigator.CHECK_SCREEN_PINNING)
        }

        btnReloadExam.setOnClickListener {
            if (hasConfirmedLockTask && hasLoadedExamUrl && !isWarningOverlayShowing) {
                webView.reload()
            }
        }

        btnExitExam.setOnClickListener {
            if (!hasConfirmedLockTask) {
                isExitingIntentionally = true
                handler.removeCallbacksAndMessages(null)
                finish()
            } else {
                showSafeExitDialog()
            }
        }

        btnAcknowledgeWarning.setOnClickListener {
            val activeViolation = DeviceIntegrityChecker.findActiveExamViolation(this)
            if (activeViolation != null) {
                Toast.makeText(this, "Selesaikan dulu: $activeViolation", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (!hasWindowFocus() || !isTopResumed) {
                Toast.makeText(this, "Tutup semua jendela mengambang terlebih dahulu", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }

            // Tier 1 (Warnings 1 & 2): student can acknowledge and continue without supervisor code
            if (!isOverlaySupervisorLocked) {
                unlockFromOverlay(resetWarningCycle = false)
                return@setOnClickListener
            }

            // Tier 2 (Warning 3 / Server lock): requires 6-digit supervisor unlock code
            val ses = studentSession
            if (ses == null) {
                unlockFromOverlay(resetWarningCycle = true)
                return@setOnClickListener
            }

            val code = etWarningUnlockCode.text?.toString()?.trim().orEmpty()
            if (code.length < 4) {
                Toast.makeText(this, "Masukkan 6 digit Kode Unlock dari pengawas", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            btnAcknowledgeWarning.isEnabled = false
            netExecutor.execute {
                val res = ExamHubClient.verifyUnlock(serverUrl, ses.sessionToken, code)
                handler.post {
                    if (isFinishing || isDestroyed) return@post
                    btnAcknowledgeWarning.isEnabled = true
                    when (res) {
                        is HubApiResult.Err -> Toast.makeText(this, res.message, Toast.LENGTH_LONG).show()
                        is HubApiResult.Ok -> unlockFromOverlay(resetWarningCycle = true)
                    }
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!hasConfirmedLockTask) {
                    isExitingIntentionally = true
                    handler.removeCallbacksAndMessages(null)
                    finish()
                } else {
                    showSafeExitDialog()
                }
            }
        })
    }

    private fun onLockTaskConfirmed() {
        if (hasConfirmedLockTask) return
        if (!isTopResumed) {
            triggerFinalReset("Jendela mengambang aktif di atas layar ujian")
            return
        }
        val preStartViolation = DeviceIntegrityChecker.findActiveExamViolation(this)
        if (preStartViolation != null) {
            triggerFinalReset(preStartViolation)
            return
        }

        hasConfirmedLockTask = true
        layoutPinGate.visibility = View.GONE
        if (!isWarningOverlayShowing) {
            webView.visibility = View.VISIBLE
        }
        val ses = studentSession
        if (ses != null && !netExecutor.isShutdown) {
            netExecutor.execute {
                val res = ExamHubClient.reportStatus(serverUrl, ses.sessionToken, "WORKING", currentMapelName)
                if (res is HubApiResult.Err && res.httpCode == 401) {
                    handler.post { handleForcedSessionReset() }
                }
            }
        }
        if (!hasLoadedExamUrl) {
            hasLoadedExamUrl = true
            examEndElapsedMs = SystemClock.elapsedRealtime() + examDurationMs
            webView.loadUrl(examEntryUrl)
            handler.post(timerRunnable)
            handler.postDelayed(heartbeatRunnable, HEARTBEAT_INTERVAL_MS)
        }
    }

    private fun handleUrlCheck(targetUrl: String?): Boolean {
        val allowed = UrlSecurityPolicy.isNavigationAllowed(targetUrl, examEntryUrl)
        if (!allowed) {
            Toast.makeText(
                this,
                "Akses URL di luar domain ujian diblokir demi keamanan",
                Toast.LENGTH_SHORT
            ).show()
            return true
        }
        return false
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val obscured = (ev.flags and MotionEvent.FLAG_WINDOW_IS_OBSCURED) != 0
        if (obscured) {
            if (hasConfirmedLockTask) {
                handleSecurityIncident(
                    "Layar ujian tertutup oleh jendela mengambang / overlay",
                    severe = false
                )
            } else {
                Toast.makeText(this, "Tutup semua aplikasi/bubble mengambang terlebih dahulu", Toast.LENGTH_SHORT).show()
            }
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val blockedKey = when (event.keyCode) {
            KeyEvent.KEYCODE_ASSIST,
            KeyEvent.KEYCODE_VOICE_ASSIST,
            KeyEvent.KEYCODE_SEARCH,
            KeyEvent.KEYCODE_APP_SWITCH,
            KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_CAMERA,
            KeyEvent.KEYCODE_SYSRQ,
            KeyEvent.KEYCODE_EXPLORER,
            KeyEvent.KEYCODE_SETTINGS -> true
            else -> false
        }
        val blockedCombo = event.isMetaPressed ||
            (event.isAltPressed && event.keyCode == KeyEvent.KEYCODE_TAB) ||
            (event.isCtrlPressed && (
                event.keyCode == KeyEvent.KEYCODE_C ||
                    event.keyCode == KeyEvent.KEYCODE_V ||
                    event.keyCode == KeyEvent.KEYCODE_X ||
                    event.keyCode == KeyEvent.KEYCODE_A
                ))

        if (blockedKey || blockedCombo) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun handleSecurityIncident(reason: String, severe: Boolean) {
        if (violationTriggered || isExitingIntentionally) return

        val ses = studentSession
        val nowTime = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())

        if (severe) {
            if (ses != null && !netExecutor.isShutdown) {
                StudentSessionPrefs.updateLockState(this, "LOCKED", reason, nowTime)
                netExecutor.execute {
                    ExamHubClient.reportStatus(serverUrl, ses.sessionToken, "LOCKED", currentMapelName, "Direset: $reason")
                }
            }
            triggerFinalReset(reason)
            return
        }

        if (isWarningOverlayShowing) return

        sessionWarningCount++
        val shouldLock = AntiCheatAlarm.shouldLockAndSoundAlarm(sessionWarningCount)

        if (shouldLock) {
            val lockReason = "Peringatan #$sessionWarningCount (ALARM): $reason"
            if (ses != null && !netExecutor.isShutdown) {
                StudentSessionPrefs.updateLockState(this, "LOCKED", lockReason, nowTime)
                netExecutor.execute {
                    ExamHubClient.reportStatus(serverUrl, ses.sessionToken, "LOCKED", currentMapelName, lockReason)
                }
            }
            showSecurityOverlay(
                reason = reason,
                warningNumber = sessionWarningCount,
                requireSupervisorUnlock = true
            )
        } else {
            // Warning 1 & 2: NO alarm, NO supervisor code, BUT still reported live to Dashboard Guru
            val warnReason = "Peringatan $sessionWarningCount/${AntiCheatAlarm.SUPERVISOR_LOCK_WARNING_THRESHOLD}: $reason"
            if (ses != null && !netExecutor.isShutdown) {
                netExecutor.execute {
                    ExamHubClient.reportStatus(serverUrl, ses.sessionToken, "WARNING", currentMapelName, warnReason)
                }
            }
            showSecurityOverlay(
                reason = reason,
                warningNumber = sessionWarningCount,
                requireSupervisorUnlock = false
            )
        }
    }

    private fun unlockFromOverlay(resetWarningCycle: Boolean) {
        handler.removeCallbacks(focusLossCheckRunnable)
        AntiCheatAlarm.stopSecurityAlarm()
        etWarningUnlockCode.setText("")
        isWarningOverlayShowing = false
        isOverlaySupervisorLocked = false
        if (resetWarningCycle) {
            sessionWarningCount = 0
        }

        StudentSessionPrefs.updateLockState(this, "WORKING", "", "")

        IosMotion.hideModalOverlay(layoutWarningOverlay, layoutWarningSheet) {
            if (isFinishing || isDestroyed) return@hideModalOverlay
            if (!DeviceIntegrityChecker.isLockTaskActive(this)) {
                hasConfirmedLockTask = false
                IosMotion.revealPanel(layoutPinGate)
                webView.visibility = View.INVISIBLE
                requestLockTask()
                return@hideModalOverlay
            }

            resumeGraceUntilMs = SystemClock.elapsedRealtime() + RESUME_GRACE_MS
            webView.visibility = View.VISIBLE
            enforceImmersiveFullscreen()
        }
    }

    private fun showSecurityOverlay(
        reason: String,
        warningNumber: Int,
        requireSupervisorUnlock: Boolean
    ) {
        isWarningOverlayShowing = true
        isOverlaySupervisorLocked = requireSupervisorUnlock
        webView.visibility = View.INVISIBLE
        etWarningUnlockCode.setText("")

        if (requireSupervisorUnlock) {
            tvWarningBadge.setBackgroundResource(R.drawable.bg_pill_danger)
            tvWarningBadge.setTextColor(ContextCompat.getColor(this, R.color.danger_ink))
            tvWarningBadge.text = "Ujian terkunci • Ke-$warningNumber"
            ivWarningStatusIcon.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.danger_solid))
            tvWarningTitle.text = "Alarm aktif dan ujian terkunci"
            tvWarningSpeech.text =
                "Pelanggaran ke-$warningNumber terdeteksi. Menghadap pengawas ruang untuk mendapatkan kode 6 digit."
            tvWarningReason.setTextColor(ContextCompat.getColor(this, R.color.danger_ink))
            tvWarningReason.text = "Terdeteksi: $reason"

            etWarningUnlockCode.visibility = View.VISIBLE
            btnAcknowledgeWarning.isEnabled = true
            btnAcknowledgeWarning.text = "Buka kunci ujian"
            btnAcknowledgeWarning.setBackgroundResource(R.drawable.bg_apple_gloss_btn_red)

            AntiCheatAlarm.soundSecurityAlarm(this)
        } else {
            tvWarningBadge.setBackgroundResource(R.drawable.bg_pill_amber)
            tvWarningBadge.setTextColor(ContextCompat.getColor(this, R.color.warn_ink))
            tvWarningBadge.text = "Peringatan $warningNumber dari ${AntiCheatAlarm.SUPERVISOR_LOCK_WARNING_THRESHOLD}"
            ivWarningStatusIcon.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.warn_solid))
            tvWarningTitle.text = "Aktivitas di luar layar terdeteksi"
            tvWarningSpeech.text =
                "Aktivitas ini dicatat ke pengawas. Pelanggaran ke-3 akan menyalakan alarm dan mengunci ujian."
            tvWarningReason.setTextColor(ContextCompat.getColor(this, R.color.warn_ink))
            tvWarningReason.text = "Terdeteksi: $reason"

            etWarningUnlockCode.visibility = View.GONE
            btnAcknowledgeWarning.isEnabled = true
            btnAcknowledgeWarning.text = "Tutup & lanjut"
            btnAcknowledgeWarning.setBackgroundResource(R.drawable.bg_apple_gloss_btn_amber)
        }
        IosMotion.showModalOverlay(layoutWarningOverlay, layoutWarningSheet)
    }

    private fun triggerFinalReset(reason: String) {
        if (violationTriggered || isExitingIntentionally) return
        violationTriggered = true

        handler.removeCallbacksAndMessages(null)
        AntiCheatAlarm.stopSecurityAlarm()
        AntiCheatAlarm.soundViolationAlarm(this)
        webView.wipeAllData()
        ClipboardGuard.clearClipboard(this)
        safeStopLockTask()

        val timeStamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val resultIntent = Intent().apply {
            putExtra(EXTRA_VIOLATION_REASON, reason)
            putExtra(EXTRA_VIOLATION_TIME, timeStamp)
        }
        setResult(Activity.RESULT_CANCELED, resultIntent)
        finish()
    }

    private fun showSafeExitDialog() {
        if (isInternalDialogShowing || violationTriggered || isExitingIntentionally) return
        isInternalDialogShowing = true

        IosMotion.showIosAlert(
            activity = this,
            title = "Akhiri ujian",
            message = "Ketik SELESAI di bawah ini jika seluruh soal sudah dikerjakan",
            confirmText = "Selesai",
            cancelText = "Batal",
            requireInputHint = "Ketik SELESAI",
            onDismiss = {
                isInternalDialogShowing = false
                enforceImmersiveFullscreen()
            }
        ) { typed, dismissNow ->
            if (typed.equals("SELESAI", ignoreCase = true)) {
                isExitingIntentionally = true
                dismissNow()
                completeExamCleanly()
            } else {
                Toast.makeText(this, "Ketik SELESAI dengan benar", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun completeExamCleanly() {
        handler.removeCallbacksAndMessages(null)
        AntiCheatAlarm.stopSecurityAlarm()
        studentSession?.let { ses ->
            StudentSessionPrefs.updateLockState(this, "FINISHED", "", "")
            netExecutor.execute {
                ExamHubClient.reportStatus(serverUrl, ses.sessionToken, "FINISHED", currentMapelName)
            }
        }
        webView.wipeAllData()
        ClipboardGuard.clearClipboard(this)
        safeStopLockTask()
        setResult(
            Activity.RESULT_OK,
            Intent().putExtra(EXTRA_FINISHED_OK, true)
        )
        finish()
    }

    private fun finishExamByTimeout() {
        if (isExitingIntentionally || violationTriggered) return
        isExitingIntentionally = true
        isInternalDialogShowing = true
        handler.removeCallbacksAndMessages(null)
        AntiCheatAlarm.stopSecurityAlarm()
        studentSession?.let { ses ->
            StudentSessionPrefs.updateLockState(this, "FINISHED", "", "")
            netExecutor.execute {
                ExamHubClient.reportStatus(serverUrl, ses.sessionToken, "FINISHED", currentMapelName)
            }
        }
        webView.wipeAllData()
        ClipboardGuard.clearClipboard(this)
        safeStopLockTask()

        IosMotion.showIosAlert(
            activity = this,
            title = "Waktu ujian habis",
            message = "Sesi ujian telah berakhir otomatis",
            confirmText = "Tutup",
            cancelText = null
        ) { _, _ ->
            setResult(
                Activity.RESULT_OK,
                Intent().putExtra(EXTRA_FINISHED_OK, true)
            )
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        enforceImmersiveFullscreen()
        ClipboardGuard.clearClipboard(this)
        if (!hasConfirmedLockTask && DeviceIntegrityChecker.isLockTaskActive(this)) {
            onLockTaskConfirmed()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (hasConfirmedLockTask && !isExitingIntentionally && !isInternalDialogShowing &&
            !isWarningOverlayShowing && SystemClock.elapsedRealtime() >= resumeGraceUntilMs
        ) {
            handleSecurityIncident(
                "Meninggalkan aplikasi ujian (Home / Recents / Switch App)",
                severe = false
            )
        }
    }

    override fun onPause() {
        super.onPause()
        if (hasConfirmedLockTask && !isExitingIntentionally && !isInternalDialogShowing &&
            !isChangingConfigurations && !isWarningOverlayShowing &&
            SystemClock.elapsedRealtime() >= resumeGraceUntilMs
        ) {
            handleSecurityIncident(
                "Aplikasi ujian dijeda atau berpindah ke aplikasi lain",
                severe = false
            )
        }
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        isTopResumed = isTopResumedActivity
        if (!isTopResumedActivity && hasConfirmedLockTask && !isExitingIntentionally &&
            !isInternalDialogShowing && !isWarningOverlayShowing &&
            SystemClock.elapsedRealtime() >= resumeGraceUntilMs
        ) {
            handleSecurityIncident(
                "Beralih ke jendela mengambang / aplikasi lain (Floating Window)",
                severe = false
            )
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            handler.removeCallbacks(focusLossCheckRunnable)
            enforceImmersiveFullscreen()
            if (!hasConfirmedLockTask && DeviceIntegrityChecker.isLockTaskActive(this)) {
                onLockTaskConfirmed()
            }
        } else if (hasConfirmedLockTask && !isInternalDialogShowing && !isExitingIntentionally &&
            !isWarningOverlayShowing && SystemClock.elapsedRealtime() >= resumeGraceUntilMs
        ) {
            handler.removeCallbacks(focusLossCheckRunnable)
            handler.postDelayed(focusLossCheckRunnable, FOCUS_LOSS_DEBOUNCE_MS)
        }
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        if (isInMultiWindowMode && hasConfirmedLockTask) {
            handleSecurityIncident("Mode Split Screen / Multi-Window diaktifkan", severe = false)
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (isInPictureInPictureMode && hasConfirmedLockTask) {
            handleSecurityIncident("Mode Picture-in-Picture diaktifkan", severe = false)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        AntiCheatAlarm.stopSecurityAlarm()
        netExecutor.shutdownNow()
        try {
            displayManager?.unregisterDisplayListener(displayListener)
        } catch (_: Exception) {
        }
        webView.wipeAllData()
        webView.destroy()
        super.onDestroy()
    }

    private fun requestLockTask() {
        try {
            startLockTask()
        } catch (_: Exception) {
        }
    }

    private fun safeStopLockTask() {
        try {
            stopLockTask()
        } catch (_: Exception) {
        }
    }

    private fun registerDisplayGuard() {
        try {
            displayManager = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            displayManager?.registerDisplayListener(displayListener, handler)
        } catch (_: Exception) {
        }
    }

    private fun enforceImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun updateTimerDisplay(remainingMs: Long) {
        val totalSec = remainingMs / 1000L
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        tvExamTimer.text = if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
        tvExamTimer.setBackgroundResource(
            if (remainingMs < 5 * 60_000L) R.drawable.bg_timer_pill_urgent else R.drawable.bg_timer_pill
        )
        tvExamTimer.setTextColor(
            ContextCompat.getColor(
                this,
                if (remainingMs < 5 * 60_000L) R.color.danger_ink else R.color.ink_primary
            )
        )
    }
}
