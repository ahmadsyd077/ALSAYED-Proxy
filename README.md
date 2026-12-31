# ALSAYED Proxy Manager — Android

Native Android controller for the ALSAYED root TPROXY / sing-box core.

## Current development build
- Refined dark dashboard with status, TCP/UDP checks and exit IP.
- Connect/disconnect and diagnostics through the installed core.
- First-time **Install / update core from APK** includes the original ALSAYED 4.2.3 Final ARM64 v4 installer as an app asset; SHA256 verification is required, including in CI.
- Backup option: import the verified installer from Android's file picker.
- Read-only app-routing/profile information, hotspot mode and logs.
- Independent phone VPNService mode where supported; root TPROXY remains available.

## Requirements
Compatibility candidate: Android 8 (API 26) or later. The root installer selects a native ABI (arm64-v8a, armeabi-v7a, x86_64 or x86) advertised by Android and compatible with the kernel, and requires root plus working TPROXY/netfilter support. This is eligibility, not physical-device certification. Initial install still needs GitHub access. If compatible BusyBox and curl are unavailable, the APK prepares verified copies using Android HTTPS; standalone shell installation still requires an existing bootstrap tool. Phone VPNService does not require root; hotspot features depend on Android and OEM capabilities. You must provide your own SOCKS5 profile.

## First-time setup without aShell
1. Install APK on a rooted compatible device.
2. Open it and press **Install / update core from APK**, or use **Settings → Device compatibility** for a separate read-only check.
3. Approve Root for the check, review the requirements and continue only after the required checks pass. Wait until installation completes; do not update during a connection.
4. Add your SOCKS5 profile using the existing local panel.
5. Refresh status and test connect.

**Limits:** The installer script is bundled, but all binary tools are not bundled. Native profile editing and per-app selection remain unfinished. Clean-install validation is incomplete. DNS leak, IPv6 leak and kill-switch end-to-end safety cannot be inferred from a simple PASS diagnostic.

## Build APK
GitHub → Actions → Build ALSAYED APK → latest successful run → Artifacts.

The CI workflow rejects a bundled installer whose SHA256 differs from the reviewed v4 script.

## Android 16 DNS repair (v5)
The embedded installer includes fallback to system DNS, explicit recursive DNS, and verified TLS DNS-over-HTTPS with resolver IP pinning. It does not disable TLS verification or change the existing TPROXY rules. Initial setup still needs access to GitHub and Cloudflare DNS; end-to-end validation on a new phone remains necessary.

## Consolidated v7 / APK 0.4.2 release candidate
The v6 sequential direct DNS resolver (verified by device installation) is retained. Web and native profile tests now allow 15 s connection and 30 s total; engine prechecks allow 30 s. Standalone script still opens its local web panel, while native installation skips launching the browser and omits the private panel token from its final output. Root, compatible Android 15+ ARM64 and initial binary download access remain required. Egypt end-to-end connection, clean APK setup, leak and kill-switch tests remain pending; this is a debug-signed release candidate.

## 0.4.3 — embedded local Web panel
Home and Settings now offer Open Web panel. The private panel is started via launch.sh url and loaded in an internal WebView, without launching Chrome. HTTP is enabled only for 127.0.0.1; the main page is restricted to port 8787 and the original panel paths. Existing independent HTTPS test links can open externally only after confirmation. No JavaScript-to-root bridge is added. The bundled v7 installer and its digest are unchanged. The native screen refreshes state after returning from the web panel. Device testing remains required.

## P0 audit branch
See [P0 audit and real-device acceptance protocol](docs/P0-GOOGLE-PLAY.md). This is an investigation build, not a stable release. The v7 installer is intentionally unchanged.

## Dashboard development branch (0.5.0-dev)
Emerald Compose light/dark/system themes, three navigation items, profile cards in Home, legacy hotspot mode card (not independent), measured per-profile HTTPS exit metadata, private web URL reveal/copy/share and an indeterminate setup shield. New dashboard resources include English and Arabic; existing legacy screens and all messages are not fully localized. Native edit now preserves saved credentials by default; profile delete is blocked while the old core is active. The independent hotspot engine, recovery/rotation monitoring, notifications/tile and Google Play fix are not implemented. No installer change. Do not merge as a stable release until P0 and all device gates pass.
