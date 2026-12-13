package com.smandelas.batam.cbt.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.smandelas.batam.cbt.R
import com.smandelas.batam.cbt.data.ExamHubClient
import com.smandelas.batam.cbt.data.HubApiResult
import com.smandelas.batam.cbt.data.StudentSessionPrefs
import java.util.concurrent.Executors

class StudentLoginActivity : AppCompatActivity() {

    private lateinit var etNisn: EditText
    private lateinit var etPin: EditText
    private lateinit var progress: ProgressBar
    private lateinit var btnLogin: Button

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.setHideOverlayWindows(true)
        }
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_student_login)

        val root = findViewById<View>(R.id.rootStudentLogin)
        val pL = root.paddingLeft
        val pT = root.paddingTop
        val pR = root.paddingRight
        val pB = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(pL + bars.left, pT + bars.top, pR + bars.right, pB + maxOf(bars.bottom, ime.bottom))
            insets
        }

        etNisn = findViewById(R.id.etStudentNisn)
        etPin = findViewById(R.id.etStudentPin)
        progress = findViewById(R.id.progressStudentLogin)
        btnLogin = findViewById(R.id.btnSubmitStudentLogin)

        val cardInputs = findViewById<View>(R.id.cardLoginInputs)
        IosMotion.animateEntrance(cardInputs, btnLogin)
        IosMotion.attachPressScale(btnLogin)

        etPin.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitLogin()
                true
            } else {
                false
            }
        }
        btnLogin.setOnClickListener { submitLogin() }
    }

    private fun submitLogin() {
        val nisn = etNisn.text?.toString()?.trim().orEmpty()
        val pin = etPin.text?.toString()?.trim().orEmpty()
        if (nisn.isBlank() || pin.isBlank()) {
            Toast.makeText(this, "NISN dan PIN wajib diisi", Toast.LENGTH_SHORT).show()
            return
        }

        val deviceId = StudentSessionPrefs.getOrCreateDeviceId(this)
        val server = StudentSessionPrefs.getServerUrl(this)
        setLoading(true)
        executor.execute {
            val res = ExamHubClient.loginStudent(server, nisn, pin, deviceId)
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                setLoading(false)
                when (res) {
                    is HubApiResult.Err -> Toast.makeText(this, res.message, Toast.LENGTH_LONG).show()
                    is HubApiResult.Ok -> {
                        StudentSessionPrefs.saveSession(this, res.value)
                        startActivity(Intent(this, TokenMapelActivity::class.java))
                        @Suppress("DEPRECATION")
                        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
                        finish()
                    }
                }
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        progress.visibility = if (loading) View.VISIBLE else View.GONE
        btnLogin.isEnabled = !loading
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}
