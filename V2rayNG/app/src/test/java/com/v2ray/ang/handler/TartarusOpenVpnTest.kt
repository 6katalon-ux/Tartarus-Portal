package com.v2ray.ang.handler

import com.v2ray.ang.handler.TartarusOpenVpn.OpenVpnState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Unit tests for [TartarusOpenVpn.mapDetailStatus]: the ics-openvpn
 * `detailstatus` broadcast values become engine state. The state must
 * be real, never optimistic: only CONNECTED is connected.
 */
class TartarusOpenVpnTest {

    @Test
    fun connectedIsTheOnlyConnectedState() {
        assertTrue(TartarusOpenVpn.mapDetailStatus("CONNECTED") is OpenVpnState.Connected)
    }

    @Test
    fun terminalStatesAreIdle() {
        for (detail in listOf("DISCONNECTED", "EXITING", "NOPROCESS")) {
            assertEquals(
                OpenVpnState.Idle,
                TartarusOpenVpn.mapDetailStatus(detail),
                "$detail must be idle",
            )
        }
    }

    @Test
    fun authFailureIsAFailure() {
        assertTrue(TartarusOpenVpn.mapDetailStatus("AUTH_FAILED") is OpenVpnState.Failed)
    }

    @Test
    fun intermediateStatesAreStillConnecting() {
        for (detail in listOf("CONNECTING", "WAIT", "AUTH", "GET_CONFIG", "ASSIGN_IP", "RECONNECTING")) {
            assertTrue(
                TartarusOpenVpn.mapDetailStatus(detail) is OpenVpnState.Connecting,
                "$detail must still be connecting",
            )
        }
    }

    @Test
    fun commentedAuthUserPassIsUncommentedAndNeedsCredentials() {
        val config = "client\nproto tcp\n#auth-user-pass\ncipher AES-128-CBC\n"
        val (effective, needsAuth) = TartarusOpenVpn.applyVpnGateAuth(config)
        assertTrue(needsAuth, "a commented #auth-user-pass must request credentials")
        assertTrue(effective.contains("\nauth-user-pass\n"), "the directive must be active in the result")
        assertTrue(!effective.contains("#auth-user-pass"), "no commented directive must remain")
    }

    @Test
    fun alreadyActiveAuthUserPassIsLeftAlone() {
        val config = "client\nauth-user-pass\nproto tcp\n"
        val (effective, needsAuth) = TartarusOpenVpn.applyVpnGateAuth(config)
        assertTrue(!needsAuth, "an already active directive needs no change")
        assertEquals(config, effective, "the config must be returned unchanged")
    }

    @Test
    fun configWithoutAuthDirectiveIsUnchanged() {
        val config = "client\nproto tcp\ncipher AES-128-CBC\n"
        val (effective, needsAuth) = TartarusOpenVpn.applyVpnGateAuth(config)
        assertTrue(!needsAuth, "no directive means no credentials to supply")
        assertEquals(config, effective, "the config must be returned unchanged")
    }
}
