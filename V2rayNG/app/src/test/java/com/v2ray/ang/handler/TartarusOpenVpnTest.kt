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
}
