package com.example.network

import com.example.model.PppoeClient
import com.example.model.SystemHealth
import com.example.model.TrunkInterface

object RouterOsParser {

  private val ANSI_ESCAPE_REGEX = Regex("""\u001B\[[0-9;]*[A-Za-z]""")
  private val INDEX_AND_FLAGS_REGEX = Regex("""^(\d+)\s+(?:([A-Za-z*]+)\s+)?""")
  private val KV_TOKEN_REGEX = Regex("""(?:^|\s)([A-Za-z0-9_-]+)=""")
  private val KV_KEY_AT_REGEX = Regex("""([A-Za-z0-9_-]+)=""")

  private fun sanitizeLine(raw: String): String =
    ANSI_ESCAPE_REGEX.replace(raw, "").replace("\r", "")

  fun parseSystemResource(raw: String): SystemHealth {
    val fields = mutableMapOf<String, String>()
    sanitizeLine(raw).lineSequence().forEach { line ->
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

    sanitizeLine(raw).lineSequence().forEach { rawLine ->
      val trimmed = rawLine.trim()
      if (trimmed.isEmpty() || trimmed.startsWith("Flags:") || trimmed.startsWith("Columns:")) {
        return@forEach
      }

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
          val firstKv = KV_TOKEN_REGEX.find(afterPrefix)
          if (firstKv == null) {
            pendingComment = afterPrefix
            pendingHeader = index to flags
            return@forEach
          } else {
            val kvStart = firstKv.groups[1]?.range?.first ?: firstKv.range.first
            pendingComment = afterPrefix.substring(0, kvStart).trim()
            rest = afterPrefix.substring(kvStart).trim()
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

  /**
   * Robust RouterOS key=value parser that finds key= tokens outside quotes so unquoted
   * values containing spaces (like RouterOS dates `dec/03/2026 21:00:00`) never corrupt subsequent keys.
   */
  private fun parseKeyValuePairs(input: String): Map<String, String> {
    val map = LinkedHashMap<String, String>()
    if (input.isBlank()) return map

    val keyMatches = mutableListOf<Triple<String, Int, Int>>()
    var i = 0
    val n = input.length
    var inQuotes = false
    while (i < n) {
      val ch = input[i]
      if (ch == '"' && (i == 0 || input[i - 1] != '\\')) {
        inQuotes = !inQuotes
        i++
        continue
      }
      if (!inQuotes && (i == 0 || input[i - 1].isWhitespace())) {
        val candidate = KV_KEY_AT_REGEX.matchAt(input, i)
        if (candidate != null) {
          val keyGroup = candidate.groups[1]
          if (keyGroup != null) {
            keyMatches.add(
              Triple(
                keyGroup.value.lowercase(),
                candidate.range.first,
                candidate.range.last + 1,
              )
            )
            i = candidate.range.last + 1
            continue
          }
        }
      }
      i++
    }

    for (idx in keyMatches.indices) {
      val (key, _, valueStart) = keyMatches[idx]
      val valueEnd =
        if (idx + 1 < keyMatches.size) keyMatches[idx + 1].second else input.length
      val rawValue = input.substring(valueStart, valueEnd).trim()
      val unquoted =
        if (rawValue.length >= 2 && rawValue.startsWith('"') && rawValue.endsWith('"')) {
          rawValue.substring(1, rawValue.length - 1).replace("\\\"", "\"")
        } else {
          rawValue
        }
      map[key] = unquoted
    }
    return map
  }

  fun mergePppoeClients(activeRaw: String, secretsRaw: String): List<PppoeClient> {
    val activeByName = LinkedHashMap<String, TerseEntry>()
    parseTerseLines(activeRaw).forEach { entry ->
      val name = entry.attributes["name"]?.takeIf { it.isNotBlank() } ?: return@forEach
      activeByName[name] = entry
    }

    val clients = LinkedHashMap<String, PppoeClient>()
    parseTerseLines(secretsRaw).forEach { secret ->
      val name = secret.attributes["name"]?.takeIf { it.isNotBlank() } ?: return@forEach
      val active = activeByName[name]
      val disabledAttr = secret.attributes["disabled"]?.equals("yes", ignoreCase = true) == true
      val isDisabled = disabledAttr || secret.flags.contains('X')
      clients[name] =
        PppoeClient(
          name = name,
          service = active?.attributes?.get("service") ?: secret.attributes["service"] ?: "pppoe",
          profile = secret.attributes["profile"] ?: "default",
          callerId = active?.attributes?.get("caller-id")?.ifBlank { null }
            ?: secret.attributes["caller-id"]?.ifBlank { null }
            ?: "—",
          address = active?.attributes?.get("address")?.ifBlank { null }
            ?: secret.attributes["remote-address"]?.ifBlank { null }
            ?: "—",
          uptime = active?.attributes?.get("uptime")?.ifBlank { null } ?: "Offline",
          isOnline = active != null,
          isDisabled = isDisabled,
        )
    }

    activeByName.forEach { (name, active) ->
      if (!clients.containsKey(name)) {
        clients[name] =
          PppoeClient(
            name = name,
            service = active.attributes["service"] ?: "pppoe",
            profile = "dynamic",
            callerId = active.attributes["caller-id"]?.ifBlank { null } ?: "—",
            address = active.attributes["address"]?.ifBlank { null } ?: "—",
            uptime = active.attributes["uptime"]?.ifBlank { null } ?: "Active",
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
    val cleaned = sanitizeLine(raw).trim()
    if (cleaned.isEmpty() || cleaned == "Command completed (no output)") return "Not set"
    val terse = parseTerseLines(cleaned).firstOrNull()
    val commentFromTerse = terse?.attributes?.get("comment")
    return commentFromTerse?.takeIf { it.isNotBlank() }
      ?: cleaned.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
      ?: "Not set"
  }

  fun parseStructuredKeyValues(raw: String): List<Pair<String, String>> {
    val terseEntries = parseTerseLines(raw)
    if (terseEntries.isNotEmpty()) {
      return terseEntries.mapIndexed { idx, entry ->
        val primary =
          entry.attributes["name"]
            ?: entry.attributes["address"]
            ?: entry.attributes["mac-address"]
            ?: "#${entry.index.ifBlank { idx.toString() }}"
        val details =
          entry.attributes.entries
            .filter { it.key != "name" }
            .take(3)
            .joinToString(" · ") { "${it.key}=${it.value}" }
            .ifBlank { entry.flags.ifBlank { "OK" } }
        primary to details
      }
    }

    return sanitizeLine(raw)
      .lineSequence()
      .mapNotNull { line ->
        val idx = line.indexOf(':')
        if (idx > 0 && idx < 36) {
          val k = line.substring(0, idx).trim()
          val v = line.substring(idx + 1).trim()
          if (k.isNotEmpty() && v.isNotEmpty() && !k.contains(' ')) k to v else null
        } else null
      }
      .toList()
  }
}
