package com.example.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DiagnosticResultRow
import com.example.ui.components.GroupHeader
import com.example.ui.components.GroupedSectionContainer
import com.example.ui.components.InsetHairlineDivider
import com.example.ui.components.RawTerminalBox
import com.example.ui.components.SpecPill
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.Spacing

@Composable
fun DiagnosticsScreen(
  state: DiagnosticsUiState,
  activeRouterHost: String?,
  gatewayHost: String?,
  onHostChange: (String) -> Unit,
  onRunPing: () -> Unit,
  onRunTraceroute: () -> Unit,
  onRunPortScan: () -> Unit,
  onStop: () -> Unit,
  onClear: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val haptic = LocalHapticFeedback.current
  val clipboard = LocalClipboardManager.current
  var showRawLog by remember { mutableStateOf(false) }

  LazyColumn(
    modifier = modifier.fillMaxSize().imePadding(),
    contentPadding = PaddingValues(Spacing.lg16),
    verticalArrangement = Arrangement.spacedBy(Spacing.xl32),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // 1. Input Controls Container (#1C1C1E)
    item {
      GroupedSectionContainer(modifier = Modifier.widthIn(max = 600.dp)) {
        GroupHeader(
          icon = Icons.Rounded.NetworkCheck,
          title = "WISP ICMP & Port Diagnostics",
          subtitle = "Ping · TTL Traceroute · RouterOS TCP Port Scan",
        )
        InsetHairlineDivider()

        OutlinedTextField(
          value = state.targetHost,
          onValueChange = onHostChange,
          label = { Text("Target Hostname or IPv4") },
          placeholder = { Text("1.1.1.1 or 192.168.88.1") },
          textStyle = MonoTextStyle,
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("diagnostics_host_input"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
        ) {
          AssistChip(
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onHostChange("1.1.1.1")
            },
            label = { Text("1.1.1.1") },
          )
          AssistChip(
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onHostChange("8.8.8.8")
            },
            label = { Text("8.8.8.8") },
          )
          if (!activeRouterHost.isNullOrBlank()) {
            AssistChip(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onHostChange(activeRouterHost)
              },
              label = { Text("Router") },
            )
          }
          if (!gatewayHost.isNullOrBlank() && gatewayHost.contains('.')) {
            AssistChip(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onHostChange(gatewayHost)
              },
              label = { Text("Gateway") },
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
        ) {
          Button(
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onRunPing()
            },
            enabled = !state.isRunning && state.targetHost.isNotBlank(),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("run_ping_button"),
          ) {
            Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(Spacing.xs3))
            Text("Ping")
          }
          OutlinedButton(
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onRunTraceroute()
            },
            enabled = !state.isRunning && state.targetHost.isNotBlank(),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("run_traceroute_button"),
          ) {
            Icon(Icons.Rounded.Route, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(Spacing.xs3))
            Text("Trace")
          }
          OutlinedButton(
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onRunPortScan()
            },
            enabled = !state.isRunning && state.targetHost.isNotBlank(),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("run_portscan_button"),
          ) {
            Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(Spacing.xs3))
            Text("Ports")
          }
        }

        if (state.isRunning) {
          InsetHairlineDivider()
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
            ) {
              CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
              Text(
                text = "Running ${state.activeMode?.label ?: "Diagnostics"}...",
                style = MonoTextStyle,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            TextButton(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onStop()
              },
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.size(Spacing.xs3))
              Text("Stop")
            }
          }
        }
      }
    }

    // 2. Results Container (32.dp below input section)
    item {
      GroupedSectionContainer(modifier = Modifier.widthIn(max = 600.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = state.lastRunMode?.let { "${it.label} Results" } ?: "Diagnostic Results",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text =
                if (state.structuredRows.isNotEmpty()) "${state.structuredRows.size} entries"
                else "Ready",
              style = MonoTextStyle,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.outputLines.isNotEmpty()) {
              IconButton(
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  clipboard.setText(AnnotatedString(state.outputLines.joinToString("\n")))
                },
              ) {
                Icon(
                  imageVector = Icons.Rounded.ContentCopy,
                  contentDescription = "Copy raw log",
                  tint = MaterialTheme.colorScheme.primary,
                )
              }
            }
            if (state.outputLines.isNotEmpty() && !state.isRunning) {
              IconButton(onClick = onClear) {
                Icon(
                  imageVector = Icons.Rounded.ClearAll,
                  contentDescription = "Clear results",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        if (state.outputLines.isNotEmpty()) {
          Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md8)) {
            FilterChip(
              selected = !showRawLog,
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                showRawLog = false
              },
              label = { Text("Structured (${state.structuredRows.size})") },
            )
            FilterChip(
              selected = showRawLog,
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                showRawLog = true
              },
              label = { Text("Raw Log") },
            )
          }
        }

        if (state.outputLines.isEmpty() && state.structuredRows.isEmpty()) {
          InsetHairlineDivider()
          Text(
            text = "Run Ping, Traceroute, or Port Scan to inspect latency and open RouterOS/WISP ports.",
            style = MonoTextStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else if (!showRawLog && state.structuredRows.isNotEmpty()) {
          state.structuredRows.forEach { row ->
            InsetHairlineDivider()
            StructuredDiagnosticRowItem(row = row)
          }
        } else {
          RawTerminalBox(text = state.outputLines.joinToString("\n"))
        }
      }
    }
  }
}

@Composable
private fun StructuredDiagnosticRowItem(row: DiagnosticResultRow) {
  val badgeColor =
    when {
      row.isWarning -> MaterialTheme.colorScheme.secondary
      row.isPositive -> MaterialTheme.colorScheme.tertiary
      else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.xs3),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(Spacing.xs2),
    ) {
      Text(
        text = row.title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = row.subtitle,
        style = MonoTextStyle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Spacer(Modifier.size(Spacing.md8))
    SpecPill(
      text = row.badgeText,
      contentColor = badgeColor,
    )
  }
}
