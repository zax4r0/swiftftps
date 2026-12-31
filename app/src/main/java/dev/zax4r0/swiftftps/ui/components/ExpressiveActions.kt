package dev.zax4r0.swiftftps.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.zax4r0.swiftftps.ui.theme.AppSpacing
import dev.zax4r0.swiftftps.ui.theme.LocalReducedMotion

/**
 * Primary action row pairing a 56.dp full-width pill button with an optional 56.dp icon button
 * (my-designs/android.md §8.6). Corners tighten smoothly on press and snap under reduced motion.
 */
@Composable
fun ExpressiveActionFooter(
    primaryLabel: String,
    primaryIcon: ImageVector,
    onPrimaryClick: () -> Unit,
    modifier: Modifier = Modifier,
    primaryEnabled: Boolean = true,
    busyLabel: String? = null,
    secondaryIcon: ImageVector? = null,
    secondaryContentDescription: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current

    val primaryInteraction = remember { MutableInteractionSource() }
    val primaryPressed by primaryInteraction.collectIsPressedAsState()
    val primaryRadius by animateDpAsState(
        targetValue = if (primaryPressed) AppSpacing.IconWellCornerInactive else AppSpacing.PrimaryActionHeight / 2,
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "primaryActionCorner",
    )

    val secondaryInteraction = remember { MutableInteractionSource() }
    val secondaryPressed by secondaryInteraction.collectIsPressedAsState()
    val secondaryRadius by animateDpAsState(
        targetValue = if (secondaryPressed) AppSpacing.PrimaryActionHeight / 2 else 20.dp,
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "secondaryActionCorner",
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.InlineGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busyLabel != null) {
            Surface(
                modifier = Modifier.weight(1f).heightIn(min = AppSpacing.PrimaryActionHeight),
                shape = CircleShape,
                color = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = AppSpacing.HeroPaddingHorizontal, vertical = AppSpacing.ItemGap),
                    contentAlignment = Alignment.Center,
                ) {
                    OperationProgress(busyLabel)
                }
            }
        } else {
            Button(
                onClick = onPrimaryClick,
                enabled = primaryEnabled,
                interactionSource = primaryInteraction,
                shape = RoundedCornerShape(primaryRadius),
                modifier = Modifier.weight(1f).heightIn(min = AppSpacing.PrimaryActionHeight),
                contentPadding = PaddingValues(horizontal = AppSpacing.HeroPaddingHorizontal, vertical = AppSpacing.RowPaddingVertical),
            ) {
                Icon(primaryIcon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(AppSpacing.InlineGap))
                Text(
                    text = primaryLabel,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (secondaryIcon != null && onSecondaryClick != null) {
            Surface(
                onClick = onSecondaryClick,
                interactionSource = secondaryInteraction,
                shape = RoundedCornerShape(secondaryRadius),
                color = colors.secondaryContainer,
                contentColor = colors.onSecondaryContainer,
                modifier = Modifier.size(AppSpacing.PrimaryActionHeight),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = secondaryIcon,
                        contentDescription = secondaryContentDescription,
                        modifier = Modifier.size(AppSpacing.IconWellGlyph),
                    )
                }
            }
        }
    }
}

/** Borderless tonal error callout with an optional recovery action pill. */
@Composable
fun ErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = colors.errorContainer,
        contentColor = colors.onErrorContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(AppSpacing.CardPadding),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.ItemGap),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.InlineGap),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Text(message, style = MaterialTheme.typography.bodyMedium)
            }
            if (actionLabel != null && onAction != null) {
                FilledTonalButton(
                    onClick = onAction,
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = colors.error,
                        contentColor = colors.onError,
                    ),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

/**
 * Indeterminate wavy progress bar paired with a concise label.
 * Falls back to a flat [LinearProgressIndicator] under reduced motion (my-designs/android.md §6).
 */
@Composable
fun OperationProgress(
    label: String,
    modifier: Modifier = Modifier,
) {
    val reduced = LocalReducedMotion.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(AppSpacing.InlineGap),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLargeEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (reduced) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

/** Swatch strip illustrating the active Material 3 color scheme inside the Appearance sheet. */
@Composable
fun MonetPalettePreview(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val swatches = listOf(
        colors.primary,
        colors.primaryContainer,
        colors.secondary,
        colors.secondaryContainer,
        colors.tertiary,
        colors.tertiaryContainer,
    )
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppSpacing.RowPaddingHorizontal, vertical = AppSpacing.RowPaddingVertical),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Active palette",
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = colors.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                swatches.forEach { swatch ->
                    Spacer(Modifier.size(22.dp).background(swatch, CircleShape))
                }
            }
        }
    }
}
