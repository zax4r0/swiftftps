package dev.zax4r0.swiftftps.ui.theme

import android.graphics.Path as AndroidPath
import androidx.compose.material3.toPath
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath as polygonToAndroidPath

/**
 * Clips any composable to a Material 3 Expressive [RoundedPolygon] (e.g. MaterialShapes.Cookie12Sided).
 */
class PolygonShape(
    private val polygon: RoundedPolygon,
    private val rotationDegrees: Float = 0f,
) : Shape {
    private val matrix = Matrix()
    private val androidPath = AndroidPath()

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        androidPath.rewind()
        polygon.polygonToAndroidPath(androidPath)
        val path = androidPath.asComposePath()
        transformNormalizedPath(path, size, rotationDegrees, matrix)
        return Outline.Generic(path)
    }
}

/**
 * Draw-phase morphing polygon shape reading [progress] inside [createOutline]
 * to avoid recomposing the screen on every animation frame (my-designs/android.md §5.2).
 */
class MorphingPolygonShape(
    private val morph: Morph,
    private val progress: () -> Float,
    private val rotationDegrees: () -> Float = { 0f },
) : Shape {
    private val matrix = Matrix()

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val path = Path()
        morph.toPath(progress = progress().coerceIn(0f, 1f), path = path)
        transformNormalizedPath(path, size, rotationDegrees(), matrix)
        return Outline.Generic(path)
    }
}

private fun transformNormalizedPath(
    path: Path,
    size: Size,
    rotationDegrees: Float,
    matrix: Matrix,
) {
    val bounds = path.getBounds()
    val maxDim = maxOf(bounds.width, bounds.height, 0.0001f)
    val scale = minOf(size.width, size.height) / maxDim
    val cx = bounds.center.x
    val cy = bounds.center.y
    matrix.reset()
    matrix.translate(size.width / 2f, size.height / 2f)
    if (rotationDegrees != 0f) {
        matrix.rotateZ(rotationDegrees)
    }
    matrix.scale(scale, scale)
    matrix.translate(-cx, -cy)
    path.transform(matrix)
}
