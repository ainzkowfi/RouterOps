package com.example.network

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import com.example.model.CurrentLinkInfo
import com.example.model.DiscoveredHost
import com.example.model.WifiNetworkScan
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class NetworkScannerRepository(private val context: Context) {

  private val httpClient =
    OkHttpClient.Builder()
      .connectTimeout(5, TimeUnit.SECONDS)
      .readTimeout(5, TimeUnit.SECONDS)
      .build()

  @Suppress("DEPRECATION")
  @SuppressLint("MissingPermission")
  suspend fun getCurrentLinkInfo(hasLocationOrWifiPermission: Boolean): CurrentLinkInfo =
    withContext(Dispatchers.IO) {
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
      val wm =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

      val activeNetwork = cm.activeNetwork
      val linkProps = activeNetwork?.let { cm.getLinkProperties(it) }
      val capabilities = activeNetwork?.let { cm.getNetworkCapabilities(it) }

      val ipv4LinkAddr =
        linkProps?.linkAddresses?.firstOrNull { it.address is Inet4Address }
      val localIp =
        ipv4LinkAddr?.address?.hostAddress ?: findFallbackLocalIpv4() ?: "Not connected"
      val prefixLen = ipv4LinkAddr?.prefixLength ?: 24
      val subnetMask =
        if (localIp.contains('.')) prefixToSubnetMask(prefixLen) else "—"

      val gatewayFromRoutes =
        linkProps?.routes
          ?.firstOrNull {
            it.isDefaultRoute && it.gateway is Inet4Address
          }
          ?.gateway
          ?.hostAddress

      val dhcpGatewayInt =
        try {
          wm.dhcpInfo?.gateway ?: 0
        } catch (_: Throwable) {
          0
        }
      val gatewayIp =
        gatewayFromRoutes
          ?: if (dhcpGatewayInt != 0) intToIp(dhcpGatewayInt) else "—"

      val isWifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
      var ssid = if (isWifi) "Permission required" else "Not on Wi-Fi"
      var bssid = "—"
      var freqMhz: Int? = null
      var linkSpeedMbps: Int? = null
      var rssiDbm: Int? = null

      if (isWifi) {
        try {
          val info = wm.connectionInfo
          if (info != null) {
            if (hasLocationOrWifiPermission) {
              val rawSsid = info.ssid?.removePrefix("\"")?.removeSuffix("\"")
              ssid =
                if (rawSsid.isNullOrBlank() || rawSsid == "<unknown ssid>") {
                  "Hidden / Unknown SSID"
                } else {
                  rawSsid
                }
              bssid = info.bssid ?: "—"
            }
            if (info.frequency > 0) freqMhz = info.frequency
            if (info.linkSpeed > 0) linkSpeedMbps = info.linkSpeed
            if (info.rssi in -120..-1) rssiDbm = info.rssi
          }
        } catch (_: SecurityException) {
          ssid = "Location/Wi-Fi permission required"
        }
      }

      val bandLabel = freqToBandLabel(freqMhz)
      val publicIpInfo = fetchPublicIpDetails()

      CurrentLinkInfo(
        localIpv4 = localIp,
        gatewayIp = gatewayIp,
        subnetMask = subnetMask,
        ssid = ssid,
        bssid = bssid,
        frequencyMhz = freqMhz,
        bandLabel = bandLabel,
        linkSpeedMbps = linkSpeedMbps,
        rssiDbm = rssiDbm,
        publicIp = publicIpInfo.first,
        ispName = publicIpInfo.second,
        locationLabel = publicIpInfo.third,
      )
    }

  private fun fetchPublicIpDetails(): Triple<String?, String?, String?> {
    return try {
      val request = Request.Builder().url("http://ip-api.com/json/").get().build()
      httpClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          return Triple("HTTP ${response.code}", null, null)
        }
        val body = response.body?.string().orEmpty()
        val json = JSONObject(body)
        if (json.optString("status") != "success") {
          return Triple(null, json.optString("message").ifBlank { "Lookup failed" }, null)
        }
        val query = json.optString("query").ifBlank { null }
        val isp = json.optString("isp").ifBlank { json.optString("org").ifBlank { null } }
        val city = json.optString("city").trim()
        val country = json.optString("countryCode").trim()
        val loc = listOf(city, country).filter { it.isNotEmpty() }.joinToString(", ").ifBlank { null }
        Triple(query, isp, loc)
      }
    } catch (e: Throwable) {
      Triple(null, "Unavailable (${e.message ?: "offline"})", null)
    }
  }

  @Suppress("DEPRECATION")
  @SuppressLint("MissingPermission")
  suspend fun scanWifiChannels(hasPermission: Boolean): Result<List<WifiNetworkScan>> =
    withContext(Dispatchers.IO) {
      if (!hasPermission) {
        return@withContext Result.failure(
          IllegalStateException("Location & Nearby Wi-Fi permissions are required to scan channels.")
        )
      }
      try {
        val wm =
          context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        try {
          wm.startScan()
        } catch (_: Throwable) {
          // Android 9+ throttles startScan; cached scanResults remain readable
        }
        val results = wm.scanResults.orEmpty()
        val mapped =
          results
            .map { sr ->
              val rawSsid = sr.SSID?.takeIf { it.isNotBlank() } ?: "[Hidden SSID]"
              val bssid = sr.BSSID ?: "00:00:00:00:00:00"
              val caps = sr.capabilities.orEmpty()
              WifiNetworkScan(
                ssid = rawSsid,
                bssid = bssid,
                vendorHint = WifiChannelAnalyzer.lookupVendorOUI(bssid),
                levelDbm = sr.level,
                signalQualityLabel = WifiChannelAnalyzer.signalQualityLabel(sr.level),
                frequencyMhz = sr.frequency,
                channel = frequencyToChannel(sr.frequency),
                centerFreq0Mhz = sr.centerFreq0,
                centerFreq1Mhz = sr.centerFreq1,
                channelWidthLabel = WifiChannelAnalyzer.mapChannelWidth(sr.channelWidth),
                wifiStandardLabel = WifiChannelAnalyzer.mapWifiStandard(sr),
                securityLabel = WifiChannelAnalyzer.parseSecurityLabel(caps),
                bandLabel = freqToBandLabel(sr.frequency),
                capabilities = caps,
              )
            }
            .sortedByDescending { it.levelDbm }
        Result.success(mapped)
      } catch (se: SecurityException) {
        Result.failure(IllegalStateException("Wi-Fi scan denied: ${se.message}"))
      } catch (e: Throwable) {
        Result.failure(IllegalStateException("Wi-Fi scan error: ${e.message}"))
      }
    }

  suspend fun scanLocalSubnet(localIpv4: String): Result<List<DiscoveredHost>> =
    withContext(Dispatchers.IO) {
      val parts = localIpv4.split('.')
      if (parts.size != 4 || parts.any { it.toIntOrNull() !in 0..255 }) {
        return@withContext Result.failure(
          IllegalStateException("Connect to a valid IPv4 network before scanning /24 subnet.")
        )
      }
      val prefix = "${parts[0]}.${parts[1]}.${parts[2]}"
      val semaphore = Semaphore(24)
      val hosts =
        coroutineScope {
          (1..254)
            .map { lastOctet ->
              async {
                semaphore.withPermit {
                  val targetIp = "$prefix.$lastOctet"
                  probeHost(targetIp)
                }
              }
            }
            .awaitAll()
            .filterNotNull()
        }
      Result.success(
        hosts.sortedBy { host -> host.ipAddress.substringAfterLast('.').toIntOrNull() ?: 999 }
      )
    }

  private fun probeHost(ip: String): DiscoveredHost? {
    val start = System.currentTimeMillis()
    val reachable =
      try {
        InetAddress.getByName(ip).isReachable(280)
      } catch (_: Throwable) {
        false
      }
    if (reachable) {
      val rtt = (System.currentTimeMillis() - start).coerceAtLeast(1L)
      return DiscoveredHost(ipAddress = ip, hostname = resolveHint(ip), rttMs = rtt)
    }
    val ports = intArrayOf(8291, 80, 22, 443)
    for (port in ports) {
      val t0 = System.currentTimeMillis()
      var socket: Socket? = null
      try {
        socket = Socket()
        socket.connect(InetSocketAddress(ip, port), 180)
        val rtt = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
        return DiscoveredHost(ipAddress = ip, hostname = "Port $port open", rttMs = rtt)
      } catch (_: Throwable) {
        // Ignore closed/filtered
      } finally {
        try {
          socket?.close()
        } catch (_: Throwable) {}
      }
    }
    return null
  }

  private fun resolveHint(ip: String): String? {
    return try {
      val host = InetAddress.getByName(ip).canonicalHostName
      if (host != ip && host.isNotBlank()) host else null
    } catch (_: Throwable) {
      null
    }
  }

  private fun findFallbackLocalIpv4(): String? {
    return try {
      NetworkInterface.getNetworkInterfaces()
        ?.toList()
        ?.asSequence()
        ?.filter { it.isUp && !it.isLoopback }
        ?.flatMap { it.inetAddresses.toList().asSequence() }
        ?.filterIsInstance<Inet4Address>()
        ?.firstOrNull { !it.isLoopbackAddress }
        ?.hostAddress
    } catch (_: Throwable) {
      null
    }
  }

  private fun intToIp(ip: Int): String =
    "${ip and 0xff}.${ip shr 8 and 0xff}.${ip shr 16 and 0xff}.${ip shr 24 and 0xff}"

  private fun prefixToSubnetMask(prefixLength: Int): String {
    val len = prefixLength.coerceIn(0, 32)
    val mask = if (len == 0) 0 else (-1 shl (32 - len))
    return "${mask ushr 24 and 0xff}.${mask ushr 16 and 0xff}.${mask ushr 8 and 0xff}.${mask and 0xff}"
  }

  private fun freqToBandLabel(freqMhz: Int?): String =
    when {
      freqMhz == null -> "—"
      freqMhz in 2400..2500 -> "2.4 GHz"
      freqMhz in 4900..5900 -> "5 GHz"
      freqMhz in 5925..7125 -> "6 GHz"
      else -> "$freqMhz MHz"
    }

  private fun frequencyToChannel(freqMhz: Int): Int =
    when {
      freqMhz == 2484 -> 14
      freqMhz in 2412..2472 -> (freqMhz - 2412) / 5 + 1
      freqMhz in 5180..5885 -> (freqMhz - 5000) / 5
      freqMhz in 5955..7115 -> (freqMhz - 5950) / 5
      else -> 0
    }
}
