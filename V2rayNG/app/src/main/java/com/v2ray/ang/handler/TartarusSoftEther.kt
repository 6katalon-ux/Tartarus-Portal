package com.v2ray.ang.handler

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import vn.unlimit.softether.SoftEtherVpnService
import vn.unlimit.softether.model.AuthMethod
import vn.unlimit.softether.model.ConnectionConfig
import vn.unlimit.softether.model.Route

/**
 * Tartarus Portal: the SoftEther engine for the FreeGate tab (free VPN
 * Gate servers), kept behind a clear seam so the Xray path is never
 * touched. This is the FreeGate engine now; the OpenVPN engine
 * ([TartarusOpenVpn]) stays in the build as a fallback until SoftEther
 * is verified on Matin's phone.
 *
 * ## Why SoftEther, and why it replaces OpenVPN here
 *
 * FreeGate servers ARE SoftEther (VPN Gate) servers, so their native
 * protocol is the direct way to reach them — no .ovpn translation. The
 * native protocol runs over HTTPS/TLS on port 443, so it looks like
 * ordinary web traffic; OpenVPN's handshake is fingerprinted and
 * blocked by Iran's DPI, which is why every FreeGate server stuck at
 * "Connecting" on build 16 even with the VPN Gate credentials applied.
 * The engine itself is the public SoftEther-Android-Module
 * (hoang-rio/SoftEther-Android-Module, Apache 2.0), vendored as the
 * `:softether` module; its `SoftEtherVpnService` is a self-contained
 * VpnService (foreground notification, TUN, traffic stats) driven by
 * [ConnectionConfig] intents, exactly like the vpngate-connector
 * reference app wires it.
 *
 * ## State
 *
 * The state is REAL, not optimistic: `SoftEtherVpnService` reports
 * every state change to its static [SoftEtherVpnService.StateListener]
 * (CONNECTING / TLS_HANDSHAKE / PROTOCOL_HANDSHAKE / AUTHENTICATING /
 * SESSION_SETUP / CONNECTED / DISCONNECTING / DISCONNECTED / ERROR),
 * and this object listens to it. `Connected` is true only on the
 * CONNECTED state; a failed handshake never reports connected.
 *
 * Only ONE engine runs at a time: starting SoftEther must stop Xray
 * (and OpenVPN) first, and starting Xray must stop SoftEther first.
 * That arbitration lives in [MainActivity] (it owns both engines'
 * start paths); this object only owns SoftEther's own lifecycle. The
 * caller must also set `SoftEtherVpnService.notificationTargetActivity`
 * to the activity to open from the service notification, before
 * [connect] — the module falls back to the reference app's activity
 * class, which does not exist here.
 */
object TartarusSoftEther {

    /**
     * SoftEther's native TCP port on VPN Gate servers. The .ovpn
     * `remote` port is the OpenVPN port (443 for TCP servers, 1194 for
     * UDP servers), NOT the SoftEther port — SoftEther's native
     * protocol always listens on 443, so the host comes from the
     * .ovpn `remote` line but the port is this constant.
     */
    private const val SOFTETHER_TCP_PORT = 443

    /**
     * VPN Gate's public, documented default credential for its free
     * relay servers (both "vpn"), against the `vpngate` virtual hub.
     * It is not a private secret.
     */
    private const val VPNGATE_USERNAME = "vpn"
    private const val VPNGATE_PASSWORD = "vpn"
    private const val VPNGATE_HUB = "vpngate"

    /**
     * How long a FreeGate connect may stay at "Connecting" before the
     * app gives up with a clear failure instead of hanging forever.
     * The module's own connect timeout is 30 s too, but this is the
     * pill's guarantee: if the service never reports a terminal state,
     * the pill still fails clearly after 30 s.
     */
    private const val CONNECT_TIMEOUT_MS = 30_000L

    /** SoftEther engine state, as the UI shows it. */
    sealed interface SoftEtherState {
        data object Idle : SoftEtherState
        data class Connecting(val serverName: String, val detail: String) : SoftEtherState
        data class Connected(val serverName: String) : SoftEtherState
        data class Failed(val detail: String) : SoftEtherState
    }

    private val _state = MutableStateFlow<SoftEtherState>(SoftEtherState.Idle)
    /** The engine state; the home observes this for the header and FAB. */
    val state: StateFlow<SoftEtherState> = _state.asStateFlow()

    /** True while SoftEther is connecting or connected (the active engine). */
    val isRunning: Boolean
        get() = _state.value is SoftEtherState.Connecting ||
            _state.value is SoftEtherState.Connected

    /**
     * True when the SoftEther classes resolve — i.e. the `:softether`
     * module is in the build. False until it is vendored; `connect()`
     * then reports the engine as missing instead of pretending to
     * connect.
     */
    val isEngineAvailable: Boolean
        get() = try {
            Class.forName("vn.unlimit.softether.SoftEtherVpnService")
            true
        } catch (_: ClassNotFoundException) {
            false
        } catch (_: Throwable) {
            // The class exists but cannot initialize here (plain JVM unit
            // tests: its static init needs Looper). Treat the engine as
            // unavailable instead of throwing — build 18.
            false
        }

    @Volatile
    private var currentServerName: String = ""

    private var stateListener: SoftEtherVpnService.StateListener? = null

    /** The last SoftEther connecting-stage state seen; the timeout and the error report it. */
    @Volatile
    private var lastDetail: String = "CONNECTING"

    /**
     * The connect-timeout handler. Lazy on purpose: creating an Android
     * `Handler` at object-initialisation time breaks the plain JVM unit
     * tests (`Looper.getMainLooper()` is a stub there and throws), and
     * this object is initialised by every [TartarusSoftEtherTest] that
     * touches the pure [mapState]/[buildConnectionConfig]. The handler
     * is only ever used from [connect]/[disconnect] at runtime, where
     * the main looper exists. An eager handler here is what failed
     * builds 14 and 15 in CI for the OpenVPN engine.
     */
    private val timeoutHandler: Handler by lazy { Handler(Looper.getMainLooper()) }
    private var timeoutRunnable: Runnable? = null

    /**
     * Cancels a pending connect timeout. Called when the state leaves
     * Connecting (connected, failed, idle, or an explicit disconnect),
     * so a stale timeout never fails a later connect.
     */
    private fun cancelConnectTimeout() {
        timeoutRunnable?.let { timeoutHandler.removeCallbacks(it) }
        timeoutRunnable = null
    }

    /**
     * Builds the SoftEther [ConnectionConfig] for [server], whose host
     * comes from its .ovpn `remote` line (see [TartarusPanelSync.freeServerRemote]).
     * Pure, so unit tests cover it: the server is a VPN Gate relay, so
     * the credentials are always VPN Gate's public default and the hub
     * is always `vpngate`; the transport is always TCP on port 443.
     * The local TUN address/prefix mirror the vpngate-connector
     * reference app (10.21.0.2/19). Internal for unit tests.
     */
    internal fun buildConnectionConfig(server: TartarusPanelSync.FreeServer, host: String): ConnectionConfig {
        return ConnectionConfig(
            serverHost = host,
            serverPort = SOFTETHER_TCP_PORT,
            username = VPNGATE_USERNAME,
            password = VPNGATE_PASSWORD,
            virtualHub = VPNGATE_HUB,
            sessionName = server.name,
            localAddress = "10.21.0.2",
            prefixLength = 19,
            dnsServer = "8.8.8.8",
            secondaryDnsServer = "8.8.4.4",
            routes = listOf(Route("0.0.0.0", 0)),
            // Tartarus Portal: MTU 1300, not the usual 1500. The tunnel
            // adds SoftEther + TLS + TCP + IP overhead (~60-80 bytes) on
            // top of every inner packet, so a 1500-byte inner packet
            // exceeds the path MTU and is dropped (DF set, and ICMP
            // "fragmentation needed" is blocked in Iran, so the sender
            // never learns to shrink — a PMTU black hole). That is the
            // stall Matin saw on build 20: SoftEther connects, a little
            // data moves (small packets pass), then throughput freezes
            // at 0 bit/s. 1300 leaves room for the overhead even if the
            // carrier path MTU is below 1500. The cost is a few percent
            // more packets; the gain is a tunnel that actually passes
            // traffic.
            mtu = 1300,
            // Tartarus Portal: useTcp = true (build 28), forcing the
            // DATA channel onto TCP and disabling UDP acceleration
            // (RUDP). The handshake goes over TCP 443 + TLS either way;
            // useTcp only gates whether RUDP is set up for data after
            // login. History: builds 20-23 had useTcp = true and stalled
            // (but with half-duplex auto-selected and DNS unpinned —
            // confounds). Build 24 flipped to false (RUDP) on the
            // TCP-over-TCP-meltdown theory; build 25 added full-duplex;
            // both still stalled. The build-27 diagnostics log Matin
            // sent on 2026-12-11 (public-vpn-88) finally shows why this
            // is the next experiment: full-duplex IS active ("Duplex
            // override=true", "Duplex mode: FULL"), RUDP IS negotiated
            // and initialized ("server supports UDP acceleration (v2)",
            // "RUDP client initialized successfully"), both sockets are
            // protected, DHCP succeeds, keepalives are received (session
            // alive) — yet user data is sent=694 bytes (9 pkts),
            // received=0. Everything up to CONNECTED works; only the
            // data plane is dead. The send path prefers RUDP and only
            // falls back to TCP on a send FAILURE or when
            // rudp_is_send_ready sees no recent UDP reception — if UDP
            // packets leave but responses never return (Iran filters UDP
            // return traffic; the module's own benchmarks rank RUDP
            // lowest/unreliable), data vanishes with no fallback. Forcing
            // TCP-only data (with full-duplex + pinned DNS, a combination
            // never tested) removes RUDP entirely: if data flows, RUDP/UDP
            // was the culprit; if it still stalls, the fault is deeper
            // (multi-connection/session/TUN) and the diagnostics log will
            // show it. TCP-over-TCP costs throughput under loss, but that
            // is a degradation, not the total 0-received stall seen here.
            useTcp = true,
            // Tartarus Portal: fullDuplex = true, NOT auto. The module's
            // DuplexModeSelector auto-resolves to HALF-duplex on a
            // cellular link (separate TX and RX connections) unless the
            // device has 4+ cores, 4+ GB RAM and a "strong" link. On
            // Matin's phone it picked half-duplex, and the RX connection
            // never delivers: data goes UP (496 B / 1.2 KB) but 0 B comes
            // DOWN — exactly the stall in his video, on the SAME mobile
            // network where the official SoftEther client (full-duplex,
            // all connections BOTH) works fine. Forcing full-duplex makes
            // the module behave like the official client. If a device is
            // too weak for it, the cost is extra CPU, not a broken tunnel.
            fullDuplex = true,
            authMethod = AuthMethod.AUTO,
            connectTimeoutMs = CONNECT_TIMEOUT_MS.toInt(),
            clientProductName = "Tartarus Portal",
            clientVersion = BuildConfig.VERSION_NAME,
            clientBuild = BuildConfig.VERSION_CODE,
        )
    }

    /**
     * Listens to the SoftEther service's state changes. Idempotent.
     * The [context] is unused — the listener registry is static on the
     * service class, so registration is not tied to a Context — but the
     * parameter is kept so the call sites mirror
     * [TartarusOpenVpn.register].
     */
    @Suppress("UNUSED_PARAMETER")
    fun register(context: Context) {
        if (stateListener != null) return
        // Tartarus Portal: creating the listener touches
        // SoftEtherVpnService, whose static init needs Looper — in plain
        // JVM unit tests that throws ExceptionInInitializerError (build 18:
        // MainViewModelServersChangedTest). Catch it here and leave the
        // listener unregistered; the state stays Idle in tests, and on a
        // real device the class loads fine. The listener is only kept once
        // addStateListener has succeeded.
        try {
            val listener = object : SoftEtherVpnService.StateListener {
                override fun onSoftEtherStateChanged(state: String, assignedIp: String) {
                    try {
                        val next = mapState(state)
                        // A terminal state ends the connect attempt; a stale
                        // timeout must not fail whatever connects next.
                        if (next !is SoftEtherState.Connecting) cancelConnectTimeout()
                        _state.value = next
                    } catch (e: Exception) {
                        LogUtil.e(AppConfig.TAG, "TartarusSoftEther: state listener error", e)
                    }
                }
            }
            SoftEtherVpnService.addStateListener(listener)
            stateListener = listener
        } catch (t: Throwable) {
            LogUtil.e(AppConfig.TAG, "TartarusSoftEther: listener registration unavailable", t)
            stateListener = null
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun unregister(context: Context) {
        val listener = stateListener ?: return
        stateListener = null
        SoftEtherVpnService.removeStateListener(listener)
    }

    /**
     * Maps one SoftEther service state string to engine state. Pure
     * (apart from the [currentServerName]/[lastDetail] it reports), so
     * unit tests cover it: CONNECTED is the only connected state;
     * DISCONNECTED / DISCONNECTING are idle; ERROR is a failure (with
     * the last connecting stage, so the pill says where it got stuck);
     * every intermediate stage (CONNECTING / TLS_HANDSHAKE /
     * PROTOCOL_HANDSHAKE / AUTHENTICATING / SESSION_SETUP) is still
     * connecting. Internal for unit tests.
     */
    internal fun mapState(state: String): SoftEtherState {
        return when (state) {
            SoftEtherVpnService.STATE_CONNECTED -> SoftEtherState.Connected(currentServerName)
            SoftEtherVpnService.STATE_DISCONNECTED,
            SoftEtherVpnService.STATE_DISCONNECTING -> SoftEtherState.Idle
            SoftEtherVpnService.STATE_ERROR -> SoftEtherState.Failed("error:$lastDetail")
            else -> {
                lastDetail = state
                SoftEtherState.Connecting(currentServerName, state)
            }
        }
    }

    /**
     * Starts SoftEther with [server]'s host (from its .ovpn `remote`
     * line). Returns false — and leaves the state at
     * [SoftEtherState.Failed] — when the engine is not in this build,
     * the server has no host, or the service cannot be started. The
     * caller (MainActivity) must have stopped Xray (and OpenVPN) first,
     * hold the VPN permission, and set
     * `SoftEtherVpnService.notificationTargetActivity`; this function
     * only starts the SoftEther service.
     */
    fun connect(context: Context, server: TartarusPanelSync.FreeServer): Boolean {
        val host = TartarusPanelSync.freeServerRemote(server)?.first
        if (host.isNullOrBlank()) {
            _state.value = SoftEtherState.Failed("no-config")
            return false
        }
        if (!isEngineAvailable) {
            LogUtil.e(AppConfig.TAG, "TartarusSoftEther: engine not in this build (see TartarusSoftEther doc)")
            _state.value = SoftEtherState.Failed("engine-missing")
            return false
        }
        return try {
            val config = buildConnectionConfig(server, host)
            val intent = Intent(context, SoftEtherVpnService::class.java).apply {
                action = SoftEtherVpnService.ACTION_CONNECT
                putExtra(SoftEtherVpnService.EXTRA_CONFIG, config)
            }
            currentServerName = server.name
            lastDetail = "CONNECTING"
            _state.value = SoftEtherState.Connecting(server.name, "CONNECTING")
            // minSdk is 29, so startForegroundService (API 26+) needs
            // no version check; the service takes the foreground slot
            // itself within the deadline.
            context.startForegroundService(intent)
            // Fail clearly after 30 s instead of showing "Connecting…"
            // indefinitely. The check is re-read at fire time, so a
            // connect that already finished is never failed by a stale
            // timeout.
            cancelConnectTimeout()
            val startedServer = server.name
            timeoutRunnable = Runnable {
                val current = _state.value
                if (current is SoftEtherState.Connecting && current.serverName == startedServer) {
                    LogUtil.e(
                        AppConfig.TAG,
                        "TartarusSoftEther: connect timed out for $startedServer at $lastDetail",
                    )
                    // Application context: the activity that started
                    // the connect may be gone 30 s later.
                    disconnect(context.applicationContext)
                    _state.value = SoftEtherState.Failed("timeout:$lastDetail")
                }
            }.also { timeoutHandler.postDelayed(it, CONNECT_TIMEOUT_MS) }
            true
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "TartarusSoftEther: connect failed for ${server.id}", e)
            _state.value = SoftEtherState.Failed("start-failed")
            false
        }
    }

    /**
     * Stops the tunnel by sending the service its ACTION_DISCONNECT
     * intent — the same call the vpngate-connector reference app makes.
     * Always attempts the stop (no early return on state): after a
     * failed connect the service may still be retrying while the state
     * already says idle — leaving it running would hold the TUN while
     * Xray tries to start.
     */
    fun disconnect(context: Context) {
        cancelConnectTimeout()
        _state.value = SoftEtherState.Idle
        if (!isEngineAvailable) return
        try {
            val intent = Intent(context, SoftEtherVpnService::class.java).apply {
                action = SoftEtherVpnService.ACTION_DISCONNECT
            }
            context.startService(intent)
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "TartarusSoftEther: disconnect failed", e)
        }
    }
}
