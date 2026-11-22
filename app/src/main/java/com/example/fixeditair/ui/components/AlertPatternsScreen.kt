package com.example.fixeditair.ui.components

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.fixeditair.ble.fitbit.FitbitHapticProtocol
import com.example.fixeditair.data.entity.AlertPattern
import com.example.fixeditair.ui.theme.FixedItAirTheme
import com.example.fixeditair.util.InstalledAppsHelper

private val BannerCardShape = RoundedCornerShape(20.dp)
private val PatternCardShape = RoundedCornerShape(16.dp)
private val VibrationBadgeShape = RoundedCornerShape(6.dp)
private val AppIconShape = RoundedCornerShape(10.dp)
private const val CONTENT_TYPE_PATTERN = "alert_pattern"
private const val CONTENT_TYPE_FOOTER = "footer"

@Composable
fun AlertPatternsScreen(
    patterns: List<AlertPattern>,
    onAddPattern: (AlertPattern) -> Unit,
    onUpdatePattern: (AlertPattern) -> Unit,
    onDeletePattern: (AlertPattern) -> Unit,
    onTogglePatternEnabled: (AlertPattern) -> Unit,
    onTestPatternVibration: (String) -> Unit,
    modifier: Modifier = Modifier,
    isExpandedScreen: Boolean = false
) {
    var showAddEditDialog by remember { mutableStateOf(false) }
    var patternToEdit by remember { mutableStateOf<AlertPattern?>(null) }
    val appContext = LocalContext.current.applicationContext
    val iconSizePx = with(LocalDensity.current) { 40.dp.roundToPx() }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // Header summary banner
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = BannerCardShape,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Vibration,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(
                            text = "App Alert Mappings",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = "${patterns.size} rules configured • Choose custom vibration alerts for each app",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (patterns.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No alert patterns defined. Click '+' to add one.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (isExpandedScreen) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(bottom = 80.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(
                        items = patterns,
                        key = { it.id },
                        contentType = { CONTENT_TYPE_PATTERN }
                    ) { pattern ->
                        AlertPatternItemCard(
                            pattern = pattern,
                            appContext = appContext,
                            iconSizePx = iconSizePx,
                            onToggleEnabled = { onTogglePatternEnabled(pattern) },
                            onTest = { onTestPatternVibration(pattern.vibrationBytesHex) },
                            onEdit = {
                                patternToEdit = pattern
                                showAddEditDialog = true
                            },
                            onDelete = { onDeletePattern(pattern) }
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 80.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(
                        items = patterns,
                        key = { it.id },
                        contentType = { CONTENT_TYPE_PATTERN }
                    ) { pattern ->
                        AlertPatternItemCard(
                            pattern = pattern,
                            appContext = appContext,
                            iconSizePx = iconSizePx,
                            onToggleEnabled = { onTogglePatternEnabled(pattern) },
                            onTest = { onTestPatternVibration(pattern.vibrationBytesHex) },
                            onEdit = {
                                patternToEdit = pattern
                                showAddEditDialog = true
                            },
                            onDelete = { onDeletePattern(pattern) }
                        )
                    }

                    item(key = "footer", contentType = CONTENT_TYPE_FOOTER) {
                        FooterBranding()
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = {
                patternToEdit = null
                showAddEditDialog = true
            },
            icon = { Icon(Icons.Rounded.Add, contentDescription = "Add") },
            text = { Text("Add Pattern") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        )
    }

    if (showAddEditDialog) {
        AddEditAlertPatternDialog(
            initialPattern = patternToEdit,
            onDismiss = {
                showAddEditDialog = false
                patternToEdit = null
            },
            onSave = { savedPattern ->
                if (patternToEdit != null) {
                    onUpdatePattern(savedPattern)
                } else {
                    onAddPattern(savedPattern)
                }
                showAddEditDialog = false
                patternToEdit = null
            }
        )
    }
}

@Composable
fun AlertPatternItemCard(
    pattern: AlertPattern,
    appContext: Context,
    iconSizePx: Int,
    onToggleEnabled: () -> Unit,
    onTest: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appIcon by produceState<ImageBitmap?>(initialValue = null, pattern.packageName, iconSizePx) {
        value = InstalledAppsHelper.loadAppIcon(appContext, pattern.packageName, iconSizePx)
    }

    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        shape = PatternCardShape,
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (pattern.isEnabled) MaterialTheme.colorScheme.surface
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    val iconBitmap = appIcon
                    if (iconBitmap != null) {
                        Image(
                            bitmap = iconBitmap,
                            contentDescription = null,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(AppIconShape)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Apps,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .size(40.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                                .padding(10.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column {
                        Text(
                            text = pattern.appName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = pattern.packageName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Switch(
                    checked = pattern.isEnabled,
                    onCheckedChange = { onToggleEnabled() }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val cadence = remember(pattern.vibrationBytesHex) {
                    FitbitHapticProtocol.cadenceFromHexPattern(pattern.vibrationBytesHex)
                }
                Column {
                    Text(
                        text = pattern.patternName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${cadence.displayName} • ${cadence.shortDescription}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .background(MaterialTheme.colorScheme.tertiaryContainer, VibrationBadgeShape)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onTest) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Test Pattern",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit Pattern",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Delete Pattern",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun AlertPatternsScreenPreview() {
    FixedItAirTheme {
        AlertPatternsScreen(
            patterns = listOf(
                AlertPattern(
                    id = 1,
                    packageName = "com.google.android.gm",
                    appName = "Gmail",
                    patternName = "Triple Pulse",
                    vibrationBytesHex = "011400",
                    isEnabled = true
                ),
                AlertPattern(
                    id = 2,
                    packageName = "com.google.android.apps.messaging",
                    appName = "Messages",
                    patternName = "Single Tap",
                    vibrationBytesHex = "010500",
                    isEnabled = false
                )
            ),
            onAddPattern = {},
            onUpdatePattern = {},
            onDeletePattern = {},
            onTogglePatternEnabled = {},
            onTestPatternVibration = {}
        )
    }
}
