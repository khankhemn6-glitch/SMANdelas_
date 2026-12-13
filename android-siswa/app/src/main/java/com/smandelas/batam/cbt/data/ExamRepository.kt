package com.smandelas.batam.cbt.data

import com.smandelas.batam.cbt.security.UrlSecurityPolicy
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

sealed class ExamLookupResult {
    data class Success(val items: List<ExamItem>) : ExamLookupResult()
    data class Error(val message: String) : ExamLookupResult()
}

object ExamRepository {

    private const val MAX_REDIRECTS = 5
    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    fun fetchByToken(rawToken: String): ExamLookupResult {
        val validToken = TokenValidator.validate(rawToken)
            ?: return ExamLookupResult.Error("Format token tidak valid. Gunakan huruf/angka (maks. 32 karakter).")

        var conn: HttpURLConnection? = null
        return try {
            val query = URLEncoder.encode("select *", "UTF-8")
            val initialUrl =
                "${SheetConfig.decodeBaseUrl()}?tqx=out:csv&key=${SheetConfig.decodeSheetId()}&gid=0&tq=$query"

            conn = openFollowingSafeHttpsRedirects(initialUrl)

            val code = conn.responseCode
            if (code !in 200..299) {
                return ExamLookupResult.Error("Gagal menghubungi server ujian (HTTP $code).")
            }

            val csvBody = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use {
                it.readText()
            }

            val items = parseAndVerifyRows(csvBody, validToken)
            if (items.isEmpty()) {
                ExamLookupResult.Error("Token salah atau tidak ditemukan.")
            } else {
                ExamLookupResult.Success(items)
            }
        } catch (e: Exception) {
            ExamLookupResult.Error("Gagal memuat data ujian: ${e.localizedMessage ?: "Kesalahan jaringan"}")
        } finally {
            conn?.disconnect()
        }
    }

    private fun openFollowingSafeHttpsRedirects(initialUrl: String): HttpURLConnection {
        var currentUrl = URL(initialUrl)
        for (hop in 0..MAX_REDIRECTS) {
            val conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                instanceFollowRedirects = false
                setRequestProperty("Accept", "text/csv")
            }

            val code = conn.responseCode
            if (code !in REDIRECT_CODES) {
                return conn
            }

            val location = conn.getHeaderField("Location")
            conn.disconnect()
            if (location.isNullOrBlank()) {
                throw IllegalStateException("Redirect tanpa header Location (HTTP $code)")
            }

            val nextUrl = URL(currentUrl, location)
            if (!isAllowedRedirectTarget(nextUrl.protocol, nextUrl.host)) {
                throw SecurityException("Redirect tidak diizinkan ke ${nextUrl.protocol}://${nextUrl.host}")
            }
            currentUrl = nextUrl
        }
        throw IllegalStateException("Terlalu banyak pengalihan URL")
    }

    internal fun isAllowedRedirectTarget(protocol: String?, host: String?): Boolean {
        if (!protocol.equals("https", ignoreCase = true)) return false
        val h = host?.lowercase(Locale.US)?.trim() ?: return false
        return h == "spreadsheet.google.com" ||
            h == "spreadsheets.google.com" ||
            h == "docs.google.com" ||
            h.endsWith(".google.com")
    }

    internal fun parseAndVerifyRows(csvBody: String, validatedToken: String): List<ExamItem> {
        val rows = CsvParser.parse(csvBody)
        if (rows.size <= 1) return emptyList()

        val results = ArrayList<ExamItem>()
        for (i in 1 until rows.size) {
            val row = rows[i]
            if (row.size < 2) continue

            // Full 7+ column schema: A=Mapel, B=Kelas, C=Sesi, D=Token, E=Timer, F=Hari, G=Link
            if (row.size >= 7 && UrlSecurityPolicy.isValidExamEntryUrl(row[6].trim())) {
                val rowToken = row[3].trim()
                if (!rowToken.equals(validatedToken, ignoreCase = true)) continue

                val mapel = row[0].trim().ifEmpty { "Ujian" }
                val kelas = row[1].trim().ifEmpty { "-" }
                val timerRaw = row[4].trim().toIntOrNull() ?: 0
                val iconUrl = row.getOrNull(7)?.trim().orEmpty()
                results.add(
                    ExamItem(
                        mapel = mapel,
                        kelas = kelas,
                        token = rowToken,
                        timerRaw = timerRaw,
                        examUrl = row[6].trim(),
                        iconUrl = iconUrl
                    )
                )
                continue
            }

            // Compact 2/3-column schema: A=TOKEN, B=URL (or B=MAPEL, C=URL)
            val rowToken = row[0].trim()
            if (!rowToken.equals(validatedToken, ignoreCase = true)) continue

            val colB = row.getOrNull(1)?.trim().orEmpty()
            val colC = row.getOrNull(2)?.trim().orEmpty()
            val examUrl = when {
                UrlSecurityPolicy.isValidExamEntryUrl(colB) -> colB
                UrlSecurityPolicy.isValidExamEntryUrl(colC) -> colC
                else -> continue
            }
            val mapelName = if (!UrlSecurityPolicy.isValidExamEntryUrl(colB) && colB.isNotBlank()) {
                colB
            } else {
                "Ujian SMAN 18 Batam ($rowToken)"
            }
            results.add(
                ExamItem(
                    mapel = mapelName,
                    kelas = "Semua Kelas",
                    token = rowToken,
                    timerRaw = 0,
                    examUrl = examUrl,
                    iconUrl = ""
                )
            )
        }
        return results
    }
}
