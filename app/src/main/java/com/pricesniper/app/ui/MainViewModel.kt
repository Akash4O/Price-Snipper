package com.pricesniper.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricesniper.app.PriceSniperApp
import com.pricesniper.app.data.local.OrderAttemptEntity
import com.pricesniper.app.data.local.PriceHistoryEntity
import com.pricesniper.app.data.local.StoreListingEntity
import com.pricesniper.app.data.local.TrackedProductEntity
import com.pricesniper.app.data.model.OrderStatus
import com.pricesniper.app.data.model.Store
import com.pricesniper.app.data.prefs.SniperSettings
import com.pricesniper.app.data.prefs.StoreSessionStatus
import com.pricesniper.app.data.repository.StoreMatchDraft
import com.pricesniper.app.engine.agent.AgentOrderIntent
import com.pricesniper.app.engine.agent.RelevanceFilter
import com.pricesniper.app.engine.agent.ShoppingAgentService
import com.pricesniper.app.engine.scraper.MultiStoreSearchEngine
import com.pricesniper.app.engine.scraper.PriceScraperEngine
import com.pricesniper.app.engine.scraper.StoreSearchResult
import com.pricesniper.app.engine.scraper.StoreSearchStatus
import com.pricesniper.app.engine.worker.PreOrderCountdownService
import com.pricesniper.app.engine.worker.WorkScheduler
import com.pricesniper.app.notifications.NotificationHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MultiSearchUiState(
    val isSearching: Boolean = false,
    val query: String = "",
    val results: List<StoreSearchResult> = emptyList(),
    val showMatchSheet: Boolean = false,
    val prefillTargetPrice: Double = 0.0,
    val prefillQuantity: Int = 1,
    val prefillAutoCod: Boolean = false,
    val agentNote: String = "",
    val agentUsedAi: Boolean = false
)

data class AiConnectionUiState(
    val isTesting: Boolean = false,
    val lastOk: Boolean? = null,
    val message: String = ""
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PriceSniperApp
    private val repo = app.repository
    private val appSettings = app.settings

    val products: StateFlow<List<TrackedProductEntity>> = repo.trackedProducts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val listings: StateFlow<List<StoreListingEntity>> = repo.allListings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val orderAttempts: StateFlow<List<OrderAttemptEntity>> = repo.orderAttempts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val priceHistory: StateFlow<List<PriceHistoryEntity>> = repo.recentPriceHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val todaySpend: StateFlow<Double> = repo.observeTodaySpend()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val settings: StateFlow<SniperSettings> = appSettings.settings

    private val _checkingProductIds = MutableStateFlow<Set<Long>>(emptySet())
    val checkingProductIds: StateFlow<Set<Long>> = _checkingProductIds.asStateFlow()

    private val _isCheckingAll = MutableStateFlow(false)
    val isCheckingAll: StateFlow<Boolean> = _isCheckingAll.asStateFlow()

    private val _storeSessions = MutableStateFlow<List<StoreSessionStatus>>(emptyList())
    val storeSessions: StateFlow<List<StoreSessionStatus>> = _storeSessions.asStateFlow()

    private val _multiSearchState = MutableStateFlow(MultiSearchUiState())
    val multiSearchState: StateFlow<MultiSearchUiState> = _multiSearchState.asStateFlow()

    private val _aiConnectionState = MutableStateFlow(AiConnectionUiState())
    val aiConnectionState: StateFlow<AiConnectionUiState> = _aiConnectionState.asStateFlow()

    private val _isParsingAiPrompt = MutableStateFlow(false)
    val isParsingAiPrompt: StateFlow<Boolean> = _isParsingAiPrompt.asStateFlow()

    private var searchJob: Job? = null

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    init {
        refreshStoreSessions()
    }

    fun refreshStoreSessions() {
        _storeSessions.value = Store.entries.map { appSettings.inspectStoreSession(it) }
    }

    fun clearStoreSession(store: Store) {
        appSettings.clearStoreCookies(store)
        refreshStoreSessions()
        _snackbarEvents.tryEmit("Cleared saved session for ${store.displayName}")
    }

    fun createWithAiPrompt(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) {
            _snackbarEvents.tryEmit("Describe what to track, e.g. \"Track Casio 168WA under 1500, buy 1 on COD\"")
            return
        }
        viewModelScope.launch {
            _isParsingAiPrompt.value = true
            try {
                val intent: AgentOrderIntent = ShoppingAgentService.parseOrderPrompt(
                    prompt = clean,
                    apiKey = appSettings.getGeminiApiKey(),
                    model = appSettings.settings.value.geminiModel
                )
                _snackbarEvents.tryEmit(
                    "${if (intent.usedAi) "AI Agent" else "Local fallback"}: \"${intent.searchQuery}\" · " +
                        (if (intent.targetPrice > 0) "≤${NotificationHelper.formatInr(intent.targetPrice)}" else "any price") +
                        " · x${intent.quantity}" + (if (intent.autoCod) " · Auto-COD" else "")
                )
                startMultiStoreSearch(
                    query = intent.searchQuery,
                    prefillTargetPrice = intent.targetPrice,
                    prefillQuantity = intent.quantity,
                    prefillAutoCod = intent.autoCod,
                    agentNote = intent.note,
                    agentUsedAi = intent.usedAi
                )
            } finally {
                _isParsingAiPrompt.value = false
            }
        }
    }

    fun startMultiStoreSearch(
        query: String,
        prefillTargetPrice: Double = 0.0,
        prefillQuantity: Int = 1,
        prefillAutoCod: Boolean = false,
        agentNote: String = "",
        agentUsedAi: Boolean = false
    ) {
        val clean = query.trim()
        if (clean.isEmpty()) {
            _snackbarEvents.tryEmit("Enter a product name to search all 5 stores")
            return
        }
        searchJob?.cancel()
        val initialResults = Store.entries.map {
            StoreSearchResult(store = it, status = StoreSearchStatus.PENDING)
        }
        _multiSearchState.value = MultiSearchUiState(
            isSearching = true,
            query = clean,
            results = initialResults,
            showMatchSheet = true,
            prefillTargetPrice = prefillTargetPrice,
            prefillQuantity = prefillQuantity.coerceIn(1, 10),
            prefillAutoCod = prefillAutoCod,
            agentNote = agentNote,
            agentUsedAi = agentUsedAi
        )

        searchJob = viewModelScope.launch {
            try {
                MultiStoreSearchEngine.searchAllStores(
                    context = app,
                    query = clean,
                    onStoreUpdate = { updatedStoreResult ->
                        val finalResult = if (updatedStoreResult.status == StoreSearchStatus.FOUND && updatedStoreResult.candidates.isNotEmpty()) {
                            val strictMatches = RelevanceFilter.filterAndRank(clean, updatedStoreResult.candidates)
                            if (strictMatches.isEmpty()) {
                                StoreSearchResult(
                                    store = updatedStoreResult.store,
                                    status = StoreSearchStatus.NO_MATCH,
                                    candidates = emptyList(),
                                    errorMessage = "No exact match found"
                                )
                            } else {
                                val apiKey = appSettings.getGeminiApiKey()
                                val model = appSettings.settings.value.geminiModel
                                if (apiKey.isNotBlank()) {
                                    val aiPick = ShoppingAgentService.pickExactMatch(
                                        query = clean,
                                        storeDisplayName = updatedStoreResult.store.displayName,
                                        candidates = strictMatches,
                                        apiKey = apiKey,
                                        model = model
                                    )
                                    val idx = aiPick.selectedIndex
                                    if (idx == null) {
                                        StoreSearchResult(
                                            store = updatedStoreResult.store,
                                            status = StoreSearchStatus.NO_MATCH,
                                            candidates = emptyList(),
                                            errorMessage = aiPick.reason.ifBlank { "No exact match found" }
                                        )
                                    } else {
                                        val ordered = listOf(strictMatches[idx]) +
                                            strictMatches.filterIndexed { i, _ -> i != idx }
                                        updatedStoreResult.copy(candidates = ordered)
                                    }
                                } else {
                                    updatedStoreResult.copy(candidates = strictMatches)
                                }
                            }
                        } else {
                            updatedStoreResult
                        }

                        val currentList = _multiSearchState.value.results.toMutableList()
                        val idx = currentList.indexOfFirst { it.store == finalResult.store }
                        if (idx >= 0) {
                            currentList[idx] = finalResult
                        } else {
                            currentList.add(finalResult)
                        }
                        _multiSearchState.value = _multiSearchState.value.copy(results = currentList)
                    }
                )
            } finally {
                _multiSearchState.value = _multiSearchState.value.copy(isSearching = false)
            }
        }
    }

    fun dismissMatchSheet() {
        searchJob?.cancel()
        _multiSearchState.value = _multiSearchState.value.copy(
            isSearching = false,
            showMatchSheet = false
        )
    }

    fun reopenMatchSheet() {
        if (_multiSearchState.value.results.isNotEmpty()) {
            _multiSearchState.value = _multiSearchState.value.copy(showMatchSheet = true)
        }
    }

    fun addUnifiedTrackedProduct(
        displayName: String,
        searchQuery: String,
        targetPrice: Double,
        quantity: Int,
        autoCodEnabled: Boolean,
        onlyInStock: Boolean,
        minSellerRating: Float,
        selectedListings: List<StoreMatchDraft>
    ) {
        if (selectedListings.isEmpty()) {
            _snackbarEvents.tryEmit("Select at least one store listing to track")
            return
        }
        viewModelScope.launch {
            val id = repo.addUnifiedProduct(
                displayName = displayName,
                searchQuery = searchQuery,
                targetPrice = targetPrice,
                quantity = quantity,
                autoCodEnabled = autoCodEnabled,
                onlyInStock = onlyInStock,
                minSellerRating = minSellerRating,
                listings = selectedListings
            )
            _multiSearchState.value = _multiSearchState.value.copy(showMatchSheet = false)
            _snackbarEvents.tryEmit(
                "Tracking across ${selectedListings.size} store${if (selectedListings.size == 1) "" else "s"}"
            )
            val missingPrice = selectedListings.any { it.currentPrice <= 0.0 }
            if (missingPrice) {
                repo.getProductById(id)?.let { checkProductNow(it) }
            }
        }
    }

    fun updateProduct(product: TrackedProductEntity) {
        viewModelScope.launch {
            repo.updateProduct(product)
            _snackbarEvents.tryEmit("Updated ${product.displayName.take(28)}")
        }
    }

    fun deleteProduct(product: TrackedProductEntity) {
        viewModelScope.launch {
            repo.deleteProduct(product)
            _snackbarEvents.tryEmit("Removed from watchlist")
        }
    }

    fun upsertStoreListing(productId: Long, store: Store, url: String) {
        val clean = url.trim()
        if (!clean.startsWith("http")) {
            _snackbarEvents.tryEmit("Enter a valid https:// product URL")
            return
        }
        viewModelScope.launch {
            repo.upsertStoreListing(productId, store, clean)
            repo.refreshParentSummary(productId)
            _snackbarEvents.tryEmit("Saved ${store.displayName} URL")
        }
    }

    fun deleteListing(productId: Long, listingId: Long) {
        viewModelScope.launch {
            repo.deleteListing(listingId)
            repo.refreshParentSummary(productId)
        }
    }

    fun toggleAutoCod(product: TrackedProductEntity, enabled: Boolean) {
        viewModelScope.launch {
            repo.setAutoCodEnabled(product.id, enabled)
            if (enabled) {
                _snackbarEvents.tryEmit("Auto-COD armed (respects daily spend cap & countdown)")
            }
        }
    }

    fun rearmProduct(product: TrackedProductEntity) {
        viewModelScope.launch {
            repo.rearmProduct(product.id)
            _snackbarEvents.tryEmit("Re-armed ${product.displayName.take(28)}")
        }
    }

    fun checkProductNow(product: TrackedProductEntity) {
        if (_checkingProductIds.value.contains(product.id)) return
        viewModelScope.launch {
            _checkingProductIds.value = _checkingProductIds.value + product.id
            try {
                val productListings = repo.getListingsForProduct(product.id)
                if (productListings.isEmpty()) {
                    _snackbarEvents.tryEmit("No store URLs linked — edit product to add stores")
                    return@launch
                }

                val updatedListings = mutableListOf<StoreListingEntity>()
                for (listing in productListings) {
                    val store = Store.fromName(listing.storeName)
                    val res = PriceScraperEngine.scrapeProduct(app, listing.productUrl, store)
                    updatedListings.add(repo.recordListingScrapeResult(listing, res))
                }

                val refreshed = repo.refreshParentSummary(product.id) ?: return@launch
                val eligible = updatedListings.filter { listing ->
                    val stockOk = !refreshed.onlyInStock || listing.inStock
                    val ratingOk = refreshed.minSellerRating <= 0f ||
                        listing.sellerRating <= 0f ||
                        listing.sellerRating >= refreshed.minSellerRating
                    listing.currentPrice > 0.0 &&
                        listing.currentPrice <= refreshed.targetPrice &&
                        stockOk &&
                        ratingOk
                }

                if (eligible.isNotEmpty()) {
                    val winner = eligible.minByOrNull { it.currentPrice }!!
                    val winStore = Store.fromName(winner.storeName)
                    repo.logOrderAttempt(
                        productId = refreshed.id,
                        productTitle = refreshed.displayName,
                        store = winStore,
                        status = OrderStatus.PRICE_DROP,
                        priceAtAttempt = winner.currentPrice,
                        quantity = refreshed.quantity,
                        message = "Lowest eligible store: ${winStore.displayName} at ${NotificationHelper.formatInr(winner.currentPrice)}",
                        productUrl = winner.productUrl
                    )

                    if (refreshed.autoCodEnabled && !refreshed.orderAttempted) {
                        val currentSettings = appSettings.settings.value
                        val total = winner.currentPrice * refreshed.quantity
                        val spent = repo.getTodaySpend()
                        if (spent + total > currentSettings.maxDailySpendCap) {
                            val rem = (currentSettings.maxDailySpendCap - spent).coerceAtLeast(0.0)
                            repo.logOrderAttempt(
                                productId = refreshed.id,
                                productTitle = refreshed.displayName,
                                store = winStore,
                                status = OrderStatus.CAP_REACHED,
                                priceAtAttempt = winner.currentPrice,
                                quantity = refreshed.quantity,
                                message = "Blocked: exceeds remaining daily cap ${NotificationHelper.formatInr(rem)}",
                                productUrl = winner.productUrl
                            )
                            _snackbarEvents.tryEmit("Target hit on ${winStore.displayName}, blocked by spend cap!")
                        } else {
                            // Lock parent immediately so no duplicate order triggers across stores
                            repo.setOrderAttempted(refreshed.id, true)
                            PreOrderCountdownService.startCountdown(
                                context = app,
                                productId = refreshed.id,
                                productTitle = refreshed.displayName,
                                productUrl = winner.productUrl,
                                store = winStore,
                                currentPrice = winner.currentPrice,
                                targetPrice = refreshed.targetPrice,
                                quantity = refreshed.quantity,
                                countdownSeconds = currentSettings.cancelCountdownSeconds,
                                isTest = false
                            )
                            _snackbarEvents.tryEmit(
                                "Winner: ${winStore.displayName} (${NotificationHelper.formatInr(winner.currentPrice)})! Countdown started"
                            )
                        }
                    } else {
                        NotificationHelper.showTargetPriceHitNotification(
                            context = app,
                            productId = refreshed.id,
                            productTitle = refreshed.displayName,
                            productUrl = winner.productUrl,
                            store = winStore,
                            currentPrice = winner.currentPrice,
                            targetPrice = refreshed.targetPrice,
                            quantity = refreshed.quantity
                        )
                        _snackbarEvents.tryEmit(
                            "Deal found! ${NotificationHelper.formatInr(winner.currentPrice)} on ${winStore.displayName}"
                        )
                    }
                } else if (refreshed.lowestCurrentPrice > 0.0) {
                    val bestStore = Store.fromName(refreshed.bestStore)
                    _snackbarEvents.tryEmit(
                        "Best live: ${NotificationHelper.formatInr(refreshed.lowestCurrentPrice)} on ${bestStore.displayName}"
                    )
                } else {
                    _snackbarEvents.tryEmit("Could not read prices — check linked store URLs")
                }
            } finally {
                _checkingProductIds.value = _checkingProductIds.value - product.id
            }
        }
    }

    fun checkAllNow() {
        val list = products.value
        if (list.isEmpty()) {
            _snackbarEvents.tryEmit("Add a product to your watchlist first")
            return
        }
        if (_isCheckingAll.value) return
        viewModelScope.launch {
            _isCheckingAll.value = true
            try {
                WorkScheduler.enqueueImmediateCheck(app)
                _snackbarEvents.tryEmit(
                    "Checking ${list.size} item${if (list.size == 1) "" else "s"} across all linked stores"
                )
            } finally {
                _isCheckingAll.value = false
            }
        }
    }

    fun clearActivityLogs() {
        viewModelScope.launch {
            repo.clearLogs()
            _snackbarEvents.tryEmit("Activity log cleared")
        }
    }

    fun updateMaxDailySpendCap(cap: Double) {
        appSettings.updateMaxDailySpendCap(cap)
        _snackbarEvents.tryEmit("Daily spend cap set to ${NotificationHelper.formatInr(cap)}")
    }

    fun updateCountdownSeconds(seconds: Int) {
        appSettings.updateCancelCountdownSeconds(seconds)
    }

    fun updatePollingInterval(minutes: Int) {
        appSettings.updatePollingIntervalMinutes(minutes)
        val wifiOnly = appSettings.settings.value.wifiOnly
        WorkScheduler.schedulePeriodicChecks(app, minutes, wifiOnly)
        _snackbarEvents.tryEmit("Background polling set to every $minutes min")
    }

    fun updateWifiOnly(wifiOnly: Boolean) {
        appSettings.updateWifiOnly(wifiOnly)
        val interval = appSettings.settings.value.pollingIntervalMinutes
        WorkScheduler.schedulePeriodicChecks(app, interval, wifiOnly)
    }

    fun saveGeminiApiKey(apiKey: String) {
        val clean = apiKey.trim()
        if (clean.isEmpty()) {
            _snackbarEvents.tryEmit("Paste a valid Gemini API key first")
            return
        }
        appSettings.saveGeminiApiKey(clean)
        _aiConnectionState.value = AiConnectionUiState(message = "Key saved encrypted on device")
        _snackbarEvents.tryEmit("Gemini API key saved securely")
    }

    fun clearGeminiApiKey() {
        appSettings.clearGeminiApiKey()
        _aiConnectionState.value = AiConnectionUiState(message = "Key cleared — rule-based fallback active")
        _snackbarEvents.tryEmit("Gemini API key cleared")
    }

    fun updateGeminiModel(model: String) {
        appSettings.updateGeminiModel(model)
        _aiConnectionState.value = AiConnectionUiState()
    }

    fun testGeminiConnection(pendingKeyInput: String = "") {
        val keyToTest = pendingKeyInput.trim().ifBlank { appSettings.getGeminiApiKey() }
        val model = appSettings.settings.value.geminiModel
        viewModelScope.launch {
            _aiConnectionState.value = AiConnectionUiState(isTesting = true, message = "Testing $model...")
            val result = ShoppingAgentService.testConnection(keyToTest, model)
            _aiConnectionState.value = AiConnectionUiState(
                isTesting = false,
                lastOk = result.ok,
                message = result.message
            )
            _snackbarEvents.tryEmit(result.message)
        }
    }

    fun triggerTestCountdown() {
        val seconds = appSettings.settings.value.cancelCountdownSeconds
        PreOrderCountdownService.startCountdown(
            context = app,
            productId = 99999L,
            productTitle = "Safety Guardrail Test Item",
            productUrl = "https://www.amazon.in",
            store = Store.AMAZON_IN,
            currentPrice = 999.0,
            targetPrice = 1000.0,
            quantity = 1,
            countdownSeconds = seconds,
            isTest = true
        )
        _snackbarEvents.tryEmit("Test ${seconds}s countdown started — check notification shade")
    }
}
