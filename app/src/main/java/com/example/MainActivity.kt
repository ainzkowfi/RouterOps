package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.KeepAliveDuration
import com.example.model.RouterProfile
import com.example.model.SshConnectionState
import com.example.ui.DiagnosticsScreen
import com.example.ui.FieldScannerScreen
import com.example.ui.FleetControlScreen
import com.example.ui.MainTab
import com.example.ui.OnboardingScreen
import com.example.ui.RouterOpsViewModel
import com.example.ui.RouterProfileEditorDialog
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.RouterOpsTheme
import com.example.ui.theme.Spacing

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      RouterOpsTheme(darkTheme = true) {
        RouterOpsApp()
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouterOpsApp(viewModel: RouterOpsViewModel = viewModel()) {
  val hasCompletedOnboarding by viewModel.hasCompletedOnboarding.collectAsStateWithLifecycle()
  val showBriefingOverlay by viewModel.showBriefingOverlay.collectAsStateWithLifecycle()
  val isSoundMuted by viewModel.isSoundMuted.collectAsStateWithLifecycle()
  val keepAliveDuration by viewModel.keepAliveDuration.collectAsStateWithLifecycle()
  val sshConnectionState by viewModel.sshConnectionState.collectAsStateWithLifecycle()
  val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
  val fleetState by viewModel.fleetState.collectAsStateWithLifecycle()
  val scannerState by viewModel.scannerState.collectAsStateWithLifecycle()
  val diagnosticsState by viewModel.diagnosticsState.collectAsStateWithLifecycle()

  val haptic = LocalHapticFeedback.current
  var showRouterMenu by remember { mutableStateOf(false) }
  var showKeepAliveMenu by remember { mutableStateOf(false) }
  var editingProfile by remember { mutableStateOf<RouterProfile?>(null) }
  var showProfileDialog by remember { mutableStateOf(false) }
  var prefillHost by remember { mutableStateOf<String?>(null) }
  var prefillName by remember { mutableStateOf<String?>(null) }

  val showOnboardingScreen = !hasCompletedOnboarding || showBriefingOverlay
  if (showBriefingOverlay && hasCompletedOnboarding) {
    BackHandler { viewModel.closeBriefing() }
  }

  AnimatedContent(
    targetState = showOnboardingScreen,
    transitionSpec = {
      val spec =
        spring<IntOffset>(
          dampingRatio = Spring.DampingRatioNoBouncy,
          stiffness = Spring.StiffnessMediumLow,
        )
      if (targetState) {
        slideInHorizontally(animationSpec = spec) { -it } togetherWith
          slideOutHorizontally(animationSpec = spec) { it }
      } else {
        slideInHorizontally(animationSpec = spec) { it } togetherWith
          slideOutHorizontally(animationSpec = spec) { -it }
      }
    },
    label = "onboarding_main_slide",
  ) { isOnboarding ->
    if (isOnboarding) {
      OnboardingScreen(
        isReopenedFromTopBar = hasCompletedOnboarding,
        onEnterConsole = { viewModel.completeOnboarding() },
        onDismissReopened = { viewModel.closeBriefing() },
      )
    } else {
      Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
          TopAppBar(
            windowInsets = WindowInsets.statusBars,
            colors =
              TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
              ),
            title = {
              Box {
                val activeProfile = fleetState.selectedProfile
                val sshStatusText =
                  when (val conn = sshConnectionState) {
                    is SshConnectionState.Connected -> {
                      val mins = conn.remainingSeconds / 60
                      val secs = conn.remainingSeconds % 60
                      "Connected %02d:%02d".format(mins, secs)
                    }
                    is SshConnectionState.Reconnecting -> "Reconnecting..."
                    is SshConnectionState.Idle -> "Idle"
                  }

                Row(
                  modifier =
                    Modifier.clickable {
                      haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                      showRouterMenu = true
                    }.padding(vertical = Spacing.sm6).testTag("router_selector_button"),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(Spacing.xs3),
                ) {
                  Column {
                    Text(
                      text = activeProfile?.name ?: stringResource(R.string.app_name),
                      style = MaterialTheme.typography.titleMedium,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text =
                        activeProfile?.let { "${it.role.shortBadge} • $sshStatusText" }
                          ?: "Select or add router",
                      style = MonoTextStyle,
                      color =
                        when (sshConnectionState) {
                          is SshConnectionState.Connected -> MaterialTheme.colorScheme.tertiary
                          is SshConnectionState.Reconnecting -> MaterialTheme.colorScheme.secondary
                          is SshConnectionState.Idle -> MaterialTheme.colorScheme.primary
                        },
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = "Select router profile",
                  )
                }

                DropdownMenu(
                  expanded = showRouterMenu,
                  onDismissRequest = { showRouterMenu = false },
                ) {
                  fleetState.profiles.forEach { prof ->
                    DropdownMenuItem(
                      text = {
                        Column {
                          Text(prof.name, style = MaterialTheme.typography.titleSmall)
                          Text(
                            "${prof.host}:${prof.port} (${prof.role.shortBadge})",
                            style = MonoTextStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                          )
                        }
                      },
                      onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.selectRouter(prof.id)
                        showRouterMenu = false
                      },
                    )
                  }
                  if (fleetState.profiles.isNotEmpty()) {
                    HorizontalDivider(thickness = 1.dp)
                  }
                  DropdownMenuItem(
                    text = { Text("Add New Router") },
                    leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    onClick = {
                      showRouterMenu = false
                      editingProfile = null
                      prefillHost = null
                      prefillName = null
                      showProfileDialog = true
                    },
                  )
                  fleetState.selectedProfile?.let { current ->
                    DropdownMenuItem(
                      text = { Text("Edit Current Router") },
                      leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                      onClick = {
                        showRouterMenu = false
                        editingProfile = current
                        prefillHost = null
                        prefillName = null
                        showProfileDialog = true
                      },
                    )
                  }
                }
              }
            },
            actions = {
              Box {
                IconButton(
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showKeepAliveMenu = true
                  },
                  modifier = Modifier.testTag("ssh_keepalive_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = "SSH Keep-Alive Timeout (${keepAliveDuration.label})",
                    tint =
                      when (sshConnectionState) {
                        is SshConnectionState.Connected -> MaterialTheme.colorScheme.tertiary
                        is SshConnectionState.Reconnecting -> MaterialTheme.colorScheme.secondary
                        is SshConnectionState.Idle -> MaterialTheme.colorScheme.onSurfaceVariant
                      },
                  )
                }
                DropdownMenu(
                  expanded = showKeepAliveMenu,
                  onDismissRequest = { showKeepAliveMenu = false },
                ) {
                  KeepAliveDuration.entries.forEach { option ->
                    DropdownMenuItem(
                      text = { Text("Keep-Alive: ${option.label}") },
                      trailingIcon =
                        if (keepAliveDuration == option) {
                          { Icon(Icons.Rounded.Check, contentDescription = null) }
                        } else null,
                      onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.setKeepAliveDuration(option)
                        showKeepAliveMenu = false
                      },
                    )
                  }
                  HorizontalDivider(thickness = 1.dp)
                  DropdownMenuItem(
                    text = {
                      Text(
                        "Disconnect Now",
                        color = MaterialTheme.colorScheme.error,
                      )
                    },
                    leadingIcon = {
                      Icon(
                        Icons.Rounded.LinkOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                      )
                    },
                    enabled = sshConnectionState !is SshConnectionState.Idle,
                    onClick = {
                      haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                      viewModel.disconnectSshNow()
                      showKeepAliveMenu = false
                    },
                  )
                }
              }
              IconButton(
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  editingProfile = null
                  prefillHost = null
                  prefillName = null
                  showProfileDialog = true
                },
                modifier = Modifier.testTag("add_router_topbar_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Add,
                  contentDescription = "Add Router Profile",
                )
              }
              IconButton(
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  viewModel.toggleSoundMuted()
                },
                modifier = Modifier.testTag("sound_toggle_button"),
              ) {
                Icon(
                  imageVector = if (isSoundMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                  contentDescription = stringResource(R.string.sound_toggle_desc),
                  tint =
                    if (isSoundMuted) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.primary,
                )
              }
              IconButton(
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  viewModel.openBriefing()
                },
                modifier = Modifier.testTag("briefing_info_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Info,
                  contentDescription = stringResource(R.string.briefing_button_desc),
                )
              }
            },
          )
        },
        bottomBar = {
          NavigationBar(
            windowInsets = WindowInsets.navigationBars,
            containerColor = MaterialTheme.colorScheme.surface,
          ) {
            MainTab.entries.forEach { tab ->
              val icon =
                when (tab) {
                  MainTab.FLEET -> Icons.Rounded.Router
                  MainTab.SCANNER -> Icons.Rounded.Radar
                  MainTab.DIAGNOSTICS -> Icons.Rounded.NetworkCheck
                }
              NavigationBarItem(
                selected = selectedTab == tab,
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  viewModel.selectTab(tab)
                },
                icon = { Icon(imageVector = icon, contentDescription = tab.title) },
                label = { Text(tab.title) },
                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
              )
            }
          }
        },
      ) { innerPadding ->
        AnimatedContent(
          targetState = selectedTab,
          modifier = Modifier.fillMaxSize().padding(innerPadding),
          transitionSpec = {
            val spec =
              spring<IntOffset>(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
              )
            val forward = targetState.ordinal >= initialState.ordinal
            if (forward) {
              slideInHorizontally(animationSpec = spec) { it } togetherWith
                slideOutHorizontally(animationSpec = spec) { -it }
            } else {
              slideInHorizontally(animationSpec = spec) { -it } togetherWith
                slideOutHorizontally(animationSpec = spec) { it }
            }
          },
          label = "tab_slide",
        ) { tab ->
          when (tab) {
            MainTab.FLEET ->
              FleetControlScreen(
                state = fleetState,
                sshConnectionState = sshConnectionState,
                hotspotActions = viewModel.hotspotVendoActions,
                onAddRouterClick = {
                  editingProfile = null
                  prefillHost = null
                  prefillName = null
                  showProfileDialog = true
                },
                onRefreshHealth = { viewModel.refreshSystemHealth() },
                onRunHotspotAction = { spec ->
                  viewModel.runSshCommand(
                    command = spec.command,
                    label = spec.title,
                    isDestructive = spec.isDestructive,
                  )
                },
                onFetchQos = { viewModel.fetchActiveQosComment() },
                onSwitchQos = { script, label -> viewModel.switchQosProfile(script, label) },
                onFetchPppoe = { viewModel.fetchPppoeClients() },
                onPppoeSearchChange = { viewModel.updatePppoeSearch(it) },
                onKickPppoe = { viewModel.kickPppoeClient(it) },
                onTogglePppoe = { viewModel.togglePppoeSecret(it) },
                onFetchTrunks = { viewModel.fetchTrunkInterfaces() },
                onRunCoreAction = { title, cmd ->
                  viewModel.runSshCommand(command = cmd, label = title, isDestructive = false)
                },
                onBackupNow = { viewModel.backupRouterNow() },
                onInspectBackup = { viewModel.inspectBackup(it) },
                onDismissBackupInspector = { viewModel.closeBackupInspector() },
                onRestoreBackup = { viewModel.restoreBackup(it) },
                onDeleteBackup = { viewModel.deleteLocalBackup(it) },
                onAdHocCommandChange = { viewModel.updateAdHocCommand(it) },
                onRunAdHocCommand = {
                  viewModel.runSshCommand(
                    command = fleetState.adHocCommand,
                    label = "Running ad-hoc SSH...",
                    isDestructive = false,
                  )
                },
                onRebootConfirmed = {
                  viewModel.runSshCommand(
                    command = "/system reboot",
                    label = "Rebooting router...",
                    isDestructive = true,
                    isReboot = true,
                  )
                },
              )
            MainTab.SCANNER ->
              FieldScannerScreen(
                state = scannerState,
                onRefreshLink = { viewModel.refreshLinkInfo(it) },
                onStartMndp = { viewModel.startMndpScan() },
                onStopMndp = { viewModel.stopMndpScan() },
                onSaveMndpToFleet = { device ->
                  editingProfile = null
                  prefillHost = device.ipv4Address
                  prefillName = device.identity
                  showProfileDialog = true
                },
                onScanWifi = { viewModel.scanWifiChannels(it) },
                onBandFilterChange = { viewModel.setWifiBandFilter(it) },
                onSortOrderChange = { viewModel.setWifiSortOrder(it) },
                onScanSubnet = { viewModel.scanLocalSubnet() },
              )
            MainTab.DIAGNOSTICS ->
              DiagnosticsScreen(
                state = diagnosticsState,
                activeRouterHost = fleetState.selectedProfile?.host,
                gatewayHost = scannerState.linkInfo?.gatewayIp,
                onHostChange = { viewModel.updateDiagnosticsHost(it) },
                onRunPing = { viewModel.runPing() },
                onRunTraceroute = { viewModel.runTraceroute() },
                onStop = { viewModel.stopDiagnostics() },
                onClear = { viewModel.clearDiagnosticsOutput() },
              )
          }
        }
      }
    }
  }

  if (showProfileDialog) {
    RouterProfileEditorDialog(
      initialProfile = editingProfile,
      prefillHost = prefillHost,
      prefillName = prefillName,
      onDismiss = { showProfileDialog = false },
      onSave = { name, host, port, username, password, role ->
        viewModel.saveRouterProfile(
          existingId = editingProfile?.id,
          name = name,
          host = host,
          port = port,
          username = username,
          password = password,
          role = role,
        )
        showProfileDialog = false
      },
      onDelete =
        editingProfile?.let { existing ->
          {
            viewModel.deleteRouterProfile(existing.id)
            showProfileDialog = false
          }
        },
    )
  }
}
