package com.wojtek.jagiellonskie.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wojtek.jagiellonskie.domain.model.ShoppingCategory
import com.wojtek.jagiellonskie.domain.model.SyncStatus

@Composable
fun SyncStatusBadge(
    status: SyncStatus,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val (dotColor, label) = when (status) {
        SyncStatus.Live -> Color(0xFF2E7D32) to "Na żywo"
        SyncStatus.Syncing -> MaterialTheme.colorScheme.tertiary to "Synchronizacja…"
        SyncStatus.Idle -> MaterialTheme.colorScheme.outline to "Zsynchronizowano"
        is SyncStatus.OfflineOrError -> MaterialTheme.colorScheme.error to "Offline / błąd"
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (status is SyncStatus.OfflineOrError && onRetry != null) {
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier.height(24.dp),
                ) {
                    Text(
                        text = "Ponów",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

@Composable
fun CategorySelectorRow(
    selected: ShoppingCategory?,
    onSelect: (ShoppingCategory?) -> Unit,
    includeAllOption: Boolean = false,
    allOptionLabel: String = "Wszystkie",
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (includeAllOption) {
            FilterChip(
                selected = selected == null,
                onClick = { onSelect(null) },
                label = { Text(allOptionLabel) },
            )
        }
        ShoppingCategory.entries.forEach { category ->
            val isSelected = selected == category
            FilterChip(
                selected = isSelected,
                onClick = {
                    onSelect(if (isSelected && !includeAllOption) null else category)
                },
                label = { Text(category.labelPl) },
            )
        }
    }
}

@Composable
fun EmptyStatePanel(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
