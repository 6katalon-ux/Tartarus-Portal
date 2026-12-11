package com.v2ray.ang.handler

import com.v2ray.ang.handler.TartarusSoftEther.SoftEtherState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import vn.unlimit.softether.model.AuthMethod

/**
 * Unit tests for [TartarusSoftEther.mapState] and
 * [TartarusSoftEther.buildConnectionConfig]: the SoftEther service's
 * state strings become engine state, and a FreeGate server becomes a
 * native SoftEther config. The state must be real, never optimistic:
 * only CONNECTED is connected.
 */
class TartarusSoftEtherTest {

    private fun freeServer() = TartarusPanelSync.FreeServer(
        id = "test-server",
        name = "Test Server",
        country = "Japan",
        countryCode = "JP",
        ping = 42,
        score = 100,
        proto = "tcp",
    )

    @Test
    fun connectedIsTheOnlyConnectedState() {
        assertTrue(TartarusSoftEther.mapState("CONNECTED") is SoftEtherState.Connected)
    }

    @Test
    fun terminalStatesAreIdle() {
        for (detail in listOf("DISCONNECTED", "DISCONNECTING")) {
            assertEquals(
                SoftEtherState.Idle,
                TartarusSoftEther.mapState(detail),
                "$detail must be idle",
            )
        }
    }

    @Test
    fun errorIsAFailure() {
        assertTrue(TartarusSoftEther.mapState("ERROR") is SoftEtherState.Failed)
    }

    @Test
    fun intermediateStatesAreStillConnecting() {
        for (detail in listOf(
            "CONNECTING",
            "TLS_HANDSHAKE",
            "PROTOCOL_HANDSHAKE",
            "AUTHENTICATING",
            "SESSION_SETUP",
        )) {
            assertTrue(
                TartarusSoftEther.mapState(detail) is SoftEtherState.Connecting,
                "$detail must still be connecting",
            )
        }
    }

    @Test
    fun buildConnectionConfigUsesVpnGateDefaults() {
        val server = freeServer()
        val config = TartarusSoftEther.buildConnectionConfig(server, "203.0.113.10")
        assertEquals("203.0.113.10", config.serverHost)
        assertEquals(443, config.serverPort, "SoftEther's native TCP port is always 443")
        assertEquals("vpn", config.username)
        assertEquals("vpn", config.password)
        assertEquals("vpngate", config.virtualHub)
        assertEquals(AuthMethod.AUTO, config.authMethod)
        // useTcp = true (build 28): force the DATA channel onto TCP,
        // disabling UDP acceleration (RUDP). The build-27 diagnostics log
        // (2026-12-11, public-vpn-88) showed full-duplex active, RUDP
        // negotiated + initialized, DHCP OK, keepalives received — yet
        // user data sent=694 (9 pkts), received=0. Data sent via UDP
        // vanishes with no TCP fallback. TCP-only + full-duplex + pinned
        // DNS is the untested combination that isolates RUDP/UDP.
        assertTrue(config.useTcp, "FreeGate forces TCP data channel, RUDP disabled")
        // fullDuplex = true: the module's auto-selector picks HALF-duplex
        // (separate TX/RX connections) on a cellular link, and the RX
        // connection never delivers — data goes up but 0 B comes down.
        // The official client uses full-duplex (all connections BOTH).
        assertEquals(true, config.fullDuplex, "FreeGate forces full-duplex like the official client")
        assertEquals(server.name, config.sessionName)
        assertEquals("Tartarus Portal", config.clientProductName)
        assertEquals("10.21.0.2", config.localAddress)
        assertEquals(19, config.prefixLength)
        // MTU 1300, not 1500: the tunnel's SoftEther + TLS + TCP + IP
        // overhead on top of a 1500-byte inner packet exceeds the path
        // MTU and is dropped (PMTU black hole — build 20 stalled at
        // 0 bit/s after connecting). 1300 leaves room for the overhead.
        assertEquals(1300, config.mtu)
    }

    @Test
    fun buildConnectionConfigAlwaysUsesPort443() {
        // A UDP FreeGate server's .ovpn `remote` port is 1194 (the
        // OpenVPN UDP port), not the SoftEther port — the native
        // SoftEther protocol still listens on 443, so the config must
        // use 443 regardless of which host was passed in.
        val server = freeServer().copy(proto = "udp")
        val config = TartarusSoftEther.buildConnectionConfig(server, "203.0.113.11")
        assertEquals(443, config.serverPort)
    }
}
