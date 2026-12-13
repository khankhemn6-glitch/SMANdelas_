package com.smandelas.batam.cbt

import com.smandelas.batam.cbt.data.CsvParser
import com.smandelas.batam.cbt.data.ExamHubClient
import com.smandelas.batam.cbt.data.ExamRepository
import com.smandelas.batam.cbt.data.SheetConfig
import com.smandelas.batam.cbt.data.TokenValidator
import com.smandelas.batam.cbt.security.AntiCheatAlarm
import com.smandelas.batam.cbt.security.SecuritySettingsNavigator
import com.smandelas.batam.cbt.security.UrlSecurityPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityLogicTest {

    @Test
    fun tokenValidator_blocksInjectionAndAcceptsValidTokens() {
        assertNull(TokenValidator.validate(""))
        assertNull(TokenValidator.validate("   "))
        assertNull(TokenValidator.validate("' or '1'='1"))
        assertNull(TokenValidator.validate("A' OR 1=1--"))
        assertNull(TokenValidator.validate("token with space"))
        assertNull(TokenValidator.validate("abc;select"))
        assertNull(TokenValidator.validate("A".repeat(33)))

        assertEquals("TEST123", TokenValidator.validate("  TEST123  "))
        assertEquals("PAS-2026_A", TokenValidator.validate("PAS-2026_A"))
    }

    @Test
    fun csvParser_parsesCompactUserSheetAndLegacySevenColSheet() {
        val compactCsv = listOf(
            "\"TOKEN\",\"MAPEL\"",
            "\"TEST123\",\"https://docs.google.com/forms/d/e/1FAIpQLSc2nXwrEFQrRwSOs3alfA1WzyR2Gl7d8VUYL8aqwtLPf6YqAw/viewform?usp=publish-editor\""
        ).joinToString("\n")

        val compactItems = ExamRepository.parseAndVerifyRows(compactCsv, "test123")
        assertEquals(1, compactItems.size)
        assertEquals("TEST123", compactItems[0].token)
        assertTrue(compactItems[0].examUrl.contains("1FAIpQLSc2nXwrEFQrRwSOs3alfA1WzyR2Gl7d8VUYL8aqwtLPf6YqAw"))

        val legacyCsv = listOf(
            "\"Mapel\",\"Kelas\",\"KolC\",\"Token\",\"Timer\",\"KolF\",\"Link\",\"Icon\"",
            "\"Matematika, Wajib\",\"X IPA 1\",\"x\",\"MTK10\",\"30\",\"x\",\"https://docs.google.com/forms/d/e/test/viewform\",\"\""
        ).joinToString("\n")
        val legacyItems = ExamRepository.parseAndVerifyRows(legacyCsv, "mtk10")
        assertEquals(1, legacyItems.size)
        assertEquals("Matematika, Wajib", legacyItems[0].mapel)
        assertEquals(30 * 120_000L, legacyItems[0].durationMillis)
        assertEquals(2, CsvParser.parse(compactCsv).size)
    }

    @Test
    fun examRepository_allowsSafeGoogleRedirectsOnly() {
        assertTrue(ExamRepository.isAllowedRedirectTarget("https", "docs.google.com"))
        assertTrue(ExamRepository.isAllowedRedirectTarget("https", "spreadsheet.google.com"))
        assertFalse(ExamRepository.isAllowedRedirectTarget("http", "docs.google.com"))
        assertFalse(ExamRepository.isAllowedRedirectTarget("https", "evil.example.com"))
        assertFalse(ExamRepository.isAllowedRedirectTarget("javascript", "docs.google.com"))
    }

    @Test
    fun urlSecurityPolicy_enforcesHttpsAndBlocksCheatDomains() {
        val entry = "https://docs.google.com/forms/d/e/1FAIpQLSc2nXwrEFQrRwSOs3alfA1WzyR2Gl7d8VUYL8aqwtLPf6YqAw/viewform?usp=publish-editor"
        assertTrue(UrlSecurityPolicy.isValidExamEntryUrl(entry))
        assertFalse(UrlSecurityPolicy.isValidExamEntryUrl("http://docs.google.com/forms/d/e/1/viewform"))
        assertFalse(UrlSecurityPolicy.isValidExamEntryUrl("javascript:alert(1)"))
        assertFalse(UrlSecurityPolicy.isValidExamEntryUrl("file:///etc/passwd"))
        assertFalse(UrlSecurityPolicy.isValidExamEntryUrl("https://192.168.1.1/exam"))

        assertTrue(UrlSecurityPolicy.isNavigationAllowed(entry, entry))
        assertTrue(UrlSecurityPolicy.isNavigationAllowed("https://accounts.google.com/ServiceLogin", entry))
        assertFalse(UrlSecurityPolicy.isNavigationAllowed("https://www.google.com/search?q=jawaban", entry))
        assertFalse(UrlSecurityPolicy.isNavigationAllowed("https://chatgpt.com/", entry))
        assertFalse(UrlSecurityPolicy.isNavigationAllowed("https://wa.me/628123456", entry))
        assertFalse(UrlSecurityPolicy.isNavigationAllowed("https://evil.example.com/phish", entry))
    }

    @Test
    fun sheetConfig_decodesNewUserSheetIdCorrectly() {
        val id = SheetConfig.decodeSheetId()
        val url = SheetConfig.decodeBaseUrl()
        assertNotNull(id)
        assertEquals("1D-0lT5ncoVGOS9mqChRRgdkrKnzhviLVmvM1B1ILQ1A", id)
        assertEquals("https://spreadsheet.google.com/tq", url)
    }

    @Test
    fun settingsNavigator_providesFallbackChainsForAllCheckIds() {
        val checkIds = listOf(
            "adb",
            "auto_time",
            "vpn",
            "accessibility",
            "display",
            "ext_keyboard",
            "floating_window",
            "split_screen",
            "root_hook",
            "debugger",
            "cloner",
            SecuritySettingsNavigator.CHECK_SCREEN_PINNING
        )
        for (id in checkIds) {
            val actions = SecuritySettingsNavigator.resolveIntentActions(id)
            assertTrue("Missing actions for $id", actions.isNotEmpty())
            assertEquals("Last fallback must be ACTION_SETTINGS for $id", "android.settings.SETTINGS", actions.last())
            assertTrue("Blank label for $id", SecuritySettingsNavigator.actionLabelForCheck(id).isNotBlank())
        }
    }

    @Test
    fun antiCheatAlarm_locksAndSoundsOnlyFromThirdWarningAndValidatesHubUrl() {
        assertFalse(AntiCheatAlarm.shouldLockAndSoundAlarm(0))
        assertFalse(AntiCheatAlarm.shouldLockAndSoundAlarm(1))
        assertFalse(AntiCheatAlarm.shouldLockAndSoundAlarm(2))
        assertTrue(AntiCheatAlarm.shouldLockAndSoundAlarm(3))
        assertTrue(AntiCheatAlarm.shouldLockAndSoundAlarm(4))

        assertEquals(12, AntiCheatAlarm.computeForcedVolume(15, 0.80f))
        assertEquals(0, AntiCheatAlarm.computeForcedVolume(0, 0.80f))

        assertTrue(ExamHubClient.isValidHubUrl("https://smandelas-cbt.smandelas-batam.workers.dev"))
        assertFalse(ExamHubClient.isValidHubUrl("http://192.168.1.2:8765"))
    }
}
