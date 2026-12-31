package dev.zax4r0.swiftftps.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import dev.zax4r0.swiftftps.ui.theme.AppSpacing
import dev.zax4r0.swiftftps.ui.theme.LocalReducedMotion
import dev.zax4r0.swiftftps.ui.theme.SwiftFtpsThemeTokens

/**
 * Uniform 40.dp icon well shared across connected rows (my-designs/android.md §5.2).
 * Morphs from a 14.dp rounded square when inactive to CircleShape when active.
 */
@Composable
fun IconWell(
    icon: ImageVector,
    active: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    activeContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    activeContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    inactiveContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    inactiveContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val reduced = LocalReducedMotion.current
    val corner by animateDpAsState(
        targetValue = if (active && enabled) AppSpacing.IconWellSize / 2 else AppSpacing.IconWellCornerInactive,
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "iconWellCorner",
    )
    val bg by animateColorAsState(
        targetValue = if (active && enabled) activeContainerColor else inactiveContainerColor,
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "iconWellBg",
    )
    val fg by animateColorAsState(
        targetValue = if (active && enabled) activeContentColor else inactiveContentColor,
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "iconWellFg",
    )
    Box(
        modifier = modifier
            .size(AppSpacing.IconWellSize)
            .background(bg, RoundedCornerShape(corner)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(AppSpacing.IconWellGlyph),
            tint = if (enabled) fg else inactiveContentColor.copy(alpha = 0.55f),
        )
    }
}

/**
 * Borderless tonal action row for use inside [ConnectedGroup] (my-designs/android.md §8.2).
 */
@Composable
fun ConnectedRow(
    icon: ImageVector,
    title: String,
    detail: String,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    enabled: Boolean = true,
    active: Boolean = false,
    detailMonospace: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        color = containerColor,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = AppSpacing.RowMinHeight)
                .padding(
                    horizontal = AppSpacing.RowPaddingHorizontal,
                    vertical = AppSpacing.RowPaddingVertical,
                ),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.IconWellCornerInactive),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconWell(icon = icon, active = active, enabled = enabled)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.LabelToValue / 2),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLargeEmphasized,
                    color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = detail,
                    style = if (detailMonospace) SwiftFtpsThemeTokens.text.mono else MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant.copy(alpha = if (enabled) 0.9f else 0.55f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (trailing != null) {
                trailing()
            } else if (enabled) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Connected switch row where the entire surface is one toggleable target
 * and the [IconWell] morphs into a circle when checked (my-designs/android.md §8.7).
 */
@Composable
fun ConnectedSwitchRow(
    icon: ImageVector,
    title: String,
    detail: String,
    checked: Boolean,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = shape,
        color = colors.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = AppSpacing.RowMinHeight)
                .padding(
                    horizontal = AppSpacing.RowPaddingHorizontal,
                    vertical = AppSpacing.RowPaddingVertical,
                ),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.IconWellCornerInactive),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconWell(icon = icon, active = checked, enabled = enabled)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.LabelToValue / 2),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLargeEmphasized,
                    color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant.copy(alpha = if (enabled) 0.9f else 0.55f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
            )
        }
    }
}
