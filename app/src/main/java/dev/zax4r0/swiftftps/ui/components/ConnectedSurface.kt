package dev.zax4r0.swiftftps.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.zax4r0.swiftftps.ui.theme.AppSpacing

/**
 * Computes Material 3 Expressive connected surface corner radii:
 * 24.dp outside corners and 6.dp internal corners (my-designs/android.md §8.2 & §8.7).
 */
fun connectedItemShape(index: Int, count: Int): RoundedCornerShape {
    val outer = 24.dp
    val inner = 6.dp
    return when {
        count <= 1 -> RoundedCornerShape(outer)
        index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
        index == count - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
        else -> RoundedCornerShape(inner)
    }
}

/**
 * Connected vertical list container with a titled header and pure tonal separation
 * using [AppSpacing.ConnectedGap] gaps and zero outer borders (my-designs/android.md §8.2).
 */
@Composable
fun ConnectedGroup(
    title: String,
    modifier: Modifier = Modifier,
    gap: Dp = AppSpacing.ConnectedGap,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            modifier = Modifier
                .padding(
                    start = AppSpacing.SectionHeaderPaddingStart,
                    bottom = AppSpacing.SectionHeaderPaddingBottom,
                )
                .semantics { heading() },
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(gap),
            content = content,
        )
    }
}
