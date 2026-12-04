package com.example.network

import com.example.model.PppoeClient
import com.example.model.SystemHealth
import com.example.model.TrunkInterface

object RouterOsParser {

  fun parseSystemResource(raw: String): SystemHealth {
    val fields = mutableMapOf<String, String>()
    raw.lineSequence().forEach { line ->
      val idx = line.indexOf(':')
      if (idx > 0) {
        val key = line.substring(0, idx).trim().lowercase()
        val value = line.substring(idx + 1).trim()
        if (key.isNotEmpty()) {
          fields[key] = value
        }
      }
    }
    return SystemHealth(
      boardName = fields["board-name"] ?: fields["platform"] ?: "Unknown Board",
      version = fields["version"] ?: "Unknown",
      cpuLoad = fields["cpu-load"] ?: "—",
      freeMemory = fields["free-memory"] ?: "—",
      totalMemory = fields["total-memory"] ?: "—",
      uptime = fields["uptime"] ?: "—",
      rawOutput = raw,
    )
  }

  data class TerseEntry(
    val index: String,
    val flags: String,
    val attributes: Map<String, String>,
  )

  fun parseTerseLines(raw: String): List<TerseEntry> {
    val entries = mutableListOf<TerseEntry>()
    var pendingComment: String? = null
    var pendingHeader: Pair<String, String>? = null

    raw.lineSequence().forEach { rawLine ->
      val trimmed = rawLine.trim()
      if (trimmed.isEmpty() || trimmed.startsWith("Flags:")) return@forEach

      if (trimmed.startsWith(";;;")) {
        pendingComment = trimmed.removePrefix(";;;").trim()
        return@forEach
      }

      val match = INDEX_AND_FLAGS_REGEX.find(trimmed)
      if (match != null) {
        val index = match.groupValues[1]
        val flags = match.groupValues[2].trim()
        var rest = trimmed.substring(match.range.last + 1).trim()

        if (rest.startsWith(";;;")) {
          val afterPrefix = rest.removePrefix(";;;").trim()
          val firstKv = FIRST_KEY_VALUE_REGEX.find(afterPrefix)
          if (firstKv == null) {
            pendingComment = afterPrefix
            pendingHeader = index to flags
            return@forEach
          } else {
            pendingComment = afterPrefix.substring(0, firstKv.range.first).trim()
            rest = afterPrefix.substring(firstKv.range.first).trim()
          }
        }

        val attrs = parseKeyValuePairs(rest).toMutableMap()
        val commentForEntry = pendingComment
        if (commentForEntry != null && !attrs.containsKey("comment")) {
          attrs["comment"] = commentForEntry
        }
        pendingComment = null
        pendingHeader = null
        entries.add(TerseEntry(index = index, flags = flags, attributes = attrs))
      } else if (pendingHeader != null) {
        val header = pendingHeader
        if (header != null) {
          val (index, flags) = header
          val attrs = parseKeyValuePairs(trimmed).toMutableMap()
          val commentForEntry = pendingComment
          if (commentForEntry != null && !attrs.containsKey("comment")) {
            attrs["comment"] = commentForEntry
          }
          pendingComment = null
          pendingHeader = null
          entries.add(TerseEntry(index = index, flags = flags, attributes = attrs))
        }
      } else if (entries.isNotEmpty()) {
        val last = entries.removeAt(entries.lastIndex)
        val merged = last.attributes.toMutableMap()
        merged.putAll(parseKeyValuePairs(trimmed))
        entries.add(last.copy(attributes = merged))
      }
    }
    return entries
  }

  private fun parseKeyValuePairs(input: String): Map<String, String> {
    val map = LinkedHashMap<String, String>()
    var i = 0
    val n = input.length
    while (i < n) {
      while (i < n && input[i].isWhitespace()) i++
      if (i >= n) break

      val eqIdx = input.indexOf('=', i)
      if (eqIdx < 0) break
      val key = input.substring(i, eqIdx).trim().lowercase()
      i = eqIdx + 1
      if (i >= n) {
        map[key] = ""
        break
      }

      val value =
        if (input[i] == '"') {
          i++
          val sb = StringBuilder()
          while (i < n) {
            val ch = input[i]
            if (ch == '\\' && i + 1 < n) {
              sb.append(input[i + 1])
              i += 2
            } else if (ch == '"') {
              i++
              break
            } else {
              sb.append(ch)
              i++
            }
          }
          sb.toString()
        } else {
          val start = i
          while (i < n && !input[i].isWhitespace()) {
            i++
          }
          input.substring(start, i)
        }

      if (key.isNotEmpty()) {
        map[key] = value
      }
    }
    return map
  }

  fun mergePppoeClients(activeRaw: String, secretsRaw: String): List<PppoeClient> {
    val activeByName = LinkedHashMap<String, TerseEntry>()
    parseTerseLines(activeRaw).forEach { entry ->
      val name = entry.attributes["name"] ?: return@forEach
      activeByName[name] = entry
    }

    val clients = LinkedHashMap<String, PppoeClient>()
    parseTerseLines(secretsRaw).forEach { secret ->
      val name = secret.attributes["name"] ?: return@forEach
      val active = activeByName[name]
      val disabledAttr = secret.attributes["disabled"]?.equals("yes", ignoreCase = true) == true
      val isDisabled = disabledAttr || secret.flags.contains('X')
      clients[name] =
        PppoeClient(
          name = name,
          service = active?.attributes?.get("service") ?: secret.attributes["service"] ?: "pppoe",
          profile = secret.attributes["profile"] ?: "default",
          callerId = active?.attributes?.get("caller-id")
            ?: secret.attributes["caller-id"]
            ?: "—",
          address = active?.attributes?.get("address")
            ?: secret.attributes["remote-address"]
            ?: "—",
          uptime = active?.attributes?.get("uptime") ?: "Offline",
          isOnline = active != null,
          isDisabled = isDisabled,
        )
    }

    // Include any dynamic active sessions not listed in /ppp secret
    activeByName.forEach { (name, active) ->
      if (!clients.containsKey(name)) {
        clients[name] =
          PppoeClient(
            name = name,
            service = active.attributes["service"] ?: "pppoe",
            profile = "dynamic",
            callerId = active.attributes["caller-id"] ?: "—",
            address = active.attributes["address"] ?: "—",
            uptime = active.attributes["uptime"] ?: "Active",
            isOnline = true,
            isDisabled = false,
          )
      }
    }

    return clients.values.sortedWith(
      compareByDescending<PppoeClient> { it.isOnline }
        .thenBy { it.isDisabled }
        .thenBy { it.name.lowercase() }
    )
  }

  fun parseTrunkInterfaces(raw: String): List<TrunkInterface> {
    return parseTerseLines(raw).mapNotNull { entry ->
      val name = entry.attributes["name"] ?: entry.attributes["default-name"] ?: return@mapNotNull null
      val isRunning = entry.flags.contains('R')
      val isDisabled =
        entry.flags.contains('X') ||
          entry.attributes["disabled"]?.equals("yes", ignoreCase = true) == true
      val rate =
        entry.attributes["rate"]
          ?: entry.attributes["speed"]
          ?: if (isRunning) "Link Up" else "No Link"
      val fullDuplex =
        entry.attributes["full-duplex"]?.equals("yes", ignoreCase = true) ?: isRunning
      TrunkInterface(
        name = name,
        macAddress = entry.attributes["mac-address"] ?: "—",
        isRunning = isRunning,
        isDisabled = isDisabled,
        linkRate = rate,
        fullDuplex = fullDuplex,
        comment = entry.attributes["comment"] ?: "",
      )
    }
  }

  fun parseQosComment(raw: String): String {
    val cleaned = raw.trim()
    if (cleaned.isEmpty() || cleaned == "Command completed (no output)") return "Not set"
    val terse = parseTerseLines(cleaned).firstOrNull()
    val commentFromTerse = terse?.attributes?.get("comment")
    return commentFromTerse?.takeIf { it.isNotBlank() }
      ?: cleaned.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
      ?: "Not set"
  }

  private val INDEX_AND_FLAGS_REGEX = Regex("""^(\d+)\s+([A-Za-z*]*)\s+""")
  private val FIRST_KEY_VALUE_REGEX = Regex("""\b[A-Za-z0-9_-]+=""")
}
