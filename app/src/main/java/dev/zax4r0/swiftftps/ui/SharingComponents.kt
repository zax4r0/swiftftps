package dev.zax4r0.swiftftps.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import dev.zax4r0.swiftftps.ui.theme.LocalReducedMotion
import dev.zax4r0.swiftftps.ui.theme.PolygonShape
import dev.zax4r0.swiftftps.ui.theme.SwiftFtpsThemeTokens

/**
 * Semantic status variants paired with fixed colors, distinct polygons, and rounded icons
 * (my-designs/android.md §5.3).
 */
internal enum class StatusState { Idle, Running, Success, Warning, Error }

internal enum class HeroVariant { Share, Devices, Settings }

/**
 * SwiftFTPS Cookie12 brand mark matching the Material 3 Expressive adaptive launcher icon.
 */
@Composable
internal fun SwiftFtpsMark(modifier: Modifier = Modifier) {
    val containerColor = MaterialTheme.colorScheme.primary
    val glyphColor = MaterialTheme.colorScheme.onPrimary
    val cookieShape = remember { PolygonShape(MaterialShapes.Cookie12Sided) }
    Box(
        modifier = modifier.clip(cookieShape).background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize(0.58f)) {
            val sx = size.width / 33f
            val sy = size.height / 31f
            val upper = Path().apply {
                moveTo(0f, 16.5f * sy)
                lineTo(16.5f * sx, 0f)
                lineTo(33f * sx, 0f)
                lineTo(16.5f * sx, 16.5f * sy)
                close()
            }
            val lower = Path().apply {
                moveTo(0f, 31f * sy)
                lineTo(11f * sx, 20f * sy)
                lineTo(27.5f * sx, 20f * sy)
                lineTo(16.5f * sx, 31f * sy)
                close()
            }
            drawPath(upper, glyphColor)
            drawPath(lower, glyphColor)
        }
    }
}

/**
 * Compact header semantic status pill combining shape, fixed semantic color, and icon.
 */
@Composable
internal fun StatusPill(
    state: StatusState,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val status = SwiftFtpsThemeTokens.status
    val container = when (state) {
        StatusState.Idle -> colors.surfaceContainerHigh
        StatusState.Running -> colors.primaryContainer
        StatusState.Success -> status.successContainer
        StatusState.Warning -> status.warningContainer
        StatusState.Error -> colors.errorContainer
    }
    val content = when (state) {
        StatusState.Idle -> colors.onSurfaceVariant
        StatusState.Running -> colors.onPrimaryContainer
        StatusState.Success -> status.onSuccessContainer
        StatusState.Warning -> status.onWarningContainer
        StatusState.Error -> colors.onErrorContainer
    }
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = container,
        contentColor = content,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatusShapeIcon(state = state, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun StatusShapeIcon(
    state: StatusState,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val status = SwiftFtpsThemeTokens.status
    val reduced = LocalReducedMotion.current
    val cookie12 = remember { PolygonShape(MaterialShapes.Cookie12Sided) }
    val cookie9 = remember { PolygonShape(MaterialShapes.Cookie9Sided) }
    val triangle = remember { PolygonShape(MaterialShapes.Triangle) }
    val burst = remember { PolygonShape(MaterialShapes.Burst) }

    when (state) {
        StatusState.Idle -> Box(
            modifier = modifier.border(1.75.dp, colors.outline, CircleShape),
        )
        StatusState.Running -> if (reduced) {
            Box(modifier = modifier.clip(cookie9).background(colors.primary))
        } else {
            LoadingIndicator(
                modifier = modifier,
                color = colors.primary,
            )
        }
        StatusState.Success -> Box(
            modifier = modifier.clip(cookie12).background(status.success),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(0.72f),
                tint = status.successContainer,
            )
        }
        StatusState.Warning -> Box(
            modifier = modifier.clip(triangle).background(status.warning),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.PriorityHigh,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(0.68f).offset(y = 1.dp),
                tint = status.warningContainer,
            )
        }
        StatusState.Error -> Box(
            modifier = modifier.clip(burst).background(colors.error),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(0.66f),
                tint = colors.onError,
            )
        }
    }
}

/**
 * Header block with expressive landscape hero card and overlapping FloatingTabs capsule
 * modeled directly after my-designs (android.md §8.5 & §8.7, examples/design.css).
 *
 * The hero reserves its lower 36 dp for decorative hills so the overlapping floating tabs
 * never obscure a metric or supporting line.
 */
@Composable
internal fun HeroWithFloatingTabs(
    tabs: List<String>,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    heroVariant: HeroVariant,
    label: String,
    metric: String,
    unit: String = "",
    detail: String,
    detailMonospace: Boolean = false,
    badgeIcon: ImageVector,
    active: Boolean,
    badgeShape: RoundedPolygon,
    badgeAnimKey: Any = selectedTab,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth()) {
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
            modifier = Modifier.padding(bottom = 28.dp),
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

@Composable
internal fun ExpressiveLandscapeHero(
    variant: HeroVariant,
    label: String,
    metric: String,
    unit: String = "",
    detail: String,
    detailMonospace: Boolean = false,
    badgeIcon: ImageVector,
    active: Boolean,
    badgeShape: RoundedPolygon,
    badgeAnimKey: Any = variant,
    reserveTabOverlap: Boolean = false,
    modifier: Modifier = Modifier,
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
    val farHill = when {
        active -> colors.primary.copy(alpha = 0.22f)
        variant == HeroVariant.Settings -> colors.secondary.copy(alpha = 0.20f)
        else -> colors.outlineVariant.copy(alpha = 0.42f)
    }
    val nearHill = when {
        active -> colors.primary.copy(alpha = 0.36f)
        variant == HeroVariant.Settings -> colors.secondary.copy(alpha = 0.34f)
        else -> colors.outlineVariant.copy(alpha = 0.62f)
    }
    val frontHill = when {
        active -> colors.primary.copy(alpha = 0.54f)
        variant == HeroVariant.Settings -> colors.tertiary.copy(alpha = 0.30f)
        else -> colors.outline.copy(alpha = 0.28f)
    }
    val sparkleColor = if (active) colors.surfaceContainerLowest.copy(alpha = 0.85f) else colors.tertiary.copy(alpha = 0.55f)
    val dashColor = if (active) colors.onPrimaryContainer.copy(alpha = 0.36f) else colors.onSurfaceVariant.copy(alpha = 0.30f)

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

    // Badge settle animation (skipped under reduced motion, §7.4)
    val badgeScale = remember { Animatable(if (reduced) 1f else 0.82f) }
    val badgeRotation = remember { Animatable(if (reduced) 0f else -18f) }
    LaunchedEffect(badgeAnimKey, reduced) {
        if (reduced) {
            badgeScale.snapTo(1f)
            badgeRotation.snapTo(0f)
        } else {
            badgeScale.snapTo(0.84f)
            badgeRotation.snapTo(-16f)
            badgeScale.animateTo(1f, motionSpec)
        }
    }
    LaunchedEffect(badgeAnimKey, reduced) {
        if (!reduced) {
            badgeRotation.animateTo(0f, motionSpec)
        }
    }

    val polygonShape = remember(badgeShape) { PolygonShape(badgeShape) }
    val fontScale = LocalDensity.current.fontScale

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(30.dp),
        color = skyColor,
        contentColor = contentColor,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (reserveTabOverlap) 220.dp else 172.dp),
        ) {
            // Decorative layered tonal hills, dashed wave arc & sparkles (excluded from accessibility tree)
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .clearAndSetSemantics {},
            ) {
                val w = size.width
                val h = size.height

                val farPath = Path().apply {
                    moveTo(0f, h * 0.78f)
                    quadraticTo(w * 0.16f, h * 0.58f, w * 0.36f, h * 0.70f)
                    quadraticTo(w * 0.58f, h * 0.80f, w * 0.76f, h * 0.58f)
                    quadraticTo(w * 0.90f, h * 0.44f, w, h * 0.52f)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(farPath, farHill)

                val nearPath = Path().apply {
                    moveTo(0f, h * 0.72f)
                    cubicTo(w * 0.24f, h * 0.74f, w * 0.32f, h * 0.90f, w * 0.56f, h * 0.73f)
                    cubicTo(w * 0.78f, h * 0.57f, w * 0.90f, h * 0.62f, w, h * 0.67f)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(nearPath, nearHill)

                if (variant == HeroVariant.Share || variant == HeroVariant.Devices) {
                    val signalArc = Path().apply {
                        moveTo(0f, h * 0.84f)
                        quadraticTo(w * 0.20f, h * 0.68f, w * 0.42f, h * 0.82f)
                        quadraticTo(w * 0.70f, h * 0.64f, w, h * 0.72f)
                    }
                    drawPath(
                        path = signalArc,
                        color = dashColor,
                        style = Stroke(
                            width = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 14f), 0f),
                        ),
                    )
                }

                val frontPath = Path().apply {
                    moveTo(0f, h * 0.86f)
                    quadraticTo(w * 0.22f, h * 0.94f, w * 0.48f, h * 0.84f)
                    quadraticTo(w * 0.74f, h * 0.75f, w, h * 0.79f)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(frontPath, frontHill)

                // Four-point sky sparkles
                fun drawSparkle(cx: Float, cy: Float, r: Float) {
                    val star = Path().apply {
                        moveTo(cx, cy - r)
                        quadraticTo(cx, cy, cx + r, cy)
                        quadraticTo(cx, cy, cx, cy + r)
                        quadraticTo(cx, cy, cx - r, cy)
                        quadraticTo(cx, cy, cx, cy - r)
                        close()
                    }
                    drawPath(star, sparkleColor)
                }
                drawSparkle(w * 0.59f, h * 0.16f, 6.dp.toPx())
                drawSparkle(w * 0.67f, h * 0.36f, 4.5.dp.toPx())
                drawSparkle(w * 0.92f, h * 0.45f, 5.dp.toPx())
            }

            val badgeSize = (maxWidth * 0.22f).coerceIn(68.dp, 86.dp)
            val hideSideBadge = fontScale > 1.55f

            if (!hideSideBadge) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 20.dp, end = 22.dp)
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
                        modifier = Modifier.size(badgeSize * 0.46f),
                        tint = badgeContent,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 22.dp,
                        end = if (hideSideBadge) 22.dp else badgeSize + 34.dp,
                        top = 20.dp,
                        bottom = if (reserveTabOverlap) 52.dp else 22.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor.copy(alpha = 0.88f),
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = metric,
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (unit.isNotBlank()) {
                        Text(
                            text = unit,
                            modifier = Modifier.padding(bottom = 8.dp),
                            style = MaterialTheme.typography.titleSmall,
                            color = contentColor.copy(alpha = 0.84f),
                        )
                    }
                }
                Text(
                    text = detail,
                    style = if (detailMonospace) {
                        SwiftFtpsThemeTokens.text.mono
                    } else {
                        MaterialTheme.typography.bodyMedium
                    },
                    color = contentColor.copy(alpha = 0.88f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hideSideBadge) {
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(polygonShape)
                            .background(badgeContainer)
                            .clearAndSetSemantics {},
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = badgeIcon,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = badgeContent,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Floating tab capsule modeled after my-designs/android.md §8.5.
 * Uses equal slots, 48 dp min target, start-relative offset for RTL, fastSpatialSpec(),
 * reduced-motion snap(), and falls back to PrimaryScrollableTabRow at very large text scales.
 */
@Composable
internal fun FloatingTabs(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val fontScale = LocalDensity.current.fontScale

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = colors.background,
        shadowElevation = 3.dp,
    ) {
        if (fontScale > 1.35f) {
            PrimaryScrollableTabRow(
                selectedTabIndex = selected.coerceIn(labels.indices),
                containerColor = Color.Transparent,
                edgePadding = 8.dp,
                divider = {},
                modifier = Modifier.padding(4.dp).clip(CircleShape),
            ) {
                labels.forEachIndexed { index, title ->
                    val isSelected = index == selected
                    Tab(
                        selected = isSelected,
                        onClick = { if (!isSelected) onSelect(index) },
                        modifier = Modifier.heightIn(min = 48.dp),
                        selectedContentColor = colors.primary,
                        unselectedContentColor = colors.onSurface,
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                }
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(5.dp),
            ) {
                val count = labels.size.coerceAtLeast(1)
                val slotWidth = maxWidth / count
                val targetX = slotWidth * selected.coerceIn(0, count - 1)
                val indicatorX by animateDpAsState(
                    targetValue = targetX,
                    animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "floatingTabIndicatorX",
                )
                // Moving filled pill indicator behind labels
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
                                .heightIn(min = 48.dp)
                                .clip(CircleShape),
                            selectedContentColor = labelColor,
                            unselectedContentColor = labelColor,
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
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

/**
 * Computes Material 3 Expressive connected surface corner radii:
 * 24 dp outside corners, 6 dp internal corners (my-designs/android.md §8.7).
 */
internal fun connectedItemShape(index: Int, count: Int): RoundedCornerShape {
    val outer = 24.dp
    val inner = 6.dp
    return when {
        count <= 1 -> RoundedCornerShape(outer)
        index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
        index == count - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
        else -> RoundedCornerShape(inner)
    }
}

@Composable
internal fun ConnectedGroup(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            modifier = Modifier
                .padding(start = 6.dp)
                .semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            content = content,
        )
    }
}

@Composable
internal fun ConnectedRow(
    icon: ImageVector,
    title: String,
    detail: String,
    shape: RoundedCornerShape,
    enabled: Boolean = true,
    active: Boolean = false,
    detailMonospace: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val wellRadius by animateDpAsState(
        targetValue = if (active) 21.dp else 14.dp,
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "connectedRowWellRadius",
    )
    val wellBg by animateColorAsState(
        targetValue = if (active && enabled) colors.primaryContainer else colors.surfaceContainerLowest,
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "connectedRowWellBg",
    )
    val wellFg by animateColorAsState(
        targetValue = if (active && enabled) colors.onPrimaryContainer else colors.primary,
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "connectedRowWellFg",
    )
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        color = colors.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 72.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(wellBg, RoundedCornerShape(wellRadius)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = if (enabled) wellFg else colors.onSurfaceVariant.copy(alpha = 0.55f),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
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
 * Connected switch row where the entire row is a single toggleable target
 * (my-designs/android.md §8.7) and the icon well rounds smoothly into a circle when checked.
 */
@Composable
internal fun ConnectedSwitchRow(
    icon: ImageVector,
    title: String,
    detail: String,
    checked: Boolean,
    shape: RoundedCornerShape,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val wellRadius by animateDpAsState(
        targetValue = if (checked && enabled) 21.dp else 14.dp,
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "switchWellRadius",
    )
    val wellBg by animateColorAsState(
        targetValue = if (checked && enabled) colors.primaryContainer else colors.surfaceContainerLowest,
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "switchWellBg",
    )
    val wellFg by animateColorAsState(
        targetValue = if (checked && enabled) colors.onPrimaryContainer else colors.primary,
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "switchWellFg",
    )
    Surface(
        shape = shape,
        color = colors.surfaceContainer,
        modifier = Modifier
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
                .heightIn(min = 72.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(wellBg, RoundedCornerShape(wellRadius)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = if (enabled) wellFg else colors.onSurfaceVariant.copy(alpha = 0.55f),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.55f),
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant.copy(alpha = if (enabled) 0.9f else 0.55f),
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

/**
 * Expressive primary action footer matching my-designs/examples/design.css:
 * Full-width 56 dp pill primary button + 56 dp rounded-squircle secondary action button,
 * tightening corners on press (§7.4).
 */
@Composable
internal fun ExpressiveActionFooter(
    primaryLabel: String,
    primaryIcon: ImageVector,
    onPrimaryClick: () -> Unit,
    primaryEnabled: Boolean = true,
    busyLabel: String? = null,
    secondaryIcon: ImageVector? = null,
    secondaryContentDescription: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current

    val primaryInteraction = remember { MutableInteractionSource() }
    val primaryPressed by primaryInteraction.collectIsPressedAsState()
    val primaryRadius by animateDpAsState(
        targetValue = if (primaryPressed) 14.dp else 28.dp,
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "primaryActionCorner",
    )

    val secondaryInteraction = remember { MutableInteractionSource() }
    val secondaryPressed by secondaryInteraction.collectIsPressedAsState()
    val secondaryRadius by animateDpAsState(
        targetValue = if (secondaryPressed) 28.dp else 20.dp,
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "secondaryActionCorner",
    )

    Row(
        modifier = modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busyLabel != null) {
            Surface(
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                shape = CircleShape,
                color = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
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
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
            ) {
                Icon(primaryIcon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = primaryLabel,
                    style = MaterialTheme.typography.labelLarge,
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
                modifier = Modifier.size(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = secondaryIcon,
                        contentDescription = secondaryContentDescription,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun ErrorBanner(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.errorContainer,
        contentColor = colors.onErrorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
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

@Composable
internal fun OperationProgress(label: String) {
    val reduced = LocalReducedMotion.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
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

@Composable
internal fun MonetPalettePreview(modifier: Modifier = Modifier) {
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
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Active palette",
                style = MaterialTheme.typography.labelLarge,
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

@Composable
internal fun SharingSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            content()
        }
    }
}
