package com.example

import com.example.model.WifiNetworkScan
import com.example.network.DiagnosticsRunner
import com.example.network.MndpScanner
import com.example.network.RouterOsParser
import com.example.network.WifiChannelAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouterOpsUnitTest {

  @Test
  fun parseSystemResource_extractsRouterOsFields() {
    val raw =
      """
      uptime: 5d14h22m10s
      version: 7.15.3 (stable)
      free-memory: 184.2MiB
      total-memory: 256.0MiB
      cpu-load: 6%
      board-name: CCR1009-7G-1C-1S+
      """
        .trimIndent()

    val health = RouterOsParser.parseSystemResource(raw)
    assertEquals("CCR1009-7G-1C-1S+", health.boardName)
    assertEquals("7.15.3 (stable)", health.version)
    assertEquals("6%", health.cpuLoad)
    assertEquals("184.2MiB", health.freeMemory)
    assertEquals("256.0MiB", health.totalMemory)
    assertEquals("5d14h22m10s", health.uptime)
  }

  @Test
  fun mergePppoeClients_combinesOnlineAndDisabledSecrets() {
    val active =
      """
      0 R  name=vendo-brgy1 service=pppoe caller-id=AA:BB:CC:DD:EE:01 address=10.20.0.10 uptime=2d04:10:00
      """
        .trimIndent()

    val secrets =
      """
      0    name=vendo-brgy1 service=pppoe profile=50M
      1 X  name=sub-juan service=pppoe profile=20M caller-id=11:22:33:44:55:66 disabled=yes
      """
        .trimIndent()

    val merged = RouterOsParser.mergePppoeClients(active, secrets)
    assertEquals(2, merged.size)
    val online = merged.first { it.name == "vendo-brgy1" }
    assertTrue(online.isOnline)
    assertFalse(online.isDisabled)
    assertEquals("10.20.0.10", online.address)

    val disabled = merged.first { it.name == "sub-juan" }
    assertFalse(disabled.isOnline)
    assertTrue(disabled.isDisabled)
  }

  @Test
  fun parseTrunkInterfaces_parsesRunningAndCommentedPorts() {
    val raw =
      """
      0 R  ;;; WAN1-Fiber
      name=ether1 mac-address=48:8F:5A:00:00:01 rate=1Gbps full-duplex=yes
      1    name=ether2 mac-address=48:8F:5A:00:00:02 disabled=no
      """
        .trimIndent()

    val trunks = RouterOsParser.parseTrunkInterfaces(raw)
    assertEquals(2, trunks.size)
    assertTrue(trunks[0].isRunning)
    assertEquals("WAN1-Fiber", trunks[0].comment)
    assertEquals("1Gbps", trunks[0].linkRate)
    assertFalse(trunks[1].isRunning)
  }

  @Test
  fun parseMndpPacket_extractsIdentityMacAndIpv4() {
    val idBytes = "hAP-Vendo-01".toByteArray(Charsets.UTF_8)
    val macBytes = byteArrayOf(0x48, 0x8F.toByte(), 0x5A, 0x11, 0x22, 0x33)
    val ipBytes = byteArrayOf(192.toByte(), 168.toByte(), 88, 1)

    val packet =
      byteArrayOf(0, 0, 0, 1) +
        byteArrayOf(0, 1, 0, 6) +
        macBytes +
        byteArrayOf(0, 5, 0, idBytes.size.toByte()) +
        idBytes +
        byteArrayOf(0, 17, 0, 4) +
        ipBytes

    val device = MndpScanner.parseMndpPacket(packet, "192.168.88.1")
    assertNotNull(device)
    assertEquals("hAP-Vendo-01", device?.identity)
    assertEquals("48:8F:5A:11:22:33", device?.macAddress)
    assertEquals("192.168.88.1", device?.ipv4Address)
  }

  @Test
  fun diagnosticsHostValidation_rejectsShellInjection() {
    assertTrue(DiagnosticsRunner.isValidHost("1.1.1.1"))
    assertTrue(DiagnosticsRunner.isValidHost("core.wisp-net.local"))
    assertFalse(DiagnosticsRunner.isValidHost("1.1.1.1; rm -rf /"))
    assertFalse(DiagnosticsRunner.isValidHost(""))
  }

  @Test
  fun wifiChannelAnalyzer_recommendsCleanestChannelsAndParsesMetadata() {
    assertEquals("MikroTik", WifiChannelAnalyzer.lookupVendorOUI("48:8f:5a:aa:bb:cc"))
    assertEquals("Strong", WifiChannelAnalyzer.signalQualityLabel(-55))
    assertEquals("Fair", WifiChannelAnalyzer.signalQualityLabel(-68))
    assertEquals("Weak", WifiChannelAnalyzer.signalQualityLabel(-82))
    assertEquals("WPA2/WPA3", WifiChannelAnalyzer.parseSecurityLabel("[WPA2-PSK-CCMP][RSN-PSK+SAE-CCMP][ESS]"))

    val scans =
      listOf(
        WifiNetworkScan(
          ssid = "BusyCh1",
          bssid = "48:8F:5A:00:00:01",
          vendorHint = "MikroTik",
          levelDbm = -45,
          signalQualityLabel = "Strong",
          frequencyMhz = 2412,
          channel = 1,
          centerFreq0Mhz = 2412,
          centerFreq1Mhz = 0,
          channelWidthLabel = "20 MHz",
          wifiStandardLabel = "Wi-Fi 4 (802.11n)",
          securityLabel = "WPA2",
          bandLabel = "2.4 GHz",
          capabilities = "[WPA2-PSK-CCMP]",
        ),
        WifiNetworkScan(
          ssid = "BusyCh6",
          bssid = "24:A4:3C:00:00:02",
          vendorHint = "Ubiquiti",
          levelDbm = -50,
          signalQualityLabel = "Strong",
          frequencyMhz = 2437,
          channel = 6,
          centerFreq0Mhz = 2437,
          centerFreq1Mhz = 0,
          channelWidthLabel = "20 MHz",
          wifiStandardLabel = "Wi-Fi 4 (802.11n)",
          securityLabel = "WPA2",
          bandLabel = "2.4 GHz",
          capabilities = "[WPA2-PSK-CCMP]",
        ),
        WifiNetworkScan(
          ssid = "Busy5G36",
          bssid = "48:8F:5A:00:00:03",
          vendorHint = "MikroTik",
          levelDbm = -52,
          signalQualityLabel = "Strong",
          frequencyMhz = 5180,
          channel = 36,
          centerFreq0Mhz = 5210,
          centerFreq1Mhz = 0,
          channelWidthLabel = "80 MHz",
          wifiStandardLabel = "Wi-Fi 5 (802.11ac)",
          securityLabel = "WPA2",
          bandLabel = "5 GHz",
          capabilities = "[WPA2-PSK-CCMP]",
        ),
      )

    val summary = WifiChannelAnalyzer.analyzeCongestion(scans)
    assertEquals(11, summary.recommended24Channel)
    assertEquals(40, summary.recommended5Channel)
  }
}
