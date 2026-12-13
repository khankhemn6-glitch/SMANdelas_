package com.smandelas.batam.cbt.security

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Debug
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.util.Locale

data class SecurityCheckItem(
    val id: String,
    val title: String,
    val passed: Boolean,
    val detail: String,
    val isBlocking: Boolean = true
)

object DeviceIntegrityChecker {

    private val CLONER_PATH_MARKERS = arrayOf(
        "parallel",
        "dual",
        "virtual",
        "clone",
        "lbe",
        "/999/"
    )

    fun runAllChecks(activity: Activity): List<SecurityCheckItem> {
        val checks = ArrayList<SecurityCheckItem>()

        val multiWindowOk = !isInSplitOrPip(activity)
        checks.add(
            SecurityCheckItem(
                id = "split_screen",
                title = "Mode Layar Penuh (Non-Split Screen)",
                passed = multiWindowOk,
                detail = if (multiWindowOk) "Layar penuh aktif" else "Tutup Split Screen / Picture-in-Picture"
            )
        )

        val floatingOk = !isFloatingWindow(activity)
        checks.add(
            SecurityCheckItem(
                id = "floating_window",
                title = "Anti Jendela Mengambang (Floating Window)",
                passed = floatingOk,
                detail = if (floatingOk) "Ukuran jendela penuh normal" else "Tutup Floating Window / Freeform"
            )
        )

        val displayOk = !hasSecondaryOrVirtualDisplay(activity)
        checks.add(
            SecurityCheckItem(
                id = "display",
                title = "Anti Screen Mirroring / Layar Sekunder",
                passed = displayOk,
                detail = if (displayOk) "Hanya layar utama aktif" else "Putuskan Screen Mirroring / Cast / Layar Virtual"
            )
        )

        val vpnOk = !isVpnActive(activity)
        checks.add(
            SecurityCheckItem(
                id = "vpn",
                title = "Koneksi Langsung (Non-VPN / Proxy)",
                passed = vpnOk,
                detail = if (vpnOk) "Tidak ada VPN aktif" else "Matikan VPN / HTTP Capture sebelum ujian"
            )
        )

        val clonerOk = !isRunningInAppCloner(activity)
        checks.add(
            SecurityCheckItem(
                id = "cloner",
                title = "Anti App-Cloner / Dual Space",
                passed = clonerOk,
                detail = if (clonerOk) "Aplikasi berjalan di ruang asli" else "Jangan jalankan lewat App Cloner / Dual Space"
            )
        )

        val debugOk = !isDebuggerOrTracerAttached(activity)
        checks.add(
            SecurityCheckItem(
                id = "debugger",
                title = "Anti-Debugger & Tampering",
                passed = debugOk,
                detail = if (debugOk) "Tidak ada debugger terpasang" else "Debugger/ptrace terdeteksi pada aplikasi"
            )
        )

        return checks
    }

    fun findActiveExamViolation(activity: Activity): String? {
        if (isInSplitOrPip(activity)) {
            return "Split Screen / Multi-Window terdeteksi saat ujian"
        }
        if (isFloatingWindow(activity)) {
            return "Floating Window / jendela mengecil terdeteksi saat ujian"
        }
        if (hasSecondaryOrVirtualDisplay(activity)) {
            return "Screen Mirroring / Cast / Virtual Display terdeteksi saat ujian"
        }
        if (isVpnActive(activity)) {
            return "VPN / Proxy terdeteksi aktif saat ujian"
        }
        if (isDebuggerOrTracerAttached(activity)) {
            return "Debugger atau proses inspeksi terdeteksi saat ujian"
        }
        return null
    }

    fun isLockTaskActive(context: Context): Boolean {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
            am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
        } catch (_: Exception) {
            false
        }
    }

    fun isInSplitOrPip(activity: Activity): Boolean {
        val inMulti = activity.isInMultiWindowMode
        val inPip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activity.isInPictureInPictureMode
        } else {
            false
        }
        return inMulti || inPip
    }

    fun hasSecondaryOrVirtualDisplay(context: Context): Boolean {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return false
        val displays = dm.displays
        if (displays.size > 1) return true
        return displays.any { it.displayId != Display.DEFAULT_DISPLAY }
    }

    fun isVpnActive(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        } catch (_: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    fun isFloatingWindow(activity: Activity): Boolean {
        return try {
            val decorView = activity.window?.decorView ?: return false
            val decorWidth = decorView.width
            val decorHeight = decorView.height
            if (decorWidth == 0 || decorHeight == 0) return false

            val imeVisible = ViewCompat.getRootWindowInsets(decorView)
                ?.isVisible(WindowInsetsCompat.Type.ime()) == true

            val wm = activity.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val physWidth: Int
            val physHeight: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = wm.maximumWindowMetrics.bounds
                physWidth = bounds.width()
                physHeight = bounds.height()
            } else {
                val metrics = DisplayMetrics()
                wm.defaultDisplay.getRealMetrics(metrics)
                physWidth = metrics.widthPixels
                physHeight = metrics.heightPixels
            }
            if (physWidth <= 0 || physHeight <= 0) return false

            val widthRatio = decorWidth.toFloat() / physWidth.toFloat()
            val heightRatio = decorHeight.toFloat() / physHeight.toFloat()
            if (imeVisible) {
                widthRatio < 0.88f
            } else {
                widthRatio < 0.88f || heightRatio < 0.82f
            }
        } catch (_: Exception) {
            false
        }
    }

    fun isDebuggerOrTracerAttached(context: Context): Boolean {
        val appDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val allowDebugFlag = com.smandelas.batam.cbt.BuildConfig.DEBUG
        if (!allowDebugFlag && appDebuggable) return true
        if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) return true
        return readTracerPid() > 0
    }

    fun isRunningInAppCloner(context: Context): Boolean {
        val path = context.filesDir.absolutePath.lowercase(Locale.US)
        val expectedPkg = context.packageName.lowercase(Locale.US)
        if (!path.contains(expectedPkg)) return true
        return CLONER_PATH_MARKERS.any { path.contains(it) }
    }

    private fun readTracerPid(): Int {
        return try {
            File("/proc/self/status").bufferedReader().useLines { lines ->
                val line = lines.firstOrNull { it.startsWith("TracerPid:") } ?: return 0
                line.substringAfter("TracerPid:").trim().toIntOrNull() ?: 0
            }
        } catch (_: Exception) {
            0
        }
    }
}
