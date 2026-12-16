# ALSAYED Proxy for Android

Native Android UI prototype for the existing **ALSAYED Proxy Manager 4.2.3** root installation.

## Current capabilities
- Native status view (no WebView).
- Start/stop the installed sing-box/TPROXY core with Root.
- Read-only display of app routing, saved profile names, hotspot setting, recent logs.
- Change hotspot mode only while disconnected, via existing audited shell entry point.
- Android 15/16, with ARM64 root installation as the supported core.

## Important limitations
**This first APK is a controller, not a replacement for the existing installer.** Install the ALSAYED shell core on the device first. It does not embed sing-box, curl or BusyBox and does not install the core automatically. Native profile editing, per-app selection and root-managed service lifecycle are later milestones.

No VPNService and no hosted web UI are used by this native controller. The existing core may still operate its local web server independently.

## Build from phone
Go to **Actions → Build ALSAYED APK → latest run → Artifacts → ALSAYED-Proxy-debug-APK**.
GitHub Actions builds a debug-signed APK automatically on push, or with Run workflow.

## Security
The app only issues a small allowlisted set of fixed root shell commands. It does not request or store your SOCKS5 credentials, does not print profile secrets and does not change Android global proxy settings. A Root manager may ask you to allow access.

Use only with a core you installed and trust. Root/network configuration errors can disrupt connectivity; do not assume traffic is routed without independent verification.
