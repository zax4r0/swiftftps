package dev.zax4r0.swiftftps.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.zax4r0.swiftftps.ui.theme.AppSpacing
import dev.zax4r0.swiftftps.ui.theme.LocalReducedMotion
import dev.zax4r0.swiftftps.ui.theme.SwiftFtpsThemeTokens

/**
 * Floating tab capsule modeled after my-designs/android.md §8.5.
 * Uses surfaceContainerHigh in dark mode with 4.dp shadow and 3.dp tonal elevation so the
 * capsule separates cleanly from dark/AMOLED backgrounds, and switches to a scrollable row
 * when fontScale >= 1.3f. Caller supplies 2..4 short labels and a valid [selected] index.
 */
@Composable
fun FloatingTabs(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val fontScale = LocalDensity.current.fontScale
    val capsuleColor = if (SwiftFtpsThemeTokens.isDark) colors.surfaceContainerHigh else colors.surface

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = capsuleColor,
        shadowElevation = 4.dp,
        tonalElevation = 3.dp,
    ) {
        if (fontScale >= 1.3f) {
            PrimaryScrollableTabRow(
                selectedTabIndex = selected.coerceIn(labels.indices),
                containerColor = Color.Transparent,
                edgePadding = AppSpacing.InlineGap,
                divider = {},
                modifier = Modifier.padding(AppSpacing.FloatingTabInset).clip(CircleShape),
            ) {
                labels.forEachIndexed { index, title ->
                    val isSelected = index == selected
                    Tab(
                        selected = isSelected,
                        onClick = { if (!isSelected) onSelect(index) },
                        modifier = Modifier.heightIn(min = AppSpacing.TouchTargetMin),
                        selectedContentColor = colors.primary,
                        unselectedContentColor = colors.onSurface,
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = AppSpacing.ItemGap),
                        )
                    }
                }
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(AppSpacing.FloatingTabInset),
            ) {
                val count = labels.size.coerceAtLeast(1)
                val slotWidth = maxWidth / count
                val indicatorX by animateDpAsState(
                    targetValue = slotWidth * selected.coerceIn(0, count - 1),
                    animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "floatingTabIndicatorX",
                )
                Box(modifier = Modifier.matchParentSize().clip(CircleShape)) {
                    Box(
                        modifier = Modifier
                            .offset(x = indicatorX)
                            .width(slotWidth)
                            .fillMaxHeight()
                            .background(colors.primary, CircleShape),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                ) {
                    labels.forEachIndexed { index, title ->
                        val isSelected = index == selected
                        val labelColor by animateColorAsState(
                            targetValue = if (isSelected) colors.onPrimary else colors.onSurface,
                            animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
                            label = "floatingTabLabelColor",
                        )
                        Tab(
                            selected = isSelected,
                            onClick = { if (!isSelected) onSelect(index) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = AppSpacing.TouchTargetMin)
                                .clip(CircleShape),
                            selectedContentColor = labelColor,
                            unselectedContentColor = labelColor,
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                color = labelColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
