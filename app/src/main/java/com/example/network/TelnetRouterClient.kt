package com.example.network

import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

class TelnetRouterClient(
  private val host: String,
  private val port: Int,
) {
  private var socket: Socket? = null
  private var input: InputStream? = null
  private var output: OutputStream? = null

  val isConnected: Boolean
    get() = socket?.let { it.isConnected && !it.isClosed } == true

  fun connectAndLogin(username: String, password: String, timeoutMs: Int = 8_000) {
    close()
    val s =
      Socket().apply {
        connect(InetSocketAddress(host, port), timeoutMs)
        soTimeout = SOCKET_READ_TIMEOUT_MS
      }
    socket = s
    input = s.getInputStream()
    output = s.getOutputStream()

    val loginBanner = readUntil(LOGIN_OR_PROMPT_REGEX, timeoutMs.toLong())
    if (!PROMPT_REGEX.containsMatchIn(loginBanner)) {
      // +ct200w disables ANSI color/terminal control codes and sets 200-column width on RouterOS
      sendRaw("${username.trim()}+ct200w\r\n")
      val afterUser = readUntil(PASSWORD_OR_PROMPT_REGEX, timeoutMs.toLong())
      if (PASSWORD_REGEX.containsMatchIn(afterUser)) {
        sendRaw("$password\r\n")
        val afterPass = readUntil(PROMPT_OR_FAIL_REGEX, timeoutMs.toLong())
        if (AUTH_FAIL_REGEX.containsMatchIn(afterPass) || !PROMPT_REGEX.containsMatchIn(afterPass)) {
          close()
          throw IllegalStateException("Telnet authentication failed for user '${username.trim()}'")
        }
      } else if (AUTH_FAIL_REGEX.containsMatchIn(afterUser) || !PROMPT_REGEX.containsMatchIn(afterUser)) {
        close()
        throw IllegalStateException("Telnet login prompt failed for user '${username.trim()}'")
      }
    }
  }

  fun sendKeepAliveNop(): Boolean {
    return try {
      val out = output ?: return false
      if (!isConnected) return false
      // Telnet IAC NOP (0xFF 0xF1)
      out.write(byteArrayOf(0xFF.toByte(), 0xF1.toByte()))
      out.flush()
      true
    } catch (_: Throwable) {
      false
    }
  }

  fun executeCommand(
    command: String,
    isRebootCommand: Boolean = false,
    timeoutMs: Long = 18_000L,
  ): String {
    if (!isConnected) throw IllegalStateException("Telnet connection is closed")
    val cleanCmd = command.trim()
    sendRaw("$cleanCmd\r\n")
    if (isRebootCommand) {
      // RouterOS /system reboot may ask "Reboot, yes? [y/N]:" over interactive CLI
      val maybeConfirm = readUntil(REBOOT_OR_PROMPT_REGEX, 2_500L)
      if (maybeConfirm.contains("[y/N]", ignoreCase = true)) {
        sendRaw("y\r\n")
      }
      return "Reboot command sent to $host."
    }

    val raw = readUntil(PROMPT_REGEX, timeoutMs, handlePager = true)
    return cleanTelnetCommandOutput(raw, cleanCmd)
  }

  private fun sendRaw(text: String) {
    val out = output ?: throw IllegalStateException("Telnet output stream unavailable")
    out.write(text.toByteArray(Charsets.UTF_8))
    out.flush()
  }

  private fun readUntil(
    pattern: Regex,
    timeoutMs: Long,
    handlePager: Boolean = false,
  ): String {
    val inp = input ?: throw IllegalStateException("Telnet input stream unavailable")
    val out = output
    val sb = StringBuilder()
    val deadline = System.currentTimeMillis() + timeoutMs

    while (System.currentTimeMillis() < deadline) {
      val available = inp.available()
      if (available <= 0) {
        if (pattern.containsMatchIn(sb)) break
        Thread.sleep(30L)
        continue
      }
      val byteRead = inp.read()
      if (byteRead < 0) break

      if (byteRead == IAC) {
        handleIacSequence(inp, out, sb)
        continue
      }

      sb.append(byteRead.toChar())
      if (handlePager && (sb.endsWith("-- [Q quit|D dump|up]") || sb.endsWith("-- [Q quit|D dump|down]"))) {
        out?.write('D'.code)
        out?.flush()
      }
      if (pattern.containsMatchIn(sb)) {
        // Drain any immediately buffered trailing bytes (like trailing space after '>')
        var drainCount = 0
        while (inp.available() > 0 && drainCount < 32) {
          val extra = inp.read()
          if (extra < 0) break
          if (extra == IAC) {
            handleIacSequence(inp, out, sb)
          } else {
            sb.append(extra.toChar())
          }
          drainCount++
        }
        break
      }
    }
    return sb.toString()
  }

  private fun handleIacSequence(inp: InputStream, out: OutputStream?, sb: StringBuilder) {
    val cmd = inp.read()
    if (cmd < 0) return
    when (cmd) {
      IAC -> sb.append(IAC.toChar())
      SB -> {
        var prev = -1
        while (true) {
          val b = inp.read()
          if (b < 0 || (prev == IAC && b == SE)) break
          prev = b
        }
      }
      WILL -> {
        val opt = inp.read()
        if (opt >= 0) {
          out?.write(byteArrayOf(IAC.toByte(), DONT.toByte(), opt.toByte()))
          out?.flush()
        }
      }
      DO -> {
        val opt = inp.read()
        if (opt >= 0) {
          out?.write(byteArrayOf(IAC.toByte(), WONT.toByte(), opt.toByte()))
          out?.flush()
        }
      }
      DONT, WONT -> {
        inp.read()
      }
    }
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
    private const val SOCKET_READ_TIMEOUT_MS = 10_000
    private const val IAC = 255
    private const val DONT = 254
    private const val DO = 253
    private const val WONT = 252
    private const val WILL = 251
    private const val SB = 250
    private const val SE = 240

    private val ANSI_REGEX = Regex("""\u001B\[[0-9;?]*[A-Za-z]""")
    private val PAGER_REGEX = Regex("""-- \[Q quit\|D dump[^\]]*\]\s*""")
    private val PROMPT_REGEX = Regex("""\[[^\]\r\n]+@[^\]\r\n]+\]\s*>\s*$""")
    private val LOGIN_OR_PROMPT_REGEX =
      Regex("""(Login:|Username:|\[[^\]\r\n]+@[^\]\r\n]+\]\s*>\s*$)""", RegexOption.IGNORE_CASE)
    private val PASSWORD_REGEX = Regex("""Password:""", RegexOption.IGNORE_CASE)
    private val PASSWORD_OR_PROMPT_REGEX =
      Regex("""(Password:|Login failed|incorrect|\[[^\]\r\n]+@[^\]\r\n]+\]\s*>\s*$)""", RegexOption.IGNORE_CASE)
    private val AUTH_FAIL_REGEX =
      Regex("""(Login failed|incorrect|bad user|authentication failed)""", RegexOption.IGNORE_CASE)
    private val PROMPT_OR_FAIL_REGEX =
      Regex("""(Login failed|incorrect|Login:|\[[^\]\r\n]+@[^\]\r\n]+\]\s*>\s*$)""", RegexOption.IGNORE_CASE)
    private val REBOOT_OR_PROMPT_REGEX =
      Regex("""(\[y/N\]|\[[^\]\r\n]+@[^\]\r\n]+\]\s*>\s*$)""", RegexOption.IGNORE_CASE)

    fun cleanTelnetCommandOutput(raw: String, sentCommand: String): String {
      val noAnsi = ANSI_REGEX.replace(raw, "").replace("\r", "")
      val noPager = PAGER_REGEX.replace(noAnsi, "")
      val lines = noPager.lines().toMutableList()

      // Drop echoed command at top
      if (lines.isNotEmpty() && lines.first().trim() == sentCommand.trim()) {
        lines.removeAt(0)
      }
      // Drop trailing prompt line
      while (lines.isNotEmpty() &&
        (lines.last().isBlank() || PROMPT_REGEX.containsMatchIn(lines.last().trim()))
      ) {
        lines.removeAt(lines.lastIndex)
      }
      val result = lines.joinToString("\n").trim()
      return result.ifBlank { "Command completed (no output)" }
    }
  }
}
