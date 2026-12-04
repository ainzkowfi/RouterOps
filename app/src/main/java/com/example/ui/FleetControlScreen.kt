package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwitchAccessShortcut
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.HotspotActionSpec
import com.example.model.PppoeClient
import com.example.model.RouterBackupFile
import com.example.model.RouterProfile
import com.example.model.RouterRole
import com.example.model.SshConnectionState
import com.example.model.TrunkInterface
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.Spacing

private data class PendingConfirmation(
  val title: String,
  val description: String,
  val command: String,
  val isDestructive: Boolean,
  val onConfirm: () -> Unit,
)

@Composable
fun FleetControlScreen(
  state: FleetUiState,
  sshConnectionState: SshConnectionState,
  hotspotActions: List<HotspotActionSpec>,
  onAddRouterClick: () -> Unit,
  onRefreshHealth: () -> Unit,
  onRunHotspotAction: (HotspotActionSpec) -> Unit,
  onFetchQos: () -> Unit,
  onSwitchQos: (script: String, label: String) -> Unit,
  onFetchPppoe: () -> Unit,
  onPppoeSearchChange: (String) -> Unit,
  onKickPppoe: (PppoeClient) -> Unit,
  onTogglePppoe: (PppoeClient) -> Unit,
  onFetchTrunks: () -> Unit,
  onRunCoreAction: (title: String, command: String) -> Unit,
  onBackupNow: () -> Unit,
  onInspectBackup: (RouterBackupFile) -> Unit,
  onDismissBackupInspector: () -> Unit,
  onRestoreBackup: (RouterBackupFile) -> Unit,
  onDeleteBackup: (RouterBackupFile) -> Unit,
  onAdHocCommandChange: (String) -> Unit,
  onRunAdHocCommand: () -> Unit,
  onRebootConfirmed: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val haptic = LocalHapticFeedback.current
  var pendingConfirm by remember { mutableStateOf<PendingConfirmation?>(null) }
  var showRebootDialog by remember { mutableStateOf(false) }

  val profile = state.selectedProfile

  if (profile == null) {
    EmptyFleetView(onAddRouterClick = onAddRouterClick, modifier = modifier)
    return
  }

  val filteredPppoe =
    remember(state.pppoeClients, state.pppoeSearchQuery) {
      val q = state.pppoeSearchQuery.trim()
      if (q.isEmpty()) state.pppoeClients
      else
        state.pppoeClients.filter {
          it.name.contains(q, ignoreCase = true) ||
            it.address.contains(q, ignoreCase = true) ||
            it.callerId.contains(q, ignoreCase = true)
        }
    }

  LazyColumn(
    modifier = modifier.fillMaxSize().imePadding(),
    contentPadding = PaddingValues(Spacing.lg16),
    verticalArrangement = Arrangement.spacedBy(Spacing.xl32),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // 1. Live System Health Header + SSH Session Status
    item {
      SystemHealthSection(
        profile = profile,
        state = state,
        sshConnectionState = sshConnectionState,
        onRefreshHealth = {
          haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onRefreshHealth()
        },
      )
    }

    // 2. Role-Conditional Action Controls
    if (profile.role == RouterRole.HOTSPOT_VENDO) {
      item {
        Column(
          modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
          verticalArrangement = Arrangement.spacedBy(Spacing.lg16),
        ) {
          SectionHeader(
            icon = Icons.Rounded.Router,
            title = "Hotspot Vendo Maintenance (hAP lite)",
            subtitle = "Every action shows exact RouterOS syntax before SSH execution.",
          )
          hotspotActions.forEach { action ->
            val icon =
              when (action.id) {
                "rm_hotspot_users" -> Icons.Rounded.People
                "rm_hotspot_cookies" -> Icons.Rounded.DeleteSweep
                "rm_schedulers" -> Icons.Rounded.Schedule
                "clean_hotspot_data" -> Icons.Rounded.CleaningServices
                "preview_hotspot_data" -> Icons.Rounded.FolderOpen
                "flush_dns" -> Icons.Rounded.Dns
                else -> Icons.Rounded.LinkOff
              }
            HotspotActionButton(
              spec = action,
              icon = icon,
              enabled = !state.isExecutingCommand,
              onClick = {
                haptic.performHapticFeedback(
                  if (action.isDestructive) HapticFeedbackType.LongPress
                  else HapticFeedbackType.TextHandleMove
                )
                pendingConfirm =
                  PendingConfirmation(
                    title = action.title,
                    description = action.description,
                    command = action.command,
                    isDestructive = action.isDestructive,
                    onConfirm = { onRunHotspotAction(action) },
                  )
              },
            )
          }
        }
      }
    } else {
      // CORE_CCR Controls
      item {
        CoreQosSection(
          activeComment = state.activeQosComment,
          isBusy = state.isExecutingCommand,
          onFetchQos = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onFetchQos()
          },
          onSwitchQos = { script, label ->
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onSwitchQos(script, label)
          },
        )
      }

      item {
        CorePppoeHeaderSection(
          totalCount = state.pppoeClients.size,
          onlineCount = state.pppoeClients.count { it.isOnline },
          searchQuery = state.pppoeSearchQuery,
          isBusy = state.isExecutingCommand,
          onFetchPppoe = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onFetchPppoe()
          },
          onSearchChange = onPppoeSearchChange,
        )
      }

      if (filteredPppoe.isNotEmpty()) {
        items(filteredPppoe, key = { it.name }) { client ->
          PppoeClientRow(
            client = client,
            isBusy = state.isExecutingCommand,
            onKickClick = {
              haptic.performHapticFeedback(HapticFeedbackType.LongPress)
              pendingConfirm =
                PendingConfirmation(
                  title = "Kick PPPoE Session",
                  description = "Disconnects active session for '${client.name}' so the CPE reconnects.",
                  command = """/ppp active remove [find name="${client.name}"]""",
                  isDestructive = false,
                  onConfirm = { onKickPppoe(client) },
                )
            },
            onToggleClick = {
              haptic.performHapticFeedback(HapticFeedbackType.LongPress)
              val nextAction = if (client.isDisabled) "Enable" else "Disable"
              val nextDisabled = if (client.isDisabled) "no" else "yes"
              pendingConfirm =
                PendingConfirmation(
                  title = "$nextAction PPPoE Secret",
                  description =
                    if (client.isDisabled) "Re-enables PPPoE login for '${client.name}'."
                    else "Disables '${client.name}' in /ppp secret and drops active session.",
                  command = """/ppp secret set [find name="${client.name}"] disabled=$nextDisabled""",
                  isDestructive = !client.isDisabled,
                  onConfirm = { onTogglePppoe(client) },
                )
            },
          )
        }
      }

      item {
        TrunkInterfaceSection(
          trunks = state.trunkInterfaces,
          isBusy = state.isExecutingCommand,
          onFetchTrunks = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onFetchTrunks()
          },
        )
      }

      item {
        CoreQuickActionsSection(
          isBusy = state.isExecutingCommand,
          onTrigger = { title, desc, cmd, destructive ->
            haptic.performHapticFeedback(
              if (destructive) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
            )
            pendingConfirm =
              PendingConfirmation(
                title = title,
                description = desc,
                command = cmd,
                isDestructive = destructive,
                onConfirm = { onRunCoreAction(title, cmd) },
              )
          },
        )
      }
    }

    // 3. Config Backup & SFTP Restore History (Both Roles)
    item {
      BackupHistorySection(
        backups = state.backups,
        isBusy = state.isExecutingCommand,
        isBackingUpOrRestoring = state.isBackingUpOrRestoring,
        onBackupNow = {
          haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onBackupNow()
        },
        onInspect = { backup ->
          haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onInspectBackup(backup)
        },
        onRestore = { backup ->
          haptic.performHapticFeedback(HapticFeedbackType.LongPress)
          pendingConfirm =
            PendingConfirmation(
              title = "Restore RouterOS Config (.rsc)",
              description =
                "Uploads '${backup.fileName}' via SFTP to restore-temp.rsc, runs /import on '${profile.name}', and deletes the temporary router file.",
              command = "/import file-name=restore-temp.rsc",
              isDestructive = true,
              onConfirm = { onRestoreBackup(backup) },
            )
        },
        onDelete = { backup ->
          haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onDeleteBackup(backup)
        },
      )
    }

    // 4. Command Output Console (when available)
    if (state.lastCommandOutput != null || state.lastCommandError != null) {
      item {
        CommandOutputPanel(
          command = state.lastCommandText,
          output = state.lastCommandOutput,
          error = state.lastCommandError,
        )
      }
    }

    // 5. Universal Footer: Ad-Hoc SSH Command Box + Reboot Danger Zone
    item {
      UniversalFooterSection(
        adHocCommand = state.adHocCommand,
        isBusy = state.isExecutingCommand,
        onAdHocCommandChange = onAdHocCommandChange,
        onRunAdHoc = {
          haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onRunAdHocCommand()
        },
        onRebootClick = {
          haptic.performHapticFeedback(HapticFeedbackType.LongPress)
          showRebootDialog = true
        },
      )
    }
  }

  pendingConfirm?.let { dialog ->
    CommandConfirmDialog(
      title = dialog.title,
      description = dialog.description,
      command = dialog.command,
      isDestructive = dialog.isDestructive,
      onDismiss = { pendingConfirm = null },
      onConfirm = {
        val action = dialog.onConfirm
        pendingConfirm = null
        action()
      },
    )
  }

  state.inspectedBackup?.let { inspected ->
    BackupInspectorDialog(
      inspected = inspected,
      onDismiss = onDismissBackupInspector,
    )
  }

  if (showRebootDialog) {
    RebootDoubleConfirmDialog(
      routerName = profile.name,
      routerHost = profile.host,
      onDismiss = { showRebootDialog = false },
      onFinalConfirm = {
        showRebootDialog = false
        onRebootConfirmed()
      },
    )
  }
}

@Composable
private fun EmptyFleetView(
  onAddRouterClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val haptic = LocalHapticFeedback.current
  Column(
    modifier = modifier.fillMaxSize().padding(Spacing.xl32),
    verticalArrangement = Arrangement.spacedBy(Spacing.lg16, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Icon(
      imageVector = Icons.Rounded.Router,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.primary,
      modifier = Modifier.size(48.dp),
    )
    Text(
      text = "No Router Profiles Saved",
      style = MaterialTheme.typography.titleLarge,
      color = MaterialTheme.colorScheme.onBackground,
    )
    Text(
      text =
        "Add a MikroTik hAP lite vendo (HOTSPOT_VENDO) or CCR1009 core router (CORE_CCR) to manage it via SSH, or discover nearby routers on Layer 2 in Field Scanner.",
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.widthIn(max = 420.dp),
    )
    Button(
      onClick = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onAddRouterClick()
      },
      modifier = Modifier.heightIn(min = 48.dp).testTag("empty_add_router_button"),
    ) {
      Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(Modifier.size(Spacing.sm6))
      Text("Add Router Profile")
    }
  }
}

@Composable
private fun SystemHealthSection(
  profile: RouterProfile,
  state: FleetUiState,
  sshConnectionState: SshConnectionState,
  onRefreshHealth: () -> Unit,
) {
  val (statusLabel, statusColor) =
    when (sshConnectionState) {
      is SshConnectionState.Connected -> {
        val mins = sshConnectionState.remainingSeconds / 60
        val secs = sshConnectionState.remainingSeconds % 60
        "Connected (%02d:%02d)".format(mins, secs) to MaterialTheme.colorScheme.tertiary
      }
      is SshConnectionState.Reconnecting ->
        "Reconnecting..." to MaterialTheme.colorScheme.secondary
      is SshConnectionState.Idle ->
        "Idle" to MaterialTheme.colorScheme.onSurfaceVariant
    }

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = MaterialTheme.shapes.medium,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier =
      Modifier.fillMaxWidth()
        .widthIn(max = 600.dp)
        .animateContentSize(
          animationSpec =
            spring(
              dampingRatio = Spring.DampingRatioNoBouncy,
              stiffness = Spring.StiffnessMediumLow,
            )
        ),
  ) {
    Column(
      modifier = Modifier.padding(Spacing.lg16),
      verticalArrangement = Arrangement.spacedBy(Spacing.md8),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(Spacing.xs2),
        ) {
          Text(
            text = profile.name,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${profile.host}:${profile.port} • ${profile.role.shortBadge}",
            style = MonoTextStyle,
            color =
              if (profile.role == RouterRole.HOTSPOT_VENDO) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.secondary,
          )
          Text(
            text = "SSH Session: $statusLabel",
            style = MonoTextStyle.copy(fontWeight = FontWeight.Medium),
            color = statusColor,
            modifier = Modifier.testTag("ssh_session_status_badge"),
          )
        }
        Button(
          onClick = onRefreshHealth,
          enabled = !state.isExecutingCommand,
          modifier = Modifier.heightIn(min = 48.dp).testTag("refresh_health_button"),
        ) {
          if (state.isExecutingCommand && state.activeTaskLabel?.contains("resource") == true) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
          } else {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
          }
          Spacer(Modifier.size(Spacing.sm6))
          Text("Refresh")
        }
      }

      AnimatedVisibility(visible = state.isExecutingCommand) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
        ) {
          CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          Text(
            text = state.activeTaskLabel ?: "Executing SSH command...",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }

      if (state.healthError != null) {
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = state.healthError,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
          )
          TextButton(
            onClick = onRefreshHealth,
            modifier = Modifier.heightIn(min = 48.dp).testTag("retry_health_button"),
          ) {
            Text("Retry")
          }
        }
      }

      val health = state.health
      if (health != null) {
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(Spacing.lg16),
        ) {
          MetricColumn("Board", health.boardName, Modifier.weight(1f))
          MetricColumn("RouterOS", health.version, Modifier.weight(1f))
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(Spacing.lg16),
        ) {
          MetricColumn("CPU Load", health.cpuLoad, Modifier.weight(1f))
          MetricColumn("Free RAM", "${health.freeMemory} / ${health.totalMemory}", Modifier.weight(1f))
          MetricColumn("Uptime", health.uptime, Modifier.weight(1f))
        }
      } else if (state.healthError == null && !state.isExecutingCommand) {
        Text(
          text = "Tap Refresh to query /system resource print via persistent SSH.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun BackupHistorySection(
  backups: List<RouterBackupFile>,
  isBusy: Boolean,
  isBackingUpOrRestoring: Boolean,
  onBackupNow: () -> Unit,
  onInspect: (RouterBackupFile) -> Unit,
  onRestore: (RouterBackupFile) -> Unit,
  onDelete: (RouterBackupFile) -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = MaterialTheme.shapes.medium,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier =
      Modifier.fillMaxWidth()
        .widthIn(max = 600.dp)
        .animateContentSize(
          animationSpec =
            spring(
              dampingRatio = Spring.DampingRatioNoBouncy,
              stiffness = Spring.StiffnessMediumLow,
            )
        ),
  ) {
    Column(
      modifier = Modifier.padding(Spacing.lg16),
      verticalArrangement = Arrangement.spacedBy(Spacing.md8),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        SectionHeader(
          icon = Icons.Rounded.History,
          title = "Config Backup & Restore",
          subtitle = "Exports .rsc via SFTP and cleans router flash",
          modifier = Modifier.weight(1f),
        )
        Button(
          onClick = onBackupNow,
          enabled = !isBusy,
          modifier = Modifier.heightIn(min = 48.dp).testTag("backup_now_button"),
        ) {
          if (isBackingUpOrRestoring) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
          } else {
            Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
          }
          Spacer(Modifier.size(Spacing.sm6))
          Text("Backup Now")
        }
      }

      if (backups.isEmpty()) {
        Text(
          text = "No local .rsc backups saved for this router yet.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        backups.forEach { backup ->
          HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(Spacing.xs2),
            ) {
              Text(
                text = backup.fileName,
                style = MonoTextStyle.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "${backup.timestampLabel} • ${formatFileSize(backup.sizeBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              IconButton(
                onClick = { onInspect(backup) },
                enabled = !isBusy,
                modifier = Modifier.testTag("inspect_backup_${backup.fileName}"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Visibility,
                  contentDescription = "Inspect ${backup.fileName}",
                  tint = MaterialTheme.colorScheme.primary,
                )
              }
              IconButton(
                onClick = { onRestore(backup) },
                enabled = !isBusy,
                modifier = Modifier.testTag("restore_backup_${backup.fileName}"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.UploadFile,
                  contentDescription = "Restore ${backup.fileName}",
                  tint = MaterialTheme.colorScheme.secondary,
                )
              }
              IconButton(
                onClick = { onDelete(backup) },
                enabled = !isBusy,
                modifier = Modifier.testTag("delete_backup_${backup.fileName}"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Delete,
                  contentDescription = "Delete ${backup.fileName}",
                  tint = MaterialTheme.colorScheme.error,
                )
              }
            }
          }
        }
      }
    }
  }
}

private fun formatFileSize(bytes: Long): String =
  if (bytes >= 1024L) {
    val kb = bytes / 1024.0
    String.format("%.1f KB", kb)
  } else {
    "$bytes B"
  }

@Composable
private fun MetricColumn(label: String, value: String, modifier: Modifier = Modifier) {
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.xs2)) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MonoTextStyle.copy(fontWeight = FontWeight.Medium),
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun HotspotActionButton(
  spec: HotspotActionSpec,
  icon: ImageVector,
  enabled: Boolean,
  onClick: () -> Unit,
) {
  val container =
    if (spec.isDestructive) MaterialTheme.colorScheme.surfaceContainerHigh
    else MaterialTheme.colorScheme.surfaceContainer
  val border =
    if (spec.isDestructive) MaterialTheme.colorScheme.outline
    else MaterialTheme.colorScheme.primary

  OutlinedButton(
    onClick = onClick,
    enabled = enabled,
    border = BorderStroke(1.dp, border),
    colors =
      ButtonDefaults.outlinedButtonColors(
        containerColor = container,
        contentColor =
          if (spec.isDestructive) MaterialTheme.colorScheme.onSurface
          else MaterialTheme.colorScheme.primary,
      ),
    contentPadding = PaddingValues(Spacing.lg16),
    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("hotspot_action_${spec.id}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint =
          if (spec.isDestructive) MaterialTheme.colorScheme.error
          else MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(20.dp),
      )
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs2),
      ) {
        Text(
          text = spec.title,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = spec.command,
          style = MonoTextStyle,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun CoreQosSection(
  activeComment: String?,
  isBusy: Boolean,
  onFetchQos: () -> Unit,
  onSwitchQos: (script: String, label: String) -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = MaterialTheme.shapes.medium,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
  ) {
    Column(
      modifier = Modifier.padding(Spacing.lg16),
      verticalArrangement = Arrangement.spacedBy(Spacing.md8),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        SectionHeader(
          icon = Icons.Rounded.Speed,
          title = "Dual-WAN & QoS Switcher",
          subtitle = "Active q-apply: ${activeComment ?: "Not queried"}",
          modifier = Modifier.weight(1f),
        )
        TextButton(
          onClick = onFetchQos,
          enabled = !isBusy,
          modifier = Modifier.heightIn(min = 48.dp).testTag("fetch_qos_button"),
        ) {
          Text("Check")
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
      ) {
        Button(
          onClick = { onSwitchQos("q-high", "QoS High") },
          enabled = !isBusy,
          modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("qos_high_button"),
        ) {
          Text("QoS High")
        }
        Button(
          onClick = { onSwitchQos("q-mid", "QoS Mid") },
          enabled = !isBusy,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.secondary,
              contentColor = MaterialTheme.colorScheme.onSecondary,
            ),
          modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("qos_mid_button"),
        ) {
          Text("QoS Mid")
        }
        OutlinedButton(
          onClick = { onSwitchQos("q-low", "QoS Low / Starlink") },
          enabled = !isBusy,
          modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("qos_low_button"),
        ) {
          Text("Starlink")
        }
      }
    }
  }
}

@Composable
private fun CorePppoeHeaderSection(
  totalCount: Int,
  onlineCount: Int,
  searchQuery: String,
  isBusy: Boolean,
  onFetchPppoe: () -> Unit,
  onSearchChange: (String) -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
    verticalArrangement = Arrangement.spacedBy(Spacing.md8),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      SectionHeader(
        icon = Icons.Rounded.SwitchAccessShortcut,
        title = "PPPoE Client Manager",
        subtitle =
          if (totalCount == 0) "Fetch /ppp active & secret tables"
          else "$onlineCount online / $totalCount total subscribers",
        modifier = Modifier.weight(1f),
      )
      Button(
        onClick = onFetchPppoe,
        enabled = !isBusy,
        modifier = Modifier.heightIn(min = 48.dp).testTag("fetch_pppoe_button"),
      ) {
        Text("Load PPPoE")
      }
    }
    if (totalCount > 0) {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchChange,
        label = { Text("Filter PPPoE username, IP, or MAC") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("pppoe_search_input"),
      )
    }
  }
}

@Composable
private fun PppoeClientRow(
  client: PppoeClient,
  isBusy: Boolean,
  onKickClick: () -> Unit,
  onToggleClick: () -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = MaterialTheme.shapes.small,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
  ) {
    Column(
      modifier = Modifier.padding(Spacing.lg16),
      verticalArrangement = Arrangement.spacedBy(Spacing.md8),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(Spacing.xs2),
        ) {
          Text(
            text = client.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "${client.address} • ${client.callerId}",
            style = MonoTextStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Text(
          text =
            when {
              client.isDisabled -> "DISABLED"
              client.isOnline -> "ONLINE (${client.uptime})"
              else -> "OFFLINE"
            },
          style = MonoTextStyle.copy(fontWeight = FontWeight.SemiBold),
          color =
            when {
              client.isDisabled -> MaterialTheme.colorScheme.error
              client.isOnline -> MaterialTheme.colorScheme.tertiary
              else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
      ) {
        OutlinedButton(
          onClick = onKickClick,
          enabled = !isBusy && client.isOnline,
          modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        ) {
          Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(Spacing.sm6))
          Text("Kick")
        }
        OutlinedButton(
          onClick = onToggleClick,
          enabled = !isBusy,
          colors =
            ButtonDefaults.outlinedButtonColors(
              contentColor =
                if (client.isDisabled) MaterialTheme.colorScheme.tertiary
                else MaterialTheme.colorScheme.error
            ),
          modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        ) {
          Text(if (client.isDisabled) "Enable Secret" else "Disable Secret")
        }
      }
    }
  }
}

@Composable
private fun TrunkInterfaceSection(
  trunks: List<TrunkInterface>,
  isBusy: Boolean,
  onFetchTrunks: () -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = MaterialTheme.shapes.medium,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier =
      Modifier.fillMaxWidth()
        .widthIn(max = 600.dp)
        .animateContentSize(
          animationSpec =
            spring(
              dampingRatio = Spring.DampingRatioNoBouncy,
              stiffness = Spring.StiffnessMediumLow,
            )
        ),
  ) {
    Column(
      modifier = Modifier.padding(Spacing.lg16),
      verticalArrangement = Arrangement.spacedBy(Spacing.md8),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        SectionHeader(
          icon = Icons.Rounded.Cable,
          title = "Trunk Interface Monitor",
          subtitle = "/interface ethernet print terse",
          modifier = Modifier.weight(1f),
        )
        Button(
          onClick = onFetchTrunks,
          enabled = !isBusy,
          modifier = Modifier.heightIn(min = 48.dp).testTag("fetch_trunks_button"),
        ) {
          Text("Scan Ports")
        }
      }
      if (trunks.isNotEmpty()) {
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        trunks.forEach { iface ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(Spacing.xs2),
            ) {
              Text(
                text =
                  if (iface.comment.isNotBlank()) "${iface.name} (${iface.comment})"
                  else iface.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = iface.macAddress,
                style = MonoTextStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text(
              text =
                when {
                  iface.isDisabled -> "DISABLED"
                  iface.isRunning -> "UP • ${iface.linkRate}"
                  else -> "NO LINK"
                },
              style = MonoTextStyle.copy(fontWeight = FontWeight.SemiBold),
              color =
                when {
                  iface.isDisabled -> MaterialTheme.colorScheme.error
                  iface.isRunning -> MaterialTheme.colorScheme.tertiary
                  else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun CoreQuickActionsSection(
  isBusy: Boolean,
  onTrigger: (title: String, desc: String, cmd: String, destructive: Boolean) -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
    verticalArrangement = Arrangement.spacedBy(Spacing.md8),
  ) {
    SectionHeader(
      icon = Icons.Rounded.Shield,
      title = "Core Quick Actions",
      subtitle = "Maintenance and operations scripts on CCR1009",
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
    ) {
      OutlinedButton(
        onClick = {
          onTrigger(
            "Flush DNS Cache",
            "Clears cached DNS records on the core router.",
            "/ip dns cache flush",
            false,
          )
        },
        enabled = !isBusy,
        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
      ) {
        Icon(Icons.Rounded.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.size(Spacing.sm6))
        Text("Flush DNS")
      }
      OutlinedButton(
        onClick = {
          onTrigger(
            "Clear Firewall Connections",
            "Drops all active conntrack states in /ip firewall connection.",
            "/ip firewall connection remove [find]",
            true,
          )
        },
        enabled = !isBusy,
        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
      ) {
        Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.size(Spacing.sm6))
        Text("Clear Conn")
      }
    }
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
    ) {
      OutlinedButton(
        onClick = {
          onTrigger(
            "Send Telegram Report",
            "Triggers status-telegram script on CCR1009.",
            "/system script run status-telegram",
            false,
          )
        },
        enabled = !isBusy,
        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
      ) {
        Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.size(Spacing.sm6))
        Text("Telegram")
      }
      OutlinedButton(
        onClick = {
          onTrigger(
            "Run Backup",
            "Triggers backup-rotate script on CCR1009.",
            "/system script run backup-rotate",
            false,
          )
        },
        enabled = !isBusy,
        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
      ) {
        Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.size(Spacing.sm6))
        Text("Run Backup")
      }
    }
  }
}

@Composable
private fun CommandOutputPanel(
  command: String?,
  output: String?,
  error: String?,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    shape = MaterialTheme.shapes.medium,
    border =
      BorderStroke(
        1.dp,
        if (error != null) MaterialTheme.colorScheme.error
        else MaterialTheme.colorScheme.outlineVariant,
      ),
    modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
  ) {
    Column(
      modifier = Modifier.padding(Spacing.lg16),
      verticalArrangement = Arrangement.spacedBy(Spacing.md8),
    ) {
      Text(
        text = if (command != null) "$ $command" else "SSH Output",
        style = MonoTextStyle.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.primary,
      )
      HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
      if (error != null) {
        Text(
          text = error,
          style = MonoTextStyle,
          color = MaterialTheme.colorScheme.error,
        )
      }
      if (output != null) {
        Text(
          text = output,
          style = MonoTextStyle,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
    }
  }
}

@Composable
private fun UniversalFooterSection(
  adHocCommand: String,
  isBusy: Boolean,
  onAdHocCommandChange: (String) -> Unit,
  onRunAdHoc: () -> Unit,
  onRebootClick: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
    verticalArrangement = Arrangement.spacedBy(Spacing.lg16),
  ) {
    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
    SectionHeader(
      icon = Icons.Rounded.Terminal,
      title = "Ad-Hoc SSH Command",
      subtitle = "Execute any RouterOS v6/v7 CLI command directly on this router.",
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OutlinedTextField(
        value = adHocCommand,
        onValueChange = onAdHocCommandChange,
        label = { Text("RouterOS Command") },
        placeholder = { Text("/ip address print terse") },
        textStyle = MonoTextStyle,
        singleLine = true,
        modifier = Modifier.weight(1f).testTag("adhoc_command_input"),
      )
      Button(
        onClick = onRunAdHoc,
        enabled = !isBusy && adHocCommand.isNotBlank(),
        modifier = Modifier.heightIn(min = 48.dp).testTag("adhoc_run_button"),
      ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(Spacing.sm6))
        Text("Run")
      }
    }

    Spacer(Modifier.size(Spacing.md8))
    Button(
      onClick = onRebootClick,
      enabled = !isBusy,
      colors =
        ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.errorContainer,
          contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
      modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("reboot_router_button"),
    ) {
      Icon(
        imageVector = Icons.Rounded.PowerSettingsNew,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
      )
      Spacer(Modifier.size(Spacing.sm6))
      Text("Reboot Router (/system reboot)")
    }
  }
}

@Composable
fun SectionHeader(
  icon: ImageVector,
  title: String,
  subtitle: String,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.xs2)) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(Spacing.sm6),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
    Text(
      text = subtitle,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
