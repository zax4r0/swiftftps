package dev.zax4r0.swiftftps.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp

/**
 * Decorative tonal rolling hills, dashed signal arc, and sparkles rendered behind
 * [ExpressiveLandscapeHero]. Excluded from the accessibility semantics tree.
 */
@Composable
internal fun HeroLandscapeCanvas(
    variant: HeroVariant,
    active: Boolean,
    farHill: Color,
    nearHill: Color,
    frontHill: Color,
    sparkleColor: Color,
    dashColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.clearAndSetSemantics {}) {
        val w = size.width
        val h = size.height

        drawPath(
            Path().apply {
                moveTo(0f, h * 0.78f)
                quadraticTo(w * 0.16f, h * 0.58f, w * 0.36f, h * 0.70f)
                quadraticTo(w * 0.58f, h * 0.80f, w * 0.76f, h * 0.58f)
                quadraticTo(w * 0.90f, h * 0.44f, w, h * 0.52f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            },
            farHill,
        )
        drawPath(
            Path().apply {
                moveTo(0f, h * 0.72f)
                cubicTo(w * 0.24f, h * 0.74f, w * 0.32f, h * 0.90f, w * 0.56f, h * 0.73f)
                cubicTo(w * 0.78f, h * 0.57f, w * 0.90f, h * 0.62f, w, h * 0.67f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            },
            nearHill,
        )
        if (variant == HeroVariant.Share || variant == HeroVariant.Devices) {
            drawPath(
                path = Path().apply {
                    moveTo(0f, h * 0.84f)
                    quadraticTo(w * 0.20f, h * 0.68f, w * 0.42f, h * 0.82f)
                    quadraticTo(w * 0.70f, h * 0.64f, w, h * 0.72f)
                },
                color = dashColor,
                style = Stroke(
                    width = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 14f), 0f),
                ),
            )
        }
        drawPath(
            Path().apply {
                moveTo(0f, h * 0.86f)
                quadraticTo(w * 0.22f, h * 0.94f, w * 0.48f, h * 0.84f)
                quadraticTo(w * 0.74f, h * 0.75f, w, h * 0.79f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            },
            frontHill,
        )
        fun drawSparkle(cx: Float, cy: Float, r: Float) {
            drawPath(
                Path().apply {
                    moveTo(cx, cy - r)
                    quadraticTo(cx, cy, cx + r, cy)
                    quadraticTo(cx, cy, cx, cy + r)
                    quadraticTo(cx, cy, cx - r, cy)
                    quadraticTo(cx, cy, cx, cy - r)
                    close()
                },
                sparkleColor,
            )
        }
        val radiusScale = if (active) 1f else 0.9f
        drawSparkle(w * 0.59f, h * 0.16f, 6.dp.toPx() * radiusScale)
        drawSparkle(w * 0.67f, h * 0.36f, 4.5.dp.toPx() * radiusScale)
        drawSparkle(w * 0.92f, h * 0.45f, 5.dp.toPx() * radiusScale)
    }
}
