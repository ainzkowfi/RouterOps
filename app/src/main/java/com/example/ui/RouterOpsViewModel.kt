package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BackupRepository
import com.example.data.PreferencesRepository
import com.example.feedback.SoundFeedbackManager
import com.example.model.ChannelAdvisorSummary
import com.example.model.ConnectionProtocol
import com.example.model.CurrentLinkInfo
import com.example.model.DiagnosticResultRow
import com.example.model.DiagnosticsMode
import com.example.model.HotspotActionSpec
import com.example.model.KeepAliveDuration
import com.example.model.PppoeClient
import com.example.model.RouterBackupFile
import com.example.model.RouterProfile
import com.example.model.RouterRole
import com.example.model.SshConnectionState
import com.example.model.SystemHealth
import com.example.model.TrunkInterface
import com.example.model.WifiBandFilter
import com.example.model.WifiNetworkScan
import com.example.model.WifiSortOrder
import com.example.network.DiagnosticEvent
import com.example.network.DiagnosticsRunner
import com.example.network.NetworkScannerRepository
import com.example.network.RouterOsParser
import com.example.network.SshResult
import com.example.network.SshSessionManager
import com.example.network.WifiChannelAnalyzer
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MainTab(val title: String) {
  FLEET("Fleet Control"),
  SCANNER("Wi-Fi & Link"),
  DIAGNOSTICS("Diagnostics"),
}

data class InspectedBackupState(
  val backup: RouterBackupFile,
  val contents: String,
)

data class FleetUiState(
  val profiles: List<RouterProfile> = emptyList(),
  val selectedProfileId: String? = null,
  val isExecutingCommand: Boolean = false,
  val isBackingUpOrRestoring: Boolean = false,
  val activeTaskLabel: String? = null,
  val health: SystemHealth? = null,
  val healthError: String? = null,
  val lastCommandText: String? = null,
  val lastCommandOutput: String? = null,
  val lastCommandError: String? = null,
  val activeQosComment: String? = null,
  val pppoeClients: List<PppoeClient> = emptyList(),
  val pppoeStatusMessage: String? = null,
  val pppoeSearchQuery: String = "",
  val trunkInterfaces: List<TrunkInterface> = emptyList(),
  val backups: List<RouterBackupFile> = emptyList(),
  val inspectedBackup: InspectedBackupState? = null,
  val adHocCommand: String = "",
) {
  val selectedProfile: RouterProfile?
    get() = profiles.firstOrNull { it.id == selectedProfileId } ?: profiles.firstOrNull()
}

data class ScannerUiState(
  val linkInfo: CurrentLinkInfo? = null,
  val isLoadingLink: Boolean = false,
  val isScanningWifi: Boolean = false,
  val wifiNetworks: List<WifiNetworkScan> = emptyList(),
  val channelAdvisor: ChannelAdvisorSummary? = null,
  val bandFilter: WifiBandFilter = WifiBandFilter.ALL,
  val sortOrder: WifiSortOrder = WifiSortOrder.SIGNAL,
  val wifiError: String? = null,
)

data class DiagnosticsUiState(
  val targetHost: String = "1.1.1.1",
  val isRunning: Boolean = false,
  val activeMode: DiagnosticsMode? = null,
  val lastRunMode: DiagnosticsMode? = null,
  val structuredRows: List<DiagnosticResultRow> = emptyList(),
  val outputLines: List<String> = emptyList(),
)

class RouterOpsViewModel(application: Application) : AndroidViewModel(application) {

  private val prefsRepo = PreferencesRepository(application)
  private val sshSessionManager =
    SshSessionManager(viewModelScope, prefsRepo.getKeepAliveDuration())
  private val backupRepo = BackupRepository(application, sshSessionManager)
  private val scannerRepo = NetworkScannerRepository(application)

  private val _hasCompletedOnboarding = MutableStateFlow(prefsRepo.hasCompletedOnboarding())
  val hasCompletedOnboarding: StateFlow<Boolean> = _hasCompletedOnboarding.asStateFlow()

  private val _showBriefingOverlay = MutableStateFlow(false)
  val showBriefingOverlay: StateFlow<Boolean> = _showBriefingOverlay.asStateFlow()

  private val _isSoundMuted = MutableStateFlow(prefsRepo.isSoundMuted())
  val isSoundMuted: StateFlow<Boolean> = _isSoundMuted.asStateFlow()

  val soundManager = SoundFeedbackManager(isMutedProvider = { _isSoundMuted.value })

  private val _keepAliveDuration = MutableStateFlow(prefsRepo.getKeepAliveDuration())
  val keepAliveDuration: StateFlow<KeepAliveDuration> = _keepAliveDuration.asStateFlow()

  val sshConnectionState: StateFlow<SshConnectionState> = sshSessionManager.connectionState

  private val _selectedTab = MutableStateFlow(MainTab.FLEET)
  val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

  private val _fleetState = MutableStateFlow(FleetUiState())
  val fleetState: StateFlow<FleetUiState> = _fleetState.asStateFlow()

  private val _scannerState = MutableStateFlow(ScannerUiState())
  val scannerState: StateFlow<ScannerUiState> = _scannerState.asStateFlow()

  private val _diagnosticsState = MutableStateFlow(DiagnosticsUiState())
  val diagnosticsState: StateFlow<DiagnosticsUiState> = _diagnosticsState.asStateFlow()

  private var diagnosticsJob: Job? = null

  val hotspotVendoActions: List<HotspotActionSpec> =
    listOf(
      HotspotActionSpec(
        id = "rm_hotspot_users",
        title = "Remove Hotspot Users",
        description = "Deletes generated voucher/trial users except default-trial.",
        command = """/ip hotspot user remove [find where name!="default-trial"]""",
        isDestructive = true,
      ),
      HotspotActionSpec(
        id = "rm_hotspot_cookies",
        title = "Remove Hotspot Cookies",
        description = "Clears active MAC/session cookies so users re-authenticate.",
        command = "/ip hotspot cookie remove [find]",
        isDestructive = true,
      ),
      HotspotActionSpec(
        id = "rm_schedulers",
        title = "Remove All Schedulers",
        description = "Deletes all /system scheduler scripts on this vendo unit.",
        command = "/system scheduler remove [find]",
        isDestructive = true,
      ),
      HotspotActionSpec(
        id = "clean_hotspot_data",
        title = "Clean Hotspot Data (Keep site-id.txt)",
        description = "Removes hotspot/data files while preserving site-id.txt.",
        command =
          """/file remove [find where name~"^(flash/)?hotspot/data/.+" and !(name~"site-id\\.txt\$")]""",
        isDestructive = true,
      ),
      HotspotActionSpec(
        id = "preview_hotspot_data",
        title = "Preview Hotspot Data Files",
        description = "Read-only listing of files inside hotspot/data/.",
        command = """/file print terse without-paging where name~"^(flash/)?hotspot/data/.+"""",
        isDestructive = false,
      ),
      HotspotActionSpec(
        id = "flush_dns",
        title = "Flush DNS Cache",
        description = "Purges cached DNS entries on the router.",
        command = "/ip dns cache flush",
        isDestructive = true,
      ),
      HotspotActionSpec(
        id = "clear_fw_conn",
        title = "Clear Firewall Connections",
        description = "Drops active conntrack entries in /ip firewall connection.",
        command = "/ip firewall connection remove [find]",
        isDestructive = true,
      ),
    )

  init {
    val savedProfiles = prefsRepo.getRouterProfiles()
    val savedSelectedId =
      prefsRepo.getSelectedRouterId()?.takeIf { id -> savedProfiles.any { it.id == id } }
        ?: savedProfiles.firstOrNull()?.id
    _fleetState.update {
      it.copy(profiles = savedProfiles, selectedProfileId = savedSelectedId)
    }
    refreshBackupHistory()
  }

  fun completeOnboarding() {
    prefsRepo.setCompletedOnboarding(true)
    _hasCompletedOnboarding.value = true
    _showBriefingOverlay.value = false
    soundManager.playSuccessAck()
  }

  fun openBriefing() {
    _showBriefingOverlay.value = true
  }

  fun closeBriefing() {
    _showBriefingOverlay.value = false
  }

  fun toggleSoundMuted() {
    val next = !_isSoundMuted.value
    _isSoundMuted.value = next
    prefsRepo.setSoundMuted(next)
    if (!next) {
      soundManager.playSuccessAck()
    }
  }

  fun setKeepAliveDuration(duration: KeepAliveDuration) {
    _keepAliveDuration.value = duration
    prefsRepo.setKeepAliveDuration(duration)
    sshSessionManager.updateKeepAliveDuration(duration)
    soundManager.playSuccessAck()
  }

  fun disconnectSshNow() {
    viewModelScope.launch {
      sshSessionManager.disconnectNow()
      soundManager.playSuccessAck()
    }
  }

  fun selectTab(tab: MainTab) {
    _selectedTab.value = tab
  }

  fun selectRouter(profileId: String) {
    if (_fleetState.value.selectedProfileId != profileId) {
      viewModelScope.launch { sshSessionManager.disconnectNow() }
    }
    prefsRepo.setSelectedRouterId(profileId)
    _fleetState.update {
      it.copy(
        selectedProfileId = profileId,
        health = null,
        healthError = null,
        lastCommandText = null,
        lastCommandOutput = null,
        lastCommandError = null,
        activeQosComment = null,
        pppoeClients = emptyList(),
        pppoeStatusMessage = null,
        trunkInterfaces = emptyList(),
      )
    }
    refreshBackupHistory()
  }

  fun saveRouterProfile(
    existingId: String?,
    name: String,
    host: String,
    port: Int,
    username: String,
    password: String,
    role: RouterRole,
    protocol: ConnectionProtocol,
  ) {
    val trimmedName = name.trim()
    val trimmedHost = host.trim()
    val trimmedUser = username.trim().ifBlank { "admin" }
    val validPort = port.coerceIn(1, 65535)

    val current = _fleetState.value.profiles
    val updated =
      if (existingId == null) {
        val created =
          RouterProfile(
            id = UUID.randomUUID().toString(),
            name = trimmedName,
            host = trimmedHost,
            port = validPort,
            username = trimmedUser,
            password = password,
            role = role,
            protocol = protocol,
          )
        current + created
      } else {
        current.map {
          if (it.id == existingId) {
            it.copy(
              name = trimmedName,
              host = trimmedHost,
              port = validPort,
              username = trimmedUser,
              password = password,
              role = role,
              protocol = protocol,
            )
          } else {
            it
          }
        }
      }

    val targetSelected =
      if (existingId == null) updated.lastOrNull()?.id else existingId
    viewModelScope.launch { sshSessionManager.disconnectNow() }
    prefsRepo.saveRouterProfiles(updated)
    prefsRepo.setSelectedRouterId(targetSelected)
    _fleetState.update {
      it.copy(
        profiles = updated,
        selectedProfileId = targetSelected,
        health = null,
        healthError = null,
      )
    }
    refreshBackupHistory()
    soundManager.playSuccessAck()
  }

  fun deleteRouterProfile(profileId: String) {
    val updated = _fleetState.value.profiles.filterNot { it.id == profileId }
    val nextSelected =
      if (_fleetState.value.selectedProfileId == profileId) {
        updated.firstOrNull()?.id
      } else {
        _fleetState.value.selectedProfileId
      }
    viewModelScope.launch { sshSessionManager.disconnectNow() }
    prefsRepo.saveRouterProfiles(updated)
    prefsRepo.setSelectedRouterId(nextSelected)
    _fleetState.update {
      it.copy(
        profiles = updated,
        selectedProfileId = nextSelected,
        health = null,
        healthError = null,
        pppoeClients = emptyList(),
        pppoeStatusMessage = null,
        trunkInterfaces = emptyList(),
      )
    }
    refreshBackupHistory()
    soundManager.playSuccessAck()
  }

  fun updateAdHocCommand(text: String) {
    _fleetState.update { it.copy(adHocCommand = text) }
  }

  fun updatePppoeSearch(query: String) {
    _fleetState.update { it.copy(pppoeSearchQuery = query) }
  }

  fun refreshSystemHealth() {
    val profile = _fleetState.value.selectedProfile ?: return
    viewModelScope.launch {
      _fleetState.update {
        it.copy(
          isExecutingCommand = true,
          activeTaskLabel = "Reading /system resource (${profile.protocol.shortBadge})...",
          healthError = null,
        )
      }
      when (val res = sshSessionManager.execute(profile, "/system resource print without-paging")) {
        is SshResult.Success -> {
          val parsed = RouterOsParser.parseSystemResource(res.output)
          _fleetState.update {
            it.copy(
              isExecutingCommand = false,
              activeTaskLabel = null,
              health = parsed,
              healthError = null,
            )
          }
          soundManager.playSuccessAck()
        }
        is SshResult.Failure -> {
          _fleetState.update {
            it.copy(
              isExecutingCommand = false,
              activeTaskLabel = null,
              healthError = res.message,
            )
          }
          soundManager.playErrorAlert()
        }
      }
    }
  }

  fun runSshCommand(
    command: String,
    label: String = command,
    isDestructive: Boolean = false,
    isReboot: Boolean = false,
    onSuccessRefresh: (() -> Unit)? = null,
  ) {
    val profile = _fleetState.value.selectedProfile ?: return
    val cleanCmd = command.trim()
    if (cleanCmd.isEmpty()) return

    if (isDestructive) {
      soundManager.playDestructiveWarning()
    }

    viewModelScope.launch {
      _fleetState.update {
        it.copy(
          isExecutingCommand = true,
          activeTaskLabel = label,
          lastCommandText = cleanCmd,
          lastCommandError = null,
        )
      }
      when (val res = sshSessionManager.execute(profile, cleanCmd, isRebootCommand = isReboot)) {
        is SshResult.Success -> {
          _fleetState.update {
            it.copy(
              isExecutingCommand = false,
              activeTaskLabel = null,
              lastCommandOutput = res.output,
              lastCommandError = null,
            )
          }
          if (!isDestructive) {
            soundManager.playSuccessAck()
          }
          onSuccessRefresh?.invoke()
        }
        is SshResult.Failure -> {
          _fleetState.update {
            it.copy(
              isExecutingCommand = false,
              activeTaskLabel = null,
              lastCommandError = res.message,
            )
          }
          soundManager.playErrorAlert()
        }
      }
    }
  }

  fun fetchActiveQosComment() {
    val profile = _fleetState.value.selectedProfile ?: return
    viewModelScope.launch {
      _fleetState.update {
        it.copy(
          isExecutingCommand = true,
          activeTaskLabel = "Reading q-apply comment...",
          lastCommandError = null,
        )
      }
      val primary =
        sshSessionManager.execute(
          profile,
          """/system script get [find name="q-apply"] comment; :put [/system script get [find name="q-apply"] comment]""",
        )
      val resolved =
        when (primary) {
          is SshResult.Success -> {
            val parsed = RouterOsParser.parseQosComment(primary.output)
            if (parsed == "Not set") {
              when (
                val fb =
                  sshSessionManager.execute(
                    profile,
                    """/system script print terse without-paging where name="q-apply"""",
                  )
              ) {
                is SshResult.Success -> SshResult.Success(RouterOsParser.parseQosComment(fb.output))
                is SshResult.Failure -> fb
              }
            } else {
              SshResult.Success(parsed)
            }
          }
          is SshResult.Failure -> primary
        }
      when (resolved) {
        is SshResult.Success -> {
          _fleetState.update {
            it.copy(
              isExecutingCommand = false,
              activeTaskLabel = null,
              activeQosComment = resolved.output,
              lastCommandText = """/system script get [find name="q-apply"] comment""",
              lastCommandOutput = "Active QoS: ${resolved.output}",
            )
          }
          soundManager.playSuccessAck()
        }
        is SshResult.Failure -> {
          _fleetState.update {
            it.copy(
              isExecutingCommand = false,
              activeTaskLabel = null,
              lastCommandError = resolved.message,
            )
          }
          soundManager.playErrorAlert()
        }
      }
    }
  }

  fun switchQosProfile(scriptName: String, label: String) {
    runSshCommand(
      command = "/system script run $scriptName",
      label = "Applying $label...",
      isDestructive = false,
      onSuccessRefresh = { fetchActiveQosComment() },
    )
  }

  fun fetchPppoeClients() {
    val profile = _fleetState.value.selectedProfile ?: return
    viewModelScope.launch {
      _fleetState.update {
        it.copy(
          isExecutingCommand = true,
          activeTaskLabel = "Fetching PPPoE active & secrets...",
          pppoeStatusMessage = null,
          lastCommandError = null,
        )
      }
      val activeRes =
        sshSessionManager.execute(profile, "/ppp active print terse without-paging")
      val secretRes =
        sshSessionManager.execute(profile, "/ppp secret print terse without-paging")

      if (activeRes is SshResult.Failure && secretRes is SshResult.Failure) {
        _fleetState.update {
          it.copy(
            isExecutingCommand = false,
            activeTaskLabel = null,
            pppoeStatusMessage = activeRes.message,
            lastCommandError = activeRes.message,
          )
        }
        soundManager.playErrorAlert()
        return@launch
      }

      val activeOut = (activeRes as? SshResult.Success)?.output.orEmpty()
      val secretOut = (secretRes as? SshResult.Success)?.output.orEmpty()
      val merged = RouterOsParser.mergePppoeClients(activeOut, secretOut)
      val statusNote =
        when {
          merged.isEmpty() ->
            "0 PPPoE accounts returned. Check raw output below or verify /ppp secret & /ppp active exist on this router."
          else -> null
        }

      _fleetState.update {
        it.copy(
          isExecutingCommand = false,
          activeTaskLabel = null,
          pppoeClients = merged,
          pppoeStatusMessage = statusNote,
          lastCommandText = "/ppp active print terse without-paging & /ppp secret print terse without-paging",
          lastCommandOutput =
            listOf(
              "--- /ppp active ---\n${activeOut.ifBlank { (activeRes as? SshResult.Failure)?.message ?: "Empty" }}",
              "--- /ppp secret ---\n${secretOut.ifBlank { (secretRes as? SshResult.Failure)?.message ?: "Empty" }}",
            ).joinToString("\n"),
        )
      }
      soundManager.playSuccessAck()
    }
  }

  fun kickPppoeClient(client: PppoeClient) {
    val safeName = client.name.replace("\"", "\\\"")
    runSshCommand(
      command = """/ppp active remove [find name="$safeName"]""",
      label = "Kicking ${client.name}...",
      isDestructive = false,
      onSuccessRefresh = { fetchPppoeClients() },
    )
  }

  fun togglePppoeSecret(client: PppoeClient) {
    val safeName = client.name.replace("\"", "\\\"")
    val nextDisabled = if (client.isDisabled) "no" else "yes"
    val cmd =
      if (!client.isDisabled && client.isOnline) {
        """/ppp secret set [find name="$safeName"] disabled=yes; /ppp active remove [find name="$safeName"]"""
      } else {
        """/ppp secret set [find name="$safeName"] disabled=$nextDisabled"""
      }
    runSshCommand(
      command = cmd,
      label = if (client.isDisabled) "Enabling ${client.name}..." else "Disabling ${client.name}...",
      isDestructive = false,
      onSuccessRefresh = { fetchPppoeClients() },
    )
  }

  fun fetchTrunkInterfaces() {
    val profile = _fleetState.value.selectedProfile ?: return
    viewModelScope.launch {
      _fleetState.update {
        it.copy(
          isExecutingCommand = true,
          activeTaskLabel = "Reading ethernet trunks...",
          lastCommandError = null,
        )
      }
      when (
        val res =
          sshSessionManager.execute(profile, "/interface ethernet print terse without-paging")
      ) {
        is SshResult.Success -> {
          val parsed = RouterOsParser.parseTrunkInterfaces(res.output)
          _fleetState.update {
            it.copy(
              isExecutingCommand = false,
              activeTaskLabel = null,
              trunkInterfaces = parsed,
              lastCommandText = "/interface ethernet print terse without-paging",
              lastCommandOutput = res.output,
            )
          }
          soundManager.playSuccessAck()
        }
        is SshResult.Failure -> {
          _fleetState.update {
            it.copy(
              isExecutingCommand = false,
              activeTaskLabel = null,
              lastCommandError = res.message,
            )
          }
          soundManager.playErrorAlert()
        }
      }
    }
  }

  // --- Backup & SFTP Restore ---

  fun refreshBackupHistory() {
    val profile = _fleetState.value.selectedProfile
    if (profile == null) {
      _fleetState.update { it.copy(backups = emptyList()) }
      return
    }
    viewModelScope.launch {
      val list = backupRepo.listBackupsForRouter(profile)
      _fleetState.update { it.copy(backups = list) }
    }
  }

  fun backupRouterNow() {
    val profile = _fleetState.value.selectedProfile ?: return
    viewModelScope.launch {
      _fleetState.update {
        it.copy(
          isExecutingCommand = true,
          isBackingUpOrRestoring = true,
          activeTaskLabel = "Exporting & downloading config-backup.rsc...",
          lastCommandText = "/export file=config-backup (SFTP)",
          lastCommandError = null,
        )
      }
      val res = backupRepo.createBackup(profile)
      res
        .onSuccess { created ->
          val updatedList = backupRepo.listBackupsForRouter(profile)
          _fleetState.update {
            it.copy(
              isExecutingCommand = false,
              isBackingUpOrRestoring = false,
              activeTaskLabel = null,
              backups = updatedList,
              lastCommandOutput =
                "Backup: ${created.fileName}\nSize: ${created.sizeBytes} bytes\nStatus: Router temp file removed",
              lastCommandError = null,
            )
          }
          soundManager.playSuccessAck()
        }
        .onFailure { err ->
          _fleetState.update {
            it.copy(
              isExecutingCommand = false,
              isBackingUpOrRestoring = false,
              activeTaskLabel = null,
              lastCommandError = err.message ?: "Backup failed",
            )
          }
          soundManager.playErrorAlert()
        }
    }
  }

  fun inspectBackup(backup: RouterBackupFile) {
    viewModelScope.launch {
      val res = backupRepo.readBackupContents(backup)
      res
        .onSuccess { text ->
          _fleetState.update {
            it.copy(inspectedBackup = InspectedBackupState(backup = backup, contents = text))
          }
        }
        .onFailure { err ->
          _fleetState.update {
            it.copy(lastCommandError = err.message ?: "Cannot open backup file")
          }
          soundManager.playErrorAlert()
        }
    }
  }

  fun closeBackupInspector() {
    _fleetState.update { it.copy(inspectedBackup = null) }
  }

  fun restoreBackup(backup: RouterBackupFile) {
    val profile = _fleetState.value.selectedProfile ?: return
    soundManager.playDestructiveWarning()
    viewModelScope.launch {
      _fleetState.update {
        it.copy(
          isExecutingCommand = true,
          isBackingUpOrRestoring = true,
          activeTaskLabel = "Uploading ${backup.fileName} & running /import...",
          lastCommandText = "/import file-name=restore-temp.rsc (SFTP)",
          lastCommandError = null,
        )
      }
      val res = backupRepo.restoreBackup(profile, backup)
      res
        .onSuccess { importOut ->
          _fleetState.update {
            it.copy(
              isExecutingCommand = false,
              isBackingUpOrRestoring = false,
              activeTaskLabel = null,
              lastCommandOutput = "Source: ${backup.fileName}\nResult: $importOut",
              lastCommandError = null,
            )
          }
          soundManager.playSuccessAck()
        }
        .onFailure { err ->
          _fleetState.update {
            it.copy(
              isExecutingCommand = false,
              isBackingUpOrRestoring = false,
              activeTaskLabel = null,
              lastCommandError = err.message ?: "Restore failed",
            )
          }
          soundManager.playErrorAlert()
        }
    }
  }

  fun deleteLocalBackup(backup: RouterBackupFile) {
    viewModelScope.launch {
      backupRepo.deleteLocalBackup(backup)
      refreshBackupHistory()
      soundManager.playSuccessAck()
    }
  }

  // --- Tab 2: Wi-Fi & Link ---

  fun refreshLinkInfo(hasPermission: Boolean) {
    viewModelScope.launch {
      _scannerState.update { it.copy(isLoadingLink = true) }
      val info = scannerRepo.getCurrentLinkInfo(hasPermission)
      _scannerState.update { it.copy(isLoadingLink = false, linkInfo = info) }
    }
  }

  fun scanWifiChannels(hasPermission: Boolean) {
    viewModelScope.launch {
      _scannerState.update { it.copy(isScanningWifi = true, wifiError = null) }
      val res = scannerRepo.scanWifiChannels(hasPermission)
      res
        .onSuccess { list ->
          val advisor = WifiChannelAnalyzer.analyzeCongestion(list)
          _scannerState.update {
            it.copy(
              isScanningWifi = false,
              wifiNetworks = list,
              channelAdvisor = advisor,
            )
          }
          soundManager.playSuccessAck()
        }
        .onFailure { e ->
          _scannerState.update {
            it.copy(isScanningWifi = false, wifiError = e.message ?: "Wi-Fi scan error")
          }
          soundManager.playErrorAlert()
        }
    }
  }

  fun setWifiBandFilter(filter: WifiBandFilter) {
    _scannerState.update { it.copy(bandFilter = filter) }
  }

  fun setWifiSortOrder(order: WifiSortOrder) {
    _scannerState.update { it.copy(sortOrder = order) }
  }

  // --- Tab 3: Diagnostics ---

  fun updateDiagnosticsHost(host: String) {
    _diagnosticsState.update { it.copy(targetHost = host) }
  }

  fun runPing() {
    runDiagnosticFlow(DiagnosticsMode.PING) { host -> DiagnosticsRunner.pingHost(host) }
  }

  fun runTraceroute() {
    runDiagnosticFlow(DiagnosticsMode.TRACEROUTE) { host -> DiagnosticsRunner.tracerouteHost(host) }
  }

  fun runPortScan() {
    runDiagnosticFlow(DiagnosticsMode.PORT_SCAN) { host -> DiagnosticsRunner.scanPorts(host) }
  }

  private fun runDiagnosticFlow(
    mode: DiagnosticsMode,
    flowFactory: (String) -> kotlinx.coroutines.flow.Flow<DiagnosticEvent>,
  ) {
    val host = _diagnosticsState.value.targetHost
    diagnosticsJob?.cancel()
    diagnosticsJob =
      viewModelScope.launch {
        _diagnosticsState.update {
          it.copy(
            isRunning = true,
            activeMode = mode,
            lastRunMode = mode,
            structuredRows = emptyList(),
            outputLines = emptyList(),
          )
        }
        flowFactory(host)
          .collect { event ->
            when (event) {
              is DiagnosticEvent.RawLine ->
                _diagnosticsState.update { it.copy(outputLines = it.outputLines + event.line) }
              is DiagnosticEvent.StructuredRow ->
                _diagnosticsState.update {
                  it.copy(structuredRows = it.structuredRows + event.row)
                }
            }
          }
        _diagnosticsState.update { it.copy(isRunning = false, activeMode = null) }
        soundManager.playSuccessAck()
      }
  }

  fun stopDiagnostics() {
    diagnosticsJob?.cancel()
    _diagnosticsState.update { it.copy(isRunning = false, activeMode = null) }
  }

  fun clearDiagnosticsOutput() {
    _diagnosticsState.update {
      it.copy(structuredRows = emptyList(), outputLines = emptyList(), lastRunMode = null)
    }
  }

  override fun onCleared() {
    super.onCleared()
    diagnosticsJob?.cancel()
    sshSessionManager.release()
    soundManager.release()
  }
}
