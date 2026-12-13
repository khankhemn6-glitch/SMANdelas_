package com.smandelas.batam.cbt.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.smandelas.batam.cbt.R
import com.smandelas.batam.cbt.data.StudentSessionPrefs

class SplashActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private val navigateRunnable = Runnable {
        if (!isFinishing && !isDestroyed) {
            val next = if (StudentSessionPrefs.getSession(this) != null) {
                TokenMapelActivity::class.java
            } else {
                StudentLoginActivity::class.java
            }
            startActivity(Intent(this, next))
            @Suppress("DEPRECATION")
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.setHideOverlayWindows(true)
        }
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)
        val root = findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val pL = root.paddingLeft
        val pT = root.paddingTop
        val pR = root.paddingRight
        val pB = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(pL + bars.left, pT + bars.top, pR + bars.right, pB + bars.bottom)
            insets
        }
        IosMotion.animateEntrance(root.findViewById(R.id.ivSplashEmblem))
        handler.postDelayed(navigateRunnable, 1100L)
    }

    override fun onDestroy() {
        handler.removeCallbacks(navigateRunnable)
        super.onDestroy()
    }
}
