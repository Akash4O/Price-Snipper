package com.pricesniper.app.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pricesniper.app.data.model.Store
import com.pricesniper.app.engine.scraper.PriceScraperEngine
import com.pricesniper.app.engine.scraper.SiteAdapterRegistry
import com.pricesniper.app.ui.components.StoreBadge
import com.pricesniper.app.ui.theme.SniperColors
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchAndAddScreen(
    onAddProduct: (
        title: String,
        url: String,
        store: Store,
        targetPrice: Double,
        quantity: Int,
        autoCodEnabled: Boolean,
        onlyInStock: Boolean,
        minSellerRating: Float,
        initialPrice: Double
    ) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedStore by remember { mutableStateOf(Store.AMAZON_IN) }
    var pasteUrl by remember { mutableStateOf("") }
    var showUrlInput by remember { mutableStateOf(false) }

    var activeWebUrl by remember { mutableStateOf(Store.AMAZON_IN.baseUrl) }
    var currentPageUrl by remember { mutableStateOf(Store.AMAZON_IN.baseUrl) }
    var currentPageTitle by remember { mutableStateOf("") }
    var loadProgress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    var showTrackSheet by remember { mutableStateOf(false) }
    var draftUrl by remember { mutableStateOf("") }
    var draftStore by remember { mutableStateOf(Store.AMAZON_IN) }
    var draftTitle by remember { mutableStateOf("") }
    var draftPrice by remember { mutableStateOf(0.0) }

    fun triggerSearch(store: Store = selectedStore) {
        val raw = searchQuery.trim()
        if (raw.startsWith("http://") || raw.startsWith("https://")) {
            val detected = Store.detectFromUrl(raw) ?: store
            selectedStore = detected
            activeWebUrl = raw
            webViewRef?.loadUrl(raw)
        } else if (raw.isNotEmpty()) {
            selectedStore = store
            val url = store.buildSearchUrl(raw)
            activeWebUrl = url
            webViewRef?.loadUrl(url)
        } else {
            selectedStore = store
            activeWebUrl = store.baseUrl
            webViewRef?.loadUrl(store.baseUrl)
        }
    }

    fun openTrackSheetFromCurrentWebPage() {
        val wv = webViewRef
        val url = currentPageUrl.ifBlank { activeWebUrl }
        val store = Store.detectFromUrl(url) ?: selectedStore
        draftUrl = url
        draftStore = store
        draftTitle = currentPageTitle.ifBlank { "${store.displayName} Product" }
        draftPrice = 0.0

        if (wv != null) {
            val adapter = SiteAdapterRegistry.forStore(store)
            wv.evaluateJavascript(adapter.buildExtractionScript()) { raw ->
                runCatching {
                    val unquoted = if (raw != null && raw.startsWith("\"") && raw.endsWith("\"")) {
                        JSONObject("{\"v\":$raw}").getString("v")
                    } else raw.orEmpty()
                    val json = JSONObject(unquoted)
                    val extractedTitle = json.optString("title", "")
                    val extractedPrice = json.optDouble("price", 0.0)
                    if (extractedTitle.isNotBlank()) draftTitle = extractedTitle.take(120)
                    if (extractedPrice > 0.0) draftPrice = extractedPrice
                }
                showTrackSheet = true
            }
        } else {
            showTrackSheet = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SniperColors.Background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Search & Store selector header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SniperColors.Surface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = if (showUrlInput) pasteUrl else searchQuery,
                        onValueChange = { if (showUrlInput) pasteUrl = it else searchQuery = it },
                        placeholder = {
                            Text(
                                if (showUrlInput) "Paste product URL (Amazon, Flipkart...)"
                                else "Search products across 5 stores...",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                if (showUrlInput) Icons.Default.Link else Icons.Default.Search,
                                contentDescription = null,
                                tint = SniperColors.TextSecondary
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (showUrlInput) {
                                    val clean = pasteUrl.trim()
                                    if (clean.startsWith("http")) {
                                        val detected = Store.detectFromUrl(clean) ?: selectedStore
                                        draftUrl = clean
                                        draftStore = detected
                                        draftTitle = "${detected.displayName} Product"
                                        draftPrice = 0.0
                                        activeWebUrl = clean
                                        webViewRef?.loadUrl(clean)
                                        showTrackSheet = true
                                    }
                                } else {
                                    triggerSearch()
                                }
                            }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SniperColors.ElectricBlue,
                            unfocusedBorderColor = SniperColors.Border,
                            focusedContainerColor = SniperColors.Background,
                            unfocusedContainerColor = SniperColors.Background
                        )
                    )

                    IconButton(
                        onClick = { showUrlInput = !showUrlInput },
                        modifier = Modifier
                            .size(48.dp)
                            .background(
                                if (showUrlInput) SniperColors.BlueContainer else SniperColors.SurfaceElevated,
                                RoundedCornerShape(10.dp)
                            )
                    ) {
                        Icon(
                            if (showUrlInput) Icons.Default.Search else Icons.Default.Link,
                            contentDescription = "Toggle URL paste mode",
                            tint = if (showUrlInput) SniperColors.ElectricBlue else SniperColors.TextSecondary
                        )
                    }
                }

                if (showUrlInput) {
                    Button(
                        onClick = {
                            val clean = pasteUrl.trim()
                            if (clean.startsWith("http")) {
                                val detected = Store.detectFromUrl(clean) ?: selectedStore
                                draftUrl = clean
                                draftStore = detected
                                draftTitle = "${detected.displayName} Product"
                                draftPrice = 0.0
                                activeWebUrl = clean
                                webViewRef?.loadUrl(clean)
                                showTrackSheet = true
                            }
                        },
                        enabled = pasteUrl.trim().startsWith("http"),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = SniperColors.ElectricBlue),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.TrackChanges, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Track Pasted URL", fontWeight = FontWeight.SemiBold)
                    }
                }

                // Store Tabs Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Store.entries.forEach { store ->
                        val isSelected = store == selectedStore
                        FilterChip(
                            selected = isSelected,
                            onClick = { triggerSearch(store) },
                            label = {
                                Text(
                                    text = store.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(store.brandColorHex).copy(alpha = 0.22f),
                                selectedLabelColor = Color(store.brandColorHex),
                                containerColor = SniperColors.Background,
                                labelColor = SniperColors.TextSecondary
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) Color(store.brandColorHex).copy(alpha = 0.7f) else SniperColors.Border
                            )
                        )
                    }
                }
            }

            if (loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = SniperColors.ElectricBlue,
                    trackColor = SniperColors.Border
                )
            }

            // Embedded Live Store WebView
            SearchStoreWebView(
                initialUrl = activeWebUrl,
                modifier = Modifier.weight(1f),
                onWebViewReady = { webViewRef = it },
                onUrlChanged = { url, title ->
                    currentPageUrl = url
                    currentPageTitle = title
                },
                onProgressChanged = { loadProgress = it }
            )
        }

        // One-tap Track This Product FAB
        FloatingActionButton(
            onClick = { openTrackSheetFromCurrentWebPage() },
            containerColor = SniperColors.Emerald,
            contentColor = Color(0xFF04241A),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 18.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.TrackChanges, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(
                    text = "Track This Product",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }

    if (showTrackSheet) {
        TrackProductSheet(
            initialTitle = draftTitle,
            url = draftUrl,
            store = draftStore,
            detectedPrice = draftPrice,
            onDismiss = { showTrackSheet = false },
            onConfirm = { title, targetPrice, qty, autoCod, onlyInStock, minRating ->
                onAddProduct(
                    title,
                    draftUrl,
                    draftStore,
                    targetPrice,
                    qty,
                    autoCod,
                    onlyInStock,
                    minRating,
                    draftPrice
                )
                showTrackSheet = false
                pasteUrl = ""
            }
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SearchStoreWebView(
    initialUrl: String,
    modifier: Modifier = Modifier,
    onWebViewReady: (WebView) -> Unit,
    onUrlChanged: (String, String) -> Unit,
    onProgressChanged: (Int) -> Unit
) {
    AndroidView(
        modifier = modifier.fillMaxWidth(),
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                cm.setAcceptThirdPartyCookies(this, true)

                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.userAgentString = PriceScraperEngine.MOBILE_USER_AGENT
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        onProgressChanged(newProgress)
                    }

                    override fun onReceivedTitle(view: WebView?, title: String?) {
                        onUrlChanged(view?.url.orEmpty(), title.orEmpty())
                    }
                }

                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        if (!url.isNullOrBlank()) onUrlChanged(url, view?.title.orEmpty())
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (!url.isNullOrBlank()) onUrlChanged(url, view?.title.orEmpty())
                        cm.flush()
                    }
                }

                loadUrl(initialUrl)
                onWebViewReady(this)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrackProductSheet(
    initialTitle: String,
    url: String,
    store: Store,
    detectedPrice: Double,
    onDismiss: () -> Unit,
    onConfirm: (
        title: String,
        targetPrice: Double,
        quantity: Int,
        autoCodEnabled: Boolean,
        onlyInStock: Boolean,
        minSellerRating: Float
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember { mutableStateOf(initialTitle) }
    var targetPriceText by remember {
        mutableStateOf(
            if (detectedPrice > 0.0) ((detectedPrice * 0.9).toInt()).toString() else ""
        )
    }
    var quantity by remember { mutableIntStateOf(1) }
    var autoCod by remember { mutableStateOf(false) }
    var onlyInStock by remember { mutableStateOf(true) }
    var minSellerRating by remember { mutableFloatStateOf(0f) }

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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StoreBadge(store = store)
                Text(
                    text = "Track This Product",
                    style = MaterialTheme.typography.titleMedium,
                    color = SniperColors.TextPrimary
                )
            }

            if (detectedPrice > 0.0) {
                Text(
                    text = "Detected current price: ₹${detectedPrice.toInt()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = SniperColors.Emerald,
                    fontWeight = FontWeight.SemiBold
                )
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Product Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SniperColors.ElectricBlue,
                    unfocusedBorderColor = SniperColors.Border
                )
            )

            OutlinedTextField(
                value = targetPriceText,
                onValueChange = { targetPriceText = it.filter { c -> c.isDigit() || c == '.' } },
                label = { Text("Target Price (₹)") },
                placeholder = { Text("e.g. 1499") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SniperColors.ElectricBlue,
                    unfocusedBorderColor = SniperColors.Border
                )
            )

            // Quantity stepper (1-10)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Quantity", style = MaterialTheme.typography.bodyMedium, color = SniperColors.TextPrimary)
                    Text("1 to 10 units per order", style = MaterialTheme.typography.labelSmall, color = SniperColors.TextMuted)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { if (quantity > 1) quantity-- },
                        enabled = quantity > 1
                    ) {
                        Icon(Icons.Default.Remove, "Decrease", tint = SniperColors.TextPrimary)
                    }
                    Text(
                        text = "$quantity",
                        style = MaterialTheme.typography.titleMedium,
                        color = SniperColors.ElectricBlue,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    IconButton(
                        onClick = { if (quantity < 10) quantity++ },
                        enabled = quantity < 10
                    ) {
                        Icon(Icons.Default.Add, "Increase", tint = SniperColors.TextPrimary)
                    }
                }
            }

            // Auto-COD toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SniperColors.Background, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Default.Bolt,
                        contentDescription = null,
                        tint = if (autoCod) SniperColors.Emerald else SniperColors.TextMuted
                    )
                    Column {
                        Text(
                            text = "Enable Auto-COD",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SniperColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Runs cancel countdown & daily spend cap first",
                            style = MaterialTheme.typography.labelSmall,
                            color = SniperColors.TextMuted
                        )
                    }
                }
                Switch(
                    checked = autoCod,
                    onCheckedChange = { autoCod = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF04241A),
                        checkedTrackColor = SniperColors.Emerald
                    )
                )
            }

            // Only In-Stock toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Only trigger when In-Stock", color = SniperColors.TextPrimary)
                Switch(checked = onlyInStock, onCheckedChange = { onlyInStock = it })
            }

            // Min seller rating
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Minimum Seller Rating", style = MaterialTheme.typography.bodySmall, color = SniperColors.TextSecondary)
                    Text(
                        text = if (minSellerRating <= 0f) "Any" else "${"%.1f".format(minSellerRating)}★+",
                        style = MaterialTheme.typography.labelMedium,
                        color = SniperColors.Amber
                    )
                }
                Slider(
                    value = minSellerRating,
                    onValueChange = { minSellerRating = (it * 2).toInt() / 2f },
                    valueRange = 0f..5f,
                    steps = 9,
                    colors = SliderDefaults.colors(
                        thumbColor = SniperColors.Amber,
                        activeTrackColor = SniperColors.Amber
                    )
                )
            }

            val parsedTarget = targetPriceText.toDoubleOrNull() ?: 0.0
            Button(
                onClick = {
                    onConfirm(
                        title.ifBlank { "${store.displayName} Product" },
                        parsedTarget,
                        quantity,
                        autoCod,
                        onlyInStock,
                        minSellerRating
                    )
                },
                enabled = parsedTarget > 0.0 && url.startsWith("http"),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SniperColors.Emerald),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                Text(
                    text = "Start Tracking at ${if (parsedTarget > 0) "₹${parsedTarget.toInt()}" else "Target"}",
                    color = Color(0xFF04241A),
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
