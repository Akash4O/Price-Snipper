package com.pricesniper.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pricesniper.app.data.local.OrderAttemptEntity
import com.pricesniper.app.data.local.PriceHistoryEntity
import com.pricesniper.app.data.local.TrackedProductEntity
import com.pricesniper.app.data.model.OrderStatus
import com.pricesniper.app.data.model.Store
import com.pricesniper.app.ui.components.PriceSparkline
import com.pricesniper.app.ui.components.SniperCard
import com.pricesniper.app.ui.components.StatusPill
import com.pricesniper.app.ui.components.StoreBadge
import com.pricesniper.app.ui.components.formatExactTimestamp
import com.pricesniper.app.ui.components.formatRupees
import com.pricesniper.app.ui.components.statusColors
import com.pricesniper.app.ui.theme.SniperColors

private enum class ActivityFilter(val label: String) {
    ALL("All"),
    ORDERS("Orders"),
    DROPS("Price Drops"),
    HISTORY("Price History")
}

@Composable
fun ActivityAndOrdersScreen(
    attempts: List<OrderAttemptEntity>,
    products: List<TrackedProductEntity>,
    priceHistory: List<PriceHistoryEntity>,
    onClearLogs: () -> Unit
) {
    var filter by remember { mutableStateOf(ActivityFilter.ALL) }
    var expandedProductId by remember { mutableStateOf<Long?>(null) }

    val filteredAttempts = remember(attempts, filter) {
        when (filter) {
            ActivityFilter.ALL -> attempts
            ActivityFilter.ORDERS -> attempts.filter {
                OrderStatus.fromName(it.status) in listOf(
                    OrderStatus.SUCCESS,
                    OrderStatus.PAUSED_CAPTCHA,
                    OrderStatus.CANCELLED_BY_USER,
                    OrderStatus.FAILED,
                    OrderStatus.CAP_REACHED
                )
            }
            ActivityFilter.DROPS -> attempts.filter {
                OrderStatus.fromName(it.status) == OrderStatus.PRICE_DROP
            }
            ActivityFilter.HISTORY -> emptyList()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SniperColors.Background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Activity & Orders",
                        style = MaterialTheme.typography.headlineSmall,
                        color = SniperColors.TextPrimary
                    )
                    Text(
                        text = "${attempts.size} events · ${priceHistory.size} price snapshots",
                        style = MaterialTheme.typography.bodySmall,
                        color = SniperColors.TextSecondary
                    )
                }
                if (attempts.isNotEmpty()) {
                    IconButton(onClick = onClearLogs) {
                        Icon(
                            Icons.Default.DeleteSweep,
                            contentDescription = "Clear logs",
                            tint = SniperColors.TextSecondary
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActivityFilter.entries.forEach { tab ->
                    val selected = filter == tab
                    FilterChip(
                        selected = selected,
                        onClick = { filter = tab },
                        label = {
                            Text(
                                text = tab.label,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SniperColors.BlueContainer,
                            selectedLabelColor = SniperColors.ElectricBlue,
                            containerColor = SniperColors.Surface,
                            labelColor = SniperColors.TextSecondary
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (selected) SniperColors.ElectricBlue.copy(alpha = 0.6f) else SniperColors.Border
                        )
                    )
                }
            }
        }

        if (filter == ActivityFilter.HISTORY) {
            if (products.isEmpty()) {
                item {
                    EmptyActivityCard(
                        icon = Icons.AutoMirrored.Filled.ShowChart,
                        title = "No price history yet",
                        subtitle = "Track products and run price checks to plot sparklines here."
                    )
                }
            } else {
                items(products, key = { "hist_${it.id}" }) { product ->
                    val snapshots = priceHistory
                        .filter { it.productId == product.id }
                        .sortedBy { it.checkedAt }
                    val expanded = expandedProductId == product.id
                    ProductHistoryCard(
                        product = product,
                        snapshots = snapshots,
                        expanded = expanded,
                        onToggle = {
                            expandedProductId = if (expanded) null else product.id
                        }
                    )
                }
            }
        } else {
            if (filteredAttempts.isEmpty()) {
                item {
                    EmptyActivityCard(
                        icon = Icons.Default.History,
                        title = "No activity recorded yet",
                        subtitle = "Price drops, Auto-COD attempts, CAPTCHA pauses, and cancellations appear here chronologically."
                    )
                }
            } else {
                items(filteredAttempts, key = { it.id }) { attempt ->
                    AttemptLogCard(attempt)
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun AttemptLogCard(attempt: OrderAttemptEntity) {
    val status = OrderStatus.fromName(attempt.status)
    val (fg, bg) = statusColors(status)
    val store = Store.fromName(attempt.storeName)

    SniperCard(borderColor = fg.copy(alpha = 0.35f)) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(text = status.label.uppercase(), color = fg, backgroundColor = bg)
                    StoreBadge(store = store)
                }
                Text(
                    text = formatRupees(attempt.totalAmount),
                    style = MaterialTheme.typography.titleSmall,
                    color = SniperColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = attempt.productTitle,
                style = MaterialTheme.typography.titleSmall,
                color = SniperColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = attempt.message,
                style = MaterialTheme.typography.bodySmall,
                color = SniperColors.TextSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${formatRupees(attempt.priceAtAttempt)} × ${attempt.quantity}",
                    style = MaterialTheme.typography.labelSmall,
                    color = SniperColors.TextMuted
                )
                Text(
                    text = formatExactTimestamp(attempt.timestamp),
                    style = MaterialTheme.typography.labelSmall,
                    color = SniperColors.TextMuted
                )
            }
        }
    }
}

@Composable
private fun ProductHistoryCard(
    product: TrackedProductEntity,
    snapshots: List<PriceHistoryEntity>,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    SniperCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggle() }
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = product.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = SniperColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${snapshots.size} check${if (snapshots.size == 1) "" else "s"} · " +
                            "Target ${formatRupees(product.targetPrice)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = SniperColors.TextSecondary
                    )
                }
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = SniperColors.TextSecondary
                )
            }

            if (snapshots.isNotEmpty()) {
                PriceSparkline(
                    prices = snapshots.map { it.price },
                    targetPrice = product.targetPrice
                )
            } else {
                Text(
                    text = "Run a price check to start building history.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SniperColors.TextMuted
                )
            }

            AnimatedVisibility(visible = expanded && snapshots.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    snapshots.asReversed().take(12).forEach { snap ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(SniperColors.Background)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StoreBadge(Store.fromName(snap.storeName))
                                Text(
                                    text = formatExactTimestamp(snap.checkedAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SniperColors.TextMuted
                                )
                            }
                            Text(
                                text = formatRupees(snap.price) + if (!snap.inStock) " (OOS)" else "",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (snap.price <= product.targetPrice && snap.inStock) {
                                    SniperColors.Emerald
                                } else {
                                    SniperColors.TextPrimary
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyActivityCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    SniperCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, null, tint = SniperColors.ElectricBlue, modifier = Modifier.size(40.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = SniperColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SniperColors.TextSecondary)
        }
    }
}
