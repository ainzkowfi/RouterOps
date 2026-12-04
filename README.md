# RouterOps

**RouterOps** is a native Android field console built with Kotlin, Jetpack Compose, and Material 3 (Apple HIG Dark Mode) for WISP and Piso WiFi operators managing **MikroTik RouterOS v6** (`hAP lite` vendos) and **RouterOS v7** (`CCR1009` core routers).

---

## Core Capabilities

### 1. Operator Safety Briefing & Role Separation
- **First-Launch Safety Gate:** Explains module scope, direct SSH execution without undo, and strict separation between `HOTSPOT_VENDO` and `CORE_CCR` profiles. Re-openable anytime from the top bar info button.
- **Role-Based Guardrails:** Assigning `CORE_CCR` hides destructive hotspot/scheduler wipes so failover scripts, QoS queues, and PPPoE databases cannot be wiped accidentally.

### 2. MikroTik Fleet Control (Tab 1)
- **Multi-Protocol Session Manager:** Connect to any router via **RouterOS Binary API** (`8728`), **RouterOS API-SSL** (`8729`), **Telnet** (`23`), **REST API HTTP/HTTPS** (`80`/`443` on RouterOS v7.1+), or **SSH** (`22` via `com.github.mwiede:jsch:0.2.18`). Includes a 15-second keep-alive heartbeat, auto-reconnect, configurable session timeout (`1 min`, `5 min`, `15 min`, or `Disconnect Now`), and a live countdown badge (`CONNECTED`, `RECONNECTING...`, `IDLE`).
- **2x2 Health Telemetry Grid:** Queries `/system resource` and surfaces Board Model, CPU Load, Free RAM, Uptime, and RouterOS Version in a scannable telemetry grid.
- **`HOTSPOT_VENDO` Maintenance:** Confirmation-gated controls for hotspot users (preserving `default-trial`), hotspot cookies, schedulers, `hotspot/data/` cleanup (preserving `site-id.txt`), file preview, DNS flush, and firewall conntrack cleanup.
- **`CORE_CCR` Operations:** Dual-WAN & QoS switcher (`q-apply` status + `q-high`, `q-mid`, `q-low`), searchable PPPoE Active/Secret manager (`Kick` & `Enable/Disable`), Ethernet Trunk port monitor, and quick scripts (`Flush DNS`, `Clear Connections`, `Telegram Report`, `Run Backup`).
- **Config Backup & Restore History:** Captures `.rsc` config backups over SFTP (SSH), Telnet CLI `/export`, or RouterOS API, lets you inspect or delete local snapshots, and supports SFTP upload + `/import` restore over SSH.
- **Structured & Raw CLI Output:** Parses RouterOS command output into structured key-value rows with a toggle to switch to raw terminal output, plus an ad-hoc CLI/API runner and double-confirmed `/system reboot`.

### 3. Wi-Fi & Link Analyzer (Tab 2)
- **Current Link Telemetry:** Key-value layout showing SSID, BSSID, Local IPv4, Subnet Mask, Gateway IP (with one-tap **Open WebFig**), RF band, link speed, RSSI, and Public IP & ISP lookup (`http://ip-api.com/json/`).
- **Clean Channel Advisor & Verbose AP Rows:** Scores 2.4 GHz (Ch 1–13) and 5 GHz (Ch 36–165) utilization, recommends the cleanest channels with peak floor dBm pills, provides band/sort filters, and displays vendor OUI hints, center frequencies (`cf0`/`cf1`), channel width (`20`–`160 MHz`), Wi-Fi standard (`Wi-Fi 4/5/6/7`), and security capabilities.

### 4. WISP Diagnostics (Tab 3)
- **ICMP Ping:** Live streaming `/system/bin/ping -c 4 <host>` structured rows + copyable raw log toggle.
- **TTL Traceroute:** Hop-by-hop ICMP TTL path latency trace with quick-fill chips for active router and gateway IPs.
- **TCP Port Scan:** Concurrent check of common RouterOS/CPE ports (`22`, `80`, `443`, `8291`, `8728`, `8729`) with `OPEN` / `CLOSED` status pills.

---

## Tech Stack & Requirements

- **Language & UI:** Kotlin, Jetpack Compose, Material 3, Android 15 edge-to-edge (`WindowInsets.safeDrawing`)
- **Min / Target SDK:** `minSdk = 26`, `targetSdk = 35`
- **Build Toolchain:** JDK 21, Gradle 9.3.1
- **SSH / SFTP:** `com.github.mwiede:jsch:0.2.18`
- **Permissions:** `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `NEARBY_WIFI_DEVICES`, `VIBRATE`

---

## Building & Releasing APKs

### Local Gradle Build
```bash
gradle :app:testDebugUnitTest
gradle :app:assembleDebug
```

### GitHub Actions Release Workflow
This repository includes `.github/workflows/build-release-apk.yml`, which builds raw **Release** or **Debug** APKs on **JDK 21** + **Gradle 9.3.1** and publishes the `.apk` directly to GitHub Releases:
- **Manual Trigger:** Run **Build Release APK** from the **Actions** tab and choose `release` or `debug`.
- **Tag Trigger:** Push a `v*` tag (e.g., `v1.0.0`) to automatically assemble and publish a signed Release APK.
- **Optional Signing Secrets:** Configure `KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD` (with key alias `upload`) in **GitHub Repository Secrets** for permanent release signing; otherwise CI generates a temporary keystore so the APK remains installable.
