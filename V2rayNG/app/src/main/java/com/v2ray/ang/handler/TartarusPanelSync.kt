package com.v2ray.ang.handler

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Tartarus Portal: fetches the server list from the Phantom VPN admin panel and
 * turns it into PattNG profiles.
 *
 * The panel is the web admin Matin already uses. The app reaches it through
 * https://tartarus.cv/ (Matin's domain on the Holland server, reverse-proxying
 * to the panel Worker) because workers.dev is filtered in Iran and the list
 * must refresh without a VPN (2026-12-11). Its GET /api/config is public (no
 * login), so the app can fetch it directly. Each premium server is the exact
 * proxy URI Matin pasted (vless:// / trojan:// / vmess:// ...), stored
 * verbatim in the entry's `uri` field, and the app imports that URI directly
 * through the existing [AngConfigManager.importBatchConfig] and the existing
 * VlessFmt/TrojanFmt/... parsers — no conversion, so nothing can be lost.
 * The free VPN Gate servers are cached on device and shown in the FreeGate
 * tab (list only — the OpenVPN engine is a later step).
 *
 * The sing-box `outbound` next to the URI is only a parsed preview for the
 * admin UI. It is NOT used to build a profile when `uri` exists: the old
 * URI -> sing-box -> URI round trip was lossy (spiderX / encryption / flow /
 * transport could be mangled or dropped) and a panel server could say
 * "Connected" while passing no traffic. Entries without a `uri` (added as
 * raw sing-box JSON, which has no URI) still go through the legacy
 * [premiumEntryToUri] conversion, clearly marked as such.
 *
 * The core/Xray connect path is untouched: a fetched server is just a normal
 * profile once it lands in the store.
 */
object TartarusPanelSync {

    /** The panel endpoint. Public — no auth, the app has no login. */
    const val PANEL_CONFIG_URL = "https://tartarus.cv/api/config"

    /** The subscription group the panel-fetched premium servers live in. */
    const val PANEL_GROUP_ID = "tartarus-panel"

    /** Result of a successful refresh. */
    data class PanelSyncResult(
        /** How many premium servers were imported from the panel. */
        val premiumImported: Int,
        /** How many free VPN Gate servers the panel returned. */
        val freeCount: Int,
    )

    /** A free VPN Gate server, as the FreeGate tab shows it. */
    data class FreeServer(
        val id: String,
        val name: String,
        val country: String,
        val countryCode: String,
        val ping: Int?,
        val score: Int?,
        val proto: String?,
        /**
         * The server's .ovpn config, base64 (the panel's `ovpn_base64`).
         * The OpenVPN engine decodes this when the server is connected;
         * null for entries the panel served without a config.
         */
        val ovpnBase64: String? = null,
    )

    /**
     * App remote-config, as the admin panel serves it in /api/config
     * `app_config`: links Matin sets in the panel (Telegram channel,
     * support URL) that the app picks up on its next refresh — no app
     * update needed to change them. Empty until he sets them. Field
     * names are snake_case to match the panel JSON (plain Gson, no
     * naming policy), like `warp_enabled` above.
     */
    data class TartarusAppConfig(
        val telegram_channel: String = "",
        val support_url: String = "",
    )

    /** The /api/config shape — only the fields the app needs. */
    private class PanelConfig {
        var version: Int = 0
        var warp_enabled: Boolean = false
        var free: List<JsonObject>? = null
        var premium: List<JsonObject>? = null
        var app_config: TartarusAppConfig? = null
    }

    /**
     * Makes sure the two groups the Tartarus home uses exist, creating them
     * when they are missing. Idempotent; existing groups are left alone.
     *
     * - [PANEL_GROUP_ID]: the panel-fetched premium servers (Servers tab).
     * - [AppConfig.DEFAULT_SUBSCRIPTION_ID]: the manually-added servers
     *   (Custom Configs tab). This is the default group, so servers Matin
     *   already added by hand (e.g. his Sweden config) stay exactly where
     *   they are and show up in the Custom Configs tab.
     */
    fun ensureTartarusGroups() {
        if (MmkvManager.decodeSubscription(PANEL_GROUP_ID) == null) {
            MmkvManager.tryEncodeSubscription(
                PANEL_GROUP_ID,
                SubscriptionItem().apply { remarks = "Tartarus Portal" },
            )
        }
        if (MmkvManager.decodeSubscription(AppConfig.DEFAULT_SUBSCRIPTION_ID) == null) {
            MmkvManager.tryEncodeSubscription(
                AppConfig.DEFAULT_SUBSCRIPTION_ID,
                SubscriptionItem().apply { remarks = "Custom Configs" },
            )
        }
    }

    /**
     * Fetches /api/config and applies it. Returns the result on a successful
     * fetch, or null when the fetch failed or the panel answered with
     * something unusable — the caller then keeps the cached list and shows
     * a short "could not refresh" state. Never throws, never wipes the
     * stored servers on failure.
     */
    fun refreshFromPanel(): PanelSyncResult? {
        return try {
            val body = HttpUtil.getUrlContent(
                UrlContentRequest(url = PANEL_CONFIG_URL, timeout = 15000),
            ) ?: return null
            val config = JsonUtil.fromJsonSafe(body, PanelConfig::class.java) ?: return null

            ensureTartarusGroups()

            // Premium: the panel serves each server's exact proxy URI in
            // `uri`; import those lines verbatim through the existing batch
            // import (replace the panel group with what the panel currently
            // lists; the panel is the source of truth). Entries without a
            // `uri` (raw sing-box JSON) fall back to the legacy outbound
            // conversion below.
            val uriLines = config.premium.orEmpty()
                .mapNotNull { entry -> premiumEntryToUriLine(entry) }
            val imported = if (uriLines.isNotEmpty()) {
                AngConfigManager.importBatchConfig(
                    uriLines.joinToString("\n"),
                    PANEL_GROUP_ID,
                    append = false,
                ).first
            } else {
                // The panel lists no premium servers. Do not wipe a
                // previously fetched list on an empty answer; the panel is
                // simply empty (Matin has not pasted a server yet) and the
                // cached servers stay until he adds one.
                MmkvManager.decodeServerList(PANEL_GROUP_ID).size
            }

            // Free: cache the raw list on device so the FreeGate tab works
            // offline; the OpenVPN engine is a later step, these are list-only.
            val freeList = config.free.orEmpty()
            MmkvManager.encodeTartarusFreeServers(JsonUtil.toJson(freeList))

            // App remote-config: cache it so Settings can use the panel's
            // links offline and without an app update. Only overwrite when
            // the panel sent one; an absent block leaves the last value.
            config.app_config?.let {
                MmkvManager.encodeTartarusAppConfig(JsonUtil.toJson(it))
            }

            PanelSyncResult(premiumImported = imported, freeCount = freeList.size)
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "TartarusPanelSync: panel refresh failed", e)
            null
        }
    }

    /** The free servers cached on device (from the last successful fetch). */
    fun cachedFreeServers(): List<FreeServer> {
        val json = MmkvManager.decodeTartarusFreeServers() ?: return emptyList()
        return parseFreeServers(json)
    }

    /**
     * The app remote-config cached on device (from the last successful
     * fetch): the panel's links, e.g. the Telegram channel. Empty values
     * until Matin sets them in the admin panel. Settings and About read
     * this at tap time, so a panel change applies on the next refresh
     * with no app update.
     */
    fun cachedAppConfig(): TartarusAppConfig {
        val json = MmkvManager.decodeTartarusAppConfig() ?: return TartarusAppConfig()
        return parseAppConfig(json)
    }

    /**
     * Parses a cached `app_config` JSON object into [TartarusAppConfig].
     * Pure, so unit tests can cover it without storage. Missing or
     * malformed input yields the empty default. Internal for unit tests.
     */
    internal fun parseAppConfig(json: String): TartarusAppConfig {
        return JsonUtil.fromJsonSafe(json, TartarusAppConfig::class.java)
            ?: TartarusAppConfig()
    }

    /**
     * Parses a cached /api/config `free` list (a JSON array) into
     * [FreeServer]s. Pure, so unit tests can cover it without storage.
     * Entries without an `id` are skipped; `ovpn_base64` is kept verbatim
     * for the OpenVPN engine (null when the panel served no config).
     * Internal for unit tests.
     */
    internal fun parseFreeServers(json: String): List<FreeServer> {
        val array = JsonUtil.fromJsonSafe(json, JsonArray::class.java) ?: return emptyList()
        return array.mapNotNull { element ->
            if (!element.isJsonObject) return@mapNotNull null
            val obj = element.asJsonObject
            val id = obj.getString("id") ?: return@mapNotNull null
            FreeServer(
                id = id,
                name = obj.getString("name") ?: id,
                country = obj.getString("country") ?: "",
                countryCode = obj.getString("country_code") ?: "",
                ping = obj.getInt("ping"),
                score = obj.getInt("score"),
                proto = obj.getString("ovpn_proto"),
                ovpnBase64 = obj.getString("ovpn_base64"),
            )
        }
    }

    /**
     * One premium panel entry as a proxy URI line for the batch import.
     * Prefers the entry's verbatim `uri` (the exact link Matin pasted) —
     * that is the normal path and loses nothing. Only when an entry has no
     * `uri` (added as raw sing-box JSON) does it fall back to the legacy
     * [premiumEntryToUri] conversion. Internal for unit tests.
     */
    internal fun premiumEntryToUriLine(entry: JsonObject): String? {
        entry.getString("uri")?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        return premiumEntryToUri(entry)
    }

    /**
     * LEGACY fallback only: one premium panel entry (a sing-box outbound)
     * as a proxy URI the existing parsers understand, or null when the entry
     * has no usable server or its type has no URI form (e.g. WireGuard,
     * which needs a dedicated builder and is not a proxy URI). Used only
     * for entries without a `uri` field (added as raw sing-box JSON). The
     * round trip is lossy — fields the outbound does not carry (or carries
     * under another shape, e.g. an http transport host list, the TLS
     * insecure flag) do not survive it — so never use it when `uri` exists.
     * Internal for unit tests.
     */
    internal fun premiumEntryToUri(entry: JsonObject): String? {
        val outbound = entry.getObj("outbound") ?: return null
        val type = (entry.getString("type") ?: outbound.getString("type"))?.lowercase() ?: return null
        val server = outbound.getString("server") ?: return null
        val port = outbound.getInt("server_port") ?: return null
        val name = entry.getString("name") ?: server
        return when (type) {
            "vless" -> vlessUri(outbound, server, port, name)
            "trojan" -> trojanUri(outbound, server, port, name)
            "vmess" -> vmessUri(outbound, server, port, name)
            "shadowsocks" -> shadowsocksUri(outbound, server, port, name)
            "socks" -> socksUri(outbound, server, port, name)
            "http" -> httpUri(outbound, server, port, name)
            "hysteria2" -> hysteria2Uri(outbound, server, port, name)
            else -> null
        }
    }

    // ---- per-type URI builders (sing-box outbound -> proxy URI) ----

    private fun vlessUri(outbound: JsonObject, server: String, port: Int, name: String): String? {
        val uuid = outbound.getString("uuid") ?: return null
        val query = LinkedHashMap<String, String>()
        query["encryption"] = outbound.getString("encryption") ?: "none"
        addTlsParams(outbound, query)
        addTransportParams(outbound, query)
        outbound.getString("flow")?.let { query["flow"] = it }
        return "vless://${encodeUserInfo(uuid)}@$server:$port?${queryString(query)}#${encode(name)}"
    }

    private fun trojanUri(outbound: JsonObject, server: String, port: Int, name: String): String? {
        val password = outbound.getString("password") ?: return null
        val query = LinkedHashMap<String, String>()
        addTlsParams(outbound, query)
        addTransportParams(outbound, query)
        return "trojan://${encodeUserInfo(password)}@$server:$port?${queryString(query)}#${encode(name)}"
    }

    private fun vmessUri(outbound: JsonObject, server: String, port: Int, name: String): String? {
        val uuid = outbound.getString("uuid") ?: return null
        val vmess = JsonObject().apply {
            addProperty("v", "2")
            addProperty("ps", name)
            addProperty("add", server)
            addProperty("port", port)
            addProperty("id", uuid)
            addProperty("aid", outbound.getInt("alter_id") ?: 0)
            addProperty("scy", outbound.getString("security") ?: "auto")
            val transport = outbound.getObj("transport")
            addProperty("net", transport?.getString("type") ?: "tcp")
            addProperty("type", "none")
            addProperty("host", transportHost(transport) ?: "")
            addProperty("path", transport?.getString("path") ?: "")
            val tls = outbound.getObj("tls")
            val reality = tls?.getObj("reality")
            addProperty("tls", if (reality != null || tls?.getBool("enabled") == true) "tls" else "")
            addProperty("sni", tls?.getString("server_name") ?: "")
            addProperty("fp", tls?.getObj("utls")?.getString("fingerprint") ?: "")
            addProperty("alpn", tls?.getStringArray("alpn")?.joinToString(",") ?: "")
        }
        val base64 = Base64.getEncoder().encodeToString(JsonUtil.toJson(vmess).toByteArray(StandardCharsets.UTF_8))
        return "vmess://$base64"
    }

    private fun shadowsocksUri(outbound: JsonObject, server: String, port: Int, name: String): String? {
        val method = outbound.getString("method") ?: return null
        val password = outbound.getString("password") ?: return null
        val userInfo = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("$method:$password".toByteArray(StandardCharsets.UTF_8))
        return "ss://$userInfo@$server:$port#${encode(name)}"
    }

    private fun socksUri(outbound: JsonObject, server: String, port: Int, name: String): String? {
        val user = outbound.getString("username")
        val pass = outbound.getString("password")
        val userInfo = if (user != null) {
            encodeUserInfo(user) + if (pass != null) ":${encodeUserInfo(pass)}" else ""
        } else {
            ""
        }
        val prefix = if (userInfo.isNotEmpty()) "$userInfo@" else ""
        return "socks://$prefix$server:$port#${encode(name)}"
    }

    private fun httpUri(outbound: JsonObject, server: String, port: Int, name: String): String? {
        val user = outbound.getString("username")
        val pass = outbound.getString("password")
        val userInfo = if (user != null) {
            encodeUserInfo(user) + if (pass != null) ":${encodeUserInfo(pass)}" else ""
        } else {
            ""
        }
        val prefix = if (userInfo.isNotEmpty()) "$userInfo@" else ""
        return "http://$prefix$server:$port#${encode(name)}"
    }

    private fun hysteria2Uri(outbound: JsonObject, server: String, port: Int, name: String): String? {
        val password = outbound.getString("password") ?: return null
        val query = LinkedHashMap<String, String>()
        query["security"] = "tls"
        val tls = outbound.getObj("tls")
        tls?.getString("server_name")?.let { query["sni"] = it }
        tls?.getStringArray("alpn")?.joinToString(",")?.let { query["alpn"] = it }
        return "hysteria2://${encodeUserInfo(password)}@$server:$port?${queryString(query)}#${encode(name)}"
    }

    // ---- shared TLS / transport mapping ----

    /**
     * TLS + Reality of a sing-box outbound as the query params the existing
     * parsers read (security/sni/fp/alpn/pbk/sid/spx).
     */
    private fun addTlsParams(outbound: JsonObject, query: MutableMap<String, String>) {
        val tls = outbound.getObj("tls")
        val reality = tls?.getObj("reality")
        if (reality != null) {
            query["security"] = "reality"
            reality.getString("public_key")?.let { query["pbk"] = it }
            reality.getString("short_id")?.let { query["sid"] = it }
            reality.getString("spider_x")?.let { query["spx"] = it }
        } else if (tls?.getBool("enabled") == true) {
            query["security"] = "tls"
        } else {
            query["security"] = "none"
        }
        tls?.getString("server_name")?.let { query["sni"] = it }
        tls?.getObj("utls")?.getString("fingerprint")?.let { query["fp"] = it }
        tls?.getStringArray("alpn")?.joinToString(",")?.let { query["alpn"] = it }
    }

    /**
     * Transport of a sing-box outbound as the query params the existing
     * parsers read (type/host/path/serviceName).
     */
    private fun addTransportParams(outbound: JsonObject, query: MutableMap<String, String>) {
        val transport = outbound.getObj("transport") ?: return
        val type = transport.getString("type") ?: return
        query["type"] = type
        when (type.lowercase()) {
            "grpc" -> transport.getString("service_name")?.let { query["serviceName"] = it }
            else -> {
                transportHost(transport)?.let { query["host"] = it }
                transport.getString("path")?.let { query["path"] = it }
            }
        }
    }

    /** The Host header of a websocket/http transport, if it has one. */
    private fun transportHost(transport: JsonObject?): String? {
        if (transport == null) return null
        return transport.getObj("headers")?.getString("Host")
            ?: transport.getString("host")
    }

    // ---- small JSON / encoding helpers ----

    private fun JsonObject.getString(key: String): String? {
        val element = get(key) ?: return null
        if (!element.isJsonPrimitive) return null
        val primitive = element.asJsonPrimitive
        return if (primitive.isString) primitive.asString else null
    }

    private fun JsonObject.getInt(key: String): Int? {
        val element = get(key) ?: return null
        if (!element.isJsonPrimitive) return null
        val primitive = element.asJsonPrimitive
        return if (primitive.isNumber) primitive.asInt else null
    }

    private fun JsonObject.getBool(key: String): Boolean? {
        val element = get(key) ?: return null
        if (!element.isJsonPrimitive) return null
        val primitive = element.asJsonPrimitive
        return if (primitive.isBoolean) primitive.asBoolean else null
    }

    private fun JsonObject.getObj(key: String): JsonObject? {
        val element = get(key) ?: return null
        return if (element.isJsonObject) element.asJsonObject else null
    }

    private fun JsonObject.getStringArray(key: String): List<String>? {
        val element = get(key) ?: return null
        if (!element.isJsonArray) return null
        val array: JsonArray = element.asJsonArray
        return array.mapNotNull { item ->
            if (item.isJsonPrimitive && item.asJsonPrimitive.isString) item.asString else null
        }.ifEmpty { null }
    }

    private fun queryString(query: Map<String, String>): String =
        query.entries.joinToString("&") { (key, value) -> "$key=${encode(value)}" }

    /** URL-encodes a query/fragment value (spaces as %20, not +). */
    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    /** URL-encodes a userinfo value (uuid / password). */
    private fun encodeUserInfo(value: String): String = encode(value)

    // ---- device-side ping for FreeGate servers ----

    /**
     * Measures a FreeGate server's latency FROM THIS DEVICE (not from the
     * panel/worker): a TCP connect to the server's OpenVPN endpoint taken
     * from its own .ovpn config. The panel's `ping` comes from VPN Gate's
     * feed, measured on their network — it says nothing about Matin's
     * latency from Iran, so the FreeGate tab shows this measurement
     * instead whenever one exists.
     *
     * A refused connect still counts: the host answered with a RST, which
     * took about one RTT. A timeout (no answer at all) returns null.
     * Runs on [Dispatchers.IO]; never throws.
     */
    suspend fun measureFreeServerPing(server: FreeServer, timeoutMs: Int = 3000): Long? {
        val (host, port) = freeServerRemote(server) ?: return null
        return try {
            withContext(Dispatchers.IO) {
                val start = System.nanoTime()
                try {
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress(host, port), timeoutMs)
                    }
                } catch (e: ConnectException) {
                    // Refused: the host answered with a RST — that round
                    // trip is still a valid latency measurement.
                }
                (System.nanoTime() - start) / 1_000_000
            }
        } catch (e: Exception) {
            LogUtil.d("TartarusPanelSync", "TCP ping failed for ${server.id}: ${e.message}")
            null
        }
    }

    /** The OpenVPN endpoint (host, port) from a FreeGate server's .ovpn.
     * Internal for unit tests: the device ping depends on this parse. */
    internal fun freeServerRemote(server: FreeServer): Pair<String, Int>? {
        val b64 = server.ovpnBase64 ?: return null
        val config = try {
            String(Base64.getDecoder().decode(b64.replace("\\s".toRegex(), "")), StandardCharsets.UTF_8)
        } catch (e: IllegalArgumentException) {
            return null
        }
        // The first `remote <host> <port>` line is the OpenVPN endpoint.
        val match = Regex("^remote\\s+(\\S+)\\s+(\\d+)", RegexOption.MULTILINE).find(config)
            ?: return null
        val port = match.groupValues[2].toIntOrNull() ?: return null
        return match.groupValues[1] to port
    }
}
