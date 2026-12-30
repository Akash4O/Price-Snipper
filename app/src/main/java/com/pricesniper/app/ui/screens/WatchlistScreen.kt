package com.pricesniper.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.ShoppingCartCheckout
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.pricesniper.app.data.local.ProductListingEntity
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchlistScreen(
    products: List<TrackedProductEntity>,
    listings: List<ProductListingEntity>,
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
    onAddListing: (Long, String) -> Unit,
    onDeleteListing: (Long) -> Unit,
    onNavigateToSearch: () -> Unit
) {
    val context = LocalContext.current
    var editingProduct by remember { mutableStateOf<TrackedProductEntity?>(null) }

    val dealsFound = products.count { it.currentPrice > 0.0 && it.currentPrice <= it.targetPrice && it.inStock }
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
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Check All", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Daily Spend Cap & Quick Stats HUD
        item {
            SniperCard(containerColor = SniperColors.Surface) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricTile(
                            label = "TRACKED",
                            value = "${products.size}",
                            accent = SniperColors.ElectricBlue,
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = "DEALS HIT",
                            value = "$dealsFound",
                            accent = SniperColors.Emerald,
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = "AUTO-COD",
                            value = "$armedCount",
                            accent = SniperColors.Amber,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Daily Spend Cap",
                                style = MaterialTheme.typography.labelMedium,
                                color = SniperColors.TextSecondary
                            )
                            Text(
                                text = "${formatRupees(todaySpend)} / ${formatRupees(settings.maxDailySpendCap)}",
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
                SniperCard(
                    modifier = Modifier.padding(top = 8.dp),
                    borderColor = SniperColors.Border
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Default.TrackChanges,
                            contentDescription = null,
                            tint = SniperColors.ElectricBlue,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "No products tracked yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = SniperColors.TextPrimary
                        )
                        Text(
                            text = "Search Amazon.in, Flipkart, Croma, Reliance Digital, or Myntra — or paste a direct product URL to start sniping prices.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SniperColors.TextSecondary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = onNavigateToSearch,
                            colors = ButtonDefaults.buttonColors(containerColor = SniperColors.ElectricBlue),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Search & Add Product")
                        }
                    }
                }
            }
        } else {
            items(products, key = { it.id }) { product ->
                val productListings = listings.filter { it.productId == product.id }
                WatchlistItemCard(
                    product = product,
                    extraStoreCount = productListings.size,
                    isChecking = checkingIds.contains(product.id),
                    onCheckNow = { onCheckNow(product) },
                    onToggleAutoCod = { onToggleAutoCod(product, it) },
                    onRearm = { onRearm(product) },
                    onEdit = { editingProduct = product },
                    onOpenWebView = {
                        context.startActivity(
                            WebViewActivity.createBrowseIntent(
                                context = context,
                                url = product.url,
                                title = product.title,
                                storeId = product.bestStoreId
                            )
                        )
                    },
                    onLaunchCheckout = {
                        context.startActivity(
                            WebViewActivity.createAutoCodIntent(
                                context = context,
                                productId = product.id,
                                productTitle = product.title,
                                productUrl = product.url,
                                store = Store.fromId(product.bestStoreId),
                                currentPrice = product.currentPrice,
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
        EditProductSheet(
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
            onAddListing = { url -> onAddListing(product.id, url) },
            onDeleteListing = onDeleteListing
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
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = SniperColors.TextMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = accent,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun WatchlistItemCard(
    product: TrackedProductEntity,
    extraStoreCount: Int,
    isChecking: Boolean,
    onCheckNow: () -> Unit,
    onToggleAutoCod: (Boolean) -> Unit,
    onRearm: () -> Unit,
    onEdit: () -> Unit,
    onOpenWebView: () -> Unit,
    onLaunchCheckout: () -> Unit
) {
    val bestStore = Store.fromId(product.bestStoreId)
    val isDeal = product.currentPrice > 0.0 && product.currentPrice <= product.targetPrice && product.inStock
    val isOutOfStock = !product.inStock && product.lastCheckedAt > 0L

    val borderColor = when {
        isDeal -> SniperColors.Emerald.copy(alpha = 0.7f)
        isOutOfStock -> SniperColors.Crimson.copy(alpha = 0.55f)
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StoreBadge(store = bestStore)
                    if (extraStoreCount > 0) {
                        StatusPill(
                            text = "+$extraStoreCount store${if (extraStoreCount == 1) "" else "s"}",
                            color = SniperColors.TextSecondary,
                            backgroundColor = SniperColors.SurfaceElevated
                        )
                    }
                    when {
                        isDeal -> StatusPill("DEAL HIT", SniperColors.Emerald, SniperColors.EmeraldContainer)
                        isOutOfStock -> StatusPill("OUT OF STOCK", SniperColors.Crimson, SniperColors.CrimsonContainer)
                        product.orderAttempted -> StatusPill("TRIGGERED", SniperColors.Amber, SniperColors.AmberContainer)
                    }
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = "Edit product",
                        tint = SniperColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Title
            Text(
                text = product.title,
                style = MaterialTheme.typography.titleMedium,
                color = SniperColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { onOpenWebView() }
            )

            // Price Row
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
                    Text(
                        text = "LOWEST LIVE",
                        style = MaterialTheme.typography.labelSmall,
                        color = SniperColors.TextMuted
                    )
                    Text(
                        text = formatRupees(product.currentPrice),
                        style = MaterialTheme.typography.headlineSmall,
                        color = when {
                            isDeal -> SniperColors.Emerald
                            isOutOfStock -> SniperColors.Crimson
                            else -> SniperColors.TextPrimary
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "TARGET · QTY ${product.quantity}",
                        style = MaterialTheme.typography.labelSmall,
                        color = SniperColors.TextMuted
                    )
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

            // Meta info + Auto-COD Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Checked ${formatRelativeTime(product.lastCheckedAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = SniperColors.TextMuted
                    )
                    if (product.sellerName.isNotBlank()) {
                        Text(
                            text = "Seller: ${product.sellerName}" +
                                if (product.sellerRating > 0f) " (${product.sellerRating}★)" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = SniperColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Bolt,
                            contentDescription = null,
                            tint = if (product.autoCodEnabled) SniperColors.Emerald else SniperColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Auto-COD",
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

            // Action Buttons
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
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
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
                } else if (isDeal) {
                    OutlinedButton(
                        onClick = onLaunchCheckout,
                        border = BorderStroke(1.dp, SniperColors.Emerald.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(9.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            Icons.Default.ShoppingCartCheckout,
                            null,
                            modifier = Modifier.size(15.dp),
                            tint = SniperColors.Emerald
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("COD Now", color = SniperColors.Emerald)
                    }
                } else {
                    OutlinedButton(
                        onClick = onOpenWebView,
                        border = BorderStroke(1.dp, SniperColors.Border),
                        shape = RoundedCornerShape(9.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.OpenInNew, null, modifier = Modifier.size(15.dp), tint = SniperColors.TextSecondary)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditProductSheet(
    product: TrackedProductEntity,
    listings: List<ProductListingEntity>,
    onDismiss: () -> Unit,
    onSave: (TrackedProductEntity) -> Unit,
    onDelete: () -> Unit,
    onAddListing: (String) -> Unit,
    onDeleteListing: (Long) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember { mutableStateOf(product.title) }
    var targetText by remember { mutableStateOf(product.targetPrice.toInt().toString()) }
    var qty by remember { mutableIntStateOf(product.quantity) }
    var autoCod by remember { mutableStateOf(product.autoCodEnabled) }
    var onlyInStock by remember { mutableStateOf(product.onlyInStock) }
    var altUrl by remember { mutableStateOf("") }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Edit Tracked Item",
                style = MaterialTheme.typography.titleMedium,
                color = SniperColors.TextPrimary
            )

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Product Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SniperColors.ElectricBlue,
                    unfocusedBorderColor = SniperColors.Border
                )
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = targetText,
                    onValueChange = { targetText = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text("Target Price (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SniperColors.ElectricBlue,
                        unfocusedBorderColor = SniperColors.Border
                    )
                )
                OutlinedTextField(
                    value = qty.toString(),
                    onValueChange = {
                        val parsed = it.toIntOrNull()
                        if (parsed != null) qty = parsed.coerceIn(1, 10)
                    },
                    label = { Text("Qty (1-10)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.width(100.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SniperColors.ElectricBlue,
                        unfocusedBorderColor = SniperColors.Border
                    )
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

            // Cross-store comparison links
            Text(
                text = "Compare Additional Stores",
                style = MaterialTheme.typography.labelMedium,
                color = SniperColors.TextSecondary
            )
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
                        StoreBadge(Store.fromId(listing.storeId))
                        Text(
                            text = if (listing.lastPrice > 0) formatRupees(listing.lastPrice) else "Pending check",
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = altUrl,
                    onValueChange = { altUrl = it },
                    placeholder = { Text("Paste another store URL") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SniperColors.ElectricBlue,
                        unfocusedBorderColor = SniperColors.Border
                    )
                )
                IconButton(
                    onClick = {
                        if (altUrl.isNotBlank()) {
                            onAddListing(altUrl)
                            altUrl = ""
                        }
                    }
                ) {
                    Icon(Icons.Default.AddLink, "Add store link", tint = SniperColors.ElectricBlue)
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
                OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(10.dp)) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val target = targetText.toDoubleOrNull() ?: product.targetPrice
                        onSave(
                            product.copy(
                                title = title.ifBlank { product.title },
                                targetPrice = target,
                                quantity = qty,
                                autoCodEnabled = autoCod,
                                onlyInStock = onlyInStock
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SniperColors.ElectricBlue),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Save")
                }
            }
        }
    }
}
