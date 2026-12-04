package com.example.network

import com.example.model.DiagnosticResultRow
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive

sealed interface DiagnosticEvent {
  data class RawLine(val line: String) : DiagnosticEvent

  data class StructuredRow(val row: DiagnosticResultRow) : DiagnosticEvent
}

object DiagnosticsRunner {

  private val SAFE_HOST_REGEX = Regex("""^[A-Za-z0-9.\-:]+$""")

  private val WISP_PORTS =
    listOf(
      22 to "SSH",
      80 to "HTTP / WebFig",
      443 to "HTTPS",
      8291 to "MikroTik Winbox",
      8728 to "RouterOS API",
      8729 to "RouterOS API-SSL",
      53 to "DNS",
      21 to "FTP",
      23 to "Telnet",
      1723 to "PPTP VPN",
      8080 to "HTTP Proxy",
    )

  fun isValidHost(host: String): Boolean {
    val trimmed = host.trim()
    return trimmed.isNotEmpty() && trimmed.length <= 253 && SAFE_HOST_REGEX.matches(trimmed)
  }

  fun pingHost(host: String, count: Int = 4): Flow<DiagnosticEvent> =
    flow {
      val clean = host.trim()
      if (!isValidHost(clean)) {
        emit(DiagnosticEvent.RawLine("Error: Invalid host or IP address '$host'"))
        return@flow
      }
      emit(DiagnosticEvent.RawLine("$ /system/bin/ping -c $count $clean"))
      var process: Process? = null
      var rowIdx = 0
      try {
        process =
          ProcessBuilder("/system/bin/ping", "-c", count.toString(), clean)
            .redirectErrorStream(true)
            .start()
        BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
          while (currentCoroutineContext().isActive) {
            val line = reader.readLine() ?: break
            emit(DiagnosticEvent.RawLine(line))
            parsePingLineToRow(line, rowIdx)?.let {
              rowIdx++
              emit(DiagnosticEvent.StructuredRow(it))
            }
          }
        }
        val code = process.waitFor()
        emit(DiagnosticEvent.RawLine("--- exit code: $code ---"))
      } catch (e: Throwable) {
        emit(DiagnosticEvent.RawLine("Ping execution error: ${e.message ?: e::class.java.simpleName}"))
      } finally {
        process?.destroy()
      }
    }
      .flowOn(Dispatchers.IO)

  fun tracerouteHost(host: String, maxHops: Int = 20): Flow<DiagnosticEvent> =
    flow {
      val clean = host.trim()
      if (!isValidHost(clean)) {
        emit(DiagnosticEvent.RawLine("Error: Invalid host or IP address '$host'"))
        return@flow
      }
      emit(DiagnosticEvent.RawLine("Tracing route to $clean (max $maxHops hops via ICMP TTL)..."))
      var resolvedDestIp: String? = null

      for (ttl in 1..maxHops) {
        if (!currentCoroutineContext().isActive) break
        var process: Process? = null
        try {
          val startNs = System.nanoTime()
          process =
            ProcessBuilder("/system/bin/ping", "-c", "1", "-W", "2", "-t", ttl.toString(), clean)
              .redirectErrorStream(true)
              .start()
          val output =
            BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
          process.waitFor()
          val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0)

          if (resolvedDestIp == null) {
            resolvedDestIp = HEADER_IP_REGEX.find(output)?.groupValues?.get(1)
          }

          val fromHop = FROM_HOP_REGEX.find(output)?.groupValues?.get(1)
          val bytesFrom = BYTES_FROM_REGEX.find(output)?.groupValues?.get(1)
          val rttMatch = RTT_REGEX.find(output)?.groupValues?.get(1)

          when {
            bytesFrom != null -> {
              val rttLabel = rttMatch ?: "%.1f".format(elapsedMs)
              emit(
                DiagnosticEvent.RawLine(
                  String.format("%2d  %-16s  %s ms  [Destination]", ttl, bytesFrom, rttLabel)
                )
              )
              emit(
                DiagnosticEvent.StructuredRow(
                  DiagnosticResultRow(
                    id = "hop_$ttl",
                    title = "Hop $ttl · $bytesFrom",
                    subtitle = "Destination Reached",
                    badgeText = "$rttLabel ms",
                    isPositive = true,
                  )
                )
              )
              break
            }
            fromHop != null -> {
              val rttFmt = "%.1f".format(elapsedMs)
              emit(DiagnosticEvent.RawLine(String.format("%2d  %-16s  %s ms", ttl, fromHop, rttFmt)))
              emit(
                DiagnosticEvent.StructuredRow(
                  DiagnosticResultRow(
                    id = "hop_$ttl",
                    title = "Hop $ttl · $fromHop",
                    subtitle = "Transit Router",
                    badgeText = "$rttFmt ms",
                    isPositive = true,
                  )
                )
              )
              if (resolvedDestIp != null && fromHop == resolvedDestIp) {
                break
              }
            }
            else -> {
              emit(DiagnosticEvent.RawLine(String.format("%2d  *                 Request timed out", ttl)))
              emit(
                DiagnosticEvent.StructuredRow(
                  DiagnosticResultRow(
                    id = "hop_$ttl",
                    title = "Hop $ttl · *",
                    subtitle = "No ICMP TTL reply",
                    badgeText = "TIMEOUT",
                    isPositive = false,
                  )
                )
              )
            }
          }
        } catch (e: Throwable) {
          emit(DiagnosticEvent.RawLine(String.format("%2d  Error: %s", ttl, e.message ?: "ping failed")))
        } finally {
          process?.destroy()
        }
      }
      emit(DiagnosticEvent.RawLine("--- Trace complete ---"))
    }
      .flowOn(Dispatchers.IO)

  fun scanPorts(host: String): Flow<DiagnosticEvent> =
    flow {
      val clean = host.trim()
      if (!isValidHost(clean)) {
        emit(DiagnosticEvent.RawLine("Error: Invalid host or IP address '$host'"))
        return@flow
      }
      emit(DiagnosticEvent.RawLine("Scanning ${WISP_PORTS.size} WISP/RouterOS TCP ports on $clean..."))
      val results =
        coroutineScope {
          WISP_PORTS.map { (port, service) ->
            async {
              val t0 = System.currentTimeMillis()
              var isOpen = false
              var socket: Socket? = null
              try {
                socket = Socket()
                socket.connect(InetSocketAddress(clean, port), 800)
                isOpen = true
              } catch (_: Throwable) {
                isOpen = false
              } finally {
                try {
                  socket?.close()
                } catch (_: Throwable) {}
              }
              val elapsed = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
              Triple(port, service, isOpen to elapsed)
            }
          }.awaitAll()
        }

      results.forEach { (port, service, statusPair) ->
        val (isOpen, elapsed) = statusPair
        val statusText = if (isOpen) "OPEN" else "CLOSED"
        emit(
          DiagnosticEvent.RawLine(
            String.format("TCP %-5d %-20s %s (%d ms)", port, service, statusText, elapsed)
          )
        )
        emit(
          DiagnosticEvent.StructuredRow(
            DiagnosticResultRow(
              id = "port_$port",
              title = "Port $port · $service",
              subtitle = if (isOpen) "TCP handshake in ${elapsed} ms" else "Connection closed/filtered",
              badgeText = statusText,
              isPositive = isOpen,
            )
          )
        )
      }
      emit(DiagnosticEvent.RawLine("--- Port scan complete ---"))
    }
      .flowOn(Dispatchers.IO)

  private fun parsePingLineToRow(line: String, index: Int): DiagnosticResultRow? {
    val seqMatch = ICMP_SEQ_REGEX.find(line)
    val rttMatch = RTT_REGEX.find(line)
    val ttlMatch = TTL_REGEX.find(line)
    val bytesFrom = BYTES_FROM_REGEX.find(line)?.groupValues?.get(1)
    if (seqMatch != null && rttMatch != null) {
      val seq = seqMatch.groupValues[1]
      val rtt = rttMatch.groupValues[1]
      val ttl = ttlMatch?.groupValues?.get(1) ?: "—"
      return DiagnosticResultRow(
        id = "ping_$index",
        title = "ICMP Seq $seq · ${bytesFrom ?: "Reply"}",
        subtitle = "TTL $ttl",
        badgeText = "$rtt ms",
        isPositive = true,
      )
    }
    if (line.contains("packet loss", ignoreCase = true)) {
      return DiagnosticResultRow(
        id = "ping_summary_$index",
        title = "Packet Loss Summary",
        subtitle = line.trim(),
        badgeText = if (line.contains("0% packet loss")) "0% LOSS" else "LOSS",
        isPositive = line.contains("0% packet loss"),
        isWarning = !line.contains("0% packet loss"),
      )
    }
    if (line.startsWith("rtt ", ignoreCase = true) || line.startsWith("round-trip", ignoreCase = true)) {
      val avg = line.substringAfter('=').trim()
      return DiagnosticResultRow(
        id = "ping_rtt_$index",
        title = "RTT Min / Avg / Max",
        subtitle = avg,
        badgeText = "STATS",
        isPositive = true,
      )
    }
    return null
  }

  private val HEADER_IP_REGEX = Regex("""PING\s+\S+\s+\(([^)]+)\)""")
  private val FROM_HOP_REGEX = Regex("""From\s+([^\s:]+)""", RegexOption.IGNORE_CASE)
  private val BYTES_FROM_REGEX = Regex("""bytes from\s+([^\s:]+)""", RegexOption.IGNORE_CASE)
  private val RTT_REGEX = Regex("""time=([0-9.]+)\s*ms""", RegexOption.IGNORE_CASE)
  private val ICMP_SEQ_REGEX = Regex("""icmp_seq=(\d+)""", RegexOption.IGNORE_CASE)
  private val TTL_REGEX = Regex("""ttl=(\d+)""", RegexOption.IGNORE_CASE)
}
