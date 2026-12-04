package com.example.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.model.ChannelAdvisorSummary
import com.example.model.MndpDevice
import com.example.model.WifiBandFilter
import com.example.model.WifiNetworkScan
import com.example.model.WifiSortOrder
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.Spacing

@Composable
fun FieldScannerScreen(
  state: ScannerUiState,
  onRefreshLink: (hasPermission: Boolean) -> Unit,
  onStartMndp: () -> Unit,
  onStopMndp: () -> Unit,
  onSaveMndpToFleet: (MndpDevice) -> Unit,
  onScanWifi: (hasPermission: Boolean) -> Unit,
  onBandFilterChange: (WifiBandFilter) -> Unit,
  onSortOrderChange: (WifiSortOrder) -> Unit,
  onScanSubnet: () -> Unit,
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
          filtered.sortedWith(compareBy<WifiNetworkScan> { it.channel }.thenByDescending { it.levelDbm })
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
        Surface(
          color = MaterialTheme.colorScheme.secondaryContainer,
          shape = MaterialTheme.shapes.medium,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
          modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
        ) {
          Column(
            modifier = Modifier.padding(Spacing.lg16),
            verticalArrangement = Arrangement.spacedBy(Spacing.md8),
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
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
            Text(
              text =
                "Android requires Location and Nearby Wi-Fi permissions to read connected SSID/BSSID and scan AP channels.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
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
    }

    // 1. Current Link Details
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
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            SectionHeader(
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
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            LinkKeyValueRow("Local IPv4", info.localIpv4)
            LinkKeyValueRow("Subnet Mask", info.subnetMask)
            LinkKeyValueRow("Gateway IP", info.gatewayIp)
            LinkKeyValueRow("SSID / BSSID", "${info.ssid} (${info.bssid})")
            LinkKeyValueRow(
              "RF / Speed / RSSI",
              "${info.bandLabel} (${info.frequencyMhz ?: "—"} MHz) • ${info.linkSpeedMbps ?: "—"} Mbps • ${info.rssiDbm ?: "—"} dBm",
            )
            LinkKeyValueRow("Public IP", info.publicIp ?: "Unavailable")
            LinkKeyValueRow(
              "ISP / Region",
              listOfNotNull(info.ispName, info.locationLabel).joinToString(" • ").ifBlank { "—" },
            )

            if (info.gatewayIp.contains('.')) {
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
    }

    // 2. MikroTik Neighbor Discovery (MNDP UDP 5678)
    item {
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
              icon = Icons.Rounded.Radar,
              title = "MikroTik MNDP (UDP 5678)",
              subtitle = "Discovers Layer-2 MikroTik routers across subnets",
              modifier = Modifier.weight(1f),
            )
            Button(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (state.isScanningMndp) onStopMndp() else onStartMndp()
              },
              modifier = Modifier.heightIn(min = 48.dp).testTag("mndp_scan_button"),
            ) {
              if (state.isScanningMndp) {
                CircularProgressIndicator(
                  modifier = Modifier.size(16.dp),
                  strokeWidth = 2.dp,
                  color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.size(Spacing.sm6))
                Text("Stop")
              } else {
                Text("Listen")
              }
            }
          }

          if (state.mndpError != null) {
            Text(
              text = state.mndpError,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.error,
            )
          }

          if (state.mndpDevices.isEmpty() && !state.isScanningMndp && state.mndpError == null) {
            Text(
              text = "Tap Listen to capture MikroTik MNDP broadcasts on UDP port 5678.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          state.mndpDevices.forEach { dev ->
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
                  text = "${dev.identity} (${dev.boardName})",
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = "${dev.ipv4Address} • ${dev.macAddress}",
                  style = MonoTextStyle,
                  color = MaterialTheme.colorScheme.primary,
                )
                Text(
                  text = "ROS ${dev.version} • iface: ${dev.interfaceName}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              OutlinedButton(
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  onSaveMndpToFleet(dev)
                },
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(Spacing.xs3))
                Text("Save")
              }
            }
          }
        }
      }
    }

    // 3. Verbose Wi-Fi Channel & Congestion Analyzer
    item {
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
            icon = Icons.Rounded.WifiFind,
            title = "Wi-Fi Channel & Congestion Analyzer",
            subtitle = "2.4/5 GHz advisor, OUI vendor, width & standard",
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
          Text(
            text = state.wifiError,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }

        state.channelAdvisor?.let { advisor ->
          ChannelAdvisorBanner(advisor = advisor, totalAps = state.wifiNetworks.size)
        }

        if (state.wifiNetworks.isNotEmpty()) {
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
    }

    if (displayedNetworks.isNotEmpty()) {
      items(displayedNetworks, key = { "${it.bssid}_${it.frequencyMhz}" }) { ap ->
        VerboseWifiApRow(ap = ap)
      }
    }

    // 4. Subnet / CPE Discovery Scanner
    item {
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
            icon = Icons.Rounded.Lan,
            title = "Subnet / CPE Discovery (/24)",
            subtitle = "Async sweep of local /24 hosts and CPE ports",
            modifier = Modifier.weight(1f),
          )
          Button(
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onScanSubnet()
            },
            enabled = !state.isScanningSubnet,
            modifier = Modifier.heightIn(min = 48.dp).testTag("scan_subnet_button"),
          ) {
            if (state.isScanningSubnet) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
              Spacer(Modifier.size(Spacing.sm6))
            }
            Text("Sweep /24")
          }
        }

        if (state.subnetError != null) {
          Text(
            text = state.subnetError,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
      }
    }

    if (state.subnetHosts.isNotEmpty()) {
      items(state.subnetHosts, key = { it.ipAddress }) { host ->
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainer,
          shape = MaterialTheme.shapes.small,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
        ) {
          Row(
            modifier = Modifier.padding(Spacing.lg16),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(Spacing.xs2),
            ) {
              Text(
                text = host.ipAddress,
                style = MonoTextStyle.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
              )
              if (!host.hostname.isNullOrBlank()) {
                Text(
                  text = host.hostname,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Text(
              text = "${host.rttMs ?: "—"} ms",
              style = MonoTextStyle,
              color = MaterialTheme.colorScheme.tertiary,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ChannelAdvisorBanner(
  advisor: ChannelAdvisorSummary,
  totalAps: Int,
) {
  Surface(
    color = MaterialTheme.colorScheme.tertiaryContainer,
    shape = MaterialTheme.shapes.medium,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
    modifier = Modifier.fillMaxWidth().testTag("recommended_channels_banner"),
  ) {
    Column(
      modifier = Modifier.padding(Spacing.lg16),
      verticalArrangement = Arrangement.spacedBy(Spacing.md8),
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
          text = "Recommended Cleanest Channels ($totalAps BSSIDs)",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
      }
      Text(
        text = "2.4 GHz Best (1/6/11): ${advisor.recommended24Reason}",
        style = MonoTextStyle,
        color = MaterialTheme.colorScheme.onTertiaryContainer,
      )
      Text(
        text = "5 GHz Best: ${advisor.recommended5Reason}",
        style = MonoTextStyle,
        color = MaterialTheme.colorScheme.onTertiaryContainer,
      )

      val activeChannels = advisor.channelMetrics.filter { it.apCount > 0 || it.overlapCount > 0 }
      if (activeChannels.isNotEmpty()) {
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.tertiary)
        Text(
          text = "Channel Utilization Breakdown:",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
        Text(
          text =
            activeChannels.joinToString("\n") { m ->
              "${m.bandLabel} Ch ${m.channel}: ${m.apCount} AP, ${m.overlapCount} overlap (score ${m.utilizationScore})"
            },
          style = MonoTextStyle,
          color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
      }
    }
  }
}

@Composable
private fun VerboseWifiApRow(ap: WifiNetworkScan) {
  val qualityColor =
    when {
      ap.levelDbm >= -60 -> MaterialTheme.colorScheme.tertiary
      ap.levelDbm >= -75 -> MaterialTheme.colorScheme.secondary
      else -> MaterialTheme.colorScheme.error
    }

  val centerFreqText =
    if (ap.centerFreq1Mhz > 0) "${ap.centerFreq0Mhz}/${ap.centerFreq1Mhz} MHz"
    else if (ap.centerFreq0Mhz > 0) "${ap.centerFreq0Mhz} MHz"
    else "${ap.frequencyMhz} MHz"

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = MaterialTheme.shapes.small,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
  ) {
    Column(
      modifier = Modifier.padding(Spacing.lg16),
      verticalArrangement = Arrangement.spacedBy(Spacing.xs3),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = ap.ssid,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f),
        )
        Text(
          text = "${ap.levelDbm} dBm • ${ap.signalQualityLabel}",
          style = MonoTextStyle.copy(fontWeight = FontWeight.SemiBold),
          color = qualityColor,
        )
      }
      Text(
        text = "${ap.bssid} • ${ap.vendorHint}",
        style = MonoTextStyle,
        color = MaterialTheme.colorScheme.primary,
      )
      Text(
        text =
          "${ap.bandLabel} Ch ${ap.channel} (${ap.frequencyMhz} MHz) • Width: ${ap.channelWidthLabel} • Center: $centerFreqText",
        style = MonoTextStyle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = "${ap.wifiStandardLabel} • Security: ${ap.securityLabel}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

@Composable
private fun LinkKeyValueRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.Top,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.weight(0.38f),
    )
    Text(
      text = value,
      style = MonoTextStyle,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.weight(0.62f),
    )
  }
}

private fun checkAllPermissions(context: Context, permissions: Array<String>): Boolean =
  permissions.all { perm ->
    ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
  }
