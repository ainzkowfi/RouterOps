package com.example.network

import java.io.BufferedReader
import java.io.InputStreamReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive

object DiagnosticsRunner {

  private val SAFE_HOST_REGEX = Regex("""^[A-Za-z0-9.\-:]+$""")

  fun isValidHost(host: String): Boolean {
    val trimmed = host.trim()
    return trimmed.isNotEmpty() && trimmed.length <= 253 && SAFE_HOST_REGEX.matches(trimmed)
  }

  fun pingHost(host: String, count: Int = 4): Flow<String> =
    flow {
      val clean = host.trim()
      if (!isValidHost(clean)) {
        emit("Error: Invalid host or IP address '$host'")
        return@flow
      }
      emit("$ /system/bin/ping -c $count $clean")
      var process: Process? = null
      try {
        process =
          ProcessBuilder("/system/bin/ping", "-c", count.toString(), clean)
            .redirectErrorStream(true)
            .start()
        BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
          while (currentCoroutineContext().isActive) {
            val line = reader.readLine() ?: break
            emit(line)
          }
        }
        val code = process.waitFor()
        emit("--- exit code: $code ---")
      } catch (e: Throwable) {
        emit("Ping execution error: ${e.message ?: e::class.java.simpleName}")
      } finally {
        process?.destroy()
      }
    }
      .flowOn(Dispatchers.IO)

  fun tracerouteHost(host: String, maxHops: Int = 20): Flow<String> =
    flow {
      val clean = host.trim()
      if (!isValidHost(clean)) {
        emit("Error: Invalid host or IP address '$host'")
        return@flow
      }
      emit("Tracing route to $clean (max $maxHops hops via ICMP TTL)...")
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
              emit(String.format("%2d  %-16s  %s ms  [Destination]", ttl, bytesFrom, rttLabel))
              break
            }
            fromHop != null -> {
              emit(String.format("%2d  %-16s  %.1f ms", ttl, fromHop, elapsedMs))
              if (resolvedDestIp != null && fromHop == resolvedDestIp) {
                break
              }
            }
            else -> {
              emit(String.format("%2d  *                 Request timed out", ttl))
            }
          }
        } catch (e: Throwable) {
          emit(String.format("%2d  Error: %s", ttl, e.message ?: "ping failed"))
        } finally {
          process?.destroy()
        }
      }
      emit("--- Trace complete ---")
    }
      .flowOn(Dispatchers.IO)

  private val HEADER_IP_REGEX = Regex("""PING\s+\S+\s+\(([^)]+)\)""")
  private val FROM_HOP_REGEX = Regex("""From\s+([^\s:]+)""", RegexOption.IGNORE_CASE)
  private val BYTES_FROM_REGEX = Regex("""bytes from\s+([^\s:]+)""", RegexOption.IGNORE_CASE)
  private val RTT_REGEX = Regex("""time=([0-9.]+)\s*ms""", RegexOption.IGNORE_CASE)
}
