package com.example

import com.example.model.WifiNetworkScan
import com.example.network.DiagnosticsRunner
import com.example.network.RouterOsParser
import com.example.network.WifiChannelAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
  fun mergePppoeClients_handlesUnquotedSpacesAndDisabledSecrets() {
    val active =
      """
      Flags: R - radius
       0   name=vendo-brgy1 service=pppoe caller-id=AA:BB:CC:DD:EE:01 address=10.20.0.10 uptime=2d04:10:00
       1 R name="juan dela cruz" service=pppoe caller-id=11:22:33:44:55:99 address=10.20.0.22 uptime=4h12m
      """
        .trimIndent()

    val secrets =
      """
      Flags: X - disabled
       0   name=vendo-brgy1 service=pppoe profile=50M last-logged-out=dec/03/2026 21:00:00
       1 X name=sub-maria service=pppoe profile=20M caller-id=11:22:33:44:55:66 last-logged-out=dec/02/2026 08:15:30 disabled=yes
       2   name="juan dela cruz" service=pppoe profile=35M last-logged-out=dec/03/2026 19:00:00 disabled=no
      """
        .trimIndent()

    val merged = RouterOsParser.mergePppoeClients(active, secrets)
    assertEquals(3, merged.size)

    val vendo = merged.first { it.name == "vendo-brgy1" }
    assertTrue(vendo.isOnline)
    assertFalse(vendo.isDisabled)
    assertEquals("10.20.0.10", vendo.address)
    assertEquals("50M", vendo.profile)

    val juan = merged.first { it.name == "juan dela cruz" }
    assertTrue(juan.isOnline)
    assertFalse(juan.isDisabled)
    assertEquals("10.20.0.22", juan.address)
    assertEquals("35M", juan.profile)

    val maria = merged.first { it.name == "sub-maria" }
    assertFalse(maria.isOnline)
    assertTrue(maria.isDisabled)
    assertEquals("Offline", maria.uptime)
  }

  @Test
  fun mergePppoeClients_handlesNoActiveSessionsMessage() {
    val active = "Command completed (no output)"
    val secrets =
      """
       0 name=client-alpha service=pppoe profile=default last-logged-out=dec/03/2026 22:01:02
      """
        .trimIndent()

    val merged = RouterOsParser.mergePppoeClients(active, secrets)
    assertEquals(1, merged.size)
    assertEquals("client-alpha", merged[0].name)
    assertFalse(merged[0].isOnline)
    assertFalse(merged[0].isDisabled)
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
  fun parseStructuredKeyValues_parsesTerseAndResourceOutput() {
    val terse = "0 R name=ether1 rate=1Gbps mac-address=48:8F:5A:00:00:01"
    val parsedTerse = RouterOsParser.parseStructuredKeyValues(terse)
    assertEquals(1, parsedTerse.size)
    assertEquals("ether1", parsedTerse[0].first)
    assertTrue(parsedTerse[0].second.contains("rate=1Gbps"))

    val colon = "uptime: 1d2h\nversion: 7.15"
    val parsedColon = RouterOsParser.parseStructuredKeyValues(colon)
    assertEquals(2, parsedColon.size)
    assertEquals("uptime" to "1d2h", parsedColon[0])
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

  @Test
  fun routerOsApi_lengthEncodingAndDecodingRoundTrips() {
    val lengths = listOf(0, 5, 127, 128, 16383, 16384, 70000)
    for (len in lengths) {
      val encoded = com.example.network.RouterOsApiClient.encodeLength(len)
      val decoded = com.example.network.RouterOsApiClient.readLength(java.io.ByteArrayInputStream(encoded))
      assertEquals(len, decoded)
    }
  }

  @Test
  fun routerOsApi_legacyChallengeResponseMatchesMikroTikSpec() {
    // Verify 00 + 32 hex MD5 digest format
    val resp =
      com.example.network.RouterOsApiClient.computeLegacyChallengeResponse(
        password = "test",
        challengeHex = "0123456789abcdef0123456789abcdef",
      )
    assertTrue(resp.startsWith("00"))
    assertEquals(34, resp.length)
  }

  @Test
  fun routerOsApi_translatesCliCommandsAndFormatsTerseRows() {
    val words =
      com.example.network.RouterOsApiClient.translateCliToApiWords(
        "/ip address print terse without-paging where disabled=no"
      )
    assertEquals(listOf("/ip/address/print", "?disabled=no"), words)

    val pppActiveTerse =
      com.example.network.RouterOsApiClient.formatTerseRows(
        listOf(
          mapOf(
            ".id" to "*1",
            "name" to "juan dela cruz",
            "service" to "pppoe",
            "address" to "10.20.0.15",
            "running" to "true",
          )
        )
      )
    val merged = RouterOsParser.mergePppoeClients(pppActiveTerse, "")
    assertEquals(1, merged.size)
    assertEquals("juan dela cruz", merged[0].name)
    assertEquals("10.20.0.15", merged[0].address)
    assertTrue(merged[0].isOnline)
  }

  @Test
  fun telnetClient_stripsEchoedCommandAnsiAndPrompt() {
    val raw =
      "/system resource print without-paging\r\n" +
        "\u001B[32muptime: 3d2h\u001B[0m\r\n" +
        "version: 6.49.15\r\n" +
        "[admin@hAP-Vendo] > "
    val cleaned =
      com.example.network.TelnetRouterClient.cleanTelnetCommandOutput(
        raw = raw,
        sentCommand = "/system resource print without-paging",
      )
    val health = RouterOsParser.parseSystemResource(cleaned)
    assertEquals("3d2h", health.uptime)
    assertEquals("6.49.15", health.version)
  }
}
