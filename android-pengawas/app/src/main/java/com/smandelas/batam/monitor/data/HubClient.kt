package com.smandelas.batam.monitor.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder

sealed class ApiResult<out T> {
    data class Ok<T>(val data: T) : ApiResult<T>()
    data class Err(val message: String, val code: Int = 0) : ApiResult<Nothing>()
}

object HubClient {

    private const val CONNECT_TIMEOUT_MS = 7000
    private const val READ_TIMEOUT_MS = 9000

    fun isValidHubUrl(rawUrl: String): Boolean {
        return try {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase() ?: return false
            scheme == "https" && host.isNotBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun formatUnlockCode(code: String): String {
        val clean = code.trim()
        return if (clean.length == 6) {
            "${clean.substring(0, 3)} ${clean.substring(3, 6)}"
        } else {
            clean.ifEmpty { "-" }
        }
    }

    fun statusPriority(status: String, warningCount: Int = 0): Int = when {
        status == "LOCKED" -> 0
        status == "WORKING" && warningCount > 0 -> 1
        status == "WORKING" -> 2
        status == "LOBBY" -> 3
        status == "FINISHED" -> 4
        else -> 5
    }

    fun loginTeacher(baseUrl: String, username: String, pin: String): ApiResult<TeacherSession> {
        val body = JSONObject()
            .put("username", username.trim())
            .put("pin", pin.trim())
        return when (val res = requestJson(baseUrl, "POST", "/api/teacher/login", body)) {
            is ApiResult.Ok -> {
                val obj = res.data
                val rombelsArr = obj.optJSONArray("rombels") ?: JSONArray()
                val rombels = (0 until rombelsArr.length()).mapNotNull { rombelsArr.optString(it).takeIf { s -> s.isNotBlank() } }
                ApiResult.Ok(
                    TeacherSession(
                        teacherToken = obj.getString("teacher_token"),
                        username = obj.optString("username", username),
                        displayName = obj.optString("display_name", username),
                        rombels = rombels
                    )
                )
            }
            is ApiResult.Err -> res
        }
    }

    fun fetchDashboard(
        baseUrl: String,
        teacherToken: String,
        rombel: String = "ALL",
        status: String = "ALL",
        query: String = ""
    ): ApiResult<DashboardData> {
        val qs = buildString {
            append("teacher_token=").append(enc(teacherToken))
            append("&rombel=").append(enc(rombel))
            append("&status=").append(enc(status))
            if (query.isNotBlank()) append("&q=").append(enc(query.trim()))
        }
        return when (val res = requestJson(baseUrl, "GET", "/api/teacher/dashboard?$qs", null)) {
            is ApiResult.Ok -> ApiResult.Ok(parseDashboard(res.data))
            is ApiResult.Err -> res
        }
    }

    fun unlockStudent(baseUrl: String, teacherToken: String, nisn: String): ApiResult<Boolean> {
        val body = JSONObject()
            .put("teacher_token", teacherToken)
            .put("nisn", nisn)
        return when (val res = requestJson(baseUrl, "POST", "/api/teacher/unlock", body)) {
            is ApiResult.Ok -> ApiResult.Ok(res.data.optBoolean("ok", true))
            is ApiResult.Err -> res
        }
    }

    fun resetStudentDevice(
        baseUrl: String,
        teacherToken: String,
        nisn: String,
        resetLock: Boolean = true
    ): ApiResult<Boolean> {
        val body = JSONObject()
            .put("teacher_token", teacherToken)
            .put("nisn", nisn)
            .put("reset_lock", resetLock)
        return when (val res = requestJson(baseUrl, "POST", "/api/teacher/reset-device", body)) {
            is ApiResult.Ok -> ApiResult.Ok(res.data.optBoolean("ok", true))
            is ApiResult.Err -> res
        }
    }

    fun resetAllSession(baseUrl: String, teacherToken: String): ApiResult<Boolean> {
        val body = JSONObject().put("teacher_token", teacherToken)
        return when (val res = requestJson(baseUrl, "POST", "/api/teacher/reset-session", body)) {
            is ApiResult.Ok -> ApiResult.Ok(res.data.optBoolean("ok", true))
            is ApiResult.Err -> res
        }
    }

    fun fetchTokens(
        baseUrl: String,
        teacherToken: String,
        forceSync: Boolean = false
    ): ApiResult<List<TokenItem>> {
        val qs = buildString {
            append("teacher_token=").append(enc(teacherToken))
            if (forceSync) append("&nocache=1")
        }
        return when (val res = requestJson(baseUrl, "GET", "/api/teacher/tokens?$qs", null)) {
            is ApiResult.Ok -> {
                val arr = res.data.optJSONArray("items") ?: JSONArray()
                val items = (0 until arr.length()).map { idx ->
                    val o = arr.getJSONObject(idx)
                    TokenItem(
                        mapel = o.optString("mapel", ""),
                        schoolType = o.optString("school_type", "SMA"),
                        kelas = o.optString("kelas", ""),
                        sesi = o.optString("sesi", ""),
                        token = o.optString("token", ""),
                        durasiMenit = o.optInt("durasi_menit", 90),
                        hari = o.optString("hari", ""),
                        hasLink = o.optBoolean("has_link", false)
                    )
                }
                ApiResult.Ok(items)
            }
            is ApiResult.Err -> res
        }
    }

    private fun parseDashboard(obj: JSONObject): DashboardData {
        val rombelsArr = obj.optJSONArray("available_rombels") ?: JSONArray()
        val rombels = (0 until rombelsArr.length()).mapNotNull { rombelsArr.optString(it).takeIf { s -> s.isNotBlank() } }

        val sumObj = obj.optJSONObject("summary") ?: JSONObject()

        val studentsArr = obj.optJSONArray("students") ?: JSONArray()
        val students = (0 until studentsArr.length()).map { idx ->
            val s = studentsArr.getJSONObject(idx)
            StudentStatusItem(
                nisn = s.optString("nisn", ""),
                name = s.optString("name", ""),
                school = s.optString("school", "SMAN 18 BATAM"),
                level = s.optString("level", "SMA"),
                rombel = s.optString("rombel", ""),
                status = s.optString("status", "NOT_JOINED"),
                activeMapel = s.optString("active_mapel", ""),
                unlockCode = s.optString("unlock_code", ""),
                lockReason = s.optString("lock_reason", ""),
                lockTime = s.optString("lock_time", ""),
                unlockCount = s.optInt("unlock_count", 0),
                warningCount = s.optInt("warning_count", 0),
                hasDevice = s.optBoolean("has_device", false),
                lastSeenSecAgo = s.optInt("last_seen_sec_ago", -1)
            )
        }.sortedBy { statusPriority(it.status, it.warningCount) }

        val logsArr = obj.optJSONArray("recent_logs") ?: JSONArray()
        val logs = (0 until logsArr.length()).map { idx ->
            val l = logsArr.getJSONObject(idx)
            ViolationLogItem(
                nisn = l.optString("nisn", ""),
                studentName = l.optString("student_name", ""),
                rombel = l.optString("rombel", ""),
                eventType = l.optString("event_type", ""),
                detail = l.optString("detail", ""),
                createdAt = l.optString("created_at", "")
            )
        }

        val warnedCount = students.count { it.status == "WORKING" && it.warningCount > 0 }
        val summary = DashboardSummary(
            total = sumObj.optInt("total", students.size),
            working = sumObj.optInt("working", students.count { it.status == "WORKING" }),
            warned = warnedCount,
            locked = sumObj.optInt("locked", students.count { it.status == "LOCKED" }),
            lobby = sumObj.optInt("lobby", students.count { it.status == "LOBBY" }),
            finished = sumObj.optInt("finished", students.count { it.status == "FINISHED" }),
            notJoined = sumObj.optInt("not_joined", students.count { it.status == "NOT_JOINED" })
        )

        return DashboardData(rombels, summary, students, logs)
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun requestJson(
        baseUrl: String,
        method: String,
        path: String,
        payload: JSONObject?
    ): ApiResult<JSONObject> {
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (!isValidHubUrl(cleanBase)) {
            return ApiResult.Err("Alamat server pengawas harus menggunakan HTTPS yang valid")
        }

        var conn: HttpURLConnection? = null
        return try {
            val url = URL("$cleanBase$path")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                setRequestProperty("Accept", "application/json")
                if (payload != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }

            if (payload != null) {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val rawText = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            val json = if (rawText.isBlank()) JSONObject() else JSONObject(rawText)

            if (code in 200..299) {
                ApiResult.Ok(json)
            } else {
                val errMsg = json.optString("error", "Server mengembalikan kode $code")
                ApiResult.Err(errMsg, code)
            }
        } catch (e: Exception) {
            ApiResult.Err("Tidak dapat terhubung ke server pengawas: ${e.message ?: "periksa koneksi internet"}")
        } finally {
            conn?.disconnect()
        }
    }
}
