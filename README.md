# RouterOps

**RouterOps** is a native Android field console built with Kotlin, Jetpack Compose, and Material 3 (Dark Mode default) for WISP and Piso WiFi operators managing **MikroTik RouterOS v6** (`hAP lite` vendos) and **RouterOS v7** (`CCR1009` core routers).

---

## Core Capabilities

### 1. Operator Safety Briefing & Role Separation
- **First-Launch Safety Gate:** Explains module scope, direct SSH execution without undo, and strict separation between `HOTSPOT_VENDO` and `CORE_CCR` profiles. Re-openable anytime from the top bar info button.
- **Role-Based Guardrails:** Assigning `CORE_CCR` hides destructive hotspot/scheduler wipes so failover scripts, QoS queues, and PPPoE databases cannot be wiped accidentally.

### 2. MikroTik Fleet Control (Tab 1)
- **Persistent SSH Session Manager:** Powered by `com.github.mwiede:jsch:0.2.18` on `Dispatchers.IO` with a 15-second keep-alive heartbeat, transparent auto-reconnect, configurable session timeout (`1 min`, `5 min`, `15 min`, or `Disconnect Now`), and a live countdown status badge (`Connected`, `Reconnecting...`, `Idle`).
- **Live System Health:** Queries `/system resource print` for Board Model, RouterOS Version, CPU Load, Free RAM, and Uptime.
- **`HOTSPOT_VENDO` Maintenance:** Confirmation-gated controls for hotspot users (preserving `default-trial`), hotspot cookies, schedulers, `hotspot/data/` cleanup (preserving `site-id.txt`), file preview, DNS flush, and firewall conntrack cleanup.
- **`CORE_CCR` Operations:** Dual-WAN & QoS switcher (`q-apply` status + `q-high`, `q-mid`, `q-low`), searchable PPPoE Active/Secret manager (`Kick` & `Enable/Disable`), Ethernet Trunk port monitor, and quick scripts (`Flush DNS`, `Clear Connections`, `Telegram Report`, `Run Backup`).
- **Config Backup & SFTP Restore History:** Runs `/export file=config-backup`, downloads the `.rsc` file via JSch SFTP into private app storage, cleans the temporary router file, and lets you inspect, restore (`/import`), or delete local backups.
- **Universal Controls:** Ad-hoc RouterOS CLI runner and double-confirmed `/system reboot`.

### 3. Field Wi-Fi & Subnet Scanner (Tab 2)
- **Current Link Details:** Local IPv4, Subnet Mask, Gateway IP (with one-tap **Open WebFig**), SSID/BSSID, RF band/link speed/RSSI, and Public IP & ISP lookup (`http://ip-api.com/json/`).
- **MikroTik Neighbor Discovery (MNDP):** Listens on UDP port `5678` to discover Layer-2 MikroTik devices across subnets with one-tap **Save to Fleet**.
- **Verbose Wi-Fi Channel & Congestion Analyzer:** Scores 2.4 GHz (Ch 1–13) and 5 GHz (Ch 36–165) utilization, recommends the cleanest channels, provides band/sort filters, and shows vendor OUI hints, center frequencies, channel width (`20`–`160 MHz`), Wi-Fi standard (`Wi-Fi 4/5/6/7`), and security capabilities.
- **Subnet / CPE Discovery:** Concurrent `/24` sweep to detect reachable hosts and open management ports.

### 4. WISP Diagnostics (Tab 3)
- **ICMP Ping:** Live streaming `/system/bin/ping -c 4 <host>` output.
- **Traceroute:** Hop-by-hop ICMP TTL path latency trace with quick-fill chips for active router and gateway IPs.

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
