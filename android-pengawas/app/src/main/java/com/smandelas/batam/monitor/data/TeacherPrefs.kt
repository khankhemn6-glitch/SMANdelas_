package com.smandelas.batam.monitor.data

import android.content.Context

class TeacherPrefs(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var serverUrl: String
        get() = prefs.getString(KEY_SERVER_URL, PRODUCTION_SERVER_URL) ?: PRODUCTION_SERVER_URL
        set(value) = prefs.edit().putString(KEY_SERVER_URL, value.trim().trimEnd('/')).apply()

    var teacherToken: String
        get() = prefs.getString(KEY_TEACHER_TOKEN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_TEACHER_TOKEN, value).apply()

    var username: String
        get() = prefs.getString(KEY_USERNAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_USERNAME, value).apply()

    var displayName: String
        get() = prefs.getString(KEY_DISPLAY_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DISPLAY_NAME, value).apply()

    var rombelsCsv: String
        get() = prefs.getString(KEY_ROMBELS_CSV, "") ?: ""
        set(value) = prefs.edit().putString(KEY_ROMBELS_CSV, value).apply()

    fun getSavedSession(): TeacherSession? {
        if (teacherToken.isBlank() || username.isBlank()) return null
        val rombels = rombelsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        return TeacherSession(teacherToken, username, displayName, rombels)
    }

    fun saveSession(session: TeacherSession) {
        teacherToken = session.teacherToken
        username = session.username
        displayName = session.displayName
        rombelsCsv = session.rombels.joinToString(",")
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_TEACHER_TOKEN)
            .remove(KEY_USERNAME)
            .remove(KEY_DISPLAY_NAME)
            .remove(KEY_ROMBELS_CSV)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "smandelas_monitor_prefs_v1"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_TEACHER_TOKEN = "teacher_token"
        private const val KEY_USERNAME = "username"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_ROMBELS_CSV = "rombels_csv"
        const val PRODUCTION_SERVER_URL = "https://smandelas-cbt.smandelas-batam.workers.dev"
    }
}
