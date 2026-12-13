package com.smandelas.batam.cbt.data

data class ExamItem(
    val mapel: String,
    val kelas: String,
    val token: String,
    val timerRaw: Int,
    val examUrl: String,
    val iconUrl: String
) {
    val durationMillis: Long
        get() = SheetConfig.computeDurationMillis(timerRaw)

    val displayDurationMinutes: Int
        get() = (durationMillis / 60_000L).toInt()
}
