package com.smandelas.batam.cbt.security

import java.net.URI
import java.util.Locale

object UrlSecurityPolicy {

    private val BLOCKED_HOST_PATTERNS = listOf(
        "chatgpt.com",
        "openai.com",
        "claude.ai",
        "gemini.google.com",
        "perplexity.ai",
        "copilot.microsoft.com",
        "poe.com",
        "brainly.",
        "roboguru.",
        "ruangguru.com",
        "quora.com",
        "chegg.com",
        "coursehero.com",
        "youtube.com",
        "youtu.be",
        "tiktok.com",
        "instagram.com",
        "facebook.com",
        "fb.com",
        "whatsapp.com",
        "wa.me",
        "t.me",
        "telegram.org",
        "discord.com",
        "bing.com",
        "duckduckgo.com",
        "yahoo.com",
        "wikipedia.org",
        "translate.google.com",
        "support.google.com",
        "policies.google.com"
    )

    private val GOOGLE_EXAM_ENTRY_HOSTS = setOf(
        "docs.google.com",
        "forms.gle",
        "sites.google.com",
        "script.google.com"
    )

    private val GOOGLE_EXAM_SUPPORT_HOSTS = setOf(
        "docs.google.com",
        "forms.gle",
        "sites.google.com",
        "script.google.com",
        "accounts.google.com",
        "accounts.youtube.com",
        "gstatic.com",
        "ssl.gstatic.com",
        "www.gstatic.com",
        "googleusercontent.com",
        "lh3.googleusercontent.com"
    )

    private val ALLOWED_DRIVE_PATHS = listOf("/file/", "/uc", "/thumbnail", "/open")

    fun isValidExamEntryUrl(url: String?): Boolean {
        val uri = parseHttpsUri(url) ?: return false
        val host = uri.host?.lowercase(Locale.US) ?: return false
        if (host.isBlank() || isRawIpOrLocalhost(host)) return false
        return !isBlockedHostOrPath(host, uri.path ?: "")
    }

    fun isNavigationAllowed(targetUrl: String?, examEntryUrl: String?): Boolean {
        val target = parseHttpsUri(targetUrl) ?: return false
        val targetHost = target.host?.lowercase(Locale.US) ?: return false
        val targetPath = target.path?.lowercase(Locale.US) ?: ""

        if (isBlockedHostOrPath(targetHost, targetPath)) {
            return false
        }

        val entry = parseHttpsUri(examEntryUrl) ?: return false
        val entryHost = entry.host?.lowercase(Locale.US) ?: return false

        if (isSameOrSubdomain(targetHost, entryHost)) {
            return true
        }

        // Allow essential Google auth/form/CDN hosts only when the exam itself is hosted on Google
        if (GOOGLE_EXAM_ENTRY_HOSTS.any { isSameOrSubdomain(entryHost, it) }) {
            if (GOOGLE_EXAM_SUPPORT_HOSTS.any { isSameOrSubdomain(targetHost, it) }) {
                return true
            }
            if (targetHost == "drive.google.com" &&
                ALLOWED_DRIVE_PATHS.any { targetPath.startsWith(it) }
            ) {
                return true
            }
            if (targetHost == "www.google.com" &&
                (targetPath.startsWith("/forms") || targetPath.startsWith("/recaptcha"))
            ) {
                return true
            }
        }

        return false
    }

    private fun parseHttpsUri(raw: String?): URI? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
            if (scheme != "https") return null
            if (uri.host.isNullOrBlank()) return null
            uri
        } catch (_: Exception) {
            null
        }
    }

    private fun isBlockedHostOrPath(host: String, path: String): Boolean {
        if (host == "www.google.com" || host == "google.com") {
            val allowedGooglePath = path.startsWith("/forms") || path.startsWith("/recaptcha")
            if (!allowedGooglePath) return true
        }
        return BLOCKED_HOST_PATTERNS.any { pattern ->
            if (pattern.endsWith(".")) {
                host.contains(pattern)
            } else {
                isSameOrSubdomain(host, pattern)
            }
        }
    }

    private fun isSameOrSubdomain(host: String, domain: String): Boolean {
        return host == domain || host.endsWith(".$domain")
    }

    private fun isRawIpOrLocalhost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local")) return true
        val ipv4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
        return ipv4.matches(host) || host.contains(":")
    }
}
