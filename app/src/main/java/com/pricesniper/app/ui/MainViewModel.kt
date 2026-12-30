package com.pricesniper.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricesniper.app.PriceSniperApp
import com.pricesniper.app.data.local.OrderAttemptEntity
import com.pricesniper.app.data.local.PriceHistoryEntity
import com.pricesniper.app.data.local.ProductListingEntity
import com.pricesniper.app.data.local.TrackedProductEntity
import com.pricesniper.app.data.model.OrderStatus
import com.pricesniper.app.data.model.Store
import com.pricesniper.app.data.prefs.SniperSettings
import com.pricesniper.app.data.prefs.StoreSessionStatus
import com.pricesniper.app.engine.scraper.PriceScraperEngine
import com.pricesniper.app.engine.worker.PreOrderCountdownService
import com.pricesniper.app.engine.worker.WorkScheduler
import com.pricesniper.app.notifications.NotificationHelper
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PriceSniperApp
    private val repo = app.repository
    private val appSettings = app.settings

    val products: StateFlow<List<TrackedProductEntity>> = repo.trackedProducts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val listings: StateFlow<List<ProductListingEntity>> = repo.allListings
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

    fun addTrackedProduct(
        title: String,
        url: String,
        store: Store,
        targetPrice: Double,
        quantity: Int,
        autoCodEnabled: Boolean,
        onlyInStock: Boolean,
        minSellerRating: Float,
        initialPrice: Double = 0.0,
        extraStoreUrls: List<Pair<Store, String>> = emptyList()
    ) {
        viewModelScope.launch {
            val id = repo.addProduct(
                title = title,
                url = url,
                store = store,
                targetPrice = targetPrice,
                quantity = quantity,
                autoCodEnabled = autoCodEnabled,
                onlyInStock = onlyInStock,
                minSellerRating = minSellerRating,
                initialPrice = initialPrice,
                extraStoreUrls = extraStoreUrls
            )
            _snackbarEvents.tryEmit("Tracking added on ${store.displayName}")
            if (initialPrice <= 0.0) {
                repo.getProductById(id)?.let { checkProductNow(it) }
            }
        }
    }

    fun updateProduct(product: TrackedProductEntity) {
        viewModelScope.launch {
            repo.updateProduct(product)
            _snackbarEvents.tryEmit("Updated ${product.title.take(30)}")
        }
    }

    fun deleteProduct(product: TrackedProductEntity) {
        viewModelScope.launch {
            repo.deleteProduct(product)
            _snackbarEvents.tryEmit("Removed from watchlist")
        }
    }

    fun addCrossStoreListing(productId: Long, url: String) {
        val clean = url.trim()
        val store = Store.detectFromUrl(clean)
        if (store == null) {
            _snackbarEvents.tryEmit("Unsupported URL — use Amazon.in, Flipkart, Croma, Reliance Digital, or Myntra")
            return
        }
        viewModelScope.launch {
            repo.addListing(productId, store, clean)
            _snackbarEvents.tryEmit("Added ${store.displayName} comparison link")
        }
    }

    fun deleteListing(listingId: Long) {
        viewModelScope.launch {
            repo.deleteListing(listingId)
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
            _snackbarEvents.tryEmit("Re-armed ${product.title.take(28)}")
        }
    }

    fun checkProductNow(product: TrackedProductEntity) {
        if (_checkingProductIds.value.contains(product.id)) return
        viewModelScope.launch {
            _checkingProductIds.value = _checkingProductIds.value + product.id
            try {
                val primaryStore = Store.fromId(product.storeId)
                val primaryResult = PriceScraperEngine.scrapeProduct(app, product.url, primaryStore)
                var updated = repo.recordScrapeResult(product, primaryStore, primaryResult)

                var bestPrice = if (primaryResult.success) primaryResult.currentPrice else 0.0
                var bestStore = primaryStore
                var bestUrl = product.url
                var bestInStock = primaryResult.inStock

                val extraListings = repo.getListingsForProduct(product.id)
                for (listing in extraListings) {
                    val altStore = Store.fromId(listing.storeId)
                    val altRes = PriceScraperEngine.scrapeProduct(app, listing.url, altStore)
                    updated = repo.recordScrapeResult(updated, altStore, altRes, listing)
                    if (altRes.success && altRes.currentPrice > 0.0 && altRes.inStock) {
                        if (bestPrice <= 0.0 || altRes.currentPrice < bestPrice) {
                            bestPrice = altRes.currentPrice
                            bestStore = altStore
                            bestUrl = listing.url
                            bestInStock = altRes.inStock
                        }
                    }
                }

                if (bestPrice <= 0.0) {
                    _snackbarEvents.tryEmit(
                        primaryResult.errorMessage.ifBlank { "Could not read price — try opening in WebView" }
                    )
                    return@launch
                }

                val stockLabel = if (bestInStock) "In stock" else "Out of stock"
                val hitTarget = bestPrice <= updated.targetPrice && (!updated.onlyInStock || bestInStock)

                if (hitTarget) {
                    repo.logOrderAttempt(
                        productId = updated.id,
                        productTitle = updated.title,
                        store = bestStore,
                        status = OrderStatus.PRICE_DROP,
                        priceAtAttempt = bestPrice,
                        quantity = updated.quantity,
                        message = "Manual check hit target ${NotificationHelper.formatInr(updated.targetPrice)}",
                        productUrl = bestUrl
                    )

                    if (updated.autoCodEnabled && !updated.orderAttempted) {
                        val currentSettings = appSettings.settings.value
                        val total = bestPrice * updated.quantity
                        val spent = repo.getTodaySpend()
                        if (spent + total > currentSettings.maxDailySpendCap) {
                            val rem = (currentSettings.maxDailySpendCap - spent).coerceAtLeast(0.0)
                            repo.logOrderAttempt(
                                productId = updated.id,
                                productTitle = updated.title,
                                store = bestStore,
                                status = OrderStatus.CAP_REACHED,
                                priceAtAttempt = bestPrice,
                                quantity = updated.quantity,
                                message = "Blocked: exceeds remaining daily cap ${NotificationHelper.formatInr(rem)}",
                                productUrl = bestUrl
                            )
                            _snackbarEvents.tryEmit("Target hit, blocked by daily spend cap!")
                        } else {
                            repo.setOrderAttempted(updated.id, true)
                            PreOrderCountdownService.startCountdown(
                                context = app,
                                productId = updated.id,
                                productTitle = updated.title,
                                productUrl = bestUrl,
                                store = bestStore,
                                currentPrice = bestPrice,
                                targetPrice = updated.targetPrice,
                                quantity = updated.quantity,
                                countdownSeconds = currentSettings.cancelCountdownSeconds,
                                isTest = false
                            )
                            _snackbarEvents.tryEmit("Target hit! ${currentSettings.cancelCountdownSeconds}s Cancel Countdown started")
                        }
                    } else {
                        NotificationHelper.showTargetPriceHitNotification(
                            context = app,
                            productId = updated.id,
                            productTitle = updated.title,
                            productUrl = bestUrl,
                            store = bestStore,
                            currentPrice = bestPrice,
                            targetPrice = updated.targetPrice,
                            quantity = updated.quantity
                        )
                        _snackbarEvents.tryEmit("Deal found! ${NotificationHelper.formatInr(bestPrice)} on ${bestStore.displayName}")
                    }
                } else {
                    _snackbarEvents.tryEmit("${bestStore.displayName}: ${NotificationHelper.formatInr(bestPrice)} ($stockLabel)")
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
                _snackbarEvents.tryEmit("Background check queued for ${list.size} item${if (list.size == 1) "" else "s"}")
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
        _snackbarEvents.tryEmit("Background polling set to every ${minutes} min")
    }

    fun updateWifiOnly(wifiOnly: Boolean) {
        appSettings.updateWifiOnly(wifiOnly)
        val interval = appSettings.settings.value.pollingIntervalMinutes
        WorkScheduler.schedulePeriodicChecks(app, interval, wifiOnly)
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
