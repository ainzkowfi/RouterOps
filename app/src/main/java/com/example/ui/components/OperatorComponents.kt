package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.KeyValueMonoStyle
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.Spacing
import com.example.ui.theme.Tier2PillStyle

/**
 * Tier 2 Spec & Status Pill:
 * Compact RoundedCornerShape(6.dp) badge (#2C2C2E background, 6.dp horizontal / 2.dp vertical, 11.sp mono).
 */
@Composable
fun SpecPill(
  text: String,
  modifier: Modifier = Modifier,
  backgroundColor: Color = MaterialTheme.colorScheme.surfaceVariant,
  contentColor: Color = MaterialTheme.colorScheme.onSurface,
) {
  Text(
    text = text,
    style = Tier2PillStyle,
    color = contentColor,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier =
      modifier
        .clip(RoundedCornerShape(6.dp))
        .background(backgroundColor)
        .padding(horizontal = Spacing.sm6, vertical = Spacing.xs2),
  )
}

/**
 * Apple Settings-style grouped container (#1C1C1E surface, 16.dp padding).
 */
@Composable
fun GroupedSectionContainer(
  modifier: Modifier = Modifier,
  borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
  content: @Composable ColumnScope.() -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = RoundedCornerShape(8.dp),
    border = BorderStroke(0.5.dp, borderColor),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(Spacing.lg16),
      verticalArrangement = Arrangement.spacedBy(Spacing.md8),
      content = content,
    )
  }
}

@Composable
fun InsetHairlineDivider(
  modifier: Modifier = Modifier,
  color: Color = MaterialTheme.colorScheme.outlineVariant,
) {
  HorizontalDivider(
    thickness = 0.5.dp,
    color = color,
    modifier = modifier,
  )
}

/**
 * Apple Settings-style Key-Value Row:
 * Left: muted #8E8E93 label. Right (via Spacer weight 1f): crisp #FFFFFF tabular monospace value.
 */
@Composable
fun KeyValueRow(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
  valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
  Row(
    modifier = modifier.fillMaxWidth().padding(vertical = Spacing.xs3),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.weight(1f))
    Spacer(Modifier.size(Spacing.md8))
    Text(
      text = value,
      style = KeyValueMonoStyle,
      color = valueColor,
      textAlign = TextAlign.End,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun RawTerminalBox(
  text: String,
  modifier: Modifier = Modifier,
  textColor: Color = MaterialTheme.colorScheme.onSurface,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    shape = RoundedCornerShape(8.dp),
    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = modifier.fillMaxWidth(),
  ) {
    Text(
      text = text,
      style = MonoTextStyle,
      color = textColor,
      modifier = Modifier.padding(Spacing.lg16),
    )
  }
}

@Composable
fun GroupHeader(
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
      style = MonoTextStyle,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
