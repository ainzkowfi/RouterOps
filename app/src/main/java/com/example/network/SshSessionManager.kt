package com.example.network

import com.example.model.ConnectionProtocol
import com.example.model.KeepAliveDuration
import com.example.model.RouterProfile
import com.example.model.SshConnectionState
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Properties
import javax.net.ssl.SSLException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface SshResult {
  data class Success(val output: String) : SshResult

  data class Failure(val message: String) : SshResult
}

class SshSessionManager(
  private val scope: CoroutineScope,
  initialKeepAlive: KeepAliveDuration = KeepAliveDuration.FIVE_MIN,
) {
  private val sessionMutex = Mutex()
  private var activeSession: Session? = null
  private var activeApiClient: RouterOsApiClient? = null
  private var activeTelnetClient: TelnetRouterClient? = null
  private var activeRestClient: RouterOsRestClient? = null
  private var activeProfile: RouterProfile? = null
  private var keepAliveDuration: KeepAliveDuration = initialKeepAlive
  private var expiresAtMs: Long = 0L
  private var heartbeatJob: Job? = null

  private val _connectionState = MutableStateFlow<SshConnectionState>(SshConnectionState.Idle)
  val connectionState: StateFlow<SshConnectionState> = _connectionState.asStateFlow()

  fun updateKeepAliveDuration(duration: KeepAliveDuration) {
    keepAliveDuration = duration
    val currentProfile = activeProfile
    if (currentProfile != null && isActiveTransportConnectedLocked(currentProfile)) {
      expiresAtMs = System.currentTimeMillis() + duration.durationMs
      _connectionState.value =
        SshConnectionState.Connected(
          profileId = currentProfile.id,
          remainingSeconds = (duration.durationMs / 1000L).toInt(),
        )
    }
  }

  suspend fun disconnectNow() {
    sessionMutex.withLock {
      closeSessionLocked()
    }
  }

  suspend fun execute(
    profile: RouterProfile,
    command: String,
    isRebootCommand: Boolean = false,
  ): SshResult =
    withContext(Dispatchers.IO) {
      if (profile.host.isBlank()) {
        return@withContext SshResult.Failure("Router host/IP is empty")
      }
      sessionMutex.withLock {
        try {
          ensureConnectedLocked(profile)
          try {
            val result = runCommandOnActiveTransportLocked(profile, command, isRebootCommand)
            if (isRebootCommand && result is SshResult.Success) {
              closeSessionLocked()
            } else {
              refreshExpiryLocked(profile)
            }
            result
          } catch (firstErr: Throwable) {
            if (isRebootCommand && firstErr.message?.contains("closed", ignoreCase = true) == true) {
              closeSessionLocked()
              return@withLock SshResult.Success("Router is rebooting now.")
            }
            // Do not silently retry auth errors
            if (isAuthFailure(firstErr)) {
              throw firstErr
            }
            // If existing session dropped mid-command, transparently reconnect and retry once
            _connectionState.value = SshConnectionState.Reconnecting
            closeSessionOnlyLocked()
            connectFreshTransportLocked(profile)
            activeProfile = profile
            startHeartbeatLocked(profile)
            val retryResult = runCommandOnActiveTransportLocked(profile, command, isRebootCommand)
            if (isRebootCommand && retryResult is SshResult.Success) {
              closeSessionLocked()
            } else {
              refreshExpiryLocked(profile)
            }
            retryResult
          }
        } catch (e: Throwable) {
          closeSessionLocked()
          SshResult.Failure(formatTransportError(e, profile))
        }
      }
    }

  suspend fun tryReadBackupViaApi(
    profile: RouterProfile,
    remoteCandidates: List<String>,
  ): SshResult =
    withContext(Dispatchers.IO) {
      sessionMutex.withLock {
        try {
          ensureConnectedLocked(profile)
          val client = activeApiClient
            ?: return@withLock SshResult.Failure("RouterOS API client is not active")
          val text = client.tryReadFileContents(remoteCandidates)
          refreshExpiryLocked(profile)
          if (text != null) {
            SshResult.Success(text)
          } else {
            SshResult.Failure(
              "config-backup.rsc was created on router flash, but RouterOS API only reads file contents up to 4 KB. Use Telnet or SSH to download full backups."
            )
          }
        } catch (e: Throwable) {
          SshResult.Failure(formatTransportError(e, profile))
        }
      }
    }

  suspend fun downloadFile(
    profile: RouterProfile,
    remoteCandidates: List<String>,
    destinationFile: File,
  ): SshResult =
    withContext(Dispatchers.IO) {
      if (profile.host.isBlank()) {
        return@withContext SshResult.Failure("Router host/IP is empty")
      }
      if (profile.protocol != ConnectionProtocol.SSH) {
        return@withContext SshResult.Failure("SFTP download requires SSH protocol.")
      }
      sessionMutex.withLock {
        try {
          ensureConnectedLocked(profile)
          var session = activeSession
          if (session == null || !session.isConnected) {
            _connectionState.value = SshConnectionState.Reconnecting
            closeSessionOnlyLocked()
            session = connectFreshSshSession(profile)
            activeSession = session
            activeProfile = profile
            startHeartbeatLocked(profile)
          }

          val result =
            try {
              downloadViaSftp(session, remoteCandidates, destinationFile)
            } catch (_: Throwable) {
              _connectionState.value = SshConnectionState.Reconnecting
              closeSessionOnlyLocked()
              val retrySession = connectFreshSshSession(profile)
              activeSession = retrySession
              activeProfile = profile
              startHeartbeatLocked(profile)
              downloadViaSftp(retrySession, remoteCandidates, destinationFile)
            }
          refreshExpiryLocked(profile)
          result
        } catch (e: Throwable) {
          if (!isActiveTransportConnectedLocked(profile)) {
            closeSessionLocked()
          }
          SshResult.Failure(formatTransportError(e, profile))
        }
      }
    }

  suspend fun uploadFile(
    profile: RouterProfile,
    sourceFile: File,
    remoteCandidates: List<String>,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      if (profile.host.isBlank()) {
        return@withContext Result.failure(IllegalStateException("Router host/IP is empty"))
      }
      if (profile.protocol != ConnectionProtocol.SSH) {
        return@withContext Result.failure(
          IllegalStateException(
            "SFTP upload requires SSH protocol (current: ${profile.protocol.label})."
          )
        )
      }
      if (!sourceFile.exists()) {
        return@withContext Result.failure(IllegalStateException("Local backup file does not exist"))
      }
      sessionMutex.withLock {
        try {
          ensureConnectedLocked(profile)
          var session = activeSession
          if (session == null || !session.isConnected) {
            _connectionState.value = SshConnectionState.Reconnecting
            closeSessionOnlyLocked()
            session = connectFreshSshSession(profile)
            activeSession = session
            activeProfile = profile
            startHeartbeatLocked(profile)
          }

          val remoteUsed =
            try {
              uploadViaSftp(session, sourceFile, remoteCandidates)
            } catch (_: Throwable) {
              _connectionState.value = SshConnectionState.Reconnecting
              closeSessionOnlyLocked()
              val retrySession = connectFreshSshSession(profile)
              activeSession = retrySession
              activeProfile = profile
              startHeartbeatLocked(profile)
              uploadViaSftp(retrySession, sourceFile, remoteCandidates)
            }
          refreshExpiryLocked(profile)
          Result.success(remoteUsed)
        } catch (e: Throwable) {
          if (!isActiveTransportConnectedLocked(profile)) {
            closeSessionLocked()
          }
          Result.failure(IllegalStateException(formatTransportError(e, profile)))
        }
      }
    }

  private fun isSameTarget(a: RouterProfile?, b: RouterProfile): Boolean =
    a != null &&
      a.id == b.id &&
      a.host == b.host &&
      a.port == b.port &&
      a.username == b.username &&
      a.password == b.password &&
      a.protocol == b.protocol

  private fun isActiveTransportConnectedLocked(profile: RouterProfile): Boolean {
    return when (profile.protocol) {
      ConnectionProtocol.SSH -> activeSession?.isConnected == true
      ConnectionProtocol.ROUTER_API,
      ConnectionProtocol.ROUTER_API_SSL -> activeApiClient?.isConnected == true
      ConnectionProtocol.TELNET -> activeTelnetClient?.isConnected == true
      ConnectionProtocol.REST_HTTP,
      ConnectionProtocol.REST_HTTPS -> activeRestClient != null
    }
  }

  private fun ensureConnectedLocked(profile: RouterProfile) {
    val sameTarget = isSameTarget(activeProfile, profile)
    val connected = isActiveTransportConnectedLocked(profile)

    if (sameTarget && connected) {
      refreshExpiryLocked(profile)
      return
    }

    if (sameTarget && activeProfile != null && !connected) {
      _connectionState.value = SshConnectionState.Reconnecting
    } else if (activeProfile != null) {
      closeSessionLocked()
    }

    closeSessionOnlyLocked()
    connectFreshTransportLocked(profile)
    activeProfile = profile
    refreshExpiryLocked(profile)
    startHeartbeatLocked(profile)
  }

  private fun connectFreshTransportLocked(profile: RouterProfile) {
    when (profile.protocol) {
      ConnectionProtocol.SSH -> {
        activeSession = connectFreshSshSession(profile)
      }
      ConnectionProtocol.ROUTER_API -> {
        val client = RouterOsApiClient(profile.host.trim(), profile.port, useTls = false)
        client.connectAndLogin(profile.username, profile.password, CONNECT_TIMEOUT_MS)
        activeApiClient = client
      }
      ConnectionProtocol.ROUTER_API_SSL -> {
        val client = RouterOsApiClient(profile.host.trim(), profile.port, useTls = true)
        client.connectAndLogin(profile.username, profile.password, CONNECT_TIMEOUT_MS)
        activeApiClient = client
      }
      ConnectionProtocol.TELNET -> {
        val client = TelnetRouterClient(profile.host.trim(), profile.port)
        client.connectAndLogin(profile.username, profile.password, CONNECT_TIMEOUT_MS)
        activeTelnetClient = client
      }
      ConnectionProtocol.REST_HTTP -> {
        val client = RouterOsRestClient(profile, useHttps = false)
        // Verify connectivity & credentials
        client.executeCliCommand("/system identity print")
        activeRestClient = client
      }
      ConnectionProtocol.REST_HTTPS -> {
        val client = RouterOsRestClient(profile, useHttps = true)
        client.executeCliCommand("/system identity print")
        activeRestClient = client
      }
    }
  }

  private fun runCommandOnActiveTransportLocked(
    profile: RouterProfile,
    command: String,
    isRebootCommand: Boolean,
  ): SshResult {
    return when (profile.protocol) {
      ConnectionProtocol.SSH -> {
        val session = activeSession ?: throw IllegalStateException("SSH session unavailable")
        runExecOnSession(session, profile, command, isRebootCommand)
      }
      ConnectionProtocol.ROUTER_API,
      ConnectionProtocol.ROUTER_API_SSL -> {
        val client = activeApiClient ?: throw IllegalStateException("RouterOS API not connected")
        SshResult.Success(client.executeCliCommand(command, isRebootCommand))
      }
      ConnectionProtocol.TELNET -> {
        val client = activeTelnetClient ?: throw IllegalStateException("Telnet not connected")
        SshResult.Success(client.executeCommand(command, isRebootCommand))
      }
      ConnectionProtocol.REST_HTTP,
      ConnectionProtocol.REST_HTTPS -> {
        val client = activeRestClient ?: throw IllegalStateException("REST API client unavailable")
        SshResult.Success(client.executeCliCommand(command, isRebootCommand))
      }
    }
  }

  private fun connectFreshSshSession(profile: RouterProfile): Session {
    val jsch = JSch()
    val session =
      jsch.getSession(profile.username.trim(), profile.host.trim(), profile.port).apply {
        setPassword(profile.password)
        val config =
          Properties().apply {
            put("StrictHostKeyChecking", "no")
            put("PreferredAuthentications", "password,keyboard-interactive,publickey")
            put("ConnectTimeout", CONNECT_TIMEOUT_MS.toString())
          }
        setConfig(config)
        timeout = SOCKET_TIMEOUT_MS
        setServerAliveInterval(0)
      }
    session.connect(CONNECT_TIMEOUT_MS)
    return session
  }

  private fun refreshExpiryLocked(profile: RouterProfile) {
    expiresAtMs = System.currentTimeMillis() + keepAliveDuration.durationMs
    val remSec = ((expiresAtMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
    _connectionState.value =
      SshConnectionState.Connected(profileId = profile.id, remainingSeconds = remSec)
  }

  private fun startHeartbeatLocked(profile: RouterProfile) {
    heartbeatJob?.cancel()
    heartbeatJob =
      scope.launch(Dispatchers.IO) {
        var tick = 0
        while (isActive) {
          delay(1_000L)
          tick++
          val shouldClose =
            sessionMutex.withLock {
              val currentProf = activeProfile
              if (currentProf == null || !isSameTarget(currentProf, profile)) {
                return@withLock true
              }
              val remainingMs = expiresAtMs - System.currentTimeMillis()
              if (remainingMs <= 0L) {
                closeSessionLocked()
                return@withLock true
              }

              if (tick % HEARTBEAT_INTERVAL_SEC == 0) {
                try {
                  val alive =
                    when (currentProf.protocol) {
                      ConnectionProtocol.SSH -> {
                        val s = activeSession
                        if (s != null && s.isConnected) {
                          s.sendKeepAliveMsg()
                          true
                        } else {
                          false
                        }
                      }
                      ConnectionProtocol.ROUTER_API,
                      ConnectionProtocol.ROUTER_API_SSL -> {
                        activeApiClient?.pingHeartbeat() == true
                      }
                      ConnectionProtocol.TELNET -> {
                        activeTelnetClient?.sendKeepAliveNop() == true
                      }
                      ConnectionProtocol.REST_HTTP,
                      ConnectionProtocol.REST_HTTPS -> {
                        activeRestClient?.verifyConnection() == true
                      }
                    }

                  if (!alive) {
                    _connectionState.value = SshConnectionState.Reconnecting
                    closeSessionOnlyLocked()
                    connectFreshTransportLocked(currentProf)
                  }
                } catch (_: Throwable) {
                  _connectionState.value = SshConnectionState.Reconnecting
                  try {
                    closeSessionOnlyLocked()
                    connectFreshTransportLocked(currentProf)
                  } catch (_: Throwable) {
                    // Will auto-reconnect on next command or expire
                  }
                }
              }

              val remSec = (remainingMs / 1000L).toInt().coerceAtLeast(0)
              if (isActiveTransportConnectedLocked(currentProf)) {
                _connectionState.value =
                  SshConnectionState.Connected(profileId = currentProf.id, remainingSeconds = remSec)
              }
              false
            }
          if (shouldClose) break
        }
      }
  }

  private fun runExecOnSession(
    session: Session,
    profile: RouterProfile,
    command: String,
    isRebootCommand: Boolean,
  ): SshResult {
    var channel: ChannelExec? = null
    return try {
      channel =
        (session.openChannel("exec") as ChannelExec).apply {
          setCommand(command)
          setPty(false)
        }

      val stdoutStream = ByteArrayOutputStream()
      val stderrStream = ByteArrayOutputStream()
      val inputStream = channel.inputStream
      val errorStream = channel.errStream

      channel.connect(CONNECT_TIMEOUT_MS)

      val buffer = ByteArray(4096)
      val deadline = System.currentTimeMillis() + COMMAND_TIMEOUT_MS
      while (true) {
        while (inputStream.available() > 0) {
          val read = inputStream.read(buffer, 0, buffer.size)
          if (read < 0) break
          stdoutStream.write(buffer, 0, read)
        }
        while (errorStream.available() > 0) {
          val read = errorStream.read(buffer, 0, buffer.size)
          if (read < 0) break
          stderrStream.write(buffer, 0, read)
        }
        if (channel.isClosed) {
          if (inputStream.available() > 0 || errorStream.available() > 0) continue
          break
        }
        if (System.currentTimeMillis() > deadline) {
          return SshResult.Failure("SSH command timed out after ${COMMAND_TIMEOUT_MS / 1000}s")
        }
        Thread.sleep(40)
      }

      val stdout = stdoutStream.toString(Charsets.UTF_8.name()).trim()
      val stderr = stderrStream.toString(Charsets.UTF_8.name()).trim()
      val exitStatus = channel.exitStatus

      if (isRebootCommand) {
        return SshResult.Success(
          stdout.ifBlank { "Reboot command sent to ${profile.name} (${profile.host})." }
        )
      }
      if (exitStatus != 0 && stderr.isNotBlank()) {
        return SshResult.Failure(stderr)
      }
      val combined =
        when {
          stdout.isNotBlank() && stderr.isNotBlank() -> "$stdout\n$stderr"
          stdout.isNotBlank() -> stdout
          stderr.isNotBlank() -> stderr
          else -> "Command completed (no output)"
        }
      SshResult.Success(combined)
    } finally {
      try {
        channel?.disconnect()
      } catch (_: Throwable) {}
    }
  }

  private fun downloadViaSftp(
    session: Session,
    remoteCandidates: List<String>,
    destinationFile: File,
  ): SshResult {
    var sftp: ChannelSftp? = null
    return try {
      sftp = session.openChannel("sftp") as ChannelSftp
      sftp.connect(CONNECT_TIMEOUT_MS)
      destinationFile.parentFile?.mkdirs()

      var lastError: Throwable? = null
      for (remotePath in remoteCandidates) {
        try {
          FileOutputStream(destinationFile).use { fos ->
            sftp.get(remotePath, fos)
          }
          if (destinationFile.exists() && destinationFile.length() > 0L) {
            return SshResult.Success("Downloaded $remotePath (${destinationFile.length()} bytes)")
          }
        } catch (e: SftpException) {
          lastError = e
        }
      }
      if (destinationFile.exists()) {
        destinationFile.delete()
      }
      SshResult.Failure(
        "SFTP download failed (${lastError?.message ?: "backup file not found on router"})"
      )
    } finally {
      try {
        sftp?.disconnect()
      } catch (_: Throwable) {}
    }
  }

  private fun uploadViaSftp(
    session: Session,
    sourceFile: File,
    remoteCandidates: List<String>,
  ): String {
    var sftp: ChannelSftp? = null
    try {
      sftp = session.openChannel("sftp") as ChannelSftp
      sftp.connect(CONNECT_TIMEOUT_MS)
      var lastError: Throwable? = null
      for (remotePath in remoteCandidates) {
        try {
          FileInputStream(sourceFile).use { fis ->
            sftp.put(fis, remotePath, ChannelSftp.OVERWRITE)
          }
          return remotePath
        } catch (e: SftpException) {
          lastError = e
        }
      }
      throw IllegalStateException("SFTP upload failed: ${lastError?.message ?: "permission denied"}")
    } finally {
      try {
        sftp?.disconnect()
      } catch (_: Throwable) {}
    }
  }

  private fun closeSessionOnlyLocked() {
    try {
      activeSession?.disconnect()
    } catch (_: Throwable) {}
    activeSession = null
    try {
      activeApiClient?.close()
    } catch (_: Throwable) {}
    activeApiClient = null
    try {
      activeTelnetClient?.close()
    } catch (_: Throwable) {}
    activeTelnetClient = null
    activeRestClient = null
  }

  private fun closeSessionLocked() {
    heartbeatJob?.cancel()
    heartbeatJob = null
    closeSessionOnlyLocked()
    activeProfile = null
    expiresAtMs = 0L
    _connectionState.value = SshConnectionState.Idle
  }

  fun release() {
    heartbeatJob?.cancel()
    heartbeatJob = null
    closeSessionOnlyLocked()
    activeProfile = null
    _connectionState.value = SshConnectionState.Idle
  }

  private fun isAuthFailure(e: Throwable): Boolean {
    val msg = e.message.orEmpty()
    return msg.contains("auth fail", ignoreCase = true) ||
      msg.contains("Auth cancel", ignoreCase = true) ||
      msg.contains("invalid user name or password", ignoreCase = true) ||
      msg.contains("HTTP 401", ignoreCase = true)
  }

  private fun formatTransportError(e: Throwable, profile: RouterProfile): String {
    val cause = e.cause ?: e
    val msg = (e.message ?: cause.message ?: "").trim()
    val protoLabel = profile.protocol.shortBadge
    return when {
      cause is UnknownHostException || e is UnknownHostException ->
        "Unknown host: ${profile.host}"
      cause is SocketTimeoutException ||
        e is SocketTimeoutException ||
        msg.contains("timeout", ignoreCase = true) ||
        msg.contains("timed out", ignoreCase = true) ->
        "$protoLabel timed out on ${profile.host}:${profile.port}"
      cause is ConnectException || e is ConnectException ->
        if (msg.contains("refused", ignoreCase = true)) {
          "$protoLabel connection refused on ${profile.host}:${profile.port}"
        } else {
          "Unable to reach ${profile.host}:${profile.port} ($protoLabel)"
        }
      cause is SSLException || e is SSLException ->
        "$protoLabel TLS error on port ${profile.port}: $msg"
      e is JSchException &&
        (msg.contains("Auth fail", ignoreCase = true) ||
          msg.contains("Auth cancel", ignoreCase = true)) ->
        "SSH authentication failed for user '${profile.username}'"
      msg.isNotBlank() -> msg
      else -> "$protoLabel error (${e::class.java.simpleName})"
    }
  }

  companion object {
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val SOCKET_TIMEOUT_MS = 12_000
    private const val COMMAND_TIMEOUT_MS = 15_000L
    private const val HEARTBEAT_INTERVAL_SEC = 15
  }
}
