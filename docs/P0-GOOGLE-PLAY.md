# P0 Google Play audit — baseline and release gate
Baseline: 12ab40017e9cedd4635911ad118a62bafe8ab897 (0.4.3 / v7, successful build #47).
Branch: upgrade/p0-google-play-audit. Main and its installer digest remain unchanged.

## Source findings
- v7 creates one TPROXY inbound (1536) and one SOCKS5 outbound. Hotspot mode reuses them. The current start/stop and apply-policy functions couple both consumers; this is not independent routing.
- Remote DNS is HTTPS via the proxy, IPv4 only. Sniffed DNS packets captured by TPROXY are hijacked. All root traffic returns early from the phone marking and protection chains, so delegated Android system DNS is not proven covered.
- Android's system resolver may execute lookups on behalf of apps; strict Private DNS requires authenticated TLS on port 853. Neither a successful engine HTTPS fetch nor a STUN response demonstrates Android resolver or Play Store success.
- Startup preflight uses a Cloudflare HTTPS IP, not a hostname. Proxy test results do not establish reachability of Google services or the full application path.
- Current native active marker and PID were previously presented as Connected; the audit build labels this as unverified. Profile connect success is not equivalent to app success.
- Current App Routing changes restart the engine under a broad transition guard; current hotspot changes also restart the shared path. Do not treat the planned independent architecture as implemented.
- Baseline CI assembles a debug APK. Its signing identity is not guaranteed persistent between runner jobs; no release signing keys were supplied.

## P0 protocol (real rooted device required)
On the POCO F5, preserve the same profile and test the same Play account/user. Run a passive snapshot and explicit engine probes from Settings > Google Play diagnostics. Repeat snapshots directly after reproducing each failure with the Play Store in the foreground. First run with the proxy off (intentional direct baseline, if acceptable), then on. Test Wi-Fi and mobile data separately. For each network, use the user's chosen strict dns.google configuration and record automatic/off only by explicit consent. Do not change DNS settings automatically.
Capture screen outcomes: home, search, details, new app download, update, and uninterrupted completion; record times and exact Play error codes. Include work profile if relevant and ensure routing policy matches the intended user. Compare resolver validation and socket/rule evidence; these snapshots are not packet captures. If root-exempt system DNS is implicated, collect controlled per-interface DNS/DoT/QUIC packet evidence without payload or credentials, and distinguish bootstrap from app DNS. UDP support and proxy-provider restrictions need a real test; a failed STUN response alone does not identify provider behavior.
Only change network policy after a reproducible causal result. No blanket Google bypass, global IPv6 disable, QUIC disable, or Private DNS setting changes. No claim of a confirmed root cause yet.

## Acceptance gates
Google Play opening/download/update, actual protected device and tether client paths, independent profiles, failure policies, DNS/IPv6 leaks, network transitions, rotation, and all eight hotspot combinations require real-device validation. Do not merge or publish this as a stable upgrade. The diagnostic branch does not implement the requested independent lifecycle, redesign, reconnect, tile, notifications or complete localization. Those are subsequent implementation stages.
## Rollback
Main remains at the original baseline. The audit app adds no persistent root files and does not replace the v7 installer. Remove the audit build or reinstall a correctly signed previous build using normal Android update rules; preserve /data/adb/alsayed-proxy. Do not clear profiles. If the signing identity differs, stop and verify signing before uninstalling.
## Test status
Shell syntax and mocked snapshot tests run in CI. Real-device acceptance: pending. Build outcome must be read from CI, not assumed.

## Follow-up
The native controller now validates the recorded PID executable and checks the presence of project routing hooks. An interrupted or unhealthy active marker remains stoppable. A profile test's displayed duration uses curl total elapsed time (SOCKS5, TLS, HTTP), not only TCP connect time. This is still not end-to-end TPROXY verification. The first audit CI run passed its shell fixture tests but failed Kotlin compilation because the ColumnScope receiver was passed as the Android Intent context; the explicit Activity receiver corrects this.
