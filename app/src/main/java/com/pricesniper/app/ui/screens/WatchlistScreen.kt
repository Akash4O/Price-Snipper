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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.ShoppingCartCheckout
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pricesniper.app.data.local.StoreListingEntity
import com.pricesniper.app.data.local.TrackedProductEntity
import com.pricesniper.app.data.model.Store
import com.pricesniper.app.data.prefs.SniperSettings
import com.pricesniper.app.ui.WebViewActivity
import com.pricesniper.app.ui.components.SniperCard
import com.pricesniper.app.ui.components.StatusPill
import com.pricesniper.app.ui.components.StoreBadge
import com.pricesniper.app.ui.components.formatRelativeTime
import com.pricesniper.app.ui.components.formatRupees
import com.pricesniper.app.ui.theme.SniperColors

@Composable
fun WatchlistScreen(
    products: List<TrackedProductEntity>,
    listings: List<StoreListingEntity>,
    checkingIds: Set<Long>,
    isCheckingAll: Boolean,
    todaySpend: Double,
    settings: SniperSettings,
    onCheckNow: (TrackedProductEntity) -> Unit,
    onCheckAll: () -> Unit,
    onToggleAutoCod: (TrackedProductEntity, Boolean) -> Unit,
    onRearm: (TrackedProductEntity) -> Unit,
    onUpdateProduct: (TrackedProductEntity) -> Unit,
    onDeleteProduct: (TrackedProductEntity) -> Unit,
    onUpsertListing: (Long, Store, String) -> Unit,
    onDeleteListing: (Long, Long) -> Unit,
    onNavigateToSearch: () -> Unit
) {
    val context = LocalContext.current
    var editingProduct by remember { mutableStateOf<TrackedProductEntity?>(null) }

    val dealsFound = products.count { product ->
        val pListings = listings.filter { it.productId == product.id }
        pListings.any { it.currentPrice > 0.0 && it.currentPrice <= product.targetPrice && it.inStock }
    }
    val armedCount = products.count { it.autoCodEnabled && !it.orderAttempted }
    val spendRatio = if (settings.maxDailySpendCap > 0) {
        (todaySpend / settings.maxDailySpendCap).toFloat().coerceIn(0f, 1f)
    } else 1f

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
                        text = "Watchlist",
                        style = MaterialTheme.typography.headlineSmall,
                        color = SniperColors.TextPrimary
                    )
                    Text(
                        text = "Polling every ${settings.pollingIntervalMinutes}m" +
                            if (settings.wifiOnly) " · Wi-Fi only" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = SniperColors.TextSecondary
                    )
                }
                Button(
                    onClick = onCheckAll,
                    enabled = !isCheckingAll && products.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = SniperColors.ElectricBlue),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    if (isCheckingAll) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Check All", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Stats + Daily Spend Cap HUD
        item {
            SniperCard {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricTile("TRACKED", "${products.size}", SniperColors.ElectricBlue, Modifier.weight(1f))
                        MetricTile("DEALS HIT", "$dealsFound", SniperColors.Emerald, Modifier.weight(1f))
                        MetricTile("AUTO-COD", "$armedCount", SniperColors.Amber, Modifier.weight(1f))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Daily Spend Cap", style = MaterialTheme.typography.labelMedium, color = SniperColors.TextSecondary)
                            Text(
                                "${formatRupees(todaySpend)} / ${formatRupees(settings.maxDailySpendCap)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (spendRatio >= 0.9f) SniperColors.Crimson else SniperColors.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        LinearProgressIndicator(
                            progress = { spendRatio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = when {
                                spendRatio >= 0.9f -> SniperColors.Crimson
                                spendRatio >= 0.7f -> SniperColors.Amber
                                else -> SniperColors.Emerald
                            },
                            trackColor = SniperColors.Border
                        )
                    }
                }
            }
        }

        if (products.isEmpty()) {
            item {
                SniperCard(modifier = Modifier.padding(top = 8.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.TrackChanges, null, tint = SniperColors.ElectricBlue, modifier = Modifier.size(44.dp))
                        Text("No products tracked yet", style = MaterialTheme.typography.titleMedium, color = SniperColors.TextPrimary)
                        Text(
                            "Search once in the Search tab to track a product across Amazon.in, Flipkart, Croma, Reliance Digital, and Myntra under one card.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SniperColors.TextSecondary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = onNavigateToSearch,
                            colors = ButtonDefaults.buttonColors(containerColor = SniperColors.ElectricBlue),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Search All 5 Stores")
                        }
                    }
                }
            }
        } else {
            items(products, key = { it.id }) { product ->
                val productListings = listings
                    .filter { it.productId == product.id }
                    .sortedBy { if (it.currentPrice > 0.0 && it.inStock) it.currentPrice else Double.MAX_VALUE }
                UnifiedWatchlistCard(
                    product = product,
                    storeListings = productListings,
                    isChecking = checkingIds.contains(product.id),
                    onCheckNow = { onCheckNow(product) },
                    onToggleAutoCod = { onToggleAutoCod(product, it) },
                    onRearm = { onRearm(product) },
                    onEdit = { editingProduct = product },
                    onOpenListing = { listing ->
                        context.startActivity(
                            WebViewActivity.createBrowseIntent(
                                context = context,
                                url = listing.productUrl,
                                title = listing.matchedTitle.ifBlank { product.displayName },
                                storeId = listing.storeName
                            )
                        )
                    },
                    onCheckoutWinner = { listing ->
                        context.startActivity(
                            WebViewActivity.createAutoCodIntent(
                                context = context,
                                productId = product.id,
                                productTitle = product.displayName,
                                productUrl = listing.productUrl,
                                store = Store.fromName(listing.storeName),
                                currentPrice = listing.currentPrice,
                                targetPrice = product.targetPrice,
                                quantity = product.quantity
                            )
                        )
                    }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    editingProduct?.let { product ->
        val productListings = listings.filter { it.productId == product.id }
        EditUnifiedProductSheet(
            product = product,
            listings = productListings,
            onDismiss = { editingProduct = null },
            onSave = { updated ->
                onUpdateProduct(updated)
                editingProduct = null
            },
            onDelete = {
                onDeleteProduct(product)
                editingProduct = null
            },
            onUpsertListing = { store, url -> onUpsertListing(product.id, store, url) },
            onDeleteListing = { listingId -> onDeleteListing(product.id, listingId) }
        )
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(SniperColors.Background)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = SniperColors.TextMuted)
        Text(value, style = MaterialTheme.typography.titleMedium, color = accent, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun UnifiedWatchlistCard(
    product: TrackedProductEntity,
    storeListings: List<StoreListingEntity>,
    isChecking: Boolean,
    onCheckNow: () -> Unit,
    onToggleAutoCod: (Boolean) -> Unit,
    onRearm: () -> Unit,
    onEdit: () -> Unit,
    onOpenListing: (StoreListingEntity) -> Unit,
    onCheckoutWinner: (StoreListingEntity) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    val bestListing = storeListings
        .filter { it.currentPrice > 0.0 && it.inStock }
        .minByOrNull { it.currentPrice }
        ?: storeListings.firstOrNull { it.currentPrice > 0.0 }
        ?: storeListings.firstOrNull()

    val bestStore = if (product.bestStore.isNotBlank()) {
        Store.fromName(product.bestStore)
    } else {
        bestListing?.let { Store.fromName(it.storeName) } ?: Store.AMAZON_IN
    }

    val lowestPrice = bestListing?.currentPrice ?: product.lowestCurrentPrice
    val isDeal = bestListing != null &&
        bestListing.inStock &&
        bestListing.currentPrice > 0.0 &&
        bestListing.currentPrice <= product.targetPrice
    val allOutOfStock = storeListings.isNotEmpty() &&
        storeListings.all { !it.inStock && it.lastCheckedAt > 0L }

    val borderColor = when {
        isDeal -> SniperColors.Emerald.copy(alpha = 0.7f)
        allOutOfStock -> SniperColors.Crimson.copy(alpha = 0.55f)
        else -> SniperColors.Border
    }

    SniperCard(borderColor = borderColor) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top badges + edit
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StoreBadge(store = bestStore)
                    StatusPill(
                        text = "${storeListings.size} STORE${if (storeListings.size == 1) "" else "S"}",
                        color = SniperColors.TextSecondary,
                        backgroundColor = SniperColors.SurfaceElevated
                    )
                    when {
                        isDeal -> StatusPill("DEAL HIT", SniperColors.Emerald, SniperColors.EmeraldContainer)
                        allOutOfStock -> StatusPill("ALL OOS", SniperColors.Crimson, SniperColors.CrimsonContainer)
                        product.orderAttempted -> StatusPill("TRIGGERED", SniperColors.Amber, SniperColors.AmberContainer)
                    }
                }
                IconButton(onClick = onEdit, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Edit, "Edit", tint = SniperColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
            }

            // Product display name
            Text(
                text = product.displayName,
                style = MaterialTheme.typography.titleMedium,
                color = SniperColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            // Lowest Price + Best Store vs Target
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SniperColors.Background)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("LOWEST PRICE", style = MaterialTheme.typography.labelSmall, color = SniperColors.TextMuted)
                    Text(
                        text = formatRupees(lowestPrice),
                        style = MaterialTheme.typography.headlineSmall,
                        color = when {
                            isDeal -> SniperColors.Emerald
                            allOutOfStock -> SniperColors.Crimson
                            else -> SniperColors.TextPrimary
                        },
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (lowestPrice > 0.0) "on ${bestStore.displayName}" else "Awaiting first check",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(bestStore.brandColorHex),
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("TARGET · QTY ${product.quantity}", style = MaterialTheme.typography.labelSmall, color = SniperColors.TextMuted)
                    Text(
                        text = formatRupees(product.targetPrice),
                        style = MaterialTheme.typography.titleMedium,
                        color = SniperColors.ElectricBlue,
                        fontWeight = FontWeight.Bold
                    )
                    if (product.lowestPriceFound > 0.0) {
                        Text(
                            text = "All-time low: ${formatRupees(product.lowestPriceFound)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = SniperColors.TextSecondary
                        )
                    }
                }
            }

            // Side-by-side store summary strip (expandable)
            if (storeListings.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(SniperColors.SurfaceElevated.copy(alpha = 0.6f))
                        .clickable { expanded = !expanded }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val summaryLine = storeListings.joinToString("  |  ") { listing ->
                            val st = Store.fromName(listing.storeName)
                            val priceTxt = when {
                                listing.currentPrice <= 0.0 -> "—"
                                !listing.inStock -> "OOS"
                                else -> formatRupees(listing.currentPrice)
                            }
                            "${st.displayName}: $priceTxt"
                        }
                        Text(
                            text = summaryLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = SniperColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Expand store prices",
                            tint = SniperColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AnimatedVisibility(visible = expanded) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            storeListings.forEach { listing ->
                                val st = Store.fromName(listing.storeName)
                                val isBest = bestListing?.id == listing.id && listing.currentPrice > 0.0
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(SniperColors.Background)
                                        .clickable { onOpenListing(listing) }
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        StoreBadge(st)
                                        Text(
                                            text = listing.matchedTitle.ifBlank { st.displayName },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SniperColors.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = when {
                                                listing.currentPrice <= 0.0 -> "Pending"
                                                !listing.inStock -> "OOS"
                                                else -> formatRupees(listing.currentPrice)
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = when {
                                                !listing.inStock -> SniperColors.Crimson
                                                isBest && listing.currentPrice <= product.targetPrice -> SniperColors.Emerald
                                                isBest -> SniperColors.ElectricBlue
                                                else -> SniperColors.TextPrimary
                                            },
                                            fontWeight = FontWeight.Bold
                                        )
                                        Icon(
                                            Icons.AutoMirrored.Filled.OpenInNew,
                                            contentDescription = "Open store page",
                                            tint = SniperColors.TextMuted,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Meta + Auto-COD Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Checked ${formatRelativeTime(product.lastCheckedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = SniperColors.TextMuted
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Bolt,
                            null,
                            tint = if (product.autoCodEnabled) SniperColors.Emerald else SniperColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            "Auto-COD",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (product.autoCodEnabled) SniperColors.Emerald else SniperColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = product.autoCodEnabled,
                        onCheckedChange = onToggleAutoCod,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF04241A),
                            checkedTrackColor = SniperColors.Emerald,
                            uncheckedTrackColor = SniperColors.SurfaceElevated,
                            uncheckedBorderColor = SniperColors.Border
                        )
                    )
                }
            }

            // Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onCheckNow,
                    enabled = !isChecking,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = SniperColors.ElectricBlue),
                    shape = RoundedCornerShape(9.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Checking...")
                    } else {
                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Check Now", fontWeight = FontWeight.SemiBold)
                    }
                }

                if (product.orderAttempted) {
                    OutlinedButton(
                        onClick = onRearm,
                        border = BorderStroke(1.dp, SniperColors.Amber.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(9.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Replay, null, modifier = Modifier.size(15.dp), tint = SniperColors.Amber)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Re-arm", color = SniperColors.Amber)
                    }
                } else if (isDeal && bestListing != null) {
                    OutlinedButton(
                        onClick = { onCheckoutWinner(bestListing) },
                        border = BorderStroke(1.dp, SniperColors.Emerald.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(9.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.ShoppingCartCheckout, null, modifier = Modifier.size(15.dp), tint = SniperColors.Emerald)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("COD Best", color = SniperColors.Emerald)
                    }
                } else if (bestListing != null) {
                    OutlinedButton(
                        onClick = { onOpenListing(bestListing) },
                        border = BorderStroke(1.dp, SniperColors.Border),
                        shape = RoundedCornerShape(9.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(15.dp), tint = SniperColors.TextSecondary)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditUnifiedProductSheet(
    product: TrackedProductEntity,
    listings: List<StoreListingEntity>,
    onDismiss: () -> Unit,
    onSave: (TrackedProductEntity) -> Unit,
    onDelete: () -> Unit,
    onUpsertListing: (Store, String) -> Unit,
    onDeleteListing: (Long) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var displayName by remember { mutableStateOf(product.displayName) }
    var targetText by remember { mutableStateOf(product.targetPrice.toInt().toString()) }
    var qty by remember { mutableIntStateOf(product.quantity) }
    var autoCod by remember { mutableStateOf(product.autoCodEnabled) }
    var onlyInStock by remember { mutableStateOf(product.onlyInStock) }
    var selectedAddStore by remember { mutableStateOf(Store.AMAZON_IN) }
    var newUrl by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SniperColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Edit Tracked Product", style = MaterialTheme.typography.titleMedium, color = SniperColors.TextPrimary)

            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = { Text("Product Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = targetText,
                    onValueChange = { targetText = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text("Target Price (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = qty.toString(),
                    onValueChange = { it.toIntOrNull()?.let { n -> qty = n.coerceIn(1, 10) } },
                    label = { Text("Qty") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.width(84.dp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Enable Auto-COD", color = SniperColors.TextPrimary)
                Switch(checked = autoCod, onCheckedChange = { autoCod = it })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Only In-Stock", color = SniperColors.TextPrimary)
                Switch(checked = onlyInStock, onCheckedChange = { onlyInStock = it })
            }

            Text("Linked Store Listings (${listings.size})", style = MaterialTheme.typography.labelMedium, color = SniperColors.TextSecondary)
            listings.forEach { listing ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(SniperColors.Background)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        StoreBadge(Store.fromName(listing.storeName))
                        Text(
                            text = if (listing.currentPrice > 0) formatRupees(listing.currentPrice) else "Pending",
                            style = MaterialTheme.typography.bodySmall,
                            color = SniperColors.TextPrimary
                        )
                    }
                    IconButton(onClick = { onDeleteListing(listing.id) }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.DeleteOutline, null, tint = SniperColors.Crimson, modifier = Modifier.size(16.dp))
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Store.entries.forEach { store ->
                    FilterChip(
                        selected = selectedAddStore == store,
                        onClick = { selectedAddStore = store },
                        label = { Text(store.shortBadge, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(store.brandColorHex).copy(alpha = 0.25f),
                            selectedLabelColor = Color(store.brandColorHex),
                            containerColor = SniperColors.Background,
                            labelColor = SniperColors.TextSecondary
                        )
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newUrl,
                    onValueChange = {
                        newUrl = it
                        Store.detectFromUrl(it)?.let { detected -> selectedAddStore = detected }
                    },
                    placeholder = { Text("Add / replace store URL") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        if (newUrl.trim().startsWith("http")) {
                            onUpsertListing(selectedAddStore, newUrl.trim())
                            newUrl = ""
                        }
                    }
                ) {
                    Icon(Icons.Default.AddLink, "Save store link", tint = SniperColors.ElectricBlue)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, null, tint = SniperColors.Crimson, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Delete", color = SniperColors.Crimson)
                }
                Spacer(modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    onClick = {
                        val target = targetText.toDoubleOrNull() ?: product.targetPrice
                        onSave(
                            product.copy(
                                displayName = displayName.ifBlank { product.displayName },
                                targetPrice = target,
                                quantity = qty,
                                autoCodEnabled = autoCod,
                                onlyInStock = onlyInStock
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SniperColors.ElectricBlue)
                ) {
                    Text("Save")
                }
            }
        }
    }
}
