package com.smandelas.batam.cbt.security

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast

object SecuritySettingsNavigator {

    const val CHECK_SCREEN_PINNING = "screen_pinning"

    fun actionLabelForCheck(checkId: String): String {
        return when (checkId) {
            "adb" -> "Opsi Pengembang"
            "auto_time" -> "Tanggal & Waktu"
            "vpn" -> "Pengaturan VPN"
            "accessibility" -> "Aksesibilitas"
            "display" -> "Layar & Cast"
            "ext_keyboard" -> "Keyboard / BT"
            "floating_window" -> "Izin Overlay"
            "split_screen" -> "Layar"
            "root_hook" -> "Kelola Aplikasi"
            "debugger" -> "Opsi Pengembang"
            "cloner" -> "Kelola Aplikasi"
            CHECK_SCREEN_PINNING -> "Keamanan"
            else -> "Pengaturan"
        }
    }

    fun resolveIntentActions(checkId: String): List<String> {
        return when (checkId) {
            "adb" -> listOf(
                Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
                Settings.ACTION_DEVICE_INFO_SETTINGS,
                Settings.ACTION_SETTINGS
            )
            "auto_time" -> listOf(
                Settings.ACTION_DATE_SETTINGS,
                Settings.ACTION_SETTINGS
            )
            "vpn" -> listOf(
                Settings.ACTION_VPN_SETTINGS,
                Settings.ACTION_WIRELESS_SETTINGS,
                Settings.ACTION_SETTINGS
            )
            "accessibility" -> listOf(
                Settings.ACTION_ACCESSIBILITY_SETTINGS,
                Settings.ACTION_SETTINGS
            )
            "display" -> listOf(
                "android.settings.CAST_SETTINGS",
                Settings.ACTION_DISPLAY_SETTINGS,
                Settings.ACTION_SETTINGS
            )
            "ext_keyboard" -> listOf(
                "android.settings.HARD_KEYBOARD_SETTINGS",
                Settings.ACTION_BLUETOOTH_SETTINGS,
                Settings.ACTION_INPUT_METHOD_SETTINGS,
                Settings.ACTION_SETTINGS
            )
            "floating_window" -> listOf(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Settings.ACTION_DISPLAY_SETTINGS,
                Settings.ACTION_SETTINGS
            )
            "split_screen" -> listOf(
                Settings.ACTION_DISPLAY_SETTINGS,
                Settings.ACTION_SETTINGS
            )
            "root_hook", "cloner" -> listOf(
                Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS,
                Settings.ACTION_SETTINGS
            )
            "debugger" -> listOf(
                Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
                Settings.ACTION_SETTINGS
            )
            CHECK_SCREEN_PINNING -> listOf(
                Settings.ACTION_SECURITY_SETTINGS,
                Settings.ACTION_SETTINGS
            )
            else -> listOf(Settings.ACTION_SETTINGS)
        }
    }

    fun openSettingsForCheck(context: Context, checkId: String) {
        if (checkId == "split_screen") {
            Toast.makeText(
                context,
                "Tutup mode Split Screen / layar terbagi agar aplikasi penuh.",
                Toast.LENGTH_LONG
            ).show()
        } else if (checkId == CHECK_SCREEN_PINNING) {
            Toast.makeText(
                context,
                "Aktifkan menu 'Sematkan Aplikasi / App Pinning' di Keamanan.",
                Toast.LENGTH_LONG
            ).show()
        }

        val actions = resolveIntentActions(checkId)
        for (action in actions) {
            try {
                val intent = Intent(action).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                    return
                }
            } catch (_: Exception) {
            }
        }

        try {
            context.startActivity(
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            Toast.makeText(context, "Tidak dapat membuka Pengaturan perangkat", Toast.LENGTH_SHORT).show()
        }
    }
}
