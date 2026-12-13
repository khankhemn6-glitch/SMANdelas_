package com.smandelas.batam.cbt.data

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

sealed class HubApiResult<out T> {
    data class Ok<T>(val value: T) : HubApiResult<T>()
    data class Err(val message: String, val httpCode: Int = 0) : HubApiResult<Nothing>()
}

data class PollStatus(
    val status: String,
    val remoteUnlocked: Boolean,
    val lockReason: String,
    val lockTime: String
)

object ExamHubClient {

    private const val TIMEOUT_MS = 8_000

    fun isValidHubUrl(rawUrl: String): Boolean {
        val cleaned = rawUrl.trim()
        if (cleaned.isEmpty()) return false
        return try {
            val uri = URI(cleaned)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
            val host = uri.host?.lowercase(Locale.US) ?: return false
            scheme == "https" && host.isNotBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun loginStudent(
        serverUrl: String,
        nisn: String,
        pin: String,
        deviceId: String
    ): HubApiResult<StudentSession> {
        val base = serverUrl.trim().trimEnd('/')
        if (!isValidHubUrl(base)) {
            return HubApiResult.Err("Alamat server tidak valid (gunakan https:// atau IP LAN WiFi)")
        }
        val body = JSONObject().apply {
            put("nisn", nisn.trim())
            put("pin", pin.trim())
            put("device_id", deviceId.trim())
        }
        return when (val res = requestJson("$base/api/student/login", "POST", body)) {
            is HubApiResult.Err -> res
            is HubApiResult.Ok -> {
                val o = res.value
                HubApiResult.Ok(
                    StudentSession(
                        sessionToken = o.optString("session_token"),
                        nisn = o.optString("nisn"),
                        name = o.optString("name"),
                        school = o.optString("school"),
                        level = o.optString("level", "SMA"),
                        rombel = o.optString("rombel", "XI-1"),
                        grade = o.optInt("grade", 11),
                        status = o.optString("status", "LOBBY"),
                        lockReason = o.optString("lock_reason"),
                        lockTime = o.optString("lock_time")
                    )
                )
            }
        }
    }

    fun reportStatus(
        serverUrl: String,
        sessionToken: String,
        status: String,
        mapel: String = "",
        reason: String = ""
    ): HubApiResult<String> {
        val base = serverUrl.trim().trimEnd('/')
        if (!isValidHubUrl(base) || sessionToken.isBlank()) {
            return HubApiResult.Err("Sesi tidak aktif")
        }
        val body = JSONObject().apply {
            put("session_token", sessionToken)
            put("status", status)
            if (mapel.isNotBlank()) put("mapel", mapel)
            if (reason.isNotBlank()) put("reason", reason)
        }
        return when (val res = requestJson("$base/api/student/status", "POST", body)) {
            is HubApiResult.Err -> res
            is HubApiResult.Ok -> HubApiResult.Ok(res.value.optString("status", status))
        }
    }

    fun verifyUnlock(
        serverUrl: String,
        sessionToken: String,
        unlockCode: String
    ): HubApiResult<Unit> {
        val base = serverUrl.trim().trimEnd('/')
        if (!isValidHubUrl(base) || sessionToken.isBlank()) {
            return HubApiResult.Err("Sesi tidak aktif")
        }
        val body = JSONObject().apply {
            put("session_token", sessionToken)
            put("unlock_code", unlockCode.trim())
        }
        return when (val res = requestJson("$base/api/student/verify-unlock", "POST", body)) {
            is HubApiResult.Err -> res
            is HubApiResult.Ok -> HubApiResult.Ok(Unit)
        }
    }

    fun pollStatus(serverUrl: String, sessionToken: String): HubApiResult<PollStatus> {
        val base = serverUrl.trim().trimEnd('/')
        if (!isValidHubUrl(base) || sessionToken.isBlank()) {
            return HubApiResult.Err("Sesi tidak aktif")
        }
        val url = "$base/api/student/poll?session_token=${URLEncoder.encode(sessionToken, "UTF-8")}"
        return when (val res = requestJson(url, "GET", null)) {
            is HubApiResult.Err -> res
            is HubApiResult.Ok -> {
                val o = res.value
                HubApiResult.Ok(
                    PollStatus(
                        status = o.optString("status"),
                        remoteUnlocked = o.optBoolean("remote_unlocked", false),
                        lockReason = o.optString("lock_reason"),
                        lockTime = o.optString("lock_time")
                    )
                )
            }
        }
    }

    private fun requestJson(urlStr: String, method: String, body: JSONObject?): HubApiResult<JSONObject> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            if (body != null) {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                    it.write(body.toString())
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                "{}"
            }
            val json = JSONObject(text)
            if (code in 200..299 && json.optBoolean("ok", true)) {
                HubApiResult.Ok(json)
            } else {
                HubApiResult.Err(json.optString("error", "Gagal sinkronisasi (HTTP $code)"), code)
            }
        } catch (e: Exception) {
            HubApiResult.Err("Tidak dapat terhubung ke server pengawas: ${e.localizedMessage ?: "Jaringan"}", 0)
        } finally {
            conn?.disconnect()
        }
    }
}
