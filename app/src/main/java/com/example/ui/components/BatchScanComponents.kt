package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DynamicFeed
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.i18n.LocalAppStrings
import com.example.ui.BatchItemStatus
import com.example.ui.BatchScanQueueItem
import com.example.ui.config.UiConfig
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.EmeraldGrade
import com.example.ui.theme.OpticalTeal
import com.example.ui.theme.RoseError
import kotlin.math.roundToInt

@Composable
fun ScanModeToggleBar(
    isBatchMode: Boolean,
    isBatchPaused: Boolean = false,
    autoAssignRoster: Boolean,
    hasRoster: Boolean,
    queueCount: Int,
    onSetBatchMode: (Boolean) -> Unit,
    onToggleBatchPaused: (Boolean) -> Unit = {},
    onToggleAutoAssignRoster: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = !isBatchMode,
                onClick = { onSetBatchMode(false) },
                leadingIcon = {
                    Icon(Icons.Rounded.Photo, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = {
                    Text(s.singleReviewModeLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("single_mode_toggle_chip")
            )

            FilterChip(
                selected = isBatchMode,
                onClick = { onSetBatchMode(true) },
                leadingIcon = {
                    Icon(Icons.Rounded.DynamicFeed, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = {
                    val labelTxt = if (queueCount > 0) {
                        "${s.batchModeLabel} (${s.localizedNumber(queueCount)})"
                    } else {
                        s.batchModeLabel
                    }
                    Text(labelTxt, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                modifier = Modifier
                    .weight(1.25f)
                    .testTag("batch_mode_toggle_chip")
            )
        }

        if (isBatchMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = isBatchPaused,
                    onClick = { onToggleBatchPaused(!isBatchPaused) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isBatchPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(
                            text = if (isBatchPaused) s.resumeBatchBtn else s.pauseBatchBtn,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("batch_pause_toggle_chip")
                )

                if (hasRoster) {
                    FilterChip(
                        selected = autoAssignRoster,
                        onClick = { onToggleAutoAssignRoster(!autoAssignRoster) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = {
                            Text(s.autoAssignRosterLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        modifier = Modifier.testTag("batch_auto_roster_chip")
                    )
                }
            }
        }
    }
}

@Composable
fun BatchQueueTrayCard(
    queueItems: List<BatchScanQueueItem>,
    isBusy: Boolean,
    onInspectItem: (String) -> Unit,
    onRetryItem: (String) -> Unit = {},
    onRemoveItem: (String) -> Unit,
    onClearFailedItems: () -> Unit = {},
    onClearQueue: () -> Unit,
    onCommitBatchToAnalytics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    val readyCount = remember(queueItems) {
        queueItems.count { it.status == BatchItemStatus.READY || it.status == BatchItemStatus.NEEDS_CHECK }
    }
    val pendingCount = remember(queueItems) {
        queueItems.count { it.status == BatchItemStatus.QUEUED || it.status == BatchItemStatus.PROCESSING }
    }
    val verifyCount = remember(queueItems) {
        queueItems.count { it.status == BatchItemStatus.NEEDS_CHECK }
    }
    val failedCount = remember(queueItems) {
        queueItems.count { it.status == BatchItemStatus.FAILED }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            UiConfig.Borders.Thin,
            if (readyCount > 0) OpticalTeal.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
        ),
        shape = RoundedCornerShape(UiConfig.Shapes.CardMedium),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoMode,
                        contentDescription = null,
                        tint = OpticalTeal,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "${s.batchQueueTitle} (${s.localizedNumber(queueItems.size)})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (pendingCount > 0) {
                        StatusMiniPill(
                            text = "${s.localizedNumber(pendingCount)} ${s.batchQueuedStatus}",
                            color = OpticalTeal
                        )
                    }
                    if (verifyCount > 0) {
                        StatusMiniPill(
                            text = "${s.localizedNumber(verifyCount)} ${s.batchNeedsCheckStatus}",
                            color = AmberWarn
                        )
                    }
                    if (failedCount > 0) {
                        StatusMiniPill(
                            text = "${s.localizedNumber(failedCount)} ${s.batchFailedStatus}",
                            color = RoseError
                        )
                        TextButton(
                            onClick = onClearFailedItems,
                            enabled = !isBusy,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("clear_failed_batch_button")
                        ) {
                            Text(s.clearFailedBtn, style = MaterialTheme.typography.labelSmall, color = RoseError)
                        }
                    }
                    if (queueItems.isNotEmpty()) {
                        TextButton(
                            onClick = onClearQueue,
                            enabled = !isBusy,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("clear_batch_queue_button")
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(s.clearBatchQueueBtn, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            if (queueItems.isEmpty()) {
                Text(
                    text = s.batchEmptyHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(queueItems, key = { it.id }) { item ->
                        BatchQueueItemChip(
                            item = item,
                            onInspect = { onInspectItem(item.id) },
                            onRetry = { onRetryItem(item.id) },
                            onRemove = { onRemoveItem(item.id) }
                        )
                    }
                }

                Button(
                    onClick = onCommitBatchToAnalytics,
                    enabled = readyCount > 0 && !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(UiConfig.Spacing.ButtonHeight)
                        .testTag("commit_batch_to_analytics_button"),
                    shape = RoundedCornerShape(UiConfig.Shapes.ButtonPrimary)
                ) {
                    Icon(Icons.Rounded.Analytics, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = s.formatText(s.sendBatchToAnalyticsFormat, readyCount),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun BatchQueueItemChip(
    item: BatchScanQueueItem,
    onInspect: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit
) {
    val s = LocalAppStrings.current
    val accent = when (item.status) {
        BatchItemStatus.QUEUED, BatchItemStatus.PROCESSING -> OpticalTeal
        BatchItemStatus.READY -> EmeraldGrade
        BatchItemStatus.NEEDS_CHECK -> AmberWarn
        BatchItemStatus.FAILED -> RoseError
    }
    val canInspect = item.scanOutput != null &&
        (item.status == BatchItemStatus.READY || item.status == BatchItemStatus.NEEDS_CHECK)
    val canRetry = item.status == BatchItemStatus.FAILED && item.imagePath.isNotBlank()

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier
            .width(204.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = canInspect || canRetry) {
                if (canRetry) onRetry() else onInspect()
            }
            .testTag("batch_queue_item_${item.sequenceNumber}")
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF0F172A)),
                contentAlignment = Alignment.Center
            ) {
                val thumbBmp = item.thumbnail
                if (item.status == BatchItemStatus.QUEUED || item.status == BatchItemStatus.PROCESSING) {
                    CircularProgressIndicator(
                        color = OpticalTeal,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else if (thumbBmp != null) {
                    Image(
                        bitmap = thumbBmp.asImageBitmap(),
                        contentDescription = "${s.inspectSheetAction} #${item.sequenceNumber}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = when (item.status) {
                            BatchItemStatus.FAILED -> Icons.Rounded.ErrorOutline
                            else -> Icons.Rounded.Schedule
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "#${s.localizedNumber(item.sequenceNumber)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                    Icon(
                        imageVector = when (item.status) {
                            BatchItemStatus.READY -> Icons.Rounded.CheckCircle
                            BatchItemStatus.NEEDS_CHECK -> Icons.Rounded.WarningAmber
                            BatchItemStatus.FAILED -> Icons.Rounded.ErrorOutline
                            BatchItemStatus.QUEUED, BatchItemStatus.PROCESSING -> Icons.Rounded.Schedule
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Text(
                    text = item.studentName.ifBlank { "#${item.sequenceNumber}" },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subText = when (item.status) {
                    BatchItemStatus.QUEUED -> s.batchQueuedStatus
                    BatchItemStatus.PROCESSING -> s.batchProcessingStatus
                    BatchItemStatus.FAILED -> item.errorMessage ?: s.batchFailedStatus
                    BatchItemStatus.READY, BatchItemStatus.NEEDS_CHECK ->
                        "${s.localizedNumber(item.score)}/${s.localizedNumber(item.maxScore)} (${s.localizedNumber(item.percentage.roundToInt())}%)"
                }
                Text(
                    text = subText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val isGraded = item.status == BatchItemStatus.READY || item.status == BatchItemStatus.NEEDS_CHECK
                val studentFlag = when {
                    !isGraded -> null
                    item.duplicateStudent -> s.batchDuplicateWarning
                    item.assignedByScanOrder -> s.batchScanOrderWarning
                    else -> null
                }
                if (studentFlag != null) {
                    Text(
                        text = studentFlag,
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberWarn,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("batch_item_student_flag_${item.sequenceNumber}")
                    )
                }
            }

            if (canRetry) {
                IconButton(
                    onClick = onRetry,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("retry_batch_item_${item.sequenceNumber}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = s.retrySheetBtn,
                        tint = OpticalTeal,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("remove_batch_item_${item.sequenceNumber}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = s.removeFromQueueDesc,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun StatusMiniPill(
    text: String,
    color: Color
) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(UiConfig.Shapes.Badge)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun BatchPendingAnalyticsBanner(
    pendingCount: Int,
    isBusy: Boolean,
    onSyncBatchNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (pendingCount <= 0) return
    val s = LocalAppStrings.current
    Card(
        colors = CardDefaults.cardColors(containerColor = OpticalTeal.copy(alpha = 0.10f)),
        border = BorderStroke(UiConfig.Borders.Thin, OpticalTeal.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(UiConfig.Shapes.CardSmall),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.DynamicFeed,
                contentDescription = null,
                tint = OpticalTeal,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = s.formatText(s.pendingBatchBannerFormat, pendingCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = onSyncBatchNow,
                enabled = !isBusy,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                shape = RoundedCornerShape(UiConfig.Shapes.ButtonCompact),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("analytics_sync_batch_button")
            ) {
                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = s.formatText(s.syncBatchNowBtn, pendingCount),
                    maxLines = 1,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}
