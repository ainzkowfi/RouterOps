package com.example.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.model.ChannelAdvisorSummary
import com.example.model.WifiBandFilter
import com.example.model.WifiNetworkScan
import com.example.model.WifiSortOrder
import com.example.ui.components.GroupHeader
import com.example.ui.components.GroupedSectionContainer
import com.example.ui.components.InsetHairlineDivider
import com.example.ui.components.KeyValueRow
import com.example.ui.components.SpecPill
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.Spacing
import com.example.ui.theme.Tier1HeroMonoStyle
import com.example.ui.theme.Tier1HeroTextStyle

@Composable
fun FieldScannerScreen(
  state: ScannerUiState,
  onRefreshLink: (hasPermission: Boolean) -> Unit,
  onScanWifi: (hasPermission: Boolean) -> Unit,
  onBandFilterChange: (WifiBandFilter) -> Unit,
  onSortOrderChange: (WifiSortOrder) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val haptic = LocalHapticFeedback.current

  val requiredPermissions = remember {
    buildList {
      add(Manifest.permission.ACCESS_FINE_LOCATION)
      add(Manifest.permission.ACCESS_COARSE_LOCATION)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(Manifest.permission.NEARBY_WIFI_DEVICES)
      }
    }.toTypedArray()
  }

  var hasPermissions by remember {
    mutableStateOf(checkAllPermissions(context, requiredPermissions))
  }

  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
      hasPermissions = checkAllPermissions(context, requiredPermissions)
      onRefreshLink(hasPermissions)
    }

  LaunchedEffect(Unit) {
    hasPermissions = checkAllPermissions(context, requiredPermissions)
    onRefreshLink(hasPermissions)
  }

  val displayedNetworks =
    remember(state.wifiNetworks, state.bandFilter, state.sortOrder) {
      val filtered =
        when (state.bandFilter) {
          WifiBandFilter.ALL -> state.wifiNetworks
          WifiBandFilter.BAND_24 -> state.wifiNetworks.filter { it.bandLabel == "2.4 GHz" }
          WifiBandFilter.BAND_5 -> state.wifiNetworks.filter { it.bandLabel == "5 GHz" }
        }
      when (state.sortOrder) {
        WifiSortOrder.SIGNAL -> filtered.sortedByDescending { it.levelDbm }
        WifiSortOrder.CHANNEL ->
          filtered.sortedWith(
            compareBy<WifiNetworkScan> { it.channel }.thenByDescending { it.levelDbm }
          )
      }
    }

  LazyColumn(
    modifier = modifier.fillMaxSize().imePadding(),
    contentPadding = PaddingValues(Spacing.lg16),
    verticalArrangement = Arrangement.spacedBy(Spacing.xl32),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    if (!hasPermissions) {
      item {
        GroupedSectionContainer(
          modifier = Modifier.widthIn(max = 600.dp),
          borderColor = MaterialTheme.colorScheme.secondary,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm6),
          ) {
            Icon(
              imageVector = Icons.Rounded.Security,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.secondary,
            )
            Text(
              text = "Wi-Fi & Location Permission Required",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
          Text(
            text =
              "Android requires Location and Nearby Wi-Fi permissions to read connected SSID/BSSID and scan AP channels.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              permissionLauncher.launch(requiredPermissions)
            },
            modifier = Modifier.heightIn(min = 48.dp).testTag("grant_wifi_permission_button"),
          ) {
            Text("Grant Permissions")
          }
        }
      }
    }

    // 1. Current Link Details (Apple Settings-style Key-Value Rows)
    item {
      GroupedSectionContainer(modifier = Modifier.widthIn(max = 600.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          GroupHeader(
            icon = Icons.Rounded.Wifi,
            title = "Current Link Details",
            subtitle = "Local IPv4, Gateway, Wi-Fi RF & Public WAN",
            modifier = Modifier.weight(1f),
          )
          Button(
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              hasPermissions = checkAllPermissions(context, requiredPermissions)
              onRefreshLink(hasPermissions)
            },
            enabled = !state.isLoadingLink,
            modifier = Modifier.heightIn(min = 48.dp).testTag("refresh_link_button"),
          ) {
            if (state.isLoadingLink) {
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

        val info = state.linkInfo
        if (info != null) {
          InsetHairlineDivider()
          KeyValueRow("Local IPv4", info.localIpv4)
          InsetHairlineDivider()
          KeyValueRow("Subnet Mask", info.subnetMask)
          InsetHairlineDivider()
          KeyValueRow("Gateway IP", info.gatewayIp)
          InsetHairlineDivider()
          KeyValueRow("Connected SSID", info.ssid)
          InsetHairlineDivider()
          KeyValueRow("AP BSSID", info.bssid)
          InsetHairlineDivider()
          KeyValueRow(
            "RF Band / Freq",
            "${info.bandLabel} (${info.frequencyMhz ?: "—"} MHz)",
          )
          InsetHairlineDivider()
          KeyValueRow(
            "Link Speed / RSSI",
            "${info.linkSpeedMbps ?: "—"} Mbps · ${info.rssiDbm ?: "—"} dBm",
          )
          InsetHairlineDivider()
          KeyValueRow("Public IP", info.publicIp ?: "Unavailable")
          InsetHairlineDivider()
          KeyValueRow(
            "ISP / Region",
            listOfNotNull(info.ispName, info.locationLabel).joinToString(" · ").ifBlank { "—" },
          )

          if (info.gatewayIp.contains('.')) {
            InsetHairlineDivider()
            OutlinedButton(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("http://${info.gatewayIp}"))
                context.startActivity(intent)
              },
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("open_webfig_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.OpenInBrowser,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.size(Spacing.sm6))
              Text("Open WebFig (http://${info.gatewayIp})")
            }
          }
        }
      }
    }

    // 2. Verbose Wi-Fi Channel & Congestion Analyzer
    item {
      Column(
        modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg16),
      ) {
        GroupedSectionContainer {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            GroupHeader(
              icon = Icons.Rounded.WifiFind,
              title = "Wi-Fi Channel & Congestion",
              subtitle = "2.4 / 5 GHz RF utilization & AP audit",
              modifier = Modifier.weight(1f),
            )
            Button(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                hasPermissions = checkAllPermissions(context, requiredPermissions)
                if (!hasPermissions) {
                  permissionLauncher.launch(requiredPermissions)
                } else {
                  onScanWifi(true)
                }
              },
              enabled = !state.isScanningWifi,
              modifier = Modifier.heightIn(min = 48.dp).testTag("scan_wifi_button"),
            ) {
              if (state.isScanningWifi) {
                CircularProgressIndicator(
                  modifier = Modifier.size(16.dp),
                  strokeWidth = 2.dp,
                  color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.size(Spacing.sm6))
              }
              Text("Scan APs")
            }
          }

          if (state.wifiError != null) {
            InsetHairlineDivider()
            Text(
              text = state.wifiError,
              style = MonoTextStyle,
              color = MaterialTheme.colorScheme.error,
            )
          }

          if (state.wifiNetworks.isNotEmpty()) {
            InsetHairlineDivider()
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(Spacing.md8),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              WifiBandFilter.entries.forEach { filter ->
                FilterChip(
                  selected = state.bandFilter == filter,
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onBandFilterChange(filter)
                  },
                  label = { Text(filter.label) },
                  modifier = Modifier.testTag("band_filter_${filter.name.lowercase()}"),
                )
              }
              WifiSortOrder.entries.forEach { order ->
                FilterChip(
                  selected = state.sortOrder == order,
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSortOrderChange(order)
                  },
                  label = { Text("Sort: ${order.label}") },
                  modifier = Modifier.testTag("wifi_sort_${order.name.lowercase()}"),
                )
              }
            }
          }
        }

        state.channelAdvisor?.let { advisor ->
          CleanChannelAdvisorBanner(advisor = advisor, totalAps = state.wifiNetworks.size)
        }
      }
    }

    if (displayedNetworks.isNotEmpty()) {
      item {
        GroupedSectionContainer(modifier = Modifier.widthIn(max = 600.dp)) {
          Text(
            text = "DETECTED ACCESS POINTS (${displayedNetworks.size})",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          displayedNetworks.forEach { ap ->
            InsetHairlineDivider()
            VerboseWifiApRow(ap = ap)
          }
        }
      }
    }
  }
}

@Composable
private fun CleanChannelAdvisorBanner(
  advisor: ChannelAdvisorSummary,
  totalAps: Int,
) {
  GroupedSectionContainer(
    modifier = Modifier.testTag("recommended_channels_banner"),
    borderColor = MaterialTheme.colorScheme.tertiary,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(Spacing.sm6),
    ) {
      Icon(
        imageVector = Icons.Rounded.CheckCircle,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.tertiary,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = "Cleanest Recommended Channels ($totalAps BSSIDs)",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }

    InsetHairlineDivider()
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(Spacing.lg16),
    ) {
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm6),
      ) {
        Text(
          text = "BEST 2.4 GHZ (1/6/11)",
          style = MonoTextStyle,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = advisor.recommended24Channel?.let { "CH $it" } ?: "—",
          style = Tier1HeroMonoStyle,
          color = MaterialTheme.colorScheme.tertiary,
        )
        SpecPill(
          text = advisor.recommended24Reason,
          contentColor = MaterialTheme.colorScheme.tertiary,
        )
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm6),
      ) {
        Text(
          text = "BEST 5 GHZ",
          style = MonoTextStyle,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = advisor.recommended5Channel?.let { "CH $it" } ?: "—",
          style = Tier1HeroMonoStyle,
          color = MaterialTheme.colorScheme.tertiary,
        )
        SpecPill(
          text = advisor.recommended5Reason,
          contentColor = MaterialTheme.colorScheme.tertiary,
        )
      }
    }

    val activeChannels = advisor.channelMetrics.filter { it.apCount > 0 || it.overlapCount > 0 }
    if (activeChannels.isNotEmpty()) {
      InsetHairlineDivider()
      Text(
        text = "CHANNEL CONGESTION BREAKDOWN",
        style = MonoTextStyle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      activeChannels.forEach { metric ->
        val floorText = metric.floorDbm?.let { "$it dBm peak" } ?: "Clear"
        KeyValueRow(
          label = "${metric.bandLabel} · CH ${metric.channel}",
          value = "${metric.apCount} AP · ${metric.overlapCount} ovlp · $floorText",
        )
      }
    }
  }
}

/**
 * Exact 3-Line Structured Layout per AP:
 * Line 1: Bold white SSID (left) + Tier 1 bold signal strength colored by quality (right)
 * Line 2: Horizontal row (6.dp gap) of #2C2C2E SpecPills [CH X] [Width] [Standard] [Security]
 * Line 3: Left #8E8E93 mono BSSID (Vendor) + Right #8E8E93 mono Freq MHz · cf0/cf1
 */
@Composable
private fun VerboseWifiApRow(ap: WifiNetworkScan) {
  val signalColor =
    when {
      ap.levelDbm >= -65 -> MaterialTheme.colorScheme.tertiary
      ap.levelDbm >= -78 -> MaterialTheme.colorScheme.secondary
      else -> MaterialTheme.colorScheme.error
    }

  val centerFreqDetail =
    when {
      ap.centerFreq1Mhz > 0 -> "${ap.frequencyMhz} MHz · cf0:${ap.centerFreq0Mhz} cf1:${ap.centerFreq1Mhz}"
      ap.centerFreq0Mhz > 0 -> "${ap.frequencyMhz} MHz · cf0:${ap.centerFreq0Mhz}"
      else -> "${ap.frequencyMhz} MHz"
    }

  Column(
    modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.md8),
    verticalArrangement = Arrangement.spacedBy(Spacing.sm6),
  ) {
    // Line 1: Primary SSID + Tier 1 Signal Strength
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = ap.ssid,
        style = Tier1HeroTextStyle,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Spacer(Modifier.size(Spacing.md8))
      Text(
        text = "${ap.levelDbm} dBm",
        style = Tier1HeroMonoStyle,
        color = signalColor,
      )
    }

    // Line 2: Tier 2 Spec Pills (6.dp gap)
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(Spacing.sm6),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      SpecPill(text = "CH ${ap.channel}")
      SpecPill(text = ap.channelWidthLabel)
      SpecPill(text = ap.wifiStandardLabel)
      SpecPill(text = ap.securityLabel)
      SpecPill(text = ap.signalQualityLabel, contentColor = signalColor)
    }

    // Line 3: Tier 3 Verbose RF Detail
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "${ap.bssid} (${ap.vendorHint})",
        style = MonoTextStyle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Spacer(Modifier.size(Spacing.md8))
      Text(
        text = centerFreqDetail,
        style = MonoTextStyle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

private fun checkAllPermissions(context: Context, permissions: Array<String>): Boolean =
  permissions.all { perm ->
    ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
  }
