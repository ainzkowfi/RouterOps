package com.example.network

import android.net.wifi.ScanResult
import android.os.Build
import com.example.model.ChannelAdvisorSummary
import com.example.model.ChannelCongestionMetric
import com.example.model.WifiNetworkScan
import kotlin.math.abs

object WifiChannelAnalyzer {

  private val NON_OVERLAPPING_24_CHANNELS = listOf(1, 6, 11)
  private val COMMON_5G_CHANNELS = listOf(36, 40, 44, 48, 149, 153, 157, 161, 165)

  private val VENDOR_OUI_MAP =
    mapOf(
      "48:8F:5A" to "MikroTik",
      "D4:CA:6D" to "MikroTik",
      "E4:8D:8C" to "MikroTik",
      "6C:3B:6B" to "MikroTik",
      "CC:2D:E0" to "MikroTik",
      "74:4D:28" to "MikroTik",
      "18:FD:74" to "MikroTik",
      "DC:2C:6E" to "MikroTik",
      "08:55:31" to "MikroTik",
      "2C:C8:1B" to "MikroTik",
      "4C:5E:0C" to "MikroTik",
      "B8:69:F4" to "MikroTik",
      "C4:AD:34" to "MikroTik",
      "64:D1:54" to "MikroTik",
      "00:0C:42" to "MikroTik",
      "24:A4:3C" to "Ubiquiti",
      "78:8A:20" to "Ubiquiti",
      "F0:9F:C2" to "Ubiquiti",
      "80:2A:A8" to "Ubiquiti",
      "44:D9:E7" to "Ubiquiti",
      "FC:EC:DA" to "Ubiquiti",
      "B4:FB:E4" to "Ubiquiti",
      "18:E8:29" to "Ubiquiti",
      "68:D7:9A" to "Ubiquiti",
      "E0:63:DA" to "Ubiquiti",
      "50:C7:BF" to "TP-Link",
      "B0:BE:76" to "TP-Link",
      "98:DA:C4" to "TP-Link",
      "C0:06:C3" to "TP-Link",
      "AC:84:C6" to "TP-Link",
      "14:EB:B6" to "TP-Link",
      "D8:07:B6" to "TP-Link",
      "EC:17:2F" to "TP-Link",
      "30:B5:C2" to "TP-Link",
      "70:4F:57" to "TP-Link",
      "F4:EC:38" to "TP-Link",
      "7C:B5:9B" to "TP-Link",
      "C8:3A:35" to "Tenda",
      "CC:2D:21" to "Tenda",
      "58:D9:D5" to "Tenda",
      "D8:32:14" to "Tenda",
      "04:95:E6" to "Tenda",
      "00:1E:58" to "D-Link",
      "C4:A8:1D" to "D-Link",
      "00:E0:4C" to "Realtek",
      "08:10:78" to "Netgear",
      "9C:3D:CF" to "Netgear",
      "B0:39:56" to "Netgear",
      "00:25:9C" to "Cisco/Linksys",
      "5C:E9:31" to "Ruijie/Reyee",
      "30:0D:9E" to "Ruijie/Reyee",
      "80:05:88" to "Ruijie/Reyee",
      "58:69:6C" to "Ruijie/Reyee",
      "C4:70:AB" to "Ruijie/Reyee",
      "04:D9:F5" to "ASUS",
      "18:31:BF" to "ASUS",
      "AC:9E:17" to "ASUS",
      "2C:56:DC" to "ASUS",
      "F4:6D:04" to "ASUS",
      "00:1B:FC" to "ASUS",
      "00:E0:FC" to "Huawei",
      "48:46:FB" to "Huawei",
      "70:72:3C" to "Huawei",
      "E4:C2:D1" to "Huawei",
      "F8:E8:11" to "Huawei",
      "6C:E8:5C" to "ZTE",
      "D4:72:26" to "ZTE",
      "9C:D2:4B" to "ZTE",
      "78:96:84" to "FiberHome",
      "E0:51:63" to "FiberHome",
      "10:A3:B8" to "FiberHome",
    )

  fun lookupVendorOUI(bssid: String): String {
    val clean = bssid.trim().uppercase()
    val parts = clean.split(':')
    if (parts.size < 3) return "Unknown Vendor"
    val prefix = "${parts[0]}:${parts[1]}:${parts[2]}"
    return VENDOR_OUI_MAP[prefix] ?: "OUI $prefix"
  }

  fun signalQualityLabel(levelDbm: Int): String =
    when {
      levelDbm >= -65 -> "Strong"
      levelDbm >= -78 -> "Fair"
      else -> "Weak"
    }

  fun parseSecurityLabel(capabilities: String): String {
    val caps = capabilities.uppercase()
    return when {
      caps.contains("SAE") && (caps.contains("PSK") || caps.contains("WPA2")) -> "WPA2/WPA3"
      caps.contains("SAE") || caps.contains("WPA3") -> "WPA3"
      caps.contains("WPA2-PSK") || (caps.contains("WPA2") && caps.contains("PSK")) -> "WPA2-PSK"
      caps.contains("WPA2") || caps.contains("RSN") -> "WPA2"
      caps.contains("WPA") -> "WPA"
      caps.contains("WEP") -> "WEP"
      else -> "Open"
    }
  }

  @Suppress("DEPRECATION")
  fun mapChannelWidth(channelWidth: Int): String =
    when (channelWidth) {
      ScanResult.CHANNEL_WIDTH_20MHZ -> "20 MHz"
      ScanResult.CHANNEL_WIDTH_40MHZ -> "40 MHz"
      ScanResult.CHANNEL_WIDTH_80MHZ -> "80 MHz"
      ScanResult.CHANNEL_WIDTH_160MHZ -> "160 MHz"
      ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> "80+80 MHz"
      else -> "20 MHz"
    }

  fun mapWifiStandard(scanResult: ScanResult): String {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      return when (scanResult.wifiStandard) {
        ScanResult.WIFI_STANDARD_LEGACY -> "802.11a/b/g"
        ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4"
        ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5"
        ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6"
        else ->
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            scanResult.wifiStandard == 8
          ) {
            "Wi-Fi 7"
          } else {
            inferStandardFromWidth(scanResult.channelWidth, scanResult.frequency)
          }
      }
    }
    return inferStandardFromWidth(scanResult.channelWidth, scanResult.frequency)
  }

  private fun inferStandardFromWidth(channelWidth: Int, freqMhz: Int): String =
    when {
      channelWidth >= ScanResult.CHANNEL_WIDTH_80MHZ -> "Wi-Fi 5"
      freqMhz >= 4900 -> "Wi-Fi 5"
      else -> "Wi-Fi 4"
    }

  fun analyzeCongestion(networks: List<WifiNetworkScan>): ChannelAdvisorSummary {
    val metrics24 =
      (1..13).map { ch ->
        val directAps = networks.filter { it.bandLabel == "2.4 GHz" && it.channel == ch }
        val overlappingAps =
          networks.filter {
            it.bandLabel == "2.4 GHz" && it.channel in 1..13 && abs(it.channel - ch) in 1..3
          }
        val contributing = directAps + overlappingAps
        val floorDbm =
          if (contributing.isEmpty()) null else contributing.maxOf { it.levelDbm }
        val directEnergy = directAps.sumOf { rssiWeight(it.levelDbm) * 2 }
        val overlapEnergy =
          overlappingAps.sumOf { ap ->
            val distance = abs(ap.channel - ch)
            val factor = when (distance) {
              1 -> 1.5
              2 -> 1.0
              else -> 0.5
            }
            (rssiWeight(ap.levelDbm) * factor).toInt()
          }
        ChannelCongestionMetric(
          channel = ch,
          bandLabel = "2.4 GHz",
          apCount = directAps.size,
          overlapCount = overlappingAps.size,
          floorDbm = floorDbm,
          utilizationScore = directEnergy + overlapEnergy,
        )
      }

    val best24 =
      metrics24
        .filter { it.channel in NON_OVERLAPPING_24_CHANNELS }
        .minWithOrNull(
          compareBy<ChannelCongestionMetric> { it.utilizationScore }
            .thenBy { it.apCount }
            .thenBy { it.overlapCount }
            .thenBy { it.channel }
        )

    val observed5gChannels =
      networks
        .filter { it.bandLabel == "5 GHz" && it.channel in 36..165 }
        .map { it.channel }
    val all5gCandidates = (COMMON_5G_CHANNELS + observed5gChannels).distinct().sorted()
    val metrics5 =
      all5gCandidates.map { ch ->
        val directAps = networks.filter { it.bandLabel == "5 GHz" && it.channel == ch }
        val floorDbm = if (directAps.isEmpty()) null else directAps.maxOf { it.levelDbm }
        val score = directAps.sumOf { rssiWeight(it.levelDbm) * 2 }
        ChannelCongestionMetric(
          channel = ch,
          bandLabel = "5 GHz",
          apCount = directAps.size,
          overlapCount = 0,
          floorDbm = floorDbm,
          utilizationScore = score,
        )
      }

    val best5 =
      metrics5.minWithOrNull(
        compareBy<ChannelCongestionMetric> { it.utilizationScore }
          .thenBy { it.apCount }
          .thenBy { it.channel }
      )

    val allActiveMetrics =
      (metrics24.filter { it.apCount > 0 || it.channel in NON_OVERLAPPING_24_CHANNELS } +
        metrics5.filter { it.apCount > 0 || it.channel in COMMON_5G_CHANNELS })

    val reason24 =
      if (best24 == null) "No scan data"
      else {
        val floor = best24.floorDbm?.let { "$it dBm peak" } ?: "Clear"
        "${best24.apCount} APs · $floor"
      }

    val reason5 =
      if (best5 == null) "No scan data"
      else {
        val floor = best5.floorDbm?.let { "$it dBm peak" } ?: "Clear"
        "${best5.apCount} APs · $floor"
      }

    return ChannelAdvisorSummary(
      recommended24Channel = best24?.channel,
      recommended24Metric = best24,
      recommended24Reason = reason24,
      recommended5Channel = best5?.channel,
      recommended5Metric = best5,
      recommended5Reason = reason5,
      channelMetrics = allActiveMetrics,
    )
  }

  private fun rssiWeight(levelDbm: Int): Int {
    return (levelDbm + 100).coerceIn(5, 70)
  }
}
