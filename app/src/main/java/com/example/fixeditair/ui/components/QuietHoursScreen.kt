package com.example.fixeditair.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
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
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Nightlight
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.fixeditair.data.entity.QuietHoursRule
import com.example.fixeditair.service.QuietHoursEvaluator
import com.example.fixeditair.ui.theme.FixedItAirTheme

private val QuietBannerShape = RoundedCornerShape(20.dp)
private val QuietCardShape = RoundedCornerShape(16.dp)
private val DurationBadgeShape = RoundedCornerShape(4.dp)
private const val CONTENT_TYPE_RULE = "quiet_hours_rule"
private const val CONTENT_TYPE_FOOTER = "footer"

@Composable
private fun rememberDeviceTimeZoneLabel(): String {
    val isInPreview = LocalInspectionMode.current
    val context = LocalContext.current
    var tzLabel by remember { mutableStateOf(QuietHoursEvaluator.currentTimeZoneShortName()) }

    if (!isInPreview) {
        DisposableEffect(context) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    tzLabel = QuietHoursEvaluator.currentTimeZoneShortName()
                }
            }
            val filter = IntentFilter(Intent.ACTION_TIMEZONE_CHANGED)
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            tzLabel = QuietHoursEvaluator.currentTimeZoneShortName()
            onDispose {
                try {
                    context.unregisterReceiver(receiver)
                } catch (_: Exception) {
                }
            }
        }
    }
    return tzLabel
}

@Composable
fun QuietHoursScreen(
    rules: List<QuietHoursRule>,
    onAddRule: (QuietHoursRule) -> Unit,
    onUpdateRule: (QuietHoursRule) -> Unit,
    onDeleteRule: (QuietHoursRule) -> Unit,
    onToggleRuleEnabled: (QuietHoursRule) -> Unit,
    modifier: Modifier = Modifier,
    isExpandedScreen: Boolean = false
) {
    var showAddEditDialog by remember { mutableStateOf(false) }
    var ruleToEdit by remember { mutableStateOf<QuietHoursRule?>(null) }
    val timeZoneLabel = rememberDeviceTimeZoneLabel()
    val activeCount = remember(rules) { rules.count { it.isEnabled } }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // Header banner
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = QuietBannerShape,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(
                            text = "Quiet Hours Schedule",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = "$activeCount of ${rules.size} active • Uses device timezone ($timeZoneLabel)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (rules.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No quiet hours schedules configured. Click '+' to create one.",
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
                        items = rules,
                        key = { it.id },
                        contentType = { CONTENT_TYPE_RULE }
                    ) { rule ->
                        QuietHoursItemCard(
                            rule = rule,
                            onToggleEnabled = { onToggleRuleEnabled(rule) },
                            onEdit = {
                                ruleToEdit = rule
                                showAddEditDialog = true
                            },
                            onDelete = { onDeleteRule(rule) }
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
                        items = rules,
                        key = { it.id },
                        contentType = { CONTENT_TYPE_RULE }
                    ) { rule ->
                        QuietHoursItemCard(
                            rule = rule,
                            onToggleEnabled = { onToggleRuleEnabled(rule) },
                            onEdit = {
                                ruleToEdit = rule
                                showAddEditDialog = true
                            },
                            onDelete = { onDeleteRule(rule) }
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
                ruleToEdit = null
                showAddEditDialog = true
            },
            icon = { Icon(Icons.Rounded.Add, contentDescription = "Add") },
            text = { Text("Add Quiet Hours") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        )
    }

    if (showAddEditDialog) {
        AddEditQuietHoursRuleDialog(
            initialRule = ruleToEdit,
            timeZoneLabel = timeZoneLabel,
            onDismiss = {
                showAddEditDialog = false
                ruleToEdit = null
            },
            onSave = { savedRule ->
                if (ruleToEdit != null) {
                    onUpdateRule(savedRule)
                } else {
                    onAddRule(savedRule)
                }
                showAddEditDialog = false
                ruleToEdit = null
            }
        )
    }
}

@Composable
fun QuietHoursItemCard(
    rule: QuietHoursRule,
    onToggleEnabled: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (timeRangeLabel, durationLabel) = remember(rule.startTimeMinutes, rule.endTimeMinutes) {
        val startFormatted = QuietHoursEvaluator.format12Hour(rule.startTimeMinutes)
        val endFormatted = QuietHoursEvaluator.format12Hour(rule.endTimeMinutes)
        val durationMinutes = if (rule.endTimeMinutes >= rule.startTimeMinutes) {
            rule.endTimeMinutes - rule.startTimeMinutes
        } else {
            (24 * 60 - rule.startTimeMinutes) + rule.endTimeMinutes
        }
        val durationHours = durationMinutes / 60
        val durationMins = durationMinutes % 60
        val baseDuration = if (durationMins == 0) "$durationHours hrs" else "$durationHours hrs $durationMins mins"
        val overnightSuffix = if (rule.endTimeMinutes < rule.startTimeMinutes) " (Overnight)" else ""
        "$startFormatted – $endFormatted" to (baseDuration + overnightSuffix)
    }

    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        shape = QuietCardShape,
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (rule.isEnabled) MaterialTheme.colorScheme.surface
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
                    Icon(
                        imageVector = Icons.Rounded.Nightlight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier
                            .size(40.dp)
                            .background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape)
                            .padding(10.dp)
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Column {
                        Text(
                            text = timeRangeLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = durationLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer, DurationBadgeShape)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Switch(
                    checked = rule.isEnabled,
                    onCheckedChange = { onToggleEnabled() }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit Rule",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete Rule",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun QuietHoursScreenPreview() {
    FixedItAirTheme {
        QuietHoursScreen(
            rules = listOf(
                QuietHoursRule(
                    id = 1,
                    startTimeMinutes = 22 * 60,
                    endTimeMinutes = 7 * 60,
                    isEnabled = true
                ),
                QuietHoursRule(
                    id = 2,
                    startTimeMinutes = 12 * 60,
                    endTimeMinutes = 13 * 60,
                    isEnabled = false
                )
            ),
            onAddRule = {},
            onUpdateRule = {},
            onDeleteRule = {},
            onToggleRuleEnabled = {}
        )
    }
}
