#!/usr/bin/env python3
"""Tartarus: force reliable DNS for SoftEther (patch the submodule in CI).

The SoftEther-Android-Module's ConnectionController overrides our configured
DNS (8.8.8.8 / 8.8.4.4, set in TartarusSoftEther.buildConnectionConfig) with
the DNS the VPN Gate server hands out via DHCP:

    dnsServer = if (dhcpResult.dnsServer != "0.0.0.0")
        dhcpResult.dnsServer else config.dnsServer

Volunteer VPN Gate servers often hand out a broken/unreachable DNS, so the
phone resolves nothing: the app shows "Connected" (session + DHCP succeed)
but no website opens and 0 bytes come down. Forcing our known-good DNS
removes that variable. The DHCP IP/gateway are still used; only DNS is
pinned to our config values.

This runs in CI after submodule checkout (see .github/workflows/build.yml,
step "Patch SoftEther DNS (force reliable DNS)"). It patches both the
initial-connect and the reconnect DHCP blocks. It fails loudly unless
exactly 2 occurrences of each line are replaced, so a future upstream
change to those lines breaks the build instead of silently skipping the fix.
"""
import re
import sys
from pathlib import Path

TARGET = Path("V2rayNG/softether/src/main/java/vn/unlimit/softether/controller/ConnectionController.kt")

PAT_DNS = re.compile(
    r'^(\s*)dnsServer = if \(dhcpResult\.dnsServer != "0\.0\.0\.0"\) '
    r'dhcpResult\.dnsServer else config\.dnsServer,$',
    re.M,
)
PAT_DNS2 = re.compile(
    r'^(\s*)secondaryDnsServer = if \(dhcpResult\.dnsServer2 != "0\.0\.0\.0"\) '
    r'dhcpResult\.dnsServer2 else config\.secondaryDnsServer$',
    re.M,
)

REPL_DNS = (
    r'\1dnsServer = config.dnsServer, // Tartarus: always use our reliable DNS '
    r'(8.8.8.8); DHCP DNS from volunteer VPN Gate servers is often broken/unreachable'
)
REPL_DNS2 = (
    r'\1secondaryDnsServer = config.secondaryDnsServer, '
    r'// Tartarus: see above (8.8.4.4)'
)


def main() -> int:
    text = TARGET.read_text(encoding="utf-8")
    n1 = len(PAT_DNS.findall(text))
    n2 = len(PAT_DNS2.findall(text))
    if n1 != 2 or n2 != 2:
        print(
            f"ERROR: expected 2 dnsServer and 2 secondaryDnsServer DHCP-override "
            f"lines, found {n1} and {n2} in {TARGET}",
            file=sys.stderr,
        )
        return 1
    text = PAT_DNS.sub(REPL_DNS, text)
    text = PAT_DNS2.sub(REPL_DNS2, text)
    TARGET.write_text(text, encoding="utf-8")
    print(f"Patched SoftEther DNS in {TARGET} (2 connect + 2 reconnect lines)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
