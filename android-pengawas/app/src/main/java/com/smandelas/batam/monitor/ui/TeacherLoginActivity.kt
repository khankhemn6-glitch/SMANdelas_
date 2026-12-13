package com.smandelas.batam.monitor.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.smandelas.batam.monitor.R
import com.smandelas.batam.monitor.data.ApiResult
import com.smandelas.batam.monitor.data.HubClient
import com.smandelas.batam.monitor.data.TeacherPrefs
import java.util.concurrent.Executors

class TeacherLoginActivity : AppCompatActivity() {

    private lateinit var prefs: TeacherPrefs
    private lateinit var etServerUrl: EditText
    private lateinit var etUsername: EditText
    private lateinit var etPin: EditText
    private lateinit var tvError: TextView
    private lateinit var btnLogin: Button
    private lateinit var btnDemoFill: Button
    private lateinit var tvToggleServer: TextView
    private lateinit var layoutServerBox: LinearLayout

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = TeacherPrefs(this)

        if (prefs.getSavedSession() != null) {
            startActivity(Intent(this, DashboardActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_teacher_login)

        val loginHeader = findViewById<View>(R.id.loginHeader)
        val loginCard = findViewById<View>(R.id.loginCard)
        etServerUrl = findViewById(R.id.etServerUrl)
        etUsername = findViewById(R.id.etUsername)
        etPin = findViewById(R.id.etPin)
        tvError = findViewById(R.id.tvError)
        btnLogin = findViewById(R.id.btnLogin)
        btnDemoFill = findViewById(R.id.btnDemoFill)
        tvToggleServer = findViewById(R.id.tvToggleServer)
        layoutServerBox = findViewById(R.id.layoutServerBox)

        etServerUrl.setText(prefs.serverUrl)
        if (prefs.username.isNotBlank()) etUsername.setText(prefs.username)

        IosMotion.animateEntrance(loginHeader, loginCard)
        IosMotion.attachPressScale(btnLogin, btnDemoFill, tvToggleServer)

        tvToggleServer.setOnClickListener {
            if (layoutServerBox.visibility == View.VISIBLE) {
                layoutServerBox.visibility = View.GONE
            } else {
                IosMotion.revealPanel(layoutServerBox)
            }
        }

        btnDemoFill.setOnClickListener {
            etUsername.setText("test123")
            etPin.setText("123456")
            Toast.makeText(this, "Akun uji test123 siap masuk", Toast.LENGTH_SHORT).show()
        }

        btnLogin.setOnClickListener { attemptLogin() }
    }

    private fun attemptLogin() {
        tvError.visibility = View.GONE
        val rawUrl = etServerUrl.text.toString().trim().trimEnd('/')
        val serverUrl = rawUrl.ifBlank { TeacherPrefs.PRODUCTION_SERVER_URL }
        val user = etUsername.text.toString().trim()
        val pin = etPin.text.toString().trim()

        if (!HubClient.isValidHubUrl(serverUrl)) {
            showError("Alamat server harus HTTPS yang valid")
            return
        }
        if (user.isBlank() || pin.isBlank()) {
            showError("Username dan PIN pengawas wajib diisi")
            return
        }

        btnLogin.isEnabled = false
        btnLogin.text = "Memverifikasi..."
        prefs.serverUrl = serverUrl

        executor.execute {
            val res = HubClient.loginTeacher(serverUrl, user, pin)
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                btnLogin.isEnabled = true
                btnLogin.text = "Masuk ke dashboard"
                when (res) {
                    is ApiResult.Ok -> {
                        prefs.saveSession(res.data)
                        startActivity(Intent(this, DashboardActivity::class.java))
                        finish()
                    }
                    is ApiResult.Err -> showError(res.message)
                }
            }
        }
    }

    private fun showError(msg: String) {
        tvError.text = msg
        IosMotion.revealPanel(tvError)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        super.onDestroy()
    }
}
