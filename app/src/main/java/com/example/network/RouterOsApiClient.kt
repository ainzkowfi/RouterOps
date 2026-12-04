package com.example.network

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class ApiReply(
  val rows: List<Map<String, String>>,
  val doneAttributes: Map<String, String> = emptyMap(),
  val trapMessage: String? = null,
  val isFatal: Boolean = false,
)

class RouterOsApiClient(
  private val host: String,
  private val port: Int,
  private val useTls: Boolean,
) {
  private var socket: Socket? = null
  private var input: InputStream? = null
  private var output: OutputStream? = null

  val isConnected: Boolean
    get() = socket?.let { it.isConnected && !it.isClosed } == true

  fun connectAndLogin(username: String, password: String, timeoutMs: Int = 8_000) {
    close()
    val rawSocket =
      if (useTls) {
        val ctx = createTrustAllSslContext()
        val sslSocket = ctx.socketFactory.createSocket() as SSLSocket
        sslSocket.connect(InetSocketAddress(host, port), timeoutMs)
        sslSocket.soTimeout = SOCKET_TIMEOUT_MS
        sslSocket.startHandshake()
        sslSocket
      } else {
        Socket().apply {
          connect(InetSocketAddress(host, port), timeoutMs)
          soTimeout = SOCKET_TIMEOUT_MS
        }
      }
    socket = rawSocket
    input = rawSocket.getInputStream()
    output = rawSocket.getOutputStream()

    // Post-6.43 / v7 login sends name + password directly; pre-6.43 returns =ret=<hex>
    val firstReply =
      sendAndRead(
        listOf("/login", "=name=${username.trim()}", "=password=$password")
      )
    if (firstReply.trapMessage != null) {
      close()
      throw IllegalStateException("RouterOS API auth failed: ${firstReply.trapMessage}")
    }
    val challengeHex = firstReply.doneAttributes["ret"]
    if (!challengeHex.isNullOrBlank()) {
      val responseToken = computeLegacyChallengeResponse(password, challengeHex)
      val challengeReply =
        sendAndRead(
          listOf("/login", "=name=${username.trim()}", "=response=$responseToken")
        )
      if (challengeReply.trapMessage != null) {
        close()
        throw IllegalStateException("RouterOS API auth failed: ${challengeReply.trapMessage}")
      }
    }
  }

  fun pingHeartbeat(): Boolean {
    return try {
      if (!isConnected) return false
      val reply = sendAndRead(listOf("/system/identity/print"))
      !reply.isFatal
    } catch (_: Throwable) {
      false
    }
  }

  fun executeCliCommand(command: String, isRebootCommand: Boolean = false): String {
    val subCommands = splitTopLevelSemicolons(command)
    if (subCommands.isEmpty()) return "Command completed (no output)"
    val outputs = mutableListOf<String>()
    for (sub in subCommands) {
      val out = executeSingleCommand(sub.trim(), isRebootCommand)
      if (out.isNotBlank() && out != "Command completed (no output)") {
        outputs.add(out)
      }
    }
    return if (outputs.isEmpty()) "Command completed (no output)" else outputs.joinToString("\n")
  }

  fun tryReadFileContents(fileNameCandidates: List<String>): String? {
    val reply = sendAndRead(listOf("/file/print"))
    if (reply.trapMessage != null) return null
    for (candidate in fileNameCandidates) {
      val match = reply.rows.firstOrNull { row -> row["name"] == candidate }
      val contents = match?.get("contents")
      if (!contents.isNullOrBlank()) {
        return contents
      }
    }
    return null
  }

  private fun executeSingleCommand(cmd: String, isRebootCommand: Boolean): String {
    val normalized = cmd.trim()
    val lower = normalized.lowercase()

    // 1. Direct API word syntax (e.g. "/ip/address/print ?disabled=false")
    if (Regex("""^/[a-z0-9-]+/[a-z0-9-]+""").containsMatchIn(lower)) {
      val tokens = tokenizeCliArgs(normalized)
      val reply = sendAndRead(tokens)
      if (reply.trapMessage != null) {
        throw IllegalStateException(reply.trapMessage)
      }
      val apiPath = tokens.first().lowercase()
      return formatApiRowsForCommand(apiPath, reply.rows, isRebootCommand)
    }

    // 2. Specialized RouterOps maintenance & query commands
    if (lower.startsWith("/system resource print")) {
      val reply = sendAndRead(listOf("/system/resource/print"))
      if (reply.trapMessage != null) throw IllegalStateException(reply.trapMessage)
      return formatResourceRows(reply.rows)
    }

    if (lower.contains("""/system script get [find name="q-apply"]""") ||
      (lower.startsWith("/system script print") && lower.contains("q-apply"))
    ) {
      val reply = sendAndRead(listOf("/system/script/print", "?name=q-apply"))
      if (reply.trapMessage != null) throw IllegalStateException(reply.trapMessage)
      val comment = reply.rows.firstOrNull()?.get("comment")
      return if (comment.isNullOrBlank()) "Not set" else comment
    }

    if (lower.startsWith("/system script run ")) {
      val scriptName =
        normalized.substringAfter(" run ").trim().trim('"')
      val scriptsReply = sendAndRead(listOf("/system/script/print", "?name=$scriptName"))
      val id = scriptsReply.rows.firstOrNull()?.get(".id")
      val runReply =
        if (!id.isNullOrBlank()) {
          sendAndRead(listOf("/system/script/run", "=.id=$id"))
        } else {
          sendAndRead(listOf("/system/script/run", "=number=$scriptName"))
        }
      if (runReply.trapMessage != null) throw IllegalStateException(runReply.trapMessage)
      return "Script '$scriptName' executed."
    }

    if (lower.startsWith("/ip hotspot user remove")) {
      return removeMatchingRows(
        printPath = "/ip/hotspot/user/print",
        removePath = "/ip/hotspot/user/remove",
        predicate = { row -> row["name"] != "default-trial" },
        actionLabel = "hotspot users (kept default-trial)",
      )
    }

    if (lower.startsWith("/ip hotspot cookie remove")) {
      return removeMatchingRows(
        printPath = "/ip/hotspot/cookie/print",
        removePath = "/ip/hotspot/cookie/remove",
        predicate = { true },
        actionLabel = "hotspot cookies",
      )
    }

    if (lower.startsWith("/system scheduler remove")) {
      return removeMatchingRows(
        printPath = "/system/scheduler/print",
        removePath = "/system/scheduler/remove",
        predicate = { true },
        actionLabel = "schedulers",
      )
    }

    if (lower.startsWith("/ip firewall connection remove")) {
      return removeMatchingRows(
        printPath = "/ip/firewall/connection/print",
        removePath = "/ip/firewall/connection/remove",
        proplist = ".id",
        predicate = { true },
        actionLabel = "firewall connections",
      )
    }

    if (lower.startsWith("/file remove") && lower.contains("hotspot/data")) {
      val hotspotRegex = Regex("""^(flash/)?hotspot/data/.+""")
      return removeMatchingRows(
        printPath = "/file/print",
        removePath = "/file/remove",
        predicate = { row ->
          val fileName = row["name"].orEmpty()
          hotspotRegex.containsMatchIn(fileName) && !fileName.endsWith("site-id.txt")
        },
        actionLabel = "hotspot/data files (kept site-id.txt)",
      )
    }

    if (lower.startsWith("/file remove") && lower.contains("config-backup")) {
      val backupRegex = Regex("""^(flash/)?config-backup\.rsc$""")
      return removeMatchingRows(
        printPath = "/file/print",
        removePath = "/file/remove",
        predicate = { row -> backupRegex.containsMatchIn(row["name"].orEmpty()) },
        actionLabel = "temporary config-backup.rsc",
      )
    }

    if (lower.startsWith("/file print") && lower.contains("hotspot/data")) {
      val hotspotRegex = Regex("""^(flash/)?hotspot/data/.+""")
      val reply = sendAndRead(listOf("/file/print"))
      if (reply.trapMessage != null) throw IllegalStateException(reply.trapMessage)
      val filtered = reply.rows.filter { hotspotRegex.containsMatchIn(it["name"].orEmpty()) }
      return formatTerseRows(filtered)
    }

    if (lower.startsWith("/ppp active remove")) {
      val targetName = extractFindName(normalized)
      return removeMatchingRows(
        printPath = "/ppp/active/print",
        removePath = "/ppp/active/remove",
        predicate = { row -> targetName == null || row["name"] == targetName },
        actionLabel = targetName?.let { "PPPoE active session '$it'" } ?: "PPPoE active sessions",
      )
    }

    if (lower.startsWith("/ppp secret set")) {
      val targetName = extractFindName(normalized)
      val disabledVal =
        Regex("""disabled=(\S+)""", RegexOption.IGNORE_CASE).find(normalized)?.groupValues?.get(1)
      val printReply =
        sendAndRead(
          if (targetName != null) listOf("/ppp/secret/print", "?name=$targetName")
          else listOf("/ppp/secret/print")
        )
      if (printReply.trapMessage != null) throw IllegalStateException(printReply.trapMessage)
      var updated = 0
      for (row in printReply.rows) {
        val id = row[".id"] ?: continue
        val words = mutableListOf("/ppp/secret/set", "=.id=$id")
        if (disabledVal != null) words.add("=disabled=$disabledVal")
        val setReply = sendAndRead(words)
        if (setReply.trapMessage != null) throw IllegalStateException(setReply.trapMessage)
        updated++
      }
      return "Updated $updated PPPoE secret(s)."
    }

    // 3. Generic RouterOS CLI -> API translation
    val apiWords = translateCliToApiWords(normalized)
    val reply = sendAndRead(apiWords)
    if (reply.trapMessage != null) {
      throw IllegalStateException(reply.trapMessage)
    }
    return formatApiRowsForCommand(apiWords.first(), reply.rows, isRebootCommand)
  }

  private fun removeMatchingRows(
    printPath: String,
    removePath: String,
    proplist: String? = null,
    predicate: (Map<String, String>) -> Boolean,
    actionLabel: String,
  ): String {
    val printCmd =
      if (proplist != null) listOf(printPath, "=.proplist=$proplist") else listOf(printPath)
    val printReply = sendAndRead(printCmd)
    if (printReply.trapMessage != null) throw IllegalStateException(printReply.trapMessage)
    val matchingIds = printReply.rows.filter(predicate).mapNotNull { it[".id"] }
    if (matchingIds.isEmpty()) {
      return "0 $actionLabel matched for removal."
    }
    var removed = 0
    for (id in matchingIds) {
      val rmReply = sendAndRead(listOf(removePath, "=.id=$id"))
      if (rmReply.trapMessage != null) throw IllegalStateException(rmReply.trapMessage)
      removed++
    }
    return "Removed $removed $actionLabel."
  }

  private fun formatApiRowsForCommand(
    apiPath: String,
    rows: List<Map<String, String>>,
    isRebootCommand: Boolean,
  ): String {
    if (isRebootCommand) {
      return "Reboot command sent to $host."
    }
    if (apiPath.endsWith("/system/resource/print")) {
      return formatResourceRows(rows)
    }
    if (rows.isEmpty()) {
      return if (apiPath.endsWith("/print")) "Command completed (no output)" else "Command completed (no output)"
    }
    return formatTerseRows(rows)
  }

  private fun sendAndRead(words: List<String>): ApiReply {
    val out = output ?: throw IllegalStateException("RouterOS API socket is not open")
    val inp = input ?: throw IllegalStateException("RouterOS API socket is not open")

    for (word in words) {
      val bytes = word.toByteArray(Charsets.UTF_8)
      out.write(encodeLength(bytes.size))
      out.write(bytes)
    }
    out.write(0)
    out.flush()

    val rows = mutableListOf<Map<String, String>>()
    var doneAttrs = emptyMap<String, String>()
    var trapMsg: String? = null
    var isFatal = false

    while (true) {
      val sentence = readSentence(inp)
      if (sentence.isEmpty()) continue
      when (sentence[0]) {
        "!re" -> rows.add(parseAttributes(sentence.drop(1)))
        "!trap" -> {
          val attrs = parseAttributes(sentence.drop(1))
          trapMsg = attrs["message"] ?: "RouterOS API returned !trap"
        }
        "!fatal" -> {
          isFatal = true
          val attrs = parseAttributes(sentence.drop(1))
          trapMsg = attrs["message"] ?: "RouterOS API fatal error"
          break
        }
        "!done" -> {
          doneAttrs = parseAttributes(sentence.drop(1))
          break
        }
      }
    }
    return ApiReply(rows = rows, doneAttributes = doneAttrs, trapMessage = trapMsg, isFatal = isFatal)
  }

  private fun readSentence(inp: InputStream): List<String> {
    val words = mutableListOf<String>()
    while (true) {
      val len = readLength(inp)
      if (len == 0) break
      val buf = ByteArray(len)
      var offset = 0
      while (offset < len) {
        val read = inp.read(buf, offset, len - offset)
        if (read < 0) throw EOFException("RouterOS API connection closed unexpectedly")
        offset += read
      }
      words.add(String(buf, Charsets.UTF_8))
    }
    return words
  }

  private fun parseAttributes(words: List<String>): Map<String, String> {
    val map = LinkedHashMap<String, String>()
    for (w in words) {
      if (w.startsWith("=")) {
        val body = w.substring(1)
        val eqIdx = body.indexOf('=')
        if (eqIdx > 0) {
          map[body.substring(0, eqIdx)] = body.substring(eqIdx + 1)
        } else if (body.isNotEmpty()) {
          map[body] = ""
        }
      }
    }
    return map
  }

  fun close() {
    try {
      input?.close()
    } catch (_: Throwable) {}
    try {
      output?.close()
    } catch (_: Throwable) {}
    try {
      socket?.close()
    } catch (_: Throwable) {}
    input = null
    output = null
    socket = null
  }

  companion object {
    private const val SOCKET_TIMEOUT_MS = 12_000
    private val KNOWN_VERBS =
      setOf(
        "print",
        "add",
        "set",
        "remove",
        "enable",
        "disable",
        "flush",
        "reboot",
        "shutdown",
        "run",
        "export",
        "import",
        "ping",
        "reset",
      )
    private val CLI_NOISE_MODIFIERS =
      setOf("terse", "detail", "brief", "stats", "without-paging", "follow", "follow-only")

    fun encodeLength(length: Int): ByteArray {
      return when {
        length < 0x80 -> byteArrayOf(length.toByte())
        length < 0x4000 -> {
          val v = length or 0x8000
          byteArrayOf(((v ushr 8) and 0xFF).toByte(), (v and 0xFF).toByte())
        }
        length < 0x200000 -> {
          val v = length or 0xC00000
          byteArrayOf(
            ((v ushr 16) and 0xFF).toByte(),
            ((v ushr 8) and 0xFF).toByte(),
            (v and 0xFF).toByte(),
          )
        }
        length < 0x10000000 -> {
          val v = length or -0x20000000 // 0xE0000000
          byteArrayOf(
            ((v ushr 24) and 0xFF).toByte(),
            ((v ushr 16) and 0xFF).toByte(),
            ((v ushr 8) and 0xFF).toByte(),
            (v and 0xFF).toByte(),
          )
        }
        else ->
          byteArrayOf(
            0xF0.toByte(),
            ((length ushr 24) and 0xFF).toByte(),
            ((length ushr 16) and 0xFF).toByte(),
            ((length ushr 8) and 0xFF).toByte(),
            (length and 0xFF).toByte(),
          )
      }
    }

    fun readLength(inp: InputStream): Int {
      val b0 = inp.read()
      if (b0 < 0) throw EOFException("RouterOS API stream ended")
      return when {
        (b0 and 0x80) == 0 -> b0
        (b0 and 0xC0) == 0x80 -> {
          val b1 = inp.read().also { if (it < 0) throw EOFException() }
          ((b0 and 0x3F) shl 8) or b1
        }
        (b0 and 0xE0) == 0xC0 -> {
          val b1 = inp.read().also { if (it < 0) throw EOFException() }
          val b2 = inp.read().also { if (it < 0) throw EOFException() }
          ((b0 and 0x1F) shl 16) or (b1 shl 8) or b2
        }
        (b0 and 0xF0) == 0xE0 -> {
          val b1 = inp.read().also { if (it < 0) throw EOFException() }
          val b2 = inp.read().also { if (it < 0) throw EOFException() }
          val b3 = inp.read().also { if (it < 0) throw EOFException() }
          ((b0 and 0x0F) shl 24) or (b1 shl 16) or (b2 shl 8) or b3
        }
        else -> {
          val b1 = inp.read().also { if (it < 0) throw EOFException() }
          val b2 = inp.read().also { if (it < 0) throw EOFException() }
          val b3 = inp.read().also { if (it < 0) throw EOFException() }
          val b4 = inp.read().also { if (it < 0) throw EOFException() }
          (b1 shl 24) or (b2 shl 16) or (b3 shl 8) or b4
        }
      }
    }

    fun computeLegacyChallengeResponse(password: String, challengeHex: String): String {
      val challengeBytes =
        challengeHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
      val md = MessageDigest.getInstance("MD5")
      md.update(0)
      md.update(password.toByteArray(Charsets.UTF_8))
      md.update(challengeBytes)
      val digest = md.digest()
      val hex = digest.joinToString("") { "%02x".format(it) }
      return "00$hex"
    }

    fun translateCliToApiWords(cli: String): List<String> {
      val tokens = tokenizeCliArgs(cli)
      if (tokens.isEmpty()) return listOf("/system/identity/print")

      val pathParts = mutableListOf<String>()
      var verbIndex = -1
      for (idx in tokens.indices) {
        val raw = tokens[idx]
        val cleaned = raw.trimStart('/').lowercase()
        if (cleaned in KNOWN_VERBS) {
          pathParts.add(cleaned)
          verbIndex = idx
          break
        }
        if (!raw.contains('=') && !raw.startsWith("?") && !raw.startsWith("[")) {
          raw.trimStart('/').split('/').filter { it.isNotBlank() }.forEach { pathParts.add(it.lowercase()) }
        } else {
          break
        }
      }
      if (pathParts.isEmpty()) {
        return listOf("/" + tokens.first().trimStart('/'))
      }
      val apiPath = "/" + pathParts.joinToString("/")
      val words = mutableListOf(apiPath)
      val remaining = if (verbIndex >= 0) tokens.drop(verbIndex + 1) else emptyList()
      var skipWhere = false
      for (tok in remaining) {
        val low = tok.lowercase()
        if (low in CLI_NOISE_MODIFIERS) continue
        if (low == "where") {
          skipWhere = true
          continue
        }
        if (tok.startsWith("=") || tok.startsWith("?") || tok.startsWith(".")) {
          words.add(tok)
        } else if (tok.contains('=')) {
          val prefix = if (skipWhere) "?" else "="
          val eqIdx = tok.indexOf('=')
          val k = tok.substring(0, eqIdx)
          val v = tok.substring(eqIdx + 1).trim('"')
          words.add("$prefix$k=$v")
        }
      }
      return words
    }

    fun formatResourceRows(rows: List<Map<String, String>>): String {
      val row = rows.firstOrNull() ?: return "Command completed (no output)"
      return buildString {
        row.forEach { (k, v) ->
          if (k != ".id") {
            val formattedVal =
              when (k) {
                "free-memory", "total-memory" -> formatBytesShort(v.toLongOrNull()) ?: v
                "cpu-load" -> if (v.endsWith("%")) v else "$v%"
                else -> v
              }
            appendLine("$k: $formattedVal")
          }
        }
      }.trim()
    }

    fun formatTerseRows(rows: List<Map<String, String>>): String {
      if (rows.isEmpty()) return "Command completed (no output)"
      return rows.mapIndexed { index, row ->
        val isDisabled = row["disabled"] == "true" || row["disabled"] == "yes"
        val isRunning = row["running"] == "true" || row["running"] == "yes"
        val flags =
          buildString {
            if (isDisabled) append('X')
            if (isRunning) append('R')
          }.padEnd(2, ' ')
        val comment = row["comment"]?.takeIf { it.isNotBlank() }
        val attrs =
          row.entries
            .filter { it.key != ".id" && it.key != "comment" }
            .joinToString(" ") { (k, v) ->
              val normalizedVal =
                when {
                  v == "true" -> "yes"
                  v == "false" -> "no"
                  else -> v
                }
              val escaped =
                if (normalizedVal.contains(' ') || normalizedVal.isEmpty()) {
                  "\"${normalizedVal.replace("\"", "\\\"")}\""
                } else {
                  normalizedVal
                }
              "$k=$escaped"
            }
        val prefix = if (comment != null) "$index $flags ;;; $comment " else "$index $flags "
        (prefix + attrs).trim()
      }.joinToString("\n")
    }

    private fun formatBytesShort(bytes: Long?): String? {
      if (bytes == null || bytes < 0L) return null
      val mib = bytes / (1024.0 * 1024.0)
      return if (mib >= 1.0) String.format(java.util.Locale.US, "%.1fMiB", mib)
      else "${bytes / 1024L}KiB"
    }

    private fun extractFindName(cmd: String): String? {
      val m = Regex("""\[find\s+(?:where\s+)?name="([^"]+)"\]""", RegexOption.IGNORE_CASE).find(cmd)
        ?: Regex("""\[find\s+(?:where\s+)?name=([^\s\]]+)\]""", RegexOption.IGNORE_CASE).find(cmd)
      return m?.groupValues?.get(1)
    }

    private fun splitTopLevelSemicolons(command: String): List<String> {
      val parts = mutableListOf<String>()
      val sb = StringBuilder()
      var inQuotes = false
      for (i in command.indices) {
        val ch = command[i]
        if (ch == '"' && (i == 0 || command[i - 1] != '\\')) {
          inQuotes = !inQuotes
          sb.append(ch)
        } else if (ch == ';' && !inQuotes) {
          val piece = sb.toString().trim()
          if (piece.isNotEmpty()) parts.add(piece)
          sb.clear()
        } else {
          sb.append(ch)
        }
      }
      val tail = sb.toString().trim()
      if (tail.isNotEmpty()) parts.add(tail)
      return parts
    }

    private fun tokenizeCliArgs(input: String): List<String> {
      val tokens = mutableListOf<String>()
      val sb = StringBuilder()
      var inQuotes = false
      for (i in input.indices) {
        val ch = input[i]
        if (ch == '"' && (i == 0 || input[i - 1] != '\\')) {
          inQuotes = !inQuotes
          sb.append(ch)
        } else if (ch.isWhitespace() && !inQuotes) {
          if (sb.isNotEmpty()) {
            tokens.add(sb.toString())
            sb.clear()
          }
        } else {
          sb.append(ch)
        }
      }
      if (sb.isNotEmpty()) tokens.add(sb.toString())
      return tokens
    }

    private fun createTrustAllSslContext(): SSLContext {
      val trustAll =
        arrayOf<TrustManager>(
          object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
          }
        )
      return SSLContext.getInstance("TLS").apply {
        init(null, trustAll, SecureRandom())
      }
    }
  }
}
