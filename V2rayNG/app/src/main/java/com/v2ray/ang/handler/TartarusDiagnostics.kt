package com.v2ray.ang.handler

import com.v2ray.ang.BuildConfig
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * SoftEther diagnostics for the FreeGate stall.
 *
 * Matin tested 1.0.7 on 2026-12-10: Croatia connected, Telegram loaded
 * for a moment, then the connection went to 0-0. The full-duplex fix was
 * verified to be IN the build, so the half-duplex theory was wrong.
 * Four blind fixes failed (MTU, DNS, UDP acceleration, full-duplex), so
 * this screen shows the module's own log lines for Matin to copy and
 * send to Muse. It already paid off: the 1.0.8 log he sent on
 * 2026-12-11 (public-vpn-88) proved full-duplex active, RUDP negotiated
 * + initialized, DHCP OK, keepalives received — yet user data
 * sent=694 (9 pkts), received=0. That pointed at the RUDP/UDP data
 * path, so build 28 forces TCP-only data (useTcp=true) and widens this
 * capture (more keywords, longer logcat window, more lines) so the next
 * log shows the stats/additional-connection/reconnect behavior too.
 * The 1.0.9 log he sent later that day (vpn706343823) showed progress
 * and the next fault: data flowed both ways for the first second
 * (sent=6414, received=1035 — RUDP really was eating data), then both
 * counters froze while the module's additional connection (slot 0) hung
 * mid-TLS-handshake. Build 29 therefore forces a single connection
 * (maxConn=1 via a CI patch, like the DNS patch); this header records
 * it so the next log proves the patch is in effect.
 *
 * An app can read its OWN logcat without any special permission
 * (Android restricts an app to its own process's logs), and the
 * SoftEther module logs from this same process, so `logcat -d` from
 * inside the app sees exactly the lines Muse needs. Nothing leaves
 * the phone except what Matin copies and sends himself.
 */
object TartarusDiagnostics {

    /** Keep at most this many matching lines; the newest matter most. */
    const val MAX_LINES = 400

    /** Logcat lines kept: only lines mentioning the SoftEther data path. */
    private val KEYWORDS = listOf(
        "softether",
        "rudp",
        "duplex",
        "tartarus",
        "dhcp",
        "keepalive",
        "connectioncontroller",
        "nat-t",
        "stats:",
        "additional",
        "reconnect",
        "transmit",
        "sent data",
        "received"
    )

    /**
     * Pure filter, unit-tested: keep lines mentioning the SoftEther data
     * path (case-insensitive), newest [MAX_LINES] of them.
     */
    fun filterDiagnosticLines(lines: List<String>): List<String> {
        val kept = lines.filter { line ->
            val lower = line.lowercase(Locale.US)
            KEYWORDS.any { lower.contains(it) }
        }
        return kept.takeLast(MAX_LINES)
    }

    /**
     * Collect a diagnostics report: a header (app version, time, the
     * exact SoftEther config this build uses, current state) plus the
     * module's recent log lines. Runs `logcat -d -t 2000` and filters
     * it; if logcat fails, the header is still returned with the error.
     * Call off the main thread (the dialog does this on Dispatchers.IO).
     */
    fun collect(softEtherState: TartarusSoftEther.SoftEtherState): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val stateText = when (val se = softEtherState) {
            is TartarusSoftEther.SoftEtherState.Connecting -> "Connecting(${se.serverName} · ${se.detail})"
            is TartarusSoftEther.SoftEtherState.Connected -> "Connected(${se.serverName})"
            is TartarusSoftEther.SoftEtherState.Failed -> "Failed(${se.detail})"
            else -> "Idle"
        }
        val header = buildString {
            appendLine("Tartarus Portal diagnostics — $time")
            appendLine("App version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("SoftEther state: $stateText")
            appendLine("SoftEther config: useTcp=true, maxConn=1, udpRace=off, fullDuplex=true, MTU=1300, DNS=8.8.8.8/8.8.4.4, port=443, hub=vpngate")
            appendLine("Copy this whole text and send it to Muse.")
            appendLine("---")
        }
        val rawLines = try {
            val process = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", "2000"))
            BufferedReader(InputStreamReader(process.inputStream)).use { it.readLines() }
        } catch (e: Exception) {
            return header + "logcat failed: ${e.message}\n"
        }
        val kept = filterDiagnosticLines(rawLines)
        if (kept.isEmpty()) {
            return header + "No SoftEther log lines yet — connect once, then open this again.\n"
        }
        return header + kept.joinToString("\n") + "\n"
    }
}
