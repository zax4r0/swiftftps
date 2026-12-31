package dev.zax4r0.swiftftps.ui.screens.welcome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.zax4r0.swiftftps.ui.components.ExpressiveLandscapeHero
import dev.zax4r0.swiftftps.ui.components.HeroVariant
import dev.zax4r0.swiftftps.ui.components.SwiftFtpsMark
import dev.zax4r0.swiftftps.ui.theme.AppSpacing

/**
 * First-run onboarding screen introducing Explicit FTPS (TLS 1.3) and letting the user
 * pick an initial shared folder or skip straight to the app.
 */
@Composable
fun WelcomeScreen(
    onChooseFolder: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .widthIn(max = AppSpacing.SinglePaneMaxWidth)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.ScreenBottom),
        verticalArrangement = Arrangement.Center,
    ) {
        SwiftFtpsMark(Modifier.size(64.dp))
        Spacer(Modifier.height(AppSpacing.HeroToContent))
        Text("Share a folder", style = MaterialTheme.typography.headlineMediumEmphasized)
        Spacer(Modifier.height(AppSpacing.InlineGap))
        Text(
            text = "Choose the folder you want nearby devices to browse over encrypted Explicit FTPS (TLS 1.3).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(AppSpacing.SectionGap))
        ExpressiveLandscapeHero(
            variant = HeroVariant.Share,
            label = "Security standard",
            metric = "TLS 1.3",
            detail = "AUTH TLS · PROT P · TOFU pinning",
            badgeIcon = Icons.Rounded.Lock,
            active = true,
            badgeShape = MaterialShapes.Cookie12Sided,
        )
        Spacer(Modifier.height(AppSpacing.SectionGap))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.InlineGap),
        ) {
            Button(
                onClick = onChooseFolder,
                shape = CircleShape,
                modifier = Modifier.weight(1f).heightIn(min = AppSpacing.PrimaryActionHeight),
            ) {
                Text("Choose folder", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FilledTonalButton(
                onClick = onSkip,
                shape = CircleShape,
                modifier = Modifier.heightIn(min = AppSpacing.PrimaryActionHeight),
            ) {
                Text("Skip")
            }
        }
    }
}
