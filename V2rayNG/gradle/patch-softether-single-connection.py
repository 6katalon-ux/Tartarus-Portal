#!/usr/bin/env python3
"""Tartarus: single SoftEther connection (patch the submodule in CI).

The SoftEther-Android-Module requests 4 TCP connections per session
(multi-connection): the login PACK advertises max_connection=4 and the
native client then opens up to 3 additional connections in a background
thread ~0.5 s after CONNECTED.

Matin's build-28 diagnostics log (2026-12-11, version 1.0.9, TCP-only
data, server vpn706343823) shows why that wedges FreeGate: data finally
flowed both ways after RUDP was disabled (sent=6414, received=1035 in
the first second), then both counters froze completely for 10+ s. The
additional connection (slot 0) launched right in that window, its TCP
socket connected, and its TLS handshake then never completed. While an
additional connection is pending, the module's data path stalls in both
directions (sent freezes too, so it is not just the server going quiet).
The previous session in the same log froze the same way
(sent=10679, received=8543, unchanged for 18 s).

There is no ConnectionConfig knob for this (nativeSetMaxConnection
exists in JNI but is never called from Kotlin), so this script patches
the two hardcoded 4s in softether_protocol.c to 1: the login PACK
value the server sees, and the client-side target that gates launching
additional connections (num_additional < max_connection - 1 is never
true when max_connection is 1). Single-connection is also how the
official client behaves with "Number of TCP Connections" set to 1;
throughput is lower than multi-connection but a working tunnel beats a
stalled one. Remove this patch if the module's additional-connection
handling is fixed upstream and multi-connection is re-verified on a
real phone.

This runs in CI after submodule checkout (see .github/workflows/build.yml,
step "Patch SoftEther single connection (no multi-connection)"). Only
the CI working copy is patched; the submodule stays pristine at its
pinned commit. It fails loudly unless exactly 1 occurrence of each
line is replaced, so a future upstream change breaks the build instead
of silently skipping the fix.
"""
import re
import sys
from pathlib import Path

TARGET = Path(
    "V2rayNG/softether/src/main/cpp/softether-core/src/proto/softether_protocol.c"
)

PAT_PACK = re.compile(r'pack_add_int\(&p, "max_connection", 4\);')
PAT_TARGET = re.compile(r"conn->max_connection = 4;")

REPL_PACK = (
    'pack_add_int(&p, "max_connection", 1);'
    "  // Tartarus: single connection; multi-connection wedges the data path"
)
REPL_TARGET = (
    "conn->max_connection = 1;"
    "  // Tartarus: never launch additional connections (see patch script)"
)


def main() -> int:
    text = TARGET.read_text(encoding="utf-8")
    n1 = len(PAT_PACK.findall(text))
    n2 = len(PAT_TARGET.findall(text))
    if n1 != 1 or n2 != 1:
        print(
            f"ERROR: expected 1 login-PACK max_connection and 1 client-target "
            f"max_connection line, found {n1} and {n2} in {TARGET}",
            file=sys.stderr,
        )
        return 1
    text = PAT_PACK.sub(REPL_PACK, text)
    text = PAT_TARGET.sub(REPL_TARGET, text)
    TARGET.write_text(text, encoding="utf-8")
    print(f"Patched SoftEther single-connection in {TARGET} (PACK + target = 1)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
