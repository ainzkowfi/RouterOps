package com.example.data

import android.content.Context
import com.example.model.ConnectionProtocol
import com.example.model.RouterBackupFile
import com.example.model.RouterProfile
import com.example.network.SshResult
import com.example.network.SshSessionManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class BackupRepository(
  private val context: Context,
  private val sshSessionManager: SshSessionManager,
) {
  private val backupsDir: File
    get() = File(context.filesDir, "backups").apply { if (!exists()) mkdirs() }

  fun sanitizeRouterPrefix(routerName: String): String {
    val cleaned = routerName.trim().replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_')
    return cleaned.ifBlank { "router" }
  }

  suspend fun listBackupsForRouter(profile: RouterProfile): List<RouterBackupFile> =
    withContext(Dispatchers.IO) {
      val prefix = sanitizeRouterPrefix(profile.name) + "_"
      val displayFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
      backupsDir
        .listFiles { file ->
          file.isFile && file.name.endsWith(".rsc") && file.name.startsWith(prefix)
        }
        ?.sortedByDescending { it.lastModified() }
        ?.map { file ->
          RouterBackupFile(
            fileName = file.name,
            filePath = file.absolutePath,
            timestampLabel = displayFormat.format(Date(file.lastModified())),
            lastModifiedMs = file.lastModified(),
            sizeBytes = file.length(),
          )
        }
        ?: emptyList()
    }

  suspend fun createBackup(profile: RouterProfile): Result<RouterBackupFile> =
    withContext(Dispatchers.IO) {
      val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
      val prefix = sanitizeRouterPrefix(profile.name)
      val destFile = File(backupsDir, "${prefix}_${timestamp}.rsc")

      when (profile.protocol) {
        ConnectionProtocol.SSH -> {
          val exportRes = sshSessionManager.execute(profile, "/export file=config-backup")
          if (exportRes is SshResult.Failure) {
            return@withContext Result.failure(IllegalStateException(exportRes.message))
          }

          // RouterOS writes the .rsc export asynchronously to flash/disk
          delay(1500L)

          val downloadRes =
            sshSessionManager.downloadFile(
              profile = profile,
              remoteCandidates = listOf("config-backup.rsc", "flash/config-backup.rsc"),
              destinationFile = destFile,
            )

          // Always clean up temporary file from router flash/disk
          sshSessionManager.execute(
            profile,
            """/file remove [find where name~"^(flash/)?config-backup\\.rsc$"]""",
          )

          when (downloadRes) {
            is SshResult.Success -> Result.success(toBackupModel(destFile))
            is SshResult.Failure -> Result.failure(IllegalStateException(downloadRes.message))
          }
        }

        ConnectionProtocol.TELNET -> {
          // Over Telnet, /export prints the full .rsc script directly without touching flash
          val exportRes = sshSessionManager.execute(profile, "/export")
          when (exportRes) {
            is SshResult.Success -> {
              destFile.parentFile?.mkdirs()
              destFile.writeText(exportRes.output, Charsets.UTF_8)
              Result.success(toBackupModel(destFile))
            }
            is SshResult.Failure -> Result.failure(IllegalStateException(exportRes.message))
          }
        }

        ConnectionProtocol.ROUTER_API,
        ConnectionProtocol.ROUTER_API_SSL -> {
          val exportRes = sshSessionManager.execute(profile, "/export file=config-backup")
          if (exportRes is SshResult.Failure) {
            return@withContext Result.failure(IllegalStateException(exportRes.message))
          }
          delay(1500L)
          val readRes =
            sshSessionManager.tryReadBackupViaApi(
              profile = profile,
              remoteCandidates = listOf("config-backup.rsc", "flash/config-backup.rsc"),
            )
          sshSessionManager.execute(
            profile,
            """/file remove [find where name~"^(flash/)?config-backup\\.rsc$"]""",
          )
          when (readRes) {
            is SshResult.Success -> {
              destFile.parentFile?.mkdirs()
              destFile.writeText(readRes.output, Charsets.UTF_8)
              Result.success(toBackupModel(destFile))
            }
            is SshResult.Failure -> Result.failure(IllegalStateException(readRes.message))
          }
        }

        ConnectionProtocol.REST_HTTP,
        ConnectionProtocol.REST_HTTPS -> {
          Result.failure(
            IllegalStateException(
              "Full .rsc config download is not supported over REST API. Use Telnet or SSH for .rsc backups."
            )
          )
        }
      }
    }

  private fun toBackupModel(file: File): RouterBackupFile {
    val displayFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    return RouterBackupFile(
      fileName = file.name,
      filePath = file.absolutePath,
      timestampLabel = displayFormat.format(Date(file.lastModified())),
      lastModifiedMs = file.lastModified(),
      sizeBytes = file.length(),
    )
  }

  suspend fun readBackupContents(backup: RouterBackupFile): Result<String> =
    withContext(Dispatchers.IO) {
      try {
        val file = File(backup.filePath)
        if (!file.exists()) {
          Result.failure(IllegalStateException("Backup file no longer exists on device."))
        } else {
          Result.success(file.readText(Charsets.UTF_8))
        }
      } catch (e: Throwable) {
        Result.failure(IllegalStateException("Unable to read backup: ${e.message}"))
      }
    }

  suspend fun restoreBackup(profile: RouterProfile, backup: RouterBackupFile): Result<String> =
    withContext(Dispatchers.IO) {
      val sourceFile = File(backup.filePath)
      if (!sourceFile.exists()) {
        return@withContext Result.failure(IllegalStateException("Local backup file not found."))
      }

      if (profile.protocol != ConnectionProtocol.SSH) {
        return@withContext Result.failure(
          IllegalStateException(
            "Uploading .rsc restore files requires SSH/SFTP. Switch this profile to SSH or inspect the script to apply commands manually."
          )
        )
      }

      val uploadRes =
        sshSessionManager.uploadFile(
          profile = profile,
          sourceFile = sourceFile,
          remoteCandidates = listOf("restore-temp.rsc", "flash/restore-temp.rsc"),
        )
      val remotePath =
        uploadRes.getOrElse { err ->
          return@withContext Result.failure(err)
        }

      delay(500L)
      val importRes = sshSessionManager.execute(profile, "/import file-name=$remotePath")

      // Clean up temporary restore file from router flash/disk
      sshSessionManager.execute(
        profile,
        """/file remove [find where name~"^(flash/)?restore-temp\\.rsc$"]""",
      )

      when (importRes) {
        is SshResult.Success -> Result.success(importRes.output)
        is SshResult.Failure -> Result.failure(IllegalStateException(importRes.message))
      }
    }

  suspend fun deleteLocalBackup(backup: RouterBackupFile): Boolean =
    withContext(Dispatchers.IO) {
      try {
        File(backup.filePath).delete()
      } catch (_: Throwable) {
        false
      }
    }
}
