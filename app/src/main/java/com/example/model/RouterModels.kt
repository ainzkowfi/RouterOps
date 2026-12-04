package com.example.model

enum class ConnectionProtocol(
  val label: String,
  val shortBadge: String,
  val defaultPort: Int,
  val subtitle: String,
) {
  SSH("SSH", "SSH", 22, "Secure shell + SFTP backup (v6/v7)"),
  ROUTER_API("RouterOS API", "API", 8728, "MikroTik binary API — ideal for hAP lite (v6/v7)"),
  ROUTER_API_SSL("RouterOS API-SSL", "API-SSL", 8729, "TLS-encrypted MikroTik API (v6/v7)"),
  TELNET("Telnet", "TELNET", 23, "Legacy plaintext CLI — v6 vendos without SSH"),
  REST_HTTP("REST API (HTTP)", "REST", 80, "RouterOS v7.1+ JSON HTTP API"),
  REST_HTTPS("REST API (HTTPS)", "REST-TLS", 443, "RouterOS v7.1+ JSON HTTPS API"),
}

enum class RouterRole(val label: String, val shortBadge: String) {
  HOTSPOT_VENDO("Hotspot Vendo (hAP lite)", "HOTSPOT_VENDO"),
  CORE_CCR("Core Router (CCR1009)", "CORE_CCR"),
}

enum class KeepAliveDuration(val label: String, val durationMs: Long) {
  ONE_MIN("1 min", 60_000L),
  FIVE_MIN("5 min", 300_000L),
  FIFTEEN_MIN("15 min", 900_000L),
}

sealed interface SshConnectionState {
  data object Idle : SshConnectionState

  data object Reconnecting : SshConnectionState

  data class Connected(val profileId: String, val remainingSeconds: Int) : SshConnectionState
}

data class RouterProfile(
  val id: String,
  val name: String,
  val host: String,
  val port: Int = 22,
  val username: String = "admin",
  val password: String = "",
  val role: RouterRole = RouterRole.HOTSPOT_VENDO,
  val protocol: ConnectionProtocol = ConnectionProtocol.SSH,
)

data class SystemHealth(
  val boardName: String,
  val version: String,
  val cpuLoad: String,
  val freeMemory: String,
  val totalMemory: String,
  val uptime: String,
  val rawOutput: String,
)

data class PppoeClient(
  val name: String,
  val service: String,
  val profile: String,
  val callerId: String,
  val address: String,
  val uptime: String,
  val isOnline: Boolean,
  val isDisabled: Boolean,
)

data class TrunkInterface(
  val name: String,
  val macAddress: String,
  val isRunning: Boolean,
  val isDisabled: Boolean,
  val linkRate: String,
  val fullDuplex: Boolean,
  val comment: String,
)

data class HotspotActionSpec(
  val id: String,
  val title: String,
  val description: String,
  val command: String,
  val isDestructive: Boolean,
)

data class RouterBackupFile(
  val fileName: String,
  val filePath: String,
  val timestampLabel: String,
  val lastModifiedMs: Long,
  val sizeBytes: Long,
)

enum class WifiBandFilter(val label: String) {
  ALL("All"),
  BAND_24("2.4 GHz"),
  BAND_5("5 GHz"),
}

enum class WifiSortOrder(val label: String) {
  SIGNAL("Signal Strength"),
  CHANNEL("Channel"),
}

data class WifiNetworkScan(
  val ssid: String,
  val bssid: String,
  val vendorHint: String,
  val levelDbm: Int,
  val signalQualityLabel: String,
  val frequencyMhz: Int,
  val channel: Int,
  val centerFreq0Mhz: Int,
  val centerFreq1Mhz: Int,
  val channelWidthLabel: String,
  val wifiStandardLabel: String,
  val securityLabel: String,
  val bandLabel: String,
  val capabilities: String,
)

data class ChannelCongestionMetric(
  val channel: Int,
  val bandLabel: String,
  val apCount: Int,
  val overlapCount: Int,
  val floorDbm: Int?,
  val utilizationScore: Int,
)

data class ChannelAdvisorSummary(
  val recommended24Channel: Int?,
  val recommended24Metric: ChannelCongestionMetric?,
  val recommended24Reason: String,
  val recommended5Channel: Int?,
  val recommended5Metric: ChannelCongestionMetric?,
  val recommended5Reason: String,
  val channelMetrics: List<ChannelCongestionMetric>,
)

data class CurrentLinkInfo(
  val localIpv4: String,
  val gatewayIp: String,
  val subnetMask: String,
  val ssid: String,
  val bssid: String,
  val frequencyMhz: Int?,
  val bandLabel: String,
  val linkSpeedMbps: Int?,
  val rssiDbm: Int?,
  val publicIp: String?,
  val ispName: String?,
  val locationLabel: String?,
)

enum class DiagnosticsMode(val label: String) {
  PING("ICMP Ping"),
  TRACEROUTE("Traceroute"),
  PORT_SCAN("Port Scan"),
}

data class DiagnosticResultRow(
  val id: String,
  val title: String,
  val subtitle: String,
  val badgeText: String,
  val isPositive: Boolean,
  val isWarning: Boolean = false,
)
