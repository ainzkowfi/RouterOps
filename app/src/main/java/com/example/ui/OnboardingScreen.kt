package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.GroupedSectionContainer
import com.example.ui.components.InsetHairlineDivider
import com.example.ui.components.SpecPill
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.Spacing
import com.example.ui.theme.Tier1HeroTextStyle

@Composable
fun OnboardingScreen(
  isReopenedFromTopBar: Boolean,
  onEnterConsole: () -> Unit,
  onDismissReopened: () -> Unit,
) {
  val haptic = LocalHapticFeedback.current
  var isAcknowledged by rememberSaveable { mutableStateOf(isReopenedFromTopBar) }

  Scaffold(
    contentWindowInsets = WindowInsets.safeDrawing,
    containerColor = MaterialTheme.colorScheme.background,
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier.fillMaxSize().padding(innerPadding).imePadding(),
      contentPadding = PaddingValues(Spacing.lg16),
      verticalArrangement = Arrangement.spacedBy(Spacing.xl32),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      item {
        Column(
          modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
          verticalArrangement = Arrangement.spacedBy(Spacing.md8),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
          ) {
            Icon(
              imageVector = Icons.Rounded.Shield,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(28.dp),
            )
            Text(
              text = stringResource(R.string.onboarding_title),
              style = MaterialTheme.typography.headlineSmall,
              color = MaterialTheme.colorScheme.onBackground,
            )
          }
          Text(
            text = "WISP & Piso WiFi Field Console for MikroTik RouterOS v6 and v7",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      item {
        Column(
          modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
          verticalArrangement = Arrangement.spacedBy(Spacing.lg16),
        ) {
          BriefingSectionCard(
            icon = Icons.Rounded.Router,
            badge = "MODULES",
            title = "1. Three Operational Modules",
            body =
              "Fleet Control manages hAP lite vendos and CCR1009 core routers over RouterOS API (8728/8729), Telnet (23), REST API (80/443), or SSH (22). Wi-Fi & Link inspects your active link, public WAN IP, and 2.4/5 GHz channel congestion. Diagnostics runs live ICMP Ping, TTL Traceroute, and RouterOS TCP port scans.",
            isWarning = false,
          )

          BriefingSectionCard(
            icon = Icons.Rounded.Warning,
            badge = "CRITICAL",
            title = "2. Router Role Separation",
            body =
              "HOTSPOT_VENDO mode exposes destructive maintenance wipes (/system scheduler remove, /ip hotspot user remove, /file remove). NEVER assign HOTSPOT_VENDO to a Core CCR router running dual-WAN failover scripts, QoS queues, or PPPoE subscriber databases.",
            isWarning = true,
          )

          BriefingSectionCard(
            icon = Icons.Rounded.Lock,
            badge = "DIRECT CLI",
            title = "3. Direct Transport & Local Credentials",
            body =
              "Commands execute immediately over LAN or DDNS via your chosen transport (RouterOS API, Telnet, REST, or SSH) with zero undo buffer. Router profiles and passwords remain stored locally on this device in private app preferences.",
            isWarning = false,
          )
        }
      }

      item {
        Column(
          modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
          verticalArrangement = Arrangement.spacedBy(Spacing.lg16),
        ) {
          InsetHairlineDivider()

          Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier =
              Modifier.fillMaxWidth().clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                isAcknowledged = !isAcknowledged
              },
          ) {
            Row(
              modifier = Modifier.padding(Spacing.lg16).heightIn(min = 48.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
            ) {
              Checkbox(
                checked = isAcknowledged,
                onCheckedChange = { checked ->
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  isAcknowledged = checked
                },
                modifier = Modifier.testTag("onboarding_ack_checkbox"),
              )
              Text(
                text = stringResource(R.string.onboarding_ack_label),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
          ) {
            if (isReopenedFromTopBar) {
              TextButton(
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  onDismissReopened()
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              ) {
                Text("Close")
              }
            }
            Button(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onEnterConsole()
              },
              enabled = isAcknowledged,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.primary,
                  contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
              modifier =
                Modifier.weight(2f)
                  .heightIn(min = 48.dp)
                  .testTag("enter_fleet_console_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Terminal,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.size(Spacing.sm6))
              Text(text = stringResource(R.string.onboarding_enter_button))
            }
          }
        }
      }
    }
  }
}

@Composable
private fun BriefingSectionCard(
  icon: ImageVector,
  badge: String,
  title: String,
  body: String,
  isWarning: Boolean,
) {
  GroupedSectionContainer(
    borderColor =
      if (isWarning) MaterialTheme.colorScheme.error
      else MaterialTheme.colorScheme.outlineVariant,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(Spacing.sm6),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint =
          if (isWarning) MaterialTheme.colorScheme.error
          else MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(20.dp),
      )
      Text(
        text = title,
        style = Tier1HeroTextStyle,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.weight(1f),
      )
      SpecPill(
        text = badge,
        contentColor =
          if (isWarning) MaterialTheme.colorScheme.error
          else MaterialTheme.colorScheme.primary,
      )
    }
    InsetHairlineDivider()
    Text(
      text = body,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (isWarning) {
      Text(
        text = "SAFEGUARD: Role switches in profile settings immediately gate available commands.",
        style = MonoTextStyle,
        color = MaterialTheme.colorScheme.error,
      )
    }
  }
}
