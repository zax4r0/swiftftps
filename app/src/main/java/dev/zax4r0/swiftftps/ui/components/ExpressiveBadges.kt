package dev.zax4r0.swiftftps.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.zax4r0.swiftftps.ui.theme.LocalReducedMotion
import dev.zax4r0.swiftftps.ui.theme.PolygonShape
import dev.zax4r0.swiftftps.ui.theme.SwiftFtpsThemeTokens

/**
 * Semantic status variants paired with fixed colors, distinct polygons, and rounded icons
 * (my-designs/android.md §5.3).
 */
enum class StatusState { Idle, Running, Success, Warning, Error }

/**
 * SwiftFTPS Cookie12 brand mark matching the Material 3 Expressive adaptive launcher icon.
 */
@Composable
fun SwiftFtpsMark(modifier: Modifier = Modifier) {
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
 * Compact borderless header status pill combining shape, fixed semantic color, and icon.
 * Use at most one pill in a TopAppBar/header (my-designs/android.md §8.1).
 */
@Composable
fun StatusPill(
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
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatusShapeIcon(state = state, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmallEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Expressive polygon icon representing a [StatusState] (my-designs/android.md §5.3).
 * Degrades [StatusState.Running] to a static Cookie9Sided badge under reduced motion.
 */
@Composable
fun StatusShapeIcon(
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
            modifier = modifier.border(2.dp, colors.outline, CircleShape),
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
