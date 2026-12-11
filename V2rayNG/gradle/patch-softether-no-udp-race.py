#!/usr/bin/env python3
"""Tartarus: no UDP transport-race fallback (patch the submodule in CI).

When the TCP+TLS connect to a SoftEther server fails, the module falls
back to a "parallel UDP race": NAT-T relay, DNS (port 53) and ICMP
transports raced for up to the full connect timeout (30 s). For VPN
Gate relays that race can never succeed — the servers are public
volunteers reached over TCP 443, so a refused / no-route / blackholed
TCP connect means the server is dead or filtered, not that another
transport will get through. All the race does is leave the UI stuck on
"Connecting" with no progress or error (Matin's 2026-12-11 diagnostics
log on 1.0.11: two dead servers refused/no-routed instantly, then sat
in the race until he cancelled by hand; two more blackholed).

Matin directed removing the UDP fallback (2026-12-11). There is no
ConnectionConfig knob for it, so this script patches the fallback
block in softether_protocol.c to fail fast with the TCP error instead
of entering the race. The user then sees a clear failure in seconds
and can pick another server. Remove this patch only if a future
server type genuinely needs NAT-T/UDP traversal and it is re-verified
on a real phone.

This runs in CI after submodule checkout (see .github/workflows/build.yml,
step "Patch SoftEther no UDP race fallback"). Only the CI working copy
is patched; the submodule stays pristine at its pinned commit. It
fails loudly unless exactly 1 occurrence of the block is replaced, so
a future upstream change breaks the build instead of silently
skipping the fix.
"""
import sys
from pathlib import Path

TARGET = Path(
    "V2rayNG/softether/src/main/cpp/softether-core/src/proto/softether_protocol.c"
)

OLD = """        // TCP failed — fall back to parallel UDP transport race: race direct
        // R-UDP and NAT-T relay concurrently (same as UDP-only path).
        if (result != ERR_NONE) {
            LOGD("TCP+TLS failed (%d); falling back to parallel UDP race", result);
            softether_disconnect(conn);
            result = softether_connect_parallel_race(conn, host, resolved_ip, port, connect_host);
            if (result == ERR_NONE && (conn->socket_fd < 0 || conn->ssl == NULL)) {
                LOGE("Parallel race returned success but fd=%d ssl=%p is invalid",
                     conn->socket_fd, conn->ssl);
                softether_disconnect(conn);
                result = ERR_TCP_CONNECT;
            }
        }
"""

NEW = """        // Tartarus Portal: UDP transport race fallback removed (see
        // V2rayNG/gradle/patch-softether-no-udp-race.py). VPN Gate
        // relays are reached over TCP 443; if that fails the server is
        // dead or filtered and the race only hangs "Connecting".
        // Fail fast with the TCP error instead.
        if (result != ERR_NONE) {
            LOGD("TCP+TLS failed (%d); UDP race fallback disabled", result);
            softether_disconnect(conn);
            return result;
        }
"""


def main() -> int:
    text = TARGET.read_text(encoding="utf-8")
    n = text.count(OLD)
    if n != 1:
        print(
            f"ERROR: expected 1 UDP-race fallback block, found {n} in {TARGET}",
            file=sys.stderr,
        )
        return 1
    text = text.replace(OLD, NEW)
    TARGET.write_text(text, encoding="utf-8")
    print(f"Patched SoftEther no-UDP-race fallback in {TARGET}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
