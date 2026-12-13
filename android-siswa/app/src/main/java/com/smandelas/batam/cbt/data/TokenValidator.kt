package com.smandelas.batam.cbt.data

object TokenValidator {
    private val TOKEN_PATTERN = Regex("^[A-Za-z0-9_-]{1,32}$")

    fun validate(rawToken: String?): String? {
        val trimmed = rawToken?.trim() ?: return null
        return if (TOKEN_PATTERN.matches(trimmed)) trimmed else null
    }
}
