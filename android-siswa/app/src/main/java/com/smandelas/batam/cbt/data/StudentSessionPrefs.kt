package com.smandelas.batam.cbt.data

import android.content.Context
import java.util.UUID

data class StudentSession(
    val sessionToken: String,
    val nisn: String,
    val name: String,
    val school: String,
    val level: String,
    val rombel: String,
    val grade: Int,
    val status: String,
    val lockReason: String,
    val lockTime: String
)

object StudentSessionPrefs {
    private const val PREF_NAME = "smandelas_cbt_v1_session"
    private const val KEY_DEVICE_ID = "hub_device_id"
    private const val KEY_TOKEN = "session_token"
    private const val KEY_NISN = "nisn"
    private const val KEY_NAME = "name"
    private const val KEY_SCHOOL = "school"
    private const val KEY_LEVEL = "level"
    private const val KEY_ROMBEL = "rombel"
    private const val KEY_GRADE = "grade"
    private const val KEY_STATUS = "status"
    private const val KEY_LOCK_REASON = "lock_reason"
    private const val KEY_LOCK_TIME = "lock_time"

    const val PRODUCTION_SERVER_URL = "https://smandelas-cbt.smandelas-batam.workers.dev"

    fun getServerUrl(@Suppress("UNUSED_PARAMETER") context: Context): String = PRODUCTION_SERVER_URL

    fun getOrCreateDeviceId(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString().replace("-", "").take(16)
        prefs.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    fun saveSession(context: Context, s: StudentSession) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TOKEN, s.sessionToken)
            .putString(KEY_NISN, s.nisn)
            .putString(KEY_NAME, s.name)
            .putString(KEY_SCHOOL, s.school)
            .putString(KEY_LEVEL, s.level)
            .putString(KEY_ROMBEL, s.rombel)
            .putInt(KEY_GRADE, s.grade)
            .putString(KEY_STATUS, s.status)
            .putString(KEY_LOCK_REASON, s.lockReason)
            .putString(KEY_LOCK_TIME, s.lockTime)
            .apply()
    }

    fun updateLockState(context: Context, status: String, reason: String = "", time: String = "") {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STATUS, status)
            .putString(KEY_LOCK_REASON, reason)
            .putString(KEY_LOCK_TIME, time)
            .apply()
    }

    fun getSession(context: Context): StudentSession? {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val tok = prefs.getString(KEY_TOKEN, null).orEmpty()
        val nisn = prefs.getString(KEY_NISN, null).orEmpty()
        if (tok.isBlank() || nisn.isBlank()) return null
        return StudentSession(
            sessionToken = tok,
            nisn = nisn,
            name = prefs.getString(KEY_NAME, "Siswa").orEmpty(),
            school = prefs.getString(KEY_SCHOOL, "SMAN 18 BATAM").orEmpty(),
            level = prefs.getString(KEY_LEVEL, "SMA").orEmpty(),
            rombel = prefs.getString(KEY_ROMBEL, "XI-1").orEmpty(),
            grade = prefs.getInt(KEY_GRADE, 11),
            status = prefs.getString(KEY_STATUS, "LOBBY").orEmpty(),
            lockReason = prefs.getString(KEY_LOCK_REASON, "").orEmpty(),
            lockTime = prefs.getString(KEY_LOCK_TIME, "").orEmpty()
        )
    }

    fun clearSession(context: Context) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_TOKEN)
            .remove(KEY_NISN)
            .remove(KEY_NAME)
            .remove(KEY_SCHOOL)
            .remove(KEY_LEVEL)
            .remove(KEY_ROMBEL)
            .remove(KEY_GRADE)
            .remove(KEY_STATUS)
            .remove(KEY_LOCK_REASON)
            .remove(KEY_LOCK_TIME)
            .apply()
    }
}
