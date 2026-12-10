package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Diagnostics filter tests (build 26): the log screen must keep the
 * SoftEther data-path lines and drop unrelated noise, newest first
 * capped at MAX_LINES, so Matin can copy a readable report.
 */
class TartarusDiagnosticsTest {

    @Test
    fun filter_keepsSoftEtherAndRudpLines() {
        val lines = listOf(
            "01-01 10:00:00.000  1234  1234 D ConnectionController: startDataForwarding",
            "01-01 10:00:01.000  1234  1234 D SomeOtherTag: something unrelated",
            "01-01 10:00:02.000  1234  1234 D SoftEtherProtocol: RUDP client initialized successfully",
            "01-01 10:00:03.000  1234  1234 I Choreographer: skipped frames"
        )
        val kept = TartarusDiagnostics.filterDiagnosticLines(lines)
        assertEquals(2, kept.size)
        assertTrue(kept[0].contains("ConnectionController"))
        assertTrue(kept[1].contains("RUDP"))
    }

    @Test
    fun filter_matchesCaseInsensitive() {
        val lines = listOf(
            "D DuplexModeSelector: Duplex auto: cores=8 => fullDuplex=true",
            "D KeepAliveManager: keepalive sent"
        )
        val kept = TartarusDiagnostics.filterDiagnosticLines(lines)
        assertEquals(2, kept.size)
    }

    @Test
    fun filter_capsAtMaxLinesKeepingNewest() {
        val lines = (1..(TartarusDiagnostics.MAX_LINES + 50)).map {
            "D SoftEtherProtocol: line $it"
        }
        val kept = TartarusDiagnostics.filterDiagnosticLines(lines)
        assertEquals(TartarusDiagnostics.MAX_LINES, kept.size)
        assertTrue(kept.first().contains("line 51"))
        assertTrue(kept.last().contains("line ${TartarusDiagnostics.MAX_LINES + 50}"))
    }

    @Test
    fun filter_dropsEverythingWhenNoMatch() {
        val lines = listOf(
            "D Choreographer: skipped frames",
            "I ActivityManager: Start proc"
        )
        assertTrue(TartarusDiagnostics.filterDiagnosticLines(lines).isEmpty())
    }
}
