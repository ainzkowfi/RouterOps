package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.model.ConnectionProtocol
import com.example.model.RouterProfile
import com.example.model.RouterRole
import com.example.ui.components.SpecPill
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.Spacing

@Composable
fun RouterProfileEditorDialog(
  initialProfile: RouterProfile?,
  prefillHost: String? = null,
  prefillName: String? = null,
  onDismiss: () -> Unit,
  onSave: (
    name: String,
    host: String,
    port: Int,
    username: String,
    password: String,
    role: RouterRole,
    protocol: ConnectionProtocol,
  ) -> Unit,
  onDelete: (() -> Unit)? = null,
) {
  val haptic = LocalHapticFeedback.current
  var name by remember(initialProfile, prefillName) {
    mutableStateOf(initialProfile?.name ?: prefillName ?: "")
  }
  var host by remember(initialProfile, prefillHost) {
    mutableStateOf(initialProfile?.host ?: prefillHost ?: "")
  }
  var protocol by remember(initialProfile) {
    mutableStateOf(initialProfile?.protocol ?: ConnectionProtocol.ROUTER_API)
  }
  var portText by remember(initialProfile) {
    mutableStateOf((initialProfile?.port ?: ConnectionProtocol.ROUTER_API.defaultPort).toString())
  }
  var username by remember(initialProfile) {
    mutableStateOf(initialProfile?.username ?: "admin")
  }
  var password by remember(initialProfile) {
    mutableStateOf(initialProfile?.password ?: "")
  }
  var showPassword by remember { mutableStateOf(false) }
  var role by remember(initialProfile) {
    mutableStateOf(initialProfile?.role ?: RouterRole.HOTSPOT_VENDO)
  }

  val defaultPorts = remember { ConnectionProtocol.entries.map { it.defaultPort.toString() }.toSet() }
  val portInt = portText.toIntOrNull()
  val isValid = name.isNotBlank() && host.isNotBlank() && portInt != null && portInt in 1..65535

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = if (initialProfile == null) "Add Router Profile" else "Edit Router Profile",
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Spacing.md8),
      ) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Router Label") },
          placeholder = { Text("e.g. Brgy Uno Vendo 01") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("profile_name_input"),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
        ) {
          OutlinedTextField(
            value = host,
            onValueChange = { host = it },
            label = { Text("Host / IP") },
            placeholder = { Text("192.168.88.1") },
            singleLine = true,
            modifier = Modifier.weight(2f).testTag("profile_host_input"),
          )
          OutlinedTextField(
            value = portText,
            onValueChange = { input -> portText = input.filter { it.isDigit() } },
            label = { Text("Port") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("profile_port_input"),
          )
        }
        OutlinedTextField(
          value = username,
          onValueChange = { username = it },
          label = { Text("Username") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("profile_username_input"),
        )
        OutlinedTextField(
          value = password,
          onValueChange = { password = it },
          label = { Text("Password") },
          singleLine = true,
          visualTransformation =
            if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
          trailingIcon = {
            IconButton(onClick = { showPassword = !showPassword }) {
              Icon(
                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                contentDescription = if (showPassword) "Hide password" else "Show password",
              )
            }
          },
          modifier = Modifier.fillMaxWidth().testTag("profile_password_input"),
        )

        Spacer(Modifier.size(Spacing.xs3))
        Text(
          text = "Connection Protocol",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )

        ConnectionProtocol.entries.forEach { proto ->
          val selected = protocol == proto
          Surface(
            color =
              if (selected) MaterialTheme.colorScheme.surfaceContainerHigh
              else MaterialTheme.colorScheme.surfaceContainer,
            shape = MaterialTheme.shapes.small,
            border =
              BorderStroke(
                1.dp,
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant,
              ),
            modifier =
              Modifier.fillMaxWidth().clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (portText.isBlank() || portText in defaultPorts) {
                  portText = proto.defaultPort.toString()
                }
                protocol = proto
              }.testTag("protocol_option_${proto.name.lowercase()}"),
          ) {
            Row(
              modifier = Modifier.padding(Spacing.md8).heightIn(min = 48.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
            ) {
              RadioButton(
                selected = selected,
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  if (portText.isBlank() || portText in defaultPorts) {
                    portText = proto.defaultPort.toString()
                  }
                  protocol = proto
                },
              )
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs2),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(Spacing.sm6),
                ) {
                  Text(
                    text = proto.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  SpecPill(text = ":${proto.defaultPort}")
                }
                Text(
                  text = proto.subtitle,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        Spacer(Modifier.size(Spacing.xs3))
        Text(
          text = "Router Role (Determines Command Safety)",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )

        RouterRole.entries.forEach { option ->
          val selected = role == option
          Surface(
            color =
              if (selected) MaterialTheme.colorScheme.surfaceContainerHigh
              else MaterialTheme.colorScheme.surfaceContainer,
            shape = MaterialTheme.shapes.small,
            border =
              BorderStroke(
                1.dp,
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant,
              ),
            modifier =
              Modifier.fillMaxWidth().clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                role = option
              },
          ) {
            Row(
              modifier = Modifier.padding(Spacing.md8).heightIn(min = 48.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
            ) {
              RadioButton(
                selected = selected,
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  role = option
                },
              )
              Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs2)) {
                Text(
                  text = option.label,
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text =
                    if (option == RouterRole.HOTSPOT_VENDO) {
                      "Enables voucher, cookie, scheduler, and hotspot/data wipes."
                    } else {
                      "QoS switching, PPPoE control, trunks. Hides destructive wipes."
                    },
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        if (onDelete != null) {
          Spacer(Modifier.size(Spacing.md8))
          OutlinedButton(
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.LongPress)
              onDelete()
            },
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("delete_profile_button"),
          ) {
            Text("Delete Router Profile")
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onSave(name, host, portInt ?: protocol.defaultPort, username, password, role, protocol)
        },
        enabled = isValid,
        modifier = Modifier.testTag("save_profile_button"),
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}

@Composable
fun CommandConfirmDialog(
  title: String,
  description: String,
  command: String,
  isDestructive: Boolean,
  onDismiss: () -> Unit,
  onConfirm: () -> Unit,
) {
  val haptic = LocalHapticFeedback.current
  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Rounded.Warning,
        contentDescription = null,
        tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
      )
    },
    title = { Text(text = title, style = MaterialTheme.typography.titleLarge) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(Spacing.md8)) {
        Text(
          text = description,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = MaterialTheme.shapes.small,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = command,
            style = MonoTextStyle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(Spacing.md8),
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          haptic.performHapticFeedback(
            if (isDestructive) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
          )
          onConfirm()
        },
        colors =
          if (isDestructive) {
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.error,
              contentColor = MaterialTheme.colorScheme.onError,
            )
          } else {
            ButtonDefaults.buttonColors()
          },
        modifier = Modifier.testTag("confirm_ssh_command_button"),
      ) {
        Text(if (isDestructive) "Execute Now" else "Run Command")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}

@Composable
fun RebootDoubleConfirmDialog(
  routerName: String,
  routerHost: String,
  onDismiss: () -> Unit,
  onFinalConfirm: () -> Unit,
) {
  val haptic = LocalHapticFeedback.current
  var step by remember { mutableStateOf(1) }

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Rounded.Warning,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.error,
      )
    },
    title = {
      Text(
        text = if (step == 1) "Reboot Router?" else "Final Confirmation: Reboot",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.error,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(Spacing.md8)) {
        Text(
          text =
            if (step == 1) {
              "You are about to reboot '$routerName' ($routerHost). All active hotspot, PPPoE, and trunk traffic through this router will drop immediately."
            } else {
              "Confirming a second time will immediately send /system reboot over SSH. Proceed only if you are ready for downtime."
            },
          style = MaterialTheme.typography.bodyMedium,
        )
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = MaterialTheme.shapes.small,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "/system reboot",
            style = MonoTextStyle,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(Spacing.md8),
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          haptic.performHapticFeedback(HapticFeedbackType.LongPress)
          if (step == 1) {
            step = 2
          } else {
            onFinalConfirm()
          }
        },
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
          ),
        modifier = Modifier.testTag("confirm_reboot_button"),
      ) {
        Text(if (step == 1) "Continue to Final Step" else "Reboot Router Now")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}

@Composable
fun BackupInspectorDialog(
  inspected: InspectedBackupState,
  onDismiss: () -> Unit,
) {
  val sectionHeaders =
    remember(inspected.contents) {
      inspected.contents
        .lineSequence()
        .map { it.trim() }
        .filter { it.startsWith("/") }
        .distinct()
        .toList()
    }
  var showRawCli by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs2)) {
        Text(text = inspected.backup.fileName, style = MaterialTheme.typography.titleMedium)
        Text(
          text = "${inspected.backup.timestampLabel} • ${inspected.backup.sizeBytes} bytes",
          style = MonoTextStyle,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(Spacing.md8)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md8)) {
          TextButton(
            onClick = { showRawCli = false },
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Text(
              text = "Sections (${sectionHeaders.size})",
              color =
                if (!showRawCli) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          TextButton(
            onClick = { showRawCli = true },
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Text(
              text = "Raw CLI Output",
              color =
                if (showRawCli) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
          border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp),
        ) {
          Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(Spacing.lg16),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs3),
          ) {
            if (!showRawCli && sectionHeaders.isNotEmpty()) {
              sectionHeaders.forEach { header ->
                Text(
                  text = header,
                  style = MonoTextStyle,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
            } else {
              Text(
                text = inspected.contents.ifBlank { "# Empty .rsc script" },
                style = MonoTextStyle,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("Close")
      }
    },
  )
}
