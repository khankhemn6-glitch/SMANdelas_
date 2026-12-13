package com.smandelas.batam.monitor

import com.smandelas.batam.monitor.data.HubClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TeacherLogicTest {

    @Test
    fun hubUrlValidator_enforcesHttpsOnlyInProduction() {
        assertTrue(HubClient.isValidHubUrl("https://smandelas-cbt.smandelas-batam.workers.dev"))
        assertTrue(HubClient.isValidHubUrl("https://cbt.sekolah.sch.id"))

        assertFalse(HubClient.isValidHubUrl("http://192.168.1.2:8765"))
        assertFalse(HubClient.isValidHubUrl("http://evil.example.com:8765"))
        assertFalse(HubClient.isValidHubUrl(""))
    }

    @Test
    fun statusHelpers_prioritizeLockedAndWarnedFirstAndFormatUnlockCode() {
        assertTrue(HubClient.statusPriority("LOCKED", 3) < HubClient.statusPriority("WORKING", 2))
        assertTrue(HubClient.statusPriority("WORKING", 1) < HubClient.statusPriority("WORKING", 0))
        assertTrue(HubClient.statusPriority("WORKING", 0) < HubClient.statusPriority("LOBBY", 0))
        assertTrue(HubClient.statusPriority("LOBBY", 0) < HubClient.statusPriority("FINISHED", 0))
        assertTrue(HubClient.statusPriority("FINISHED", 0) < HubClient.statusPriority("NOT_JOINED", 0))

        assertEquals("482 913", HubClient.formatUnlockCode("482913"))
        assertEquals("1234", HubClient.formatUnlockCode("1234"))
    }
}
