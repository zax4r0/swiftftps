package dev.zax4r0.swiftftps.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import dev.zax4r0.swiftftps.ui.theme.AppSpacing
import dev.zax4r0.swiftftps.ui.theme.LocalReducedMotion
import dev.zax4r0.swiftftps.ui.theme.PolygonShape
import dev.zax4r0.swiftftps.ui.theme.SwiftFtpsThemeTokens

/** Visual tone variants for [ExpressiveLandscapeHero]. */
enum class HeroVariant { Share, Devices, Settings }

/**
 * Header block pairing [ExpressiveLandscapeHero] with an overlapping [FloatingTabs] capsule
 * (my-designs/android.md §8.5). Drops negative overlap at fontScale >= 1.3f so labels never clip.
 */
@Composable
fun HeroWithFloatingTabs(
    tabs: List<String>,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    heroVariant: HeroVariant,
    label: String,
    metric: String,
    detail: String,
    badgeIcon: ImageVector,
    active: Boolean,
    badgeShape: RoundedPolygon,
    modifier: Modifier = Modifier,
    unit: String = "",
    detailMonospace: Boolean = false,
    badgeAnimKey: Any = selectedTab,
) {
    val fontScale = LocalDensity.current.fontScale
    if (fontScale >= 1.3f) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.ItemGap),
        ) {
            ExpressiveLandscapeHero(
                variant = heroVariant,
                label = label,
                metric = metric,
                unit = unit,
                detail = detail,
                detailMonospace = detailMonospace,
                badgeIcon = badgeIcon,
                active = active,
                badgeShape = badgeShape,
                badgeAnimKey = badgeAnimKey,
                reserveTabOverlap = false,
            )
            FloatingTabs(
                labels = tabs,
                selected = selectedTab,
                onSelect = onSelectTab,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else {
        Box(modifier = modifier.fillMaxWidth()) {
            // Reserve 28dp in layout so the overlapping capsule never crowds the next section.
            ExpressiveLandscapeHero(
                variant = heroVariant,
                label = label,
                metric = metric,
                unit = unit,
                detail = detail,
                detailMonospace = detailMonospace,
                badgeIcon = badgeIcon,
                active = active,
                badgeShape = badgeShape,
                badgeAnimKey = badgeAnimKey,
                reserveTabOverlap = true,
                modifier = Modifier.padding(bottom = AppSpacing.FloatingTabOverlap),
            )
            FloatingTabs(
                labels = tabs,
                selected = selectedTab,
                onSelect = onSelectTab,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(0.92f),
            )
        }
    }
}

/**
 * Borderless tonal hero card with decorative hills and a theme-derived scalloped badge
 * (my-designs/android.md §8.5). Keep [detail] short so it fits cleanly on one line above tabs.
 */
@Composable
fun ExpressiveLandscapeHero(
    variant: HeroVariant,
    label: String,
    metric: String,
    detail: String,
    badgeIcon: ImageVector,
    active: Boolean,
    badgeShape: RoundedPolygon,
    modifier: Modifier = Modifier,
    unit: String = "",
    detailMonospace: Boolean = false,
    badgeAnimKey: Any = variant,
    reserveTabOverlap: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val motionSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

    val skyColor by animateColorAsState(
        targetValue = when {
            active -> colors.primaryContainer
            variant == HeroVariant.Settings -> colors.secondaryContainer
            else -> colors.surfaceContainerHighest
        },
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "heroSky",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            active -> colors.onPrimaryContainer
            variant == HeroVariant.Settings -> colors.onSecondaryContainer
            else -> colors.onSurface
        },
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "heroContent",
    )
    val badgeContainer by animateColorAsState(
        targetValue = if (active) colors.tertiaryContainer else colors.surfaceContainerLowest,
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "heroBadgeContainer",
    )
    val badgeContent by animateColorAsState(
        targetValue = if (active) colors.onTertiaryContainer else colors.primary,
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "heroBadgeContent",
    )

    val badgeScale = remember { Animatable(if (reduced) 1f else 0.82f) }
    val badgeRotation = remember { Animatable(if (reduced) 0f else -16f) }
    LaunchedEffect(badgeAnimKey, reduced) {
        if (reduced) {
            badgeScale.snapTo(1f)
            badgeRotation.snapTo(0f)
        } else {
            badgeScale.snapTo(0.84f)
            badgeScale.animateTo(1f, motionSpec)
        }
    }
    LaunchedEffect(badgeAnimKey, reduced) {
        if (!reduced) {
            badgeRotation.snapTo(-16f)
            badgeRotation.animateTo(0f, motionSpec)
        }
    }

    val polygonShape = remember(badgeShape) { PolygonShape(badgeShape) }
    val hideSideBadge = LocalDensity.current.fontScale >= 1.3f

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(30.dp),
        color = skyColor,
        contentColor = contentColor,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (reserveTabOverlap) 216.dp else 168.dp),
        ) {
            HeroLandscapeCanvas(
                variant = variant,
                active = active,
                farHill = when {
                    active -> colors.primary.copy(alpha = 0.22f)
                    variant == HeroVariant.Settings -> colors.secondary.copy(alpha = 0.20f)
                    else -> colors.outlineVariant.copy(alpha = 0.42f)
                },
                nearHill = when {
                    active -> colors.primary.copy(alpha = 0.36f)
                    variant == HeroVariant.Settings -> colors.secondary.copy(alpha = 0.34f)
                    else -> colors.outlineVariant.copy(alpha = 0.62f)
                },
                frontHill = when {
                    active -> colors.primary.copy(alpha = 0.54f)
                    variant == HeroVariant.Settings -> colors.tertiary.copy(alpha = 0.30f)
                    else -> colors.outline.copy(alpha = 0.28f)
                },
                sparkleColor = if (active) colors.surfaceContainerLowest.copy(alpha = 0.85f) else colors.tertiary.copy(alpha = 0.55f),
                dashColor = if (active) colors.onPrimaryContainer.copy(alpha = 0.36f) else colors.onSurfaceVariant.copy(alpha = 0.30f),
                modifier = Modifier.matchParentSize(),
            )

            val badgeSize = AppSpacing.HeroBadgeSize
            if (!hideSideBadge) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = AppSpacing.HeroPaddingTop, end = AppSpacing.HeroPaddingHorizontal)
                        .size(badgeSize)
                        .scale(badgeScale.value)
                        .rotate(badgeRotation.value)
                        .clip(polygonShape)
                        .background(badgeContainer)
                        .clearAndSetSemantics {},
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = badgeIcon,
                        contentDescription = null,
                        modifier = Modifier.size(AppSpacing.HeroBadgeGlyph),
                        tint = badgeContent,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = AppSpacing.HeroPaddingHorizontal,
                        end = if (hideSideBadge) AppSpacing.HeroPaddingHorizontal
                        else badgeSize + AppSpacing.HeroPaddingHorizontal + AppSpacing.ItemGap,
                        top = AppSpacing.HeroPaddingTop,
                        bottom = if (reserveTabOverlap) AppSpacing.HeroPaddingBottomWithTabs
                        else AppSpacing.HeroPaddingBottomNoTabs,
                    ),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.LabelToValue),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.InlineGap),
                ) {
                    Text(
                        text = metric,
                        style = MaterialTheme.typography.displayMediumEmphasized.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (unit.isNotBlank()) {
                        Text(
                            text = unit,
                            modifier = Modifier.padding(bottom = AppSpacing.InlineGap),
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = contentColor.copy(alpha = 0.84f),
                            maxLines = 1,
                        )
                    }
                }
                Text(
                    text = detail,
                    style = if (detailMonospace) SwiftFtpsThemeTokens.text.mono else MaterialTheme.typography.bodyMedium,
                    color = contentColor.copy(alpha = 0.88f),
                    maxLines = if (reserveTabOverlap) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
