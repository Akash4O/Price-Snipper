package com.pricesniper.app.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pricesniper.app.data.model.Store
import com.pricesniper.app.data.repository.StoreMatchDraft
import com.pricesniper.app.engine.scraper.PriceScraperEngine
import com.pricesniper.app.engine.scraper.SiteAdapterRegistry
import com.pricesniper.app.engine.scraper.StoreSearchResult
import com.pricesniper.app.engine.scraper.StoreSearchStatus
import com.pricesniper.app.ui.MultiSearchUiState
import com.pricesniper.app.ui.WebViewActivity
import com.pricesniper.app.ui.components.SniperCard
import com.pricesniper.app.ui.components.StatusPill
import com.pricesniper.app.ui.components.StoreBadge
import com.pricesniper.app.ui.components.formatRupees
import com.pricesniper.app.ui.theme.SniperColors
import org.json.JSONObject

private enum class SearchMode(val label: String) {
    UNIFIED("1-Search All 5"),
    BROWSE("Browse Store"),
    DIRECT_URL("Paste URL")
}

@Composable
fun SearchAndAddScreen(
    multiSearchState: MultiSearchUiState,
    hasGeminiApiKey: Boolean,
    isParsingAiPrompt: Boolean,
    onCreateWithAiPrompt: (String) -> Unit,
    onStartMultiSearch: (String) -> Unit,
    onDismissMatchSheet: () -> Unit,
    onReopenMatchSheet: () -> Unit,
    onAddUnifiedProduct: (
        displayName: String,
        searchQuery: String,
        targetPrice: Double,
        quantity: Int,
        autoCodEnabled: Boolean,
        onlyInStock: Boolean,
        minSellerRating: Float,
        listings: List<StoreMatchDraft>
    ) -> Unit
) {
    var mode by remember { mutableStateOf(SearchMode.UNIFIED) }
    var query by remember { mutableStateOf(multiSearchState.query) }
    var selectedStore by remember { mutableStateOf(Store.AMAZON_IN) }
    var pasteUrl by remember { mutableStateOf("") }

    var activeWebUrl by remember { mutableStateOf(Store.AMAZON_IN.baseUrl) }
    var currentPageUrl by remember { mutableStateOf(Store.AMAZON_IN.baseUrl) }
    var currentPageTitle by remember { mutableStateOf("") }
    var loadProgress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    var singleDraft by remember { mutableStateOf<StoreMatchDraft?>(null) }
    var showSingleTrackSheet by remember { mutableStateOf(false) }

    fun captureCurrentWebPage() {
        val wv = webViewRef
        val url = currentPageUrl.ifBlank { activeWebUrl }
        val store = Store.detectFromUrl(url) ?: selectedStore
        var title = currentPageTitle.ifBlank { "${store.displayName} Product" }
        var price = 0.0

        if (wv != null) {
            val adapter = SiteAdapterRegistry.forStore(store)
            wv.evaluateJavascript(adapter.buildExtractionScript()) { raw ->
                runCatching {
                    val unquoted = if (raw != null && raw.startsWith("\"") && raw.endsWith("\"")) {
                        JSONObject("{\"v\":$raw}").getString("v")
                    } else raw.orEmpty()
                    val json = JSONObject(unquoted)
                    val t = json.optString("title", "")
                    val p = json.optDouble("price", 0.0)
                    if (t.isNotBlank()) title = t.take(120)
                    if (p > 0.0) price = p
                }
                singleDraft = StoreMatchDraft(
                    store = store,
                    matchedTitle = title,
                    productUrl = url,
                    currentPrice = price,
                    inStock = true
                )
                showSingleTrackSheet = true
            }
        } else {
            singleDraft = StoreMatchDraft(store, title, url, 0.0, true)
            showSingleTrackSheet = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SniperColors.Background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header + Mode Chips
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SniperColors.Surface)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Search & Add",
                    style = MaterialTheme.typography.headlineSmall,
                    color = SniperColors.TextPrimary
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SearchMode.entries.forEach { tab ->
                        val selected = mode == tab
                        FilterChip(
                            selected = selected,
                            onClick = { mode = tab },
                            label = {
                                Text(
                                    tab.label,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SniperColors.BlueContainer,
                                selectedLabelColor = SniperColors.ElectricBlue,
                                containerColor = SniperColors.Background,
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

            when (mode) {
                SearchMode.UNIFIED -> {
                    UnifiedSearchBody(
                        query = query,
                        onQueryChange = { query = it },
                        hasGeminiApiKey = hasGeminiApiKey,
                        isParsingAiPrompt = isParsingAiPrompt,
                        multiSearchState = multiSearchState,
                        onCreateWithAiPrompt = onCreateWithAiPrompt,
                        onSearchAll = { onStartMultiSearch(query) },
                        onReopenSheet = onReopenMatchSheet
                    )
                }

                SearchMode.BROWSE -> {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(SniperColors.Surface)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Store.entries.forEach { store ->
                                val isSelected = store == selectedStore
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        selectedStore = store
                                        val nextUrl = if (query.isNotBlank()) store.buildSearchUrl(query) else store.baseUrl
                                        activeWebUrl = nextUrl
                                        webViewRef?.loadUrl(nextUrl)
                                    },
                                    label = { Text(store.displayName, style = MaterialTheme.typography.labelMedium) },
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

                        BrowseStoreWebView(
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
                }

                SearchMode.DIRECT_URL -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SniperCard {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    "Track Direct Product URL",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = SniperColors.TextPrimary
                                )
                                Text(
                                    "Paste any product link from Amazon.in, Flipkart, Croma, Reliance Digital, or Myntra.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SniperColors.TextSecondary
                                )
                                OutlinedTextField(
                                    value = pasteUrl,
                                    onValueChange = { pasteUrl = it },
                                    placeholder = { Text("https://www.flipkart.com/...") },
                                    leadingIcon = { Icon(Icons.Default.Link, null, tint = SniperColors.TextSecondary) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = SniperColors.ElectricBlue,
                                        unfocusedBorderColor = SniperColors.Border,
                                        focusedContainerColor = SniperColors.Background,
                                        unfocusedContainerColor = SniperColors.Background
                                    )
                                )
                                val detected = Store.detectFromUrl(pasteUrl.trim())
                                if (detected != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text("Detected store:", style = MaterialTheme.typography.labelSmall, color = SniperColors.TextMuted)
                                        StoreBadge(store = detected)
                                    }
                                }
                                Button(
                                    onClick = {
                                        val clean = pasteUrl.trim()
                                        val store = Store.detectFromUrl(clean) ?: Store.AMAZON_IN
                                        singleDraft = StoreMatchDraft(
                                            store = store,
                                            matchedTitle = "${store.displayName} Product",
                                            productUrl = clean,
                                            currentPrice = 0.0,
                                            inStock = true
                                        )
                                        showSingleTrackSheet = true
                                    },
                                    enabled = pasteUrl.trim().startsWith("http"),
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = SniperColors.Emerald),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Track This URL", color = Color(0xFF04241A), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (mode == SearchMode.BROWSE) {
            FloatingActionButton(
                onClick = { captureCurrentWebPage() },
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
                    Icon(Icons.Default.TrackChanges, null, modifier = Modifier.size(20.dp))
                    Text("Track This Product", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }

    if (multiSearchState.showMatchSheet) {
        ConfirmStoreMatchesSheet(
            searchState = multiSearchState,
            onDismiss = onDismissMatchSheet,
            onConfirm = { displayName, targetPrice, qty, autoCod, onlyInStock, minRating, selected ->
                onAddUnifiedProduct(
                    displayName,
                    multiSearchState.query,
                    targetPrice,
                    qty,
                    autoCod,
                    onlyInStock,
                    minRating,
                    selected
                )
            }
        )
    }

    if (showSingleTrackSheet && singleDraft != null) {
        val draft = singleDraft!!
        SingleProductTrackSheet(
            draft = draft,
            onDismiss = { showSingleTrackSheet = false },
            onConfirm = { title, targetPrice, qty, autoCod, onlyInStock, minRating ->
                onAddUnifiedProduct(
                    title,
                    title,
                    targetPrice,
                    qty,
                    autoCod,
                    onlyInStock,
                    minRating,
                    listOf(draft.copy(matchedTitle = title))
                )
                showSingleTrackSheet = false
                pasteUrl = ""
            }
        )
    }
}

@Composable
private fun UnifiedSearchBody(
    query: String,
    onQueryChange: (String) -> Unit,
    hasGeminiApiKey: Boolean,
    isParsingAiPrompt: Boolean,
    multiSearchState: MultiSearchUiState,
    onCreateWithAiPrompt: (String) -> Unit,
    onSearchAll: () -> Unit,
    onReopenSheet: () -> Unit
) {
    var aiPrompt by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1-Prompt AI Shopping Agent Card
        item {
            SniperCard(
                borderColor = SniperColors.Emerald.copy(alpha = 0.55f),
                containerColor = SniperColors.Surface
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.AutoAwesome, null, tint = SniperColors.Emerald, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Create with AI Agent",
                                style = MaterialTheme.typography.titleMedium,
                                color = SniperColors.TextPrimary
                            )
                        }
                        StatusPill(
                            text = if (hasGeminiApiKey) "GEMINI AI" else "LOCAL FALLBACK",
                            color = if (hasGeminiApiKey) SniperColors.Emerald else SniperColors.TextSecondary,
                            backgroundColor = if (hasGeminiApiKey) SniperColors.EmeraldContainer else SniperColors.SurfaceElevated
                        )
                    }

                    Text(
                        text = "Describe what you want in plain English — parses search query, target price (₹), quantity, and Auto-COD automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SniperColors.TextSecondary
                    )

                    OutlinedTextField(
                        value = aiPrompt,
                        onValueChange = { aiPrompt = it },
                        placeholder = { Text("Track Casio 168WA under 1500, buy 1 on COD") },
                        singleLine = false,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { onCreateWithAiPrompt(aiPrompt) }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SniperColors.Emerald,
                            unfocusedBorderColor = SniperColors.Border,
                            focusedContainerColor = SniperColors.Background,
                            unfocusedContainerColor = SniperColors.Background
                        )
                    )

                    Button(
                        onClick = { onCreateWithAiPrompt(aiPrompt) },
                        enabled = aiPrompt.trim().length >= 3 && !isParsingAiPrompt && !multiSearchState.isSearching,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = SniperColors.Emerald),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(vertical = 11.dp)
                    ) {
                        if (isParsingAiPrompt) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFF04241A)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Parsing Prompt...", color = Color(0xFF04241A), fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(17.dp), tint = Color(0xFF04241A))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Create with AI Agent", color = Color(0xFF04241A), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item {
            SniperCard(borderColor = SniperColors.ElectricBlue.copy(alpha = 0.45f)) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.TravelExplore, null, tint = SniperColors.ElectricBlue)
                        Text(
                            text = "1-Search Multi-Store Tracker",
                            style = MaterialTheme.typography.titleMedium,
                            color = SniperColors.TextPrimary
                        )
                    }
                    Text(
                        text = "Enter one product name. Price Sniper searches Amazon.in, Flipkart, Croma, Reliance Digital, and Myntra in parallel-queued WebViews and lets you confirm every match before tracking.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SniperColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = { Text("e.g. Sony WH-1000XM5") },
                        leadingIcon = { Icon(Icons.Default.Search, null, tint = SniperColors.TextSecondary) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSearchAll() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SniperColors.ElectricBlue,
                            unfocusedBorderColor = SniperColors.Border,
                            focusedContainerColor = SniperColors.Background,
                            unfocusedContainerColor = SniperColors.Background
                        )
                    )

                    Button(
                        onClick = onSearchAll,
                        enabled = query.trim().length >= 2 && !multiSearchState.isSearching,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = SniperColors.ElectricBlue),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        if (multiSearchState.isSearching) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Searching All 5 Stores...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.TravelExplore, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Search All 5 Stores", fontWeight = FontWeight.Bold)
                        }
                    }

                    // Quick suggestions
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Sony WH-1000XM5", "iPhone 15 128GB", "Logitech MX Master 3S", "Nike Air Force 1").forEach { sample ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    onQueryChange(sample)
                                },
                                label = { Text(sample, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = SniperColors.Background,
                                    labelColor = SniperColors.TextSecondary
                                ),
                                border = BorderStroke(1.dp, SniperColors.Border)
                            )
                        }
                    }
                }
            }
        }

        // Previous search results summary card
        if (multiSearchState.results.isNotEmpty() && !multiSearchState.showMatchSheet) {
            item {
                val foundCount = multiSearchState.results.count { it.status == StoreSearchStatus.FOUND }
                SniperCard(borderColor = SniperColors.Emerald.copy(alpha = 0.5f)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onReopenSheet() }
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Last Search: \"${multiSearchState.query}\"",
                                style = MaterialTheme.typography.titleSmall,
                                color = SniperColors.TextPrimary
                            )
                            Text(
                                text = "$foundCount of 5 stores matched — tap to review & track",
                                style = MaterialTheme.typography.bodySmall,
                                color = SniperColors.Emerald
                            )
                        }
                        Button(
                            onClick = onReopenSheet,
                            colors = ButtonDefaults.buttonColors(containerColor = SniperColors.Emerald),
                            shape = RoundedCornerShape(9.dp)
                        ) {
                            Text("Review", color = Color(0xFF04241A), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfirmStoreMatchesSheet(
    searchState: MultiSearchUiState,
    onDismiss: () -> Unit,
    onConfirm: (
        displayName: String,
        targetPrice: Double,
        quantity: Int,
        autoCodEnabled: Boolean,
        onlyInStock: Boolean,
        minSellerRating: Float,
        selected: List<StoreMatchDraft>
    ) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val checkedMap = remember(searchState.query) { mutableStateMapOf<Store, Boolean>() }
    val selectedCandidateIndex = remember(searchState.query) { mutableStateMapOf<Store, Int>() }
    val manualUrlMap = remember(searchState.query) { mutableStateMapOf<Store, String>() }
    val editingStoreMap = remember(searchState.query) { mutableStateMapOf<Store, Boolean>() }

    // Only auto-check valid FOUND matches; ensure NO_MATCH / AI-rejected stores stay unchecked
    LaunchedEffect(searchState.results) {
        searchState.results.forEach { res ->
            if (res.status == StoreSearchStatus.FOUND && res.candidates.isNotEmpty() && !checkedMap.containsKey(res.store)) {
                checkedMap[res.store] = true
            } else if ((res.status == StoreSearchStatus.NO_MATCH || res.status == StoreSearchStatus.ERROR) &&
                manualUrlMap[res.store].isNullOrBlank()
            ) {
                checkedMap[res.store] = false
            }
        }
    }

    // Compute default target price once first prices arrive
    val lowestFound = searchState.results
        .filter { it.status == StoreSearchStatus.FOUND && (checkedMap[it.store] == true) }
        .mapNotNull { it.candidates.getOrNull(selectedCandidateIndex[it.store] ?: 0)?.price }
        .filter { it > 0.0 }
        .minOrNull() ?: 0.0

    var displayName by remember(searchState.query) { mutableStateOf(searchState.query) }
    var targetPriceText by remember(searchState.query, searchState.prefillTargetPrice) {
        mutableStateOf(
            if (searchState.prefillTargetPrice > 0.0) searchState.prefillTargetPrice.toInt().toString() else ""
        )
    }
    var quantity by remember(searchState.query, searchState.prefillQuantity) {
        mutableIntStateOf(searchState.prefillQuantity.coerceIn(1, 10))
    }
    var autoCod by remember(searchState.query, searchState.prefillAutoCod) {
        mutableStateOf(searchState.prefillAutoCod)
    }
    var onlyInStock by remember { mutableStateOf(true) }
    var minSellerRating by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(lowestFound) {
        if (targetPriceText.isBlank() && lowestFound > 0.0) {
            targetPriceText = (lowestFound * 0.92).toInt().toString()
        }
    }

    val selectedDrafts = Store.entries.mapNotNull { store ->
        if (checkedMap[store] != true) return@mapNotNull null
        val manualUrl = manualUrlMap[store].orEmpty().trim()
        val res = searchState.results.firstOrNull { it.store == store }
        val candidate = res?.candidates?.getOrNull(selectedCandidateIndex[store] ?: 0)
        when {
            manualUrl.startsWith("http") -> StoreMatchDraft(
                store = store,
                matchedTitle = candidate?.matchedTitle ?: "${store.displayName} — $displayName",
                productUrl = manualUrl,
                currentPrice = if (manualUrl == candidate?.productUrl) candidate.price else 0.0,
                inStock = true
            )
            candidate != null -> StoreMatchDraft(
                store = store,
                matchedTitle = candidate.matchedTitle,
                productUrl = candidate.productUrl,
                currentPrice = candidate.price,
                inStock = true
            )
            else -> null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SniperColors.Surface
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Confirm Store Matches",
                            style = MaterialTheme.typography.titleMedium,
                            color = SniperColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        if (searchState.isSearching) {
                            StatusPill("SEARCHING...", SniperColors.ElectricBlue, SniperColors.BlueContainer)
                        } else {
                            StatusPill(
                                "${selectedDrafts.size} SELECTED",
                                SniperColors.Emerald,
                                SniperColors.EmeraldContainer
                            )
                        }
                    }
                    Text(
                        text = "Uncheck mismatched accessories or tap Add / Edit URL for any store.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SniperColors.TextSecondary
                    )
                    if (searchState.agentNote.isNotBlank()) {
                        StatusPill(
                            text = (if (searchState.agentUsedAi) "AI: " else "Fallback: ") + searchState.agentNote,
                            color = if (searchState.agentUsedAi) SniperColors.Emerald else SniperColors.Amber,
                            backgroundColor = if (searchState.agentUsedAi) SniperColors.EmeraldContainer else SniperColors.AmberContainer
                        )
                    }
                    if (searchState.isSearching) {
                        val doneCount = searchState.results.count {
                            it.status != StoreSearchStatus.PENDING && it.status != StoreSearchStatus.SEARCHING
                        }
                        LinearProgressIndicator(
                            progress = { doneCount / 5f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = SniperColors.ElectricBlue,
                            trackColor = SniperColors.Border
                        )
                    }
                }
            }

            items(searchState.results, key = { it.store.name }) { res ->
                val store = res.store
                val isChecked = checkedMap[store] == true
                val activeIdx = selectedCandidateIndex[store] ?: 0
                val chosenCandidate = res.candidates.getOrNull(activeIdx)
                val manualUrl = manualUrlMap[store].orEmpty()
                val editing = editingStoreMap[store] == true

                SniperCard(
                    containerColor = SniperColors.Background,
                    borderColor = if (isChecked) Color(store.brandColorHex).copy(alpha = 0.55f) else SniperColors.Border
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    val canCheck = chosenCandidate != null || manualUrl.trim().startsWith("http")
                                    if (checked && !canCheck) {
                                        editingStoreMap[store] = true
                                    } else {
                                        checkedMap[store] = checked
                                    }
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = SniperColors.Emerald,
                                    checkmarkColor = Color(0xFF04241A)
                                ),
                                modifier = Modifier.size(28.dp)
                            )
                            StoreBadge(store = store)
                            Spacer(modifier = Modifier.weight(1f))
                            when (res.status) {
                                StoreSearchStatus.SEARCHING -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = SniperColors.ElectricBlue
                                    )
                                }
                                StoreSearchStatus.FOUND -> {
                                    val price = chosenCandidate?.price ?: 0.0
                                    if (price > 0.0) {
                                        Text(
                                            text = formatRupees(price),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = SniperColors.Emerald,
                                            fontWeight = FontWeight.Bold
                                        )
                                    } else {
                                        Icon(Icons.Default.CheckCircle, null, tint = SniperColors.Emerald, modifier = Modifier.size(16.dp))
                                    }
                                }
                                StoreSearchStatus.PENDING -> Text("Queued", style = MaterialTheme.typography.labelSmall, color = SniperColors.TextMuted)
                                StoreSearchStatus.NO_MATCH, StoreSearchStatus.ERROR -> {
                                    if (manualUrl.startsWith("http")) {
                                        StatusPill("MANUAL URL", SniperColors.ElectricBlue, SniperColors.BlueContainer)
                                    } else {
                                        Text("No exact match found", style = MaterialTheme.typography.labelSmall, color = SniperColors.Amber)
                                    }
                                }
                            }
                        }

                        if (chosenCandidate != null && manualUrl.isBlank()) {
                            Text(
                                text = chosenCandidate.matchedTitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = SniperColors.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (manualUrl.startsWith("http")) {
                            Text(
                                text = manualUrl,
                                style = MaterialTheme.typography.labelSmall,
                                color = SniperColors.ElectricBlue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (res.errorMessage.isNotBlank()) {
                            Text(
                                text = res.errorMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = SniperColors.TextMuted
                            )
                        }

                        // Switch between top 2 extracted candidates + Add/Edit URL button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (res.candidates.size > 1) {
                                    res.candidates.forEachIndexed { idx, cand ->
                                        val isActive = idx == activeIdx && manualUrl.isBlank()
                                        FilterChip(
                                            selected = isActive,
                                            onClick = {
                                                selectedCandidateIndex[store] = idx
                                                manualUrlMap[store] = ""
                                                checkedMap[store] = true
                                            },
                                            label = {
                                                Text(
                                                    "Match #${idx + 1}" + if (cand.price > 0) " (${formatRupees(cand.price)})" else "",
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = SniperColors.BlueContainer,
                                                selectedLabelColor = SniperColors.ElectricBlue,
                                                containerColor = SniperColors.Surface,
                                                labelColor = SniperColors.TextSecondary
                                            )
                                        )
                                    }
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val urlToOpen = manualUrl.trim().takeIf { it.startsWith("http") }
                                    ?: chosenCandidate?.productUrl
                                if (!urlToOpen.isNullOrBlank()) {
                                    TextButton(
                                        onClick = {
                                            context.startActivity(
                                                WebViewActivity.createBrowseIntent(
                                                    context = context,
                                                    url = urlToOpen,
                                                    title = chosenCandidate?.matchedTitle ?: "${store.displayName} listing",
                                                    storeId = store.name
                                                )
                                            )
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.OpenInNew,
                                            contentDescription = "Open listing",
                                            modifier = Modifier.size(14.dp),
                                            tint = SniperColors.Emerald
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            text = "Open",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SniperColors.Emerald
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = { editingStoreMap[store] = !editing },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Icon(Icons.Default.Edit, null, modifier = Modifier.size(14.dp), tint = SniperColors.ElectricBlue)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (chosenCandidate != null || manualUrl.isNotBlank()) "Edit URL" else "Add URL",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SniperColors.ElectricBlue
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(visible = editing) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    value = manualUrl,
                                    onValueChange = {
                                        manualUrlMap[store] = it
                                        if (it.trim().startsWith("http")) {
                                            checkedMap[store] = true
                                        }
                                    },
                                    placeholder = { Text("Paste ${store.displayName} product URL") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = SniperColors.ElectricBlue,
                                        unfocusedBorderColor = SniperColors.Border
                                    )
                                )
                                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                    TextButton(onClick = { editingStoreMap[store] = false }) {
                                        Text("Done", color = SniperColors.Emerald)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Unified tracking configuration
            item {
                SniperCard(containerColor = SniperColors.SurfaceElevated) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = { Text("Watchlist Item Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SniperColors.ElectricBlue,
                                unfocusedBorderColor = SniperColors.Border
                            )
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = targetPriceText,
                                onValueChange = { targetPriceText = it.filter { c -> c.isDigit() || c == '.' } },
                                label = { Text("Target Price (₹)") },
                                placeholder = { Text(if (lowestFound > 0) "${(lowestFound * 0.9).toInt()}" else "24990") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = SniperColors.ElectricBlue,
                                    unfocusedBorderColor = SniperColors.Border
                                )
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SniperColors.Background)
                                    .padding(horizontal = 4.dp)
                            ) {
                                IconButton(
                                    onClick = { if (quantity > 1) quantity-- },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.Remove, null, modifier = Modifier.size(16.dp))
                                }
                                Text(
                                    text = "x$quantity",
                                    color = SniperColors.ElectricBlue,
                                    fontWeight = FontWeight.Bold
                                )
                                IconButton(
                                    onClick = { if (quantity < 10) quantity++ },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.Bolt, null, tint = if (autoCod) SniperColors.Emerald else SniperColors.TextMuted, modifier = Modifier.size(18.dp))
                                Text("Enable Auto-COD (Lowest Store Wins)", style = MaterialTheme.typography.bodySmall, color = SniperColors.TextPrimary)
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

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Only trigger when In-Stock", style = MaterialTheme.typography.bodySmall, color = SniperColors.TextSecondary)
                            Switch(checked = onlyInStock, onCheckedChange = { onlyInStock = it })
                        }

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Min Seller Rating", style = MaterialTheme.typography.labelSmall, color = SniperColors.TextSecondary)
                                Text(
                                    if (minSellerRating <= 0f) "Any" else "${"%.1f".format(minSellerRating)}★+",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SniperColors.Amber
                                )
                            }
                            Slider(
                                value = minSellerRating,
                                onValueChange = { minSellerRating = (it * 2).toInt() / 2f },
                                valueRange = 0f..5f,
                                steps = 9,
                                colors = SliderDefaults.colors(thumbColor = SniperColors.Amber, activeTrackColor = SniperColors.Amber)
                            )
                        }

                        val target = targetPriceText.toDoubleOrNull() ?: 0.0
                        Button(
                            onClick = {
                                onConfirm(
                                    displayName.ifBlank { searchState.query },
                                    target,
                                    quantity,
                                    autoCod,
                                    onlyInStock,
                                    minSellerRating,
                                    selectedDrafts
                                )
                            },
                            enabled = selectedDrafts.isNotEmpty() && target > 0.0,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = SniperColors.Emerald),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            Text(
                                text = "Track Across ${selectedDrafts.size} Selected Store${if (selectedDrafts.size == 1) "" else "s"}",
                                color = Color(0xFF04241A),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SingleProductTrackSheet(
    draft: StoreMatchDraft,
    onDismiss: () -> Unit,
    onConfirm: (String, Double, Int, Boolean, Boolean, Float) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember { mutableStateOf(draft.matchedTitle) }
    var targetPriceText by remember {
        mutableStateOf(if (draft.currentPrice > 0) (draft.currentPrice * 0.9).toInt().toString() else "")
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StoreBadge(draft.store)
                Text("Track Product", style = MaterialTheme.typography.titleMedium, color = SniperColors.TextPrimary)
            }
            if (draft.currentPrice > 0.0) {
                Text(
                    "Detected live price: ${formatRupees(draft.currentPrice)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = SniperColors.Emerald
                )
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Product Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = targetPriceText,
                onValueChange = { targetPriceText = it.filter { c -> c.isDigit() || c == '.' } },
                label = { Text("Target Price (₹)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Quantity (1–10)", color = SniperColors.TextPrimary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if (quantity > 1) quantity-- }) { Icon(Icons.Default.Remove, null) }
                    Text("$quantity", fontWeight = FontWeight.Bold, color = SniperColors.ElectricBlue)
                    IconButton(onClick = { if (quantity < 10) quantity++ }) { Icon(Icons.Default.Add, null) }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Enable Auto-COD", color = SniperColors.TextPrimary)
                Switch(checked = autoCod, onCheckedChange = { autoCod = it })
            }
            val parsedTarget = targetPriceText.toDoubleOrNull() ?: 0.0
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                Button(
                    onClick = { onConfirm(title, parsedTarget, quantity, autoCod, onlyInStock, minSellerRating) },
                    enabled = parsedTarget > 0.0,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = SniperColors.Emerald)
                ) {
                    Text("Track", color = Color(0xFF04241A), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BrowseStoreWebView(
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
