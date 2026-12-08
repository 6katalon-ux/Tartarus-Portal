package com.v2ray.ang.handler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import com.v2ray.ang.AppConfig
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.StringReader

/**
 * Tartarus Portal: the OpenVPN engine for the FreeGate tab (free VPN Gate
 * servers), kept behind a clear seam so the Xray path is never touched.
 *
 * ## Why this file loads ics-openvpn reflectively
 *
 * ics-openvpn (`de.blinkt.openvpn`) is NOT published as a library: there
 * is no Maven Central artifact, and its JitPack artifact is an APK, not
 * an AAR — so it cannot be a Gradle dependency. The only way to ship it
 * is to vendor its source as a `:openvpn` module (the old Phantom app did
 * that), which needs a CMake + SWIG native build in CI that this repo's
 * workflow does not have yet. Vendoring it blind would risk the main
 * build — and Matin's Sweden/Xray APK — so the engine binary is NOT in
 * this build yet.
 *
 * This file therefore loads every ics-openvpn class reflectively and
 * reports [isEngineAvailable] = false until the module is vendored. The
 * UI, the selection, the state machine and the one-engine arbitration
 * (see [MainActivity]) are all real and work now; the moment the
 * `:openvpn` module lands, `connect()` starts working with NO code
 * change here — every reflective call below is a 1:1 copy of the direct
 * calls the old Phantom app's OpenVpnConnector made against the same
 * library (ConfigParser -> VpnProfile -> ProfileManager ->
 * OpenVPNService, stop via IOpenVPNServiceInternal.stopVPN).
 *
 * ## Vendoring checklist (the follow-up that makes FreeGate connect)
 *
 * 1. Copy the old app's adapted module (`~/workspace/your_files/
 *    phantom-vpn/phantom-vpn-app/openvpn/`) into this repo as a
 *    `:openvpn` module and `include(":openvpn")` in
 *    `V2rayNG/settings.gradle.kts`.
 * 2. In `V2rayNG/app/build.gradle.kts`: `implementation(project(":openvpn"))`
 *    plus `missingDimensionStrategy("implementation", "skeleton")` and
 *    `missingDimensionStrategy("ovpnimpl", "ovpn23")` (the library's
 *    flavor dimensions), and drop/align its pinned `ndkVersion` with
 *    the NDK the CI workflow installs.
 * 3. In `.github/workflows/build.yml`: install SWIG 3+ and CMake — the
 *    library's native build (`FIND_PACKAGE(SWIG 3.0 REQUIRED)`) fails
 *    without them — and expect a much longer cold build (the OpenVPN
 *    2.x + 3.x + OpenSSL native build).
 * 4. Re-verify the Sweden/Xray build in CI after the change.
 *
 * ## State
 *
 * The state is REAL, not optimistic: ics-openvpn broadcasts every state
 * change on `de.blinkt.openvpn.VPN_STATUS` (extra `detailstatus`), and
 * this object listens to it. `Connected` is true only on the CONNECTED
 * broadcast; a failed handshake never reports connected.
 *
 * Only ONE engine runs at a time: starting OpenVPN must stop Xray first,
 * and starting Xray must stop OpenVPN first. That arbitration lives in
 * [MainActivity] (it owns both engines' start paths); this object only
 * owns OpenVPN's own lifecycle.
 */
object TartarusOpenVpn {

    /** The ics-openvpn status broadcast action. */
    const val ACTION_VPN_STATUS = "de.blinkt.openvpn.VPN_STATUS"

    /** The ics-openvpn `detailstatus` extra values this object maps. */
    private const val DETAIL_CONNECTED = "CONNECTED"
    private const val DETAIL_DISCONNECTED = "DISCONNECTED"
    private const val DETAIL_EXITING = "EXITING"
    private const val DETAIL_NOPROCESS = "NOPROCESS"
    private const val DETAIL_AUTH_FAILED = "AUTH_FAILED"

    // The ics-openvpn constants, copied verbatim from its OpenVPNService
    // (de.blinkt.openvpn.core.OpenVPNService): the reflective start/stop
    // below must use these exact strings.
    private const val OPENVPN_START_SERVICE_ACTION = "de.blinkt.openvpn.START_SERVICE"
    private const val OPENVPN_EXTRA_START_REASON = "de.blinkt.openvpn.startReason"

    /** OpenVPN engine state, as the UI shows it. */
    sealed interface OpenVpnState {
        data object Idle : OpenVpnState
        data class Connecting(val serverName: String, val detail: String) : OpenVpnState
        data class Connected(val serverName: String) : OpenVpnState
        data class Failed(val detail: String) : OpenVpnState
    }

    private val _state = MutableStateFlow<OpenVpnState>(OpenVpnState.Idle)
    /** The engine state; the home observes this for the header and FAB. */
    val state: StateFlow<OpenVpnState> = _state.asStateFlow()

    /** True while OpenVPN is connecting or connected (the active engine). */
    val isRunning: Boolean
        get() = _state.value is OpenVpnState.Connecting ||
            _state.value is OpenVpnState.Connected

    /**
     * True when the ics-openvpn classes resolve — i.e. the `:openvpn`
     * module is in the build. False until it is vendored (see the class
     * doc); `connect()` then reports the engine as missing instead of
     * pretending to connect.
     */
    val isEngineAvailable: Boolean
        get() = try {
            Class.forName("de.blinkt.openvpn.core.ConfigParser")
            true
        } catch (_: ClassNotFoundException) {
            false
        }

    @Volatile
    private var currentServerName: String = ""

    private var receiver: BroadcastReceiver? = null

    /** Listens to the ics-openvpn status broadcasts. Idempotent. */
    fun register(context: Context) {
        if (receiver != null) return
        val appCtx = context.applicationContext
        receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                try {
                    val detail = intent?.getStringExtra("detailstatus") ?: return
                    _state.value = mapDetailStatus(detail)
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "TartarusOpenVpn: status broadcast error", e)
                }
            }
        }
        val filter = IntentFilter(ACTION_VPN_STATUS)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appCtx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                appCtx.registerReceiver(receiver, filter)
            }
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "TartarusOpenVpn: receiver register failed", e)
            receiver = null
        }
    }

    fun unregister(context: Context) {
        val r = receiver ?: return
        receiver = null
        try {
            context.applicationContext.unregisterReceiver(r)
        } catch (_: Exception) {
            // Already unregistered; the receiver is gone either way.
        }
    }

    /**
     * Maps one ics-openvpn `detailstatus` value to engine state.
     * Pure, so unit tests cover it: CONNECTED is the only connected
     * state; DISCONNECTED / EXITING / NOPROCESS are idle; AUTH_FAILED is
     * a failure; everything else (CONNECTING / WAIT / AUTH / GET_CONFIG /
     * ASSIGN_IP / RECONNECTING / ...) is still connecting.
     * Internal for unit tests.
     */
    internal fun mapDetailStatus(detail: String): OpenVpnState {
        return when (detail) {
            DETAIL_CONNECTED -> OpenVpnState.Connected(currentServerName)
            DETAIL_DISCONNECTED, DETAIL_EXITING, DETAIL_NOPROCESS -> OpenVpnState.Idle
            DETAIL_AUTH_FAILED -> OpenVpnState.Failed(detail)
            else -> OpenVpnState.Connecting(currentServerName, detail)
        }
    }

    /**
     * Starts OpenVPN with [server]'s .ovpn config (decoded from its
     * base64 `ovpn_base64`). Returns false — and leaves the state at
     * [OpenVpnState.Failed] — when the engine is not in this build, the
     * server has no config, or the config cannot be parsed/started.
     * The caller (MainActivity) must have stopped Xray first and hold
     * the VPN permission; this function only starts the OpenVPN service.
     */
    fun connect(context: Context, server: TartarusPanelSync.FreeServer): Boolean {
        val ovpnText = server.ovpnBase64?.let { base64 ->
            try {
                String(android.util.Base64.decode(base64, android.util.Base64.DEFAULT))
            } catch (e: IllegalArgumentException) {
                LogUtil.e(AppConfig.TAG, "TartarusOpenVpn: bad base64 .ovpn for ${server.id}", e)
                null
            }
        }
        if (ovpnText.isNullOrBlank()) {
            _state.value = OpenVpnState.Failed("no-config")
            return false
        }
        if (!isEngineAvailable) {
            LogUtil.e(AppConfig.TAG, "TartarusOpenVpn: engine not in this build (see TartarusOpenVpn doc)")
            _state.value = OpenVpnState.Failed("engine-missing")
            return false
        }
        return try {
            // The library reads its "ovpn3" flag from the default shared
            // preferences (PreferenceManager); write it the same way it
            // reads it, so the OpenVPN 3 core is used instead of the
            // legacy OpenVPN 2 binary. Written with the modern API to
            // the same "<package>_preferences" file — no deprecated
            // PreferenceManager call needed.
            context.getSharedPreferences(
                "${context.packageName}_preferences",
                Context.MODE_PRIVATE,
            ).edit().putBoolean("ovpn3", true).apply()

            // ConfigParser -> VpnProfile, exactly as the old app did it.
            val parserClass = Class.forName("de.blinkt.openvpn.core.ConfigParser")
            val parser = parserClass.getDeclaredConstructor().newInstance()
            parserClass.getMethod("parseConfig", java.io.Reader::class.java)
                .invoke(parser, StringReader(ovpnText))
            val profile = parserClass.getMethod("convertProfile").invoke(parser)
                ?: throw IllegalStateException("ConfigParser.convertProfile returned null")
            val profileClass = profile.javaClass
            profileClass.getField("mName").set(profile, "Tartarus Portal — ${server.name}")
            val profileManagerClass = Class.forName("de.blinkt.openvpn.core.ProfileManager")
            profileManagerClass.getMethod(
                "setTemporaryProfile",
                Context::class.java,
                profileClass,
            ).invoke(null, context, profile)

            // Start OpenVPNService (a VpnService): no profile is kept
            // between runs — the list is re-fetched from the panel.
            val serviceClass = Class.forName("de.blinkt.openvpn.core.OpenVPNService")
            val intent = Intent(context, serviceClass).apply {
                putExtra(OPENVPN_EXTRA_START_REASON, "Tartarus Portal: ${server.name}")
            }
            currentServerName = server.name
            _state.value = OpenVpnState.Connecting(server.name, "CONNECTING")
            context.startService(intent)
            true
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "TartarusOpenVpn: connect failed for ${server.id}", e)
            _state.value = OpenVpnState.Failed("start-failed")
            false
        }
    }

    /**
     * Stops the tunnel by binding to OpenVPNService and calling
     * `stopVPN(false)` — the same call the library's own DisconnectVPN
     * activity makes. Always attempts the stop (no early return on
     * state): after a failed connect the service may still be retrying
     * while the state already says idle — leaving it running would leak
     * retries and hold the TUN while Xray tries to start.
     */
    fun disconnect(context: Context) {
        _state.value = OpenVpnState.Idle
        if (!isEngineAvailable) return
        try {
            val serviceClass = Class.forName("de.blinkt.openvpn.core.OpenVPNService")
            val intent = Intent(context, serviceClass).apply {
                action = OPENVPN_START_SERVICE_ACTION
            }
            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: android.content.ComponentName?, service: IBinder?) {
                    try {
                        val apiClass = Class.forName("de.blinkt.openvpn.core.IOpenVPNServiceInternal")
                        val stubClass = Class.forName("de.blinkt.openvpn.core.IOpenVPNServiceInternal\$Stub")
                        val api = stubClass.getMethod("asInterface", IBinder::class.java)
                            .invoke(null, service)
                        apiClass.getMethod("stopVPN", Boolean::class.javaPrimitiveType)
                            .invoke(api, false)
                    } catch (e: Exception) {
                        LogUtil.e(AppConfig.TAG, "TartarusOpenVpn: stop error", e)
                    } finally {
                        try {
                            context.unbindService(this)
                        } catch (_: Exception) {
                            // Already unbound.
                        }
                    }
                }

                override fun onServiceDisconnected(name: android.content.ComponentName?) = Unit
            }
            context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "TartarusOpenVpn: disconnect bind failed", e)
        }
    }
}
