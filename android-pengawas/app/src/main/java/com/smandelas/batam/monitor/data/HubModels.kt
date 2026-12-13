package com.smandelas.batam.monitor.data

data class TeacherSession(
    val teacherToken: String,
    val username: String,
    val displayName: String,
    val rombels: List<String>
)

data class DashboardSummary(
    val total: Int,
    val working: Int,
    val warned: Int,
    val locked: Int,
    val lobby: Int,
    val finished: Int,
    val notJoined: Int
)

data class StudentStatusItem(
    val nisn: String,
    val name: String,
    val school: String,
    val level: String,
    val rombel: String,
    val status: String,
    val activeMapel: String,
    val unlockCode: String,
    val lockReason: String,
    val lockTime: String,
    val unlockCount: Int,
    val warningCount: Int,
    val hasDevice: Boolean,
    val lastSeenSecAgo: Int
)

data class ViolationLogItem(
    val nisn: String,
    val studentName: String,
    val rombel: String,
    val eventType: String,
    val detail: String,
    val createdAt: String
)

data class DashboardData(
    val availableRombels: List<String>,
    val summary: DashboardSummary,
    val students: List<StudentStatusItem>,
    val recentLogs: List<ViolationLogItem>
)

data class TokenItem(
    val mapel: String,
    val schoolType: String,
    val kelas: String,
    val sesi: String,
    val token: String,
    val durasiMenit: Int,
    val hari: String,
    val hasLink: Boolean
)
