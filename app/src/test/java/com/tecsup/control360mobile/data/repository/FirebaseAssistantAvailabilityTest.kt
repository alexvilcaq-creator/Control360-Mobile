package com.tecsup.control360mobile.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException

class FirebaseAssistantAvailabilityTest {
    @Test
    fun wrappedNetworkFailureShowsAnInternetMessage() {
        val network = IllegalStateException("Unavailable", UnknownHostException()).asAppCheckError(debugProvider = false)

        assertEquals(503, network.status)
        assertTrue(network.message.orEmpty().contains("internet"))
    }

    @Test
    fun rejectedPhysicalInstallationPointsToPlayIntegrity() {
        val rejected = IllegalStateException("Attestation rejected")
        val device = rejected.asAppCheckError(debugProvider = false)
        val emulator = rejected.asAppCheckError(debugProvider = true)

        assertEquals(403, device.status)
        assertTrue(device.message.orEmpty().contains("Play Integrity"))
        assertTrue(device.message.orEmpty().contains("SHA-256"))
        assertFalse(device.message.orEmpty().contains("token de depuración"))
        assertTrue(emulator.message.orEmpty().contains("token de depuración"))
    }
}
