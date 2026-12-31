package dev.zax4r0.swiftftps.ui.screens.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.zax4r0.swiftftps.ui.components.ConnectedRow
import dev.zax4r0.swiftftps.ui.components.MonetPalettePreview
import dev.zax4r0.swiftftps.ui.components.SharingSheet
import dev.zax4r0.swiftftps.ui.components.SwiftFtpsMark
import dev.zax4r0.swiftftps.ui.components.connectedItemShape
import dev.zax4r0.swiftftps.ui.theme.AppSpacing
import dev.zax4r0.swiftftps.ui.theme.SwiftFtpsThemeTokens

private data class OssCredit(val name: String, val license: String, val role: String)

private val ossCredits = listOf(
    OssCredit("Jetpack Compose & Material 3", "Apache 2.0", "Expressive UI, Monet dynamic color & motion system"),
    OssCredit("AndroidX Graphics Shapes", "Apache 2.0", "MaterialShapes polygons & smooth morphing"),
    OssCredit("Google Fonts (Roboto Flex & Mono)", "OFL 1.1", "Downloadable expressive & monospace typography"),
    OssCredit("Bouncy Castle (bcpkix / bcprov)", "MIT License", "ECDSA P-256 X.509 certificate generation"),
    OssCredit("Kotlin & kotlinx.coroutines", "Apache 2.0", "Language runtime and structured async I/O"),
    OssCredit("AndroidX Core, Activity & Lifecycle", "Apache 2.0", "Edge-to-edge UI, SAF integration & lifecycle state"),
    OssCredit("JUnit 4", "EPL 1.0", "Loopback TLS 1.3 FTPS verification tests"),
)

/** Theme-mode selector sheet with an active Material 3 swatch preview. */
@Composable
internal fun AppearanceSheet(
    appearance: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    SharingSheet("Appearance", onDismiss = onDismiss) {
        var choice by rememberSaveable(appearance) { mutableStateOf(appearance) }
        MonetPalettePreview()
        Text(
            "Theme mode",
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
        )
        Column(
            Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.ConnectedGap),
        ) {
            val entries = appearanceLabels.entries.toList()
            entries.forEachIndexed { index, (value, label) ->
                val selected = choice == value
                val itemShape = connectedItemShape(index, entries.size)
                Surface(
                    shape = itemShape,
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(itemShape)
                        .selectable(selected, role = Role.RadioButton) { choice = value },
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = AppSpacing.RowPaddingHorizontal),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.ItemGap),
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(label, style = MaterialTheme.typography.bodyLargeEmphasized)
                    }
                }
            }
        }
        Row(
            Modifier.align(Alignment.End),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.InlineGap),
        ) {
            TextButton(onClick = onDismiss, shape = CircleShape) { Text("Cancel") }
            Button(onClick = { onSave(choice) }, shape = CircleShape) { Text("Save") }
        }
    }
}

/** About SwiftFTPS sheet with repository, license, feedback, and credits links. */
@Composable
internal fun AboutSheet(
    version: String,
    onDismiss: () -> Unit,
    onOpenCredits: () -> Unit,
) {
    val context = LocalContext.current
    val sheetRowColor = MaterialTheme.colorScheme.surfaceContainer
    SharingSheet("About SwiftFTPS", onDismiss = onDismiss) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.ItemGap),
        ) {
            SwiftFtpsMark(Modifier.size(48.dp))
            Column {
                Text("SwiftFTPS", style = MaterialTheme.typography.titleLargeEmphasized)
                Text(
                    "v$version · MIT License",
                    style = SwiftFtpsThemeTokens.text.mono,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            "Open-source Android FTPS server and client with mandatory TLS 1.3, 1-tap pairing, native External SSD mounting, and Material 3 Expressive design.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.ConnectedGap)) {
            ConnectedRow(Icons.Rounded.Code, "Source code", "zax4r0/swiftftps on GitHub", connectedItemShape(0, 5), containerColor = sheetRowColor) {
                openLink(context, REPOSITORY_URL)
            }
            ConnectedRow(Icons.Rounded.Person, "Developer", "@zax4r0", connectedItemShape(1, 5), containerColor = sheetRowColor) {
                openLink(context, DEVELOPER_URL)
            }
            ConnectedRow(Icons.Rounded.Gavel, "License", "MIT License (Copyright © 2026 zax4r0)", connectedItemShape(2, 5), containerColor = sheetRowColor) {
                openLink(context, LICENSE_URL)
            }
            ConnectedRow(Icons.Rounded.Description, "Open-source credits", "Third-party libraries and design guide", connectedItemShape(3, 5), containerColor = sheetRowColor) {
                onOpenCredits()
            }
            ConnectedRow(Icons.Rounded.Feedback, "Feedback and issues", "Report a bug or suggest a feature", connectedItemShape(4, 5), containerColor = sheetRowColor) {
                openLink(context, "$REPOSITORY_URL/issues")
            }
        }
        TextButton(onClick = onDismiss, shape = CircleShape, modifier = Modifier.align(Alignment.End)) {
            Text("Done")
        }
    }
}

/** Open-source credits sheet enumerating third-party libraries and licenses. */
@Composable
internal fun CreditsSheet(onBack: () -> Unit) {
    val context = LocalContext.current
    SharingSheet("Open-source credits", onDismiss = onBack) {
        Text(
            "SwiftFTPS is built with open-source libraries and the zax4r0/my-designs Material 3 Expressive specification.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.ConnectedGap)) {
            ossCredits.forEachIndexed { index, credit ->
                Surface(
                    shape = connectedItemShape(index, ossCredits.size),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        Modifier.padding(
                            horizontal = AppSpacing.RowPaddingHorizontal,
                            vertical = AppSpacing.ItemGap,
                        ),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.LabelToValue / 2),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                credit.name,
                                style = MaterialTheme.typography.bodyLargeEmphasized,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                credit.license,
                                style = MaterialTheme.typography.labelSmallEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            credit.role,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Row(
            Modifier.align(Alignment.End),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.InlineGap),
        ) {
            TextButton(
                onClick = { openLink(context, "$REPOSITORY_URL/blob/main/THIRD_PARTY_NOTICES.md") },
                shape = CircleShape,
            ) {
                Text("Full notices")
            }
            Button(onClick = onBack, shape = CircleShape) { Text("Back") }
        }
    }
}

/** Opens an external URL, optionally preferring a browser app for GitHub APK downloads. */
internal fun openLink(context: Context, url: String, browser: Boolean = false) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
    try {
        if (browser) {
            // Resolve a browser even when the GitHub app handles links to github.com.
            intent.selector = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER)
            try {
                context.startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                intent.selector = null
            }
        }
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app could open this link.", Toast.LENGTH_LONG).show()
    }
}
