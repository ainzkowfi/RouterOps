package com.example.ui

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
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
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
  onStop: () -> Unit,
  onClear: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val haptic = LocalHapticFeedback.current

  LazyColumn(
    modifier = modifier.fillMaxSize().imePadding(),
    contentPadding = PaddingValues(Spacing.lg16),
    verticalArrangement = Arrangement.spacedBy(Spacing.xl32),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    item {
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
          SectionHeader(
            icon = Icons.Rounded.NetworkCheck,
            title = "WISP ICMP & Path Diagnostics",
            subtitle = "Runs /system/bin/ping -c 4 and TTL hop-by-hop trace",
          )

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
              Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.size(Spacing.sm6))
              Text("ICMP Ping")
            }
            OutlinedButton(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onRunTraceroute()
              },
              enabled = !state.isRunning && state.targetHost.isNotBlank(),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("run_traceroute_button"),
            ) {
              Icon(Icons.Rounded.Route, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.size(Spacing.sm6))
              Text("Traceroute")
            }
          }

          if (state.isRunning) {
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
                  text = "Running ${state.activeMode ?: "Diagnostics"}...",
                  style = MaterialTheme.typography.bodySmall,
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
    }

    item {
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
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
            Text(
              text = "Live Output Console",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.primary,
            )
            if (state.outputLines.isNotEmpty() && !state.isRunning) {
              TextButton(
                onClick = onClear,
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Icon(Icons.Rounded.ClearAll, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(Spacing.xs3))
                Text("Clear")
              }
            }
          }
          HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
          if (state.outputLines.isEmpty()) {
            Text(
              text = "Select a target and tap ICMP Ping or Traceroute to inspect latency and packet loss.",
              style = MonoTextStyle,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    if (state.outputLines.isNotEmpty()) {
      items(state.outputLines) { line ->
        Text(
          text = line,
          style = MonoTextStyle,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp).padding(horizontal = Spacing.sm6),
        )
      }
    }
  }
}
